@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.panes

import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import com.rickphobia.ricknotes.viewer.SharedImage
import java.io.File

// Runs on Android because a shared picture is only placed on pages that are laid out.
class SharedPictureTabTest : PaneScreenTestCase() {
    fun testItGoesToTheTabInViewNotTheOneOpenBefore() =
        onPanes {
            change { open(SECOND, TOP) }
            share()
            assertEquals("pictures in the first and second Document", 0 to 1, pictures())
        }

    fun testItGoesToTheTabInViewAfterSwitchingBackAndForth() =
        onPanes {
            change { open(SECOND, TOP) }
            change { select(0, 0) }
            change { select(0, 1) }
            share()
            assertEquals("pictures in the first and second Document", 0 to 1, pictures())
        }

    fun testItGoesToTheTabLeftWhenTheFirstWasClosed() =
        onPanes {
            change { open(SECOND, TOP) }
            change { close(0, 0) }
            share()
            assertEquals("pictures in the first and second Document", 0 to 1, pictures())
        }

    fun testItGoesToThePaneLastTouched() =
        onPanes {
            change { split().open(SECOND, TOP) }
            share()
            assertEquals("pictures in the first and second Document", 0 to 1, pictures())
            change { focus(0) }
            share()
            assertEquals("pictures in the first and second Document", 1 to 1, pictures())
        }

    fun testClosingAndReopeningItsTabDoesNotPlaceItAgain() =
        onPanes {
            share()
            assertEquals("pictures in the first and second Document", 1 to 0, pictures())
            change { open(SECOND, TOP) }
            change { close(0, 0) }
            change { open(FIRST, TOP) }
            assertEquals("pictures in the first and second Document", 1 to 0, pictures())
        }

    fun testSwitchingTabsAfterwardsPlacesNoSecondOne() =
        onPanes {
            share()
            change { open(SECOND, TOP) }
            change { split() }
            change { focus(0).select(0, 0) }
            assertEquals("pictures in the first and second Document", 1 to 0, pictures())
        }

    private fun share() {
        val image = File(folder, "shared.png")
        val bitmap = Bitmap.createBitmap(IMAGE_PX, IMAGE_PX, Bitmap.Config.ARGB_8888)
        image.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        instrumentation.runOnMainSync { shared.value = SharedImage(Uri.fromFile(image)) {} }
        SystemClock.sleep(SETTLE_MS)
    }

    // How many images were ever placed on each Document: a Picture taken off keeps its image.
    private fun pictures(): Pair<Int, Int> = placedOn(FIRST) to placedOn(SECOND)

    private fun placedOn(document: String): Int =
        folder
            .walk()
            .filter { it.isFile && it.extension == "png" && it.parentFile?.name?.startsWith(document) == true }
            .count()

    private companion object {
        const val IMAGE_PX = 64
    }
}
