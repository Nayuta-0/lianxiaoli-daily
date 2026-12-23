package com.groupbrief.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformSupportTest {

    @Test
    fun `only QQ remains selectable after collection scope reduction`() {
        assertEquals(listOf(PlatformType.QQ), PlatformType.selectable)
        assertTrue(PlatformType.QQ.enabled)
        assertFalse(PlatformType.WECHAT.enabled)
        assertFalse(PlatformType.CHAOXING.enabled)
    }

    @Test
    fun `accessibility monitoring only includes QQ`() {
        assertEquals(setOf("com.tencent.mobileqq"), PlatformType.monitoredPackages.toSet())
    }

    @Test
    fun `every selectable platform exposes enough home-screen keywords`() {
        PlatformType.selectable.forEach { platform ->
            assertTrue(
                "${platform.name} needs at least two home keywords",
                platform.homeTabKeywords.size >= 2,
            )
        }
    }
}
