package com.rickphobia.ricknotes.start

import android.text.format.DateFormat
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.StartWords
import com.rickphobia.ricknotes.viewer.PenNearby
import com.rickphobia.ricknotes.viewer.palmsOff
import kotlinx.coroutines.delay
import java.util.Date

private val MAX_WIDTH = 640.dp
private val MAX_HEIGHT = 760.dp

/** What the buttons of the window do that isn't the [StartWindow]'s own. */
internal class StartWindowActions(
    val otherCourse: () -> Unit,
    val pickFile: () -> Unit,
    val pickNotebook: () -> Unit,
)

/**
 * The Start window: carry on in [course] (called [courseName]), the [notebook] line, the lists, the
 * student's own words, or a file. Only the lists scroll, and the keyboard takes its room from them, so
 * nothing else ever moves.
 */
@Composable
internal fun StartChoicesDialog(
    window: StartWindow,
    course: String?,
    courseName: String?,
    notebook: TargetNotebook,
    actions: StartWindowActions,
) {
    val pen = remember { PenNearby(PenNearby.PUT_AWAY_MS) }
    for (id in window.takenOff.undoable) {
        key(id) {
            LaunchedEffect(Unit) {
                delay(TakenOff.UNDO_FOR_MS)
                window.settle(setOf(id))
            }
        }
    }
    // Over the whole screen, as only then the window can make room for the keyboard by itself.
    val whole = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    Dialog(onDismissRequest = window::close, properties = whole) {
        Box(
            Modifier
                .fillMaxSize()
                .then(pen.modifier)
                .palmsOff(pen)
                .tellsTouch(window.steady::touched)
                .onTap(window::close)
                .safeDrawingPadding()
                .imePadding()
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                // Takes the taps between its buttons, which would close it otherwise.
                Modifier
                    .widthIn(max = MAX_WIDTH)
                    .heightIn(max = MAX_HEIGHT)
                    .fillMaxHeight()
                    .onTap {},
                shape = MaterialTheme.shapes.extraLarge,
                tonalElevation = 6.dp,
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Heading(window.note)
                    CarryOn(course, courseName, actions.otherCourse) { window.choose(StartWish(course)) }
                    NotebookLine(notebook, actions.pickNotebook)
                    StartLists(window, Modifier.weight(1f))
                    // Nothing would read the words of an older receiver, so not before it is known.
                    if (window.steady.shown != null) OwnWords(window, course, courseName)
                    Row {
                        TextButton(actions.pickFile) { Text(stringResource(R.string.start_pick_file)) }
                        Box(Modifier.weight(1f))
                        TextButton(window::close) { Text(stringResource(R.string.cancel)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(note: StartNote?) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Text(stringResource(R.string.start), style = MaterialTheme.typography.headlineSmall)
        Text(
            note?.text().orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }

@Composable
private fun StartNote.text(): String {
    val at = atMs
    return when {
        name != null -> stringResource(words, name)
        at != null -> stringResource(words, DateFormat.getTimeFormat(LocalContext.current).format(Date(at)))
        else -> stringResource(words)
    }
}

@Composable
private fun CarryOn(
    course: String?,
    courseName: String?,
    otherCourse: () -> Unit,
    onStart: () -> Unit,
) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    Button(onStart, Modifier.weight(1f)) {
        val words =
            courseName?.let { stringResource(R.string.start_carry_on_in, it) }
                ?: stringResource(R.string.start_carry_on_which)
        Text(words, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (course != null) TextButton(otherCourse) { Text(stringResource(R.string.start_other_course)) }
}

@Composable
private fun OwnWords(
    window: StartWindow,
    course: String?,
    courseName: String?,
) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    val words = StartWords.toSend(window.typed)
    OutlinedTextField(
        value = window.typed,
        onValueChange = window::type,
        modifier = Modifier.weight(1f),
        placeholder = {
            // They go to this course's study chat, so it is named.
            val hint =
                courseName?.let { stringResource(R.string.start_words_hint_in, it) }
                    ?: stringResource(R.string.start_words_hint)
            Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        singleLine = true,
    )
    Button({ window.choose(StartWish(course, words = words)) }, enabled = words != null) {
        Text(stringResource(R.string.start))
    }
    TextButton({ window.choose(StartWish(course, words = words, forQueue = true)) }, enabled = words != null) {
        Text(stringResource(R.string.start_add))
    }
}

// Not a button: a key would press it.
private fun Modifier.onTap(action: () -> Unit) = pointerInput(action) { detectTapGestures { action() } }

// After everything in the window had the event, so a list that waited can't take the place of what was tapped.
private fun Modifier.tellsTouch(touched: (Boolean) -> Unit) =
    pointerInput(touched) {
        awaitPointerEventScope {
            while (true) touched(awaitPointerEvent(PointerEventPass.Final).changes.any { it.pressed })
        }
    }
