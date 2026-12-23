package com.groupbrief.app.domain.collector

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollProgressPolicyTest {

    @Test
    fun `single empty page does not stop collection`() {
        val progress = ScrollProgressPolicy.afterHarvest(
            previousSize = 10,
            currentSize = 10,
            batchEmpty = true,
            previous = ScrollProgress(),
        )
        assertFalse(progress.shouldStop)
        assertTrue(progress.emptyPages == 1)
    }

    @Test
    fun `consecutive empty pages stop collection`() {
        var progress = ScrollProgress()
        repeat(ScrollProgressPolicy.MAX_EMPTY_PAGES) {
            progress = ScrollProgressPolicy.afterHarvest(
                previousSize = 10,
                currentSize = 10,
                batchEmpty = true,
                previous = progress,
            )
        }
        assertTrue(progress.shouldStop)
    }

    @Test
    fun `new content resets stagnant pages`() {
        var progress = ScrollProgress(stagnantPages = 2)
        progress = ScrollProgressPolicy.afterHarvest(
            previousSize = 10,
            currentSize = 12,
            batchEmpty = false,
            previous = progress,
        )
        assertFalse(progress.shouldStop)
        assertTrue(progress.stagnantPages == 0)
    }

    @Test
    fun `consecutive stagnant pages stop collection`() {
        var progress = ScrollProgress()
        repeat(ScrollProgressPolicy.MAX_STAGNANT_PAGES) {
            progress = ScrollProgressPolicy.afterHarvest(
                previousSize = 10,
                currentSize = 10,
                batchEmpty = false,
                previous = progress,
            )
        }
        assertTrue(progress.shouldStop)
    }
}

