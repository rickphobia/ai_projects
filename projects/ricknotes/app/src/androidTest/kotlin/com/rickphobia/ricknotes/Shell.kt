package com.rickphobia.ricknotes

import android.app.UiAutomation
import android.os.ParcelFileDescriptor

/** Runs [command] as `adb shell` would, and waits until it is done. */
internal fun UiAutomation.shell(command: String) {
    // Read to its end, which is when the command is done.
    ParcelFileDescriptor.AutoCloseInputStream(executeShellCommand(command)).use { it.readBytes() }
}
