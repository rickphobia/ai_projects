package com.rickphobia.ricknotes

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.rickphobia.ricknotes.adapters.settings.SharedPreferencesReadingPositions
import com.rickphobia.ricknotes.adapters.settings.SharedPreferencesSettingsSource
import com.rickphobia.ricknotes.diagnostics.PenEventView
import com.rickphobia.ricknotes.files.TreeDocumentPaths
import com.rickphobia.ricknotes.imports.AddPdfModel
import com.rickphobia.ricknotes.imports.IncomingShare
import com.rickphobia.ricknotes.ink.PenHold
import com.rickphobia.ricknotes.ink.SaveThread
import com.rickphobia.ricknotes.ink.SteadyTouch
import com.rickphobia.ricknotes.ink.TurnHold
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.panes.KeyShortcuts
import com.rickphobia.ricknotes.rest.AndroidBell
import com.rickphobia.ricknotes.rest.AppSound
import com.rickphobia.ricknotes.rest.Breaks
import com.rickphobia.ricknotes.toolbar.eraserKeys
import com.rickphobia.ricknotes.viewer.receivedFolder
import java.io.File
import java.io.IOException

/** Wires the pieces together; the rules live in `core`. */
class MainActivity : ComponentActivity() {
    // Re-read on every resume: the user grants "All files access" in the system's settings
    // screen and comes back with Back, which only resumes this activity.
    private val hasAllFilesAccess = mutableStateOf(false)

    // A file shared with Share → RickNotes; a share while the app is open arrives in onNewIntent.
    private val share = mutableStateOf<IncomingShare?>(null)

    internal val shortcuts = KeyShortcuts()

    private val addPdf: AddPdfModel by viewModels()

    private val turnHold = TurnHold.of(this)

    /** Whether the pen is at work, in either Pane, or was a moment ago. */
    internal val penIsNear: Boolean get() = turnHold.isHeld

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLog.start(File(filesDir, AppLog.FOLDER))
        AppLog.i("started ${BuildConfig.VERSION_NAME}")
        val storage =
            AppStorage(
                settings = SharedPreferencesSettingsSource.open(this),
                readingPositions = SharedPreferencesReadingPositions.open(this),
                receivedFolder = receivedFolder(this),
            )

        // After a restart the share was already taken.
        if (savedInstanceState == null) {
            share.value = IncomingShare.from(intent)
            // Android's leave to read a picked PDF ended with the closed app, so its folder isn't asked for.
            addPdf.adding.forget()
        }
        lifecycle.addObserver(
            LifecycleEventObserver { _, now ->
                if (now == Lifecycle.Event.ON_PAUSE) {
                    PenHold.leave()
                    turnHold.leave()
                    eraserKeys.release()
                }
            },
        )
        lifecycle.addObserver(AppSound.OnScreen)
        val breaks = Breaks.of(this)
        breaks.opened()
        AndroidBell.backFrom(intent)?.let(breaks::back)
        enableEdgeToEdge()
        setContent {
            RickNotesApp(
                versionName = BuildConfig.VERSION_NAME,
                hasAllFilesAccess = hasAllFilesAccess.value,
                storage = storage,
                system =
                    SystemActions(
                        openAllFilesAccessSetting = ::openAllFilesAccessSetting,
                        pickedFolderPath = ::pickedFolderPath,
                        shareLog = ::shareLog,
                        shortcuts = shortcuts,
                        addPdf = addPdf.adding,
                    ),
                share = share.value,
            )
        }
    }

    // Turning the tablet, dark mode and the like come here and don't restart the screen (AndroidManifest.xml).
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // The status bar's icons are dark or light as the tablet was set when this last ran.
        enableEdgeToEdge()
        // Before the student can leave and close the app: a save otherwise waits for a pause in the writing.
        SaveThread.runWaitingNow()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        turnHold.see(event)
        return PenHold.dispatch(event) { touch -> SteadyTouch.dispatch(touch) { super.dispatchTouchEvent(it) } }
    }

    // The pen hovering and the mouse wheel, so they keep their order among the touches.
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        turnHold.see(event)
        return PenHold.dispatch(event) { super.dispatchGenericMotionEvent(it) }
    }

    override fun onKeyShortcut(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean = shortcuts.handle(event) || super.onKeyShortcut(keyCode, event)

    override fun onKeyDown(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean = eraserKeys.keyDown(keyCode) || shortcuts.keyDown(event) || super.onKeyDown(keyCode, event)

    // Compose keeps a key let go that never went down, as the pen's side button sends, from every view.
    override fun onKeyUp(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean = PenEventView.unheard(event) || eraserKeys.keyUp(keyCode) || super.onKeyUp(keyCode, event)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        IncomingShare.from(intent)?.let { share.value = it }
        AndroidBell.backFrom(intent)?.let(Breaks.of(this)::back)
    }

    override fun onResume() {
        super.onResume()
        hasAllFilesAccess.value = Environment.isExternalStorageManager()
        AppLog.i("all files access granted: ${hasAllFilesAccess.value}")
    }

    /** Copies the log into the shared cache folder and hands it to the Android share menu. */
    private fun shareLog() {
        val copy = File(File(cacheDir, SHARED_DIR), "ricknotes-log.txt")
        try {
            AppLog.exportTo(copy)
        } catch (e: IOException) {
            AppLog.e("copying the log for sharing failed", e)
            return
        }
        AppLog.i("sharing the log (${copy.length()} bytes)")
        val uri = FileProvider.getUriForFile(this, "$packageName.files", copy)
        val send =
            Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, getString(R.string.share_log_chooser)))
    }

    private companion object {
        // Must match res/xml/shared_files.xml.
        const val SHARED_DIR = "shared"
    }
}

private fun Activity.openAllFilesAccessSetting() {
    startActivity(Intent(ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, "package:$packageName".toUri()))
}

private fun pickedFolderPath(treeUri: Uri): String? =
    TreeDocumentPaths.toPath(
        treeDocumentId = DocumentsContract.getTreeDocumentId(treeUri),
        primaryStorageRoot = Environment.getExternalStorageDirectory().path,
    )
