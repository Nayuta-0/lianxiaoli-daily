package com.groupbrief.app.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.groupbrief.app.domain.collector.CollectionFailure
import com.groupbrief.app.domain.collector.CollectionStatus
import com.groupbrief.app.domain.collector.CollectionSummary
import com.groupbrief.app.domain.collector.GroupCollectionOutcome
import com.groupbrief.app.domain.collector.ScrollProgress
import com.groupbrief.app.domain.collector.ScrollProgressPolicy
import com.groupbrief.app.domain.model.PlatformType
import com.groupbrief.app.domain.report.CollectedMessage
import com.groupbrief.app.domain.report.ParsedScreenMessage
import com.groupbrief.app.domain.report.NodeBounds
import com.groupbrief.app.domain.report.ScreenNode
import com.groupbrief.app.domain.report.ScreenTextParser
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.coroutines.resume

/**
 * 无障碍采集服务。
 *
 * 重要前提：屏幕上必须真的能看到目标 App 的窗口。锁屏、息屏、分屏遮挡都会让
 * `rootInActiveWindow` 拿不到节点树，因此采集前的环境检查（见 CollectionPreconditions）
 * 与调用方的前台化处理是这套实现能否工作的关键。
 */
class ChatAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.d(TAG, "accessibility service connected")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        Log.w(TAG, "accessibility service unbound")
        onServiceLost?.invoke()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        onServiceLost?.invoke()
        super.onDestroy()
    }

    /** 事件流仅用于日志，采集是主动驱动的。 */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    /**
     * 采集一个群。
     *
     * @param stopBeforeMillis 翻到早于该时间的消息就停止；null 表示不设时间边界。
     */
    suspend fun collectTarget(
        platform: PlatformType,
        groupName: String,
        aliases: List<String> = emptyList(),
        maxScrolls: Int = DEFAULT_MAX_SCROLLS,
        stopBeforeMillis: Long? = null,
    ): GroupCollectionOutcome = withContext(Dispatchers.Main.immediate) {
        Log.d(TAG, "collectStart group=$groupName package=${platform.packageName}")
        if (!windowBelongsTo(platform)) {
            if (!relaunch(platform)) {
                return@withContext GroupCollectionOutcome(
                    messages = emptyList(),
                    status = "无法打开${platform.displayName}",
                    failure = CollectionFailure.APP_NOT_INSTALLED,
                )
            }
            delay(LAUNCH_DELAY_MS)
        }

        // 每个群都从 QQ 首页重新开始，避免沿用上一个群的会话或搜索页。
        if (!ensureAtHomeScreen(platform)) {
            returnToGroupBrief()
            delay(GROUP_RETURN_DELAY_MS)
            return@withContext GroupCollectionOutcome(
                messages = emptyList(),
                status = "无法回到${platform.displayName}首页：$groupName",
                failure = CollectionFailure.WRONG_WINDOW,
            )
        }

        if (!openGroup(groupName, aliases)) {
            returnToGroupBrief()
            delay(GROUP_RETURN_DELAY_MS)
            return@withContext GroupCollectionOutcome(
                messages = emptyList(),
                status = "进群失败：$groupName",
                failure = CollectionFailure.GROUP_NOT_FOUND,
            )
        }
        delay(OPEN_DELAY_MS)
        if (!windowBelongsTo(platform)) {
            returnToGroupBrief()
            delay(GROUP_RETURN_DELAY_MS)
            return@withContext GroupCollectionOutcome(
                messages = emptyList(),
                status = "进入群后目标窗口不可用：$groupName",
                failure = CollectionFailure.WRONG_WINDOW,
            )
        }

        val collected = LinkedHashMap<String, CollectedMessage>()
        var pages = 0
        var stopReason = ""
        var scrollProgress = ScrollProgress()

        while (pages < maxScrolls) {
            if (!windowBelongsTo(platform)) {
                stopReason = "目标窗口已切走"
                break
            }
            val before = collected.size
            val batch = harvest(platform, groupName)
            batch.forEach { collected[it.fingerprint] = it }
            pages++

            scrollProgress = ScrollProgressPolicy.afterHarvest(
                previousSize = before,
                currentSize = collected.size,
                batchEmpty = batch.isEmpty(),
                previous = scrollProgress,
            )
            if (scrollProgress.shouldStop) {
                stopReason = if (scrollProgress.emptyPages >= ScrollProgressPolicy.MAX_EMPTY_PAGES) {
                    "连续多页未识别到内容"
                } else {
                    "连续多页没有新消息"
                }
                break
            }
            Log.d(
                TAG,
                "page=$pages parsed=${batch.size} knownTimes=${batch.count { it.occurredAtKnown }} " +
                    "earliestKnown=${batch.filter { it.occurredAtKnown }.minOfOrNull { it.occurredAt }} " +
                    "cutoff=$stopBeforeMillis",
            )
            if (ScrollProgressPolicy.reachedTimeBoundary(batch, stopBeforeMillis)) {
                stopReason = "已翻到时间边界"
                Log.d(TAG, "time boundary reached at page=$pages cutoff=$stopBeforeMillis")
                break
            }
            val noNewContent = collected.size == before
            if (!scrollBackwardWithRetry(forceSwipe = batch.isEmpty() || noNewContent)) {
                stopReason = "已到会话顶部"
                break
            }
            delay(SCROLL_DELAY_MS)
        }

        if (!windowBelongsTo(platform)) {
            returnToGroupBrief()
            delay(GROUP_RETURN_DELAY_MS)
            return@withContext GroupCollectionOutcome(
                messages = emptyList(),
                status = "采集过程中目标窗口被切走",
                failure = CollectionFailure.WRONG_WINDOW,
            )
        }

        returnToGroupBrief()
        delay(GROUP_RETURN_DELAY_MS)
        Log.d(
            TAG,
            "collectEnd group=$groupName messages=${collected.size} pages=$pages " +
                "stopReason=${stopReason.ifBlank { "none" }}",
        )

        GroupCollectionOutcome(
            messages = collected.values.toList(),
            status = if (collected.isEmpty()) {
                CollectionSummary.STATUS_NOT_FOUND
            } else {
                "采集 ${collected.size} 条 · 翻 ${pages} 页" + if (stopReason.isEmpty()) "" else "（$stopReason）"
            },
            failure = if (collected.isEmpty()) CollectionFailure.GROUP_NOT_FOUND else null,
        )
    }

    private suspend fun ensureAtHomeScreen(platform: PlatformType): Boolean {
        var relaunches = 0
        repeat(MAX_BACK_ATTEMPTS) { attempt ->
            if (isAtHomeScreen(platform)) {
                Log.d(TAG, "home confirmed group-start attempt=${attempt + 1}")
                return true
            }
            if (!windowBelongsTo(platform)) {
                if (relaunches >= MAX_HOME_RELAUNCHES) return false
                relaunches++
                Log.d(TAG, "target not foreground before group, relaunching ($relaunches/$MAX_HOME_RELAUNCHES)")
                if (!relaunch(platform)) return false
                delay(LAUNCH_DELAY_MS)
            } else {
                Log.d(TAG, "not at home screen, pressing back (${attempt + 1}/$MAX_BACK_ATTEMPTS)")
                performGlobalAction(GLOBAL_ACTION_BACK)
                delay(HOME_DETECT_DELAY_MS)
            }
        }
        return isAtHomeScreen(platform)
    }

    private fun relaunch(platform: PlatformType): Boolean {
        val intent = packageManager.getLaunchIntentForPackage(platform.packageName) ?: return false
        intent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or
                Intent.FLAG_ACTIVITY_CLEAR_TOP,
        )
        return runCatching { startActivity(intent) }.isSuccess
    }

    private fun isAtHomeScreen(platform: PlatformType): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() != platform.packageName) return false
        // 只把真正的聊天输入框视为“不在首页”；搜索框在 QQ 首页也存在，不能一并排除。
        if (hasChatComposer(root)) return false
        val texts = collectLines(root).map { it.text }
        // 不同版本、手机与平板上底部标签的措辞不完全一致，因此按「命中任意两个」判断，
        // 而不是要求三个全中——全中会在一部分机型上永远判定为「不在首页」，
        // 结果是采集开头一直按返回键、把会话翻乱甚至什么也采不到。
        val hit = platform.homeTabKeywords.count { keyword ->
            texts.any { it.equals(keyword, ignoreCase = true) || it.contains(keyword) }
        }
        val atHome = hit >= HOME_TAB_MIN_HITS
        Log.d(TAG, "home check platform=${platform.name} hits=$hit atHome=$atHome")
        return atHome
    }

    private fun windowBelongsTo(platform: PlatformType): Boolean =
        rootInActiveWindow?.packageName?.toString() == platform.packageName

    /** 先用群名，再用群号等别名逐个尝试搜索。 */
    private suspend fun openGroup(groupName: String, aliases: List<String>): Boolean {
        val names = buildList {
            add(groupName)
            addAll(aliases)
        }
        for (name in names) {
            when (tryOpenBy(name)) {
                true -> return true
                false -> continue
                null -> return false
            }
        }
        return false
    }

    /** true=已打开；false=未找到可点击结果；null=点击过但标题无法确认，立即结束本轮。 */
    private suspend fun tryOpenBy(name: String): Boolean? {
        val root = rootInActiveWindow ?: return false

        // 1) 进入搜索
        val searchEntry = findSearchEntry(root)
        if (searchEntry != null) {
            clickNodeOrAncestor(searchEntry)
            delay(SEARCH_PAGE_DELAY_MS)
        }

        // 2) 输入关键词
        val field = rootInActiveWindow?.let(::findSearchField)
        if (field != null) {
            field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            val args = android.os.Bundle().apply {
                putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    name,
                )
            }
            field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            delay(SEARCH_DELAY_MS)
        } else if (searchEntry == null) {
            // 没有搜索入口也没有输入框，只能靠当前页找群名
            Log.d(TAG, "no search field found for $name")
        }

        // 3) 点击搜索结果，并用标题校验避免进错同名群
        repeat(OPEN_RETRY) {
            val currentRoot = rootInActiveWindow ?: return@repeat
            val result = findResultNode(currentRoot, name)
            if (result != null && clickNodeOrAncestor(result)) {
                Log.d(TAG, "search result clicked for $name")
                delay(OPEN_DELAY_MS)
                val checkRoot = rootInActiveWindow
                when (titleMatch(checkRoot, name)) {
                    TitleMatch.MATCHED -> {
                        Log.d(TAG, "chat title confirmed for $name")
                        return true
                    }
                    TitleMatch.UNKNOWN -> {
                        // QQ 部分版本不暴露聊天页标题或输入框；点击结果后接受本次打开，
                        // 不再退回搜索页重试，避免“群聊/搜索”来回切屏。
                        Log.d(TAG, "chat title unavailable for $name; accepting clicked result")
                        return true
                    }
                    TitleMatch.MISMATCHED -> {
                        // 只返回一次失败，不自动退回搜索页重进；交给上层结束本群并记录失败。
                        Log.w(TAG, "opened chat appears mismatched for $name; stop retry to avoid screen loop")
                        return null
                    }
                }
            }
            delay(RETRY_DELAY_MS)
        }
        return false
    }

    private fun titleMatch(root: AccessibilityNodeInfo?, groupName: String): TitleMatch {
        if (root == null) return TitleMatch.UNKNOWN
        val topLimit = resources.displayMetrics.heightPixels * TITLE_REGION_HEIGHT_RATIO
        val candidates = collectScreenNodes(root, TITLE_MAX_DEPTH)
            .filter { node ->
                !node.isImage &&
                    !node.isEditable &&
                    node.text.isNotBlank() &&
                    (node.bounds?.top ?: Int.MAX_VALUE) <= topLimit
            }
            .map { it.text }
        if (candidates.isEmpty()) return TitleMatch.UNKNOWN
        return if (candidates.any { it.contains(groupName, ignoreCase = true) }) {
            TitleMatch.MATCHED
        } else {
            TitleMatch.MISMATCHED
        }
    }

    private fun hasChatComposer(root: AccessibilityNodeInfo): Boolean =
        findFirst(root) { node ->
            if (!node.isEditable) return@findFirst false
            val id = node.viewIdResourceName.orEmpty()
            val hint = node.hintText?.toString().orEmpty()
            !id.contains("search", ignoreCase = true) && !hint.contains("搜索")
        } != null

    private suspend fun harvest(platform: PlatformType, groupName: String): List<CollectedMessage> {
        val root = rootInActiveWindow ?: return emptyList()
        val nodes = collectScreenNodes(root)
        val collectedAt = System.currentTimeMillis()
        val parsedMessages = ScreenTextParser.parseNodes(nodes, collectedAt, groupName)
        val imageBounds = parsedMessages.flatMap { it.imageBounds }.distinct()
        val capturedImages = captureImages(imageBounds)
        Log.d(
            TAG,
            "harvest nodes=${nodes.size} images=${nodes.count { it.isImage }} " +
                "parsed=${parsedMessages.size} hints=${parsedMessages.count { it.manualOpenHint != null }} " +
                "imageBounds=${imageBounds.size} savedImages=${capturedImages.size}",
        )
        return parsedMessages.map { parsed ->
            val attachmentPaths = parsed.imageBounds.mapNotNull { capturedImages[it] }
            val hints = buildList {
                parsed.manualOpenHint?.let(::add)
                if (parsed.imageBounds.isNotEmpty() && attachmentPaths.isEmpty()) {
                    add(ScreenTextParser.IMAGE_CAPTURE_HINT)
                }
            }.distinct()
            CollectedMessage(
                platform = platform,
                groupName = groupName,
                sender = parsed.sender,
                content = parsed.content,
                occurredAt = parsed.occurredAt,
                collectedAt = collectedAt,
                occurredAtKnown = parsed.occurredAtKnown,
                attachmentPaths = attachmentPaths,
                manualOpenHint = hints.joinToString("\n").ifBlank { null },
            )
        }
    }

    /**
     * Android 11+ 的无障碍截图能力。每一页只截一次，再按节点边界裁剪，
     * 避免为多张图片重复截屏。
     */
    private suspend fun captureImages(bounds: List<NodeBounds>): Map<NodeBounds, String> {
        if (bounds.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyMap()
        val screenshot = captureCurrentScreen() ?: return emptyMap()
        return try {
            val output = LinkedHashMap<NodeBounds, String>()
            val directory = File(filesDir, "attachments").apply { mkdirs() }
            bounds.forEachIndexed { index, nodeBounds ->
                val left = nodeBounds.left.coerceIn(0, (screenshot.width - 1).coerceAtLeast(0))
                val top = nodeBounds.top.coerceIn(0, (screenshot.height - 1).coerceAtLeast(0))
                val right = nodeBounds.right.coerceIn(left + 1, screenshot.width)
                val bottom = nodeBounds.bottom.coerceIn(top + 1, screenshot.height)
                if (right <= left || bottom <= top) return@forEachIndexed
                val cropped = runCatching {
                    Bitmap.createBitmap(screenshot, left, top, right - left, bottom - top)
                }.getOrNull() ?: return@forEachIndexed
                val file = File(
                    directory,
                    "attachment_${System.currentTimeMillis()}_${index}_${UUID.randomUUID().toString().take(8)}.png",
                )
                val saved = runCatching {
                    FileOutputStream(file).use { stream ->
                        cropped.compress(Bitmap.CompressFormat.PNG, 100, stream)
                    }
                }.getOrDefault(false)
                cropped.recycle()
                if (saved) output[nodeBounds] = file.absolutePath
            }
            output
        } finally {
            screenshot.recycle()
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun captureCurrentScreen(): Bitmap? = suspendCancellableCoroutine { continuation ->
        takeScreenshot(
            Display.DEFAULT_DISPLAY,
            mainExecutor,
            object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                    val buffer = result.hardwareBuffer
                    val bitmap = runCatching {
                        Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                            ?.copy(Bitmap.Config.ARGB_8888, false)
                    }.getOrNull()
                    buffer.close()
                    if (continuation.isActive) continuation.resume(bitmap)
                }

                override fun onFailure(errorCode: Int) {
                    Log.w(TAG, "screenshot failed: $errorCode")
                    if (continuation.isActive) continuation.resume(null)
                }
            },
        )
    }

    private suspend fun scrollBackwardWithRetry(forceSwipe: Boolean = false): Boolean {
        if (forceSwipe && swipeUp()) {
            delay(SCROLL_RETRY_DELAY_MS)
            return true
        }
        if (scrollBackward()) return true
        delay(SCROLL_RETRY_DELAY_MS)
        if (scrollBackward()) return true
        return swipeUp()
    }

    private fun scrollBackward(): Boolean {
        val root = rootInActiveWindow ?: return false
        val scrollable = findScrollableNode(root) ?: return false
        val ok = scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
        if (!ok) {
            // 部分版本的 QQ 列表不接受 ACTION_SCROLL_BACKWARD，退回手势上滑。
            // 没有这一步的话，翻页在第一页就停住，采集量自然少得可怜。
            return swipeUp()
        }
        Log.d(TAG, "scrollBackward ok=$ok node=${scrollable.className}")
        return true
    }

    /** 采集结束后把本 App 切回前台；失败时退到桌面，避免停在目标聊天软件。 */
    private fun returnToGroupBrief() {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: run {
            performGlobalAction(GLOBAL_ACTION_HOME)
            return
        }
        intent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP,
        )
        val launched = runCatching {
            startActivity(intent)
            true
        }.getOrDefault(false)
        if (!launched) performGlobalAction(GLOBAL_ACTION_HOME)
    }
    /** 在屏幕中部由下往上滑，露出更早的消息。 */
    private fun swipeUp(): Boolean {
        val metrics = resources.displayMetrics
        val centerX = metrics.widthPixels / 2f
        val fromY = metrics.heightPixels * 0.72f
        val toY = metrics.heightPixels * 0.25f
        val path = android.graphics.Path().apply {
            moveTo(centerX, fromY)
            lineTo(centerX, toY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, SWIPE_DURATION_MS))
            .build()
        val ok = dispatchGesture(gesture, null, null)
        Log.d(TAG, "swipeUp dispatched=$ok")
        return ok
    }

    /**
     * 采集结束后把本应用拉回前台。
     *
     * 先把目标 App 退到后台（连续的返回手势），再拉起 MainActivity。
     * Android 10+ 有后台启动 Activity 的限制，无障碍服务通常可以通过，
     * 失败时返回 false 由调用方改用通知提醒。
     */
    fun returnToOwnApp(): Boolean {
        // 先回到目标 App 首页，避免把 QQ 留在会话里
        repeat(RETURN_BACK_STEPS) {
            runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }
            android.os.SystemClock.sleep(RETURN_BACK_DELAY_MS)
        }
        val intent = Intent(this, com.groupbrief.app.MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP,
            )
        return runCatching { startActivity(intent) }.isSuccess
    }

    /** 同屏可能有多个可滚动节点，取面积最大的那个（聊天列表本体）。 */
    private fun findScrollableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        var bestArea = 0
        val rect = Rect()

        fun visit(current: AccessibilityNodeInfo) {
            if (current.isScrollable) {
                current.getBoundsInScreen(rect)
                val area = rect.width() * rect.height()
                if (area > bestArea) {
                    bestArea = area
                    best = current
                }
            }
            for (index in 0 until current.childCount) {
                current.getChild(index)?.let(::visit)
            }
        }
        visit(node)
        Log.d(TAG, "scrollable picked=${bestArea}px^2 node=${best?.className}")
        return best
    }

    private data class ScreenLine(val text: String)

    private fun collectLines(node: AccessibilityNodeInfo, maxDepth: Int = Int.MAX_VALUE): List<ScreenLine> =
        collectScreenNodes(node, maxDepth)
            .filter { !it.isImage && it.text.isNotBlank() }
            .map { ScreenLine(it.text) }

    private fun collectScreenNodes(node: AccessibilityNodeInfo, maxDepth: Int = Int.MAX_VALUE): List<ScreenNode> {
        val output = ArrayList<ScreenNode>()
        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels

        fun visit(current: AccessibilityNodeInfo, depth: Int) {
            val bounds = Rect().also { current.getBoundsInScreen(it) }
            val nodeBounds = NodeBounds(bounds.left, bounds.top, bounds.right, bounds.bottom)
            val text = current.text?.toString()?.trim().orEmpty()
            val description = current.contentDescription?.toString()?.trim()
            val className = current.className?.toString().orEmpty()
            val looksLikeImage = className.contains("Image", ignoreCase = true) ||
                description?.contains("图片", ignoreCase = true) == true ||
                description?.endsWith("avatar", ignoreCase = true) == true

            if (looksLikeImage && isLikelyMessageImage(nodeBounds, description, screenWidth, screenHeight)) {
                output += ScreenNode(
                    contentDescription = description,
                    bounds = nodeBounds,
                    isImage = true,
                    isClickable = current.isClickable,
                )
            } else if (text.isNotEmpty()) {
                output += ScreenNode(
                    text = text,
                    contentDescription = description,
                    bounds = nodeBounds,
                    isClickable = current.isClickable,
                    isEditable = current.isEditable,
                )
            } else if (!description.isNullOrBlank() && !looksLikeImage) {
                output += ScreenNode(
                    text = description,
                    contentDescription = description,
                    bounds = nodeBounds,
                    isClickable = current.isClickable,
                    isEditable = current.isEditable,
                )
            }

            if (depth >= maxDepth) return
            for (index in 0 until current.childCount) {
                current.getChild(index)?.let { visit(it, depth + 1) }
            }
        }
        visit(node, 0)
        return output
    }

    private fun isLikelyMessageImage(
        bounds: NodeBounds,
        description: String?,
        screenWidth: Int,
        screenHeight: Int,
    ): Boolean {
        if (bounds.width < 120 || bounds.height < 80 || bounds.area < 15_000) return false
        if (bounds.width > screenWidth || bounds.height > screenHeight * 0.8f) return false
        if (description?.contains("头像", ignoreCase = true) == true) return false
        if (description?.endsWith("avatar", ignoreCase = true) == true) return false
        return true
    }

    private fun findFirst(
        node: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ): AccessibilityNodeInfo? {
        if (predicate(node)) return node
        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            findFirst(child, predicate)?.let { return it }
        }
        return null
    }

    private fun findSearchEntry(node: AccessibilityNodeInfo): AccessibilityNodeInfo? =
        findFirst(node) { candidate ->
            !candidate.isEditable &&
                (
                    candidate.text?.toString() == "搜索" ||
                        candidate.contentDescription?.toString() == "搜索" ||
                        candidate.text?.toString()?.startsWith("搜索") == true ||
                        candidate.contentDescription?.toString()?.startsWith("搜索") == true
                    )
        }

    private fun findSearchField(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val preferred = findFirst(node) { candidate ->
            val id = candidate.viewIdResourceName.orEmpty()
            val hint = candidate.hintText?.toString().orEmpty()
            candidate.isEditable && (id.contains("search", true) || hint.contains("搜索"))
        }
        if (preferred != null) return preferred
        return findFirst(node) { it.isEditable || it.className?.contains("EditText") == true }
    }

    private fun findResultNode(node: AccessibilityNodeInfo, name: String): AccessibilityNodeInfo? {
        // 优先匹配「非输入框且文本等于关键词」的节点（搜索结果标题）
        val exact = findFirst(node) { candidate ->
            !candidate.isEditable && (
                candidate.text?.toString() == name ||
                    candidate.contentDescription?.toString() == name
                )
        }
        if (exact != null) return exact
        return findFirst(node) { candidate ->
            !candidate.isEditable && candidate.isClickable && (
                candidate.text?.toString()?.contains(name, true) == true ||
                    candidate.contentDescription?.toString()?.contains(name, true) == true
                )
        }
    }

    private fun clickNodeOrAncestor(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        repeat(CLICK_PARENT_LIMIT) {
            val candidate = current ?: return false
            if (candidate.isClickable && candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            current = candidate.parent
        }
        return false
    }

    private enum class TitleMatch { MATCHED, MISMATCHED, UNKNOWN }

    companion object {
        private const val TAG = "GroupBrief"

        /** 单群默认最多上翻页数。平板一屏行数多，给足余量。 */
        const val DEFAULT_MAX_SCROLLS = 150

        private const val LAUNCH_DELAY_MS = 1800L
        private const val HOME_DETECT_DELAY_MS = 800L
        private const val OPEN_DELAY_MS = 1200L
        private const val SEARCH_DELAY_MS = 700L
        private const val SEARCH_PAGE_DELAY_MS = 1000L
        private const val RETRY_DELAY_MS = 500L

        /** 翻页间隔：等列表把新内容渲染出来，比原来的 450ms 略快但仍留出稳定时间。 */
        private const val SCROLL_DELAY_MS = 600L
        private const val SCROLL_RETRY_DELAY_MS = 420L
        private const val SWIPE_DURATION_MS = 260L
        private const val MAX_BACK_ATTEMPTS = 4
        private const val MAX_HOME_RELAUNCHES = 2
        private const val OPEN_RETRY = 4
        private const val GROUP_RETURN_DELAY_MS = 700L
        private const val CLICK_PARENT_LIMIT = 5
        private const val TITLE_MAX_DEPTH = 3
        private const val TITLE_REGION_HEIGHT_RATIO = 0.28f

        /** 首页判定：命中任意两个标签即认为在首页。 */
        private const val HOME_TAB_MIN_HITS = 2

        /** 采集结束后退回目标 App 首页的返回次数与间隔。 */
        private const val RETURN_BACK_STEPS = 2
        private const val RETURN_BACK_DELAY_MS = 350L

        @Volatile
        var instance: ChatAccessibilityService? = null
            private set

        /** 无障碍服务被系统回收时的回调，用于提示用户。 */
        @Volatile
        var onServiceLost: (() -> Unit)? = null

        fun isConnected(): Boolean = instance != null
    }
}







