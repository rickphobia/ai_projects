@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.viewer

import android.os.SystemClock
import android.test.InstrumentationTestCase
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.MainActivity
import com.rickphobia.ricknotes.core.ink.PageId

// Runs on Android because which rows are in view is only known once they are laid out.
class ThumbnailListTest : InstrumentationTestCase() {
    fun testOnlyThumbnailsInViewAreAskedForOn100Pages() {
        val pages = List(100) { DocumentPage(PageId.ofPdfPage(it), PageSize(595, 842), it, background = null) }
        val asked = mutableSetOf<Int>()
        val current = mutableIntStateOf(0)
        val activity = launchActivity(instrumentation.targetContext.packageName, MainActivity::class.java, null)
        try {
            instrumentation.runOnMainSync {
                activity.setContent {
                    Box(Modifier.size(WIDTH_DP.dp, HEIGHT_DP.dp)) {
                        ThumbnailList(pages, current.intValue, onPick = {}) { page ->
                            asked.add(checkNotNull(page.pdfIndex))
                            null
                        }
                    }
                }
            }
            SystemClock.sleep(FRAMES_MS)
            assertTrue("the first rows, not $asked", 0 in asked && asked.size <= ROWS_NEAR_VIEW)
            asked.clear()
            instrumentation.runOnMainSync { current.intValue = 60 }
            SystemClock.sleep(FRAMES_MS)
            assertTrue("the page jumped to comes into view: $asked", 60 in asked)
            assertTrue("none of the pages passed over: $asked", asked.none { it in ROWS_NEAR_VIEW until 60 - 1 })
        } finally {
            activity.finish()
        }
    }

    private companion object {
        const val WIDTH_DP = 180
        const val HEIGHT_DP = 700

        // Rows are about 240 dp high: three or four show, and the list may prepare the next.
        const val ROWS_NEAR_VIEW = 6
        const val FRAMES_MS = 700L
    }
}
