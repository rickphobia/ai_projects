package com.rickphobia.deskwidget

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.GeneralSecurityException
import java.text.DateFormat
import java.util.Date

@Suppress("MagicNumber")
val deskColors =
    darkColorScheme(primary = Color(0xFF5EEAD4), error = Color(0xFFFCA5A5), onSurface = Color.White)

@Suppress("MagicNumber")
val background = Brush.verticalGradient(listOf(Color(0xFF1E2840), Color(0xFF121828)))

class Settings : ComponentActivity() {
    private var message by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private val permissionAsk =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                deskApp.background.launch { deskApp.syncNotifications() }
            } else {
                message = "Allow notifications in phone settings to see alerts."
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && toPage(intent)) return
        setContent {
            val state by deskApp.store.states.collectAsStateWithLifecycle()
            LaunchedEffect(state.phone) {
                if (state.phone != null) {
                    withContext(Dispatchers.IO) { deskApp.syncWakeEndpoint() }
                }
            }
            MaterialTheme(colorScheme = deskColors) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(background)
                        .safeDrawingPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text("Desk", style = MaterialTheme.typography.headlineLarge, color = deskColors.primary)
                    if (state.phone == null) Pairing(busy, ::pair) else Paired(state)
                    if (message.isNotEmpty()) Text(message, color = deskColors.error)
                }
            }
        }
    }

    /** The icon was tapped while this screen was still open behind another. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        toPage(intent)
    }

    /** The app's icon opens the desk's page once this phone is paired. Settings has its own shortcut on the icon. */
    private fun toPage(intent: Intent): Boolean {
        val icon = intent.hasCategory(Intent.CATEGORY_LAUNCHER)
        val opened = icon && deskApp.store.state.phone != null && openPage()
        if (opened) finish()
        return opened
    }

    private fun perform(action: () -> String) {
        busy = true
        message = ""
        lifecycleScope.launch {
            try {
                message = withContext(Dispatchers.IO) { action() }
            } catch (error: IOException) {
                Log.e(TAG, "Settings write failed: ${error.javaClass.simpleName}")
                message = "Couldn't save settings. Check phone storage."
            } catch (error: GeneralSecurityException) {
                Log.e(TAG, "Key removal failed: ${error.javaClass.simpleName}")
                message = Failure.KEY.words
            } finally {
                busy = false
            }
        }
    }

    private fun pair(code: String) =
        perform {
            val reply = deskApp.door.pair(code)
            val phone = reply.answer?.phone
            if (phone != null) {
                deskApp.store.update { State(phone = phone, paired = System.currentTimeMillis()) }
                deskApp.syncWakeEndpoint()
                deskApp.widgets.placed().forEach { deskApp.refresh(it) }
                ""
            } else if (reply.error == Failure.REFUSED) {
                "Check the door is on and make a new code. Each code works once for ten minutes."
            } else {
                (reply.error ?: Failure.UNCLEAR).words
            }
        }

    private fun forget() =
        perform {
            deskApp.disableWake()
            Keys.forget()
            deskApp.store.forget()
            deskApp.guesses.forget()
            deskApp.notify.forget()
            deskApp.schedule()
            widgetFeeds.forEach { deskApp.widgets.draw(it) }
            ""
        }

    private fun toggleWake(on: Boolean) {
        message = ""
        if (on) {
            startWakeSetup(deskApp) { message = it }
        } else {
            perform {
                deskApp.disableWake()
                ""
            }
        }
    }

    private fun sendTest() =
        perform {
            val phone = deskApp.store.state.phone ?: return@perform "Pair this phone first."
            wakeTestBlocker(deskApp.notify.state)?.let { return@perform it }
            val reply = deskApp.door.ask(testCall(), phone)
            val error = reply.error
            if (error == null) "Test sent." else reply.words ?: error.words
        }

    private fun pin(feed: Feed) {
        val manager = AppWidgetManager.getInstance(this)
        if (!manager.requestPinAppWidget(component(feed), null, null)) {
            message = "Long press the home screen and choose Widgets, then Desk."
        }
    }

    @Composable
    private fun Paired(state: State) {
        var confirm by remember { mutableStateOf(false) }
        Text("Paired since ${stamp(state.paired)}", color = Color.White)
        widgetFeeds.forEach { feed ->
            val snapshot = state[feed]
            Text("${feed.label} · last good load ${stamp(snapshot.loaded)}", color = Color.White)
            snapshot.error?.let {
                Text(
                    "Last error at ${stamp(snapshot.attempted)} · ${it.words}",
                    color = deskColors.error,
                )
            }
        }
        Button(onClick = {
            message = ""
            // Before a widget is placed, one load still shows whether the door lets this phone in.
            val feeds = deskApp.widgets.placed().ifEmpty { listOf(Feed.TASKS) }
            feeds.forEach { deskApp.refresh(it) }
        }) { Text("Try now") }
        widgetFeeds.forEach { feed ->
            Button(onClick = { pin(feed) }) { Text("Add ${feed.label} widget") }
        }
        NotificationsSection(
            activity = this@Settings,
            busy = busy,
            requestPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permissionAsk.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onToggle = ::toggleWake,
            onTest = ::sendTest,
        )
        TextButton(enabled = !busy, onClick = { if (confirm) forget() else confirm = true }) {
            Text(
                if (confirm) "Tap again to remove the key and saved data" else "Forget this phone",
                color = deskColors.error,
            )
        }
        if (confirm) TextButton(onClick = { confirm = false }) { Text("Cancel") }
    }
}

private fun stamp(time: Long?) = time?.let { DateFormat.getDateTimeInstance().format(Date(it)) } ?: UNKNOWN

val Feed.label get() = if (this == Feed.TASKS) "Tasks" else "Desk"

@Composable
private fun Pairing(
    busy: Boolean,
    pair: (String) -> Unit,
) {
    var code by remember { mutableStateOf("") }
    Text(
        "On your private network, open the desk’s Door page. Choose Switch it on, then Make a code for a phone.",
        color = Color.White,
    )
    OutlinedTextField(
        value = code,
        onValueChange = { code = cleanCode(it).take(CODE_LENGTH) },
        singleLine = true,
        label = { Text("10-character code") },
    )
    Button(enabled = !busy && code.length == CODE_LENGTH, onClick = { pair(code) }) {
        Text(if (busy) "Pairing…" else "Pair this phone")
    }
}
