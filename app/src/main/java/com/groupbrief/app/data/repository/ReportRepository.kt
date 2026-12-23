package com.groupbrief.app.data.repository

import com.groupbrief.app.data.local.ReportPayloadCodec
import com.groupbrief.app.data.local.dao.DailyReportDao
import com.groupbrief.app.data.local.entity.DailyReportEntity
import com.groupbrief.app.domain.report.DailyReport
import com.groupbrief.app.domain.report.DailyReportFormatter
import com.groupbrief.app.domain.report.DailyReportGenerator
import com.groupbrief.app.domain.summary.WorkBuddySummaryMerger
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

typealias ReportPayload = DailyReport

data class DailyReportBundle(
    val entity: DailyReportEntity,
    val payload: ReportPayload?,
    val regenerated: Boolean,
) {
    val report: DailyReport? get() = payload
}

class ReportRepository(
    private val reportDao: DailyReportDao,
    private val messageRepository: MessageRepository,
    private val workBuddySummaryRepository: WorkBuddySummaryRepository? = null,
) {

    fun observeReports(): Flow<List<DailyReportEntity>> = reportDao.observeAll()

    suspend fun getOrGenerate(
        date: LocalDate,
        force: Boolean = false,
    ): DailyReportBundle {
        val existing = if (force) null else reportDao.getByDate(date.toString())
        var report = existing?.let { ReportPayloadCodec.decode(it.payloadJson) }
        var regenerated = false

        if (force || report == null) {
            val zone = ZoneId.systemDefault()
            val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            report = DailyReportGenerator.generate(
                date = date.toString(),
                messages = messageRepository.messagesBetween(start, end),
            ).let { generated ->
                val summaries = workBuddySummaryRepository?.let { repository ->
                    runCatching { repository.refresh(date) }.getOrElse { repository.cached(date) }
                }.orEmpty()
                WorkBuddySummaryMerger.merge(generated, summaries)
            }
            regenerated = true
        }

        val finalReport = report ?: return DailyReportBundle(
            entity = existing ?: DailyReportEntity(
                reportDate = date.toString(),
                reportText = "",
                totalMessages = 0,
                noiseCount = 0,
                generatedAt = System.currentTimeMillis(),
                payloadJson = null,
            ),
            payload = null,
            regenerated = false,
        )

        if (existing != null && !regenerated) {
            return DailyReportBundle(existing, finalReport, false)
        }

        val entity = DailyReportEntity(
            reportDate = date.toString(),
            reportText = DailyReportFormatter.format(finalReport),
            totalMessages = finalReport.totalMessages,
            noiseCount = finalReport.noiseCount,
            generatedAt = System.currentTimeMillis(),
            payloadJson = ReportPayloadCodec.encode(finalReport),
        )
        reportDao.upsert(entity)
        return DailyReportBundle(entity = entity, payload = finalReport, regenerated = regenerated)
    }

    suspend fun reportOf(date: LocalDate): DailyReportEntity? = reportDao.getByDate(date.toString())
}
