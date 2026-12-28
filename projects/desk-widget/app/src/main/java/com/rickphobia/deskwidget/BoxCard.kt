package com.rickphobia.deskwidget

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt

private val touch = 40.dp
private val round = RoundedCornerShape(20.dp)
private val chip = RoundedCornerShape(10.dp)
private val quiet = Color(soft)
private val lit = Color(teal)
private val warm = Color(orange)
private const val FAINT = .4f
private const val EDGE = .12f
private const val FILL = .07f

/** How the box stands just now. While [busy], one change is on its way and no other can be sent. */
class Mood(
    val busy: Boolean,
    val asking: Boolean,
    val words: String?,
    val armed: (Tap?) -> Boolean,
    val undoLabel: String? = null,
    val undo: (() -> Unit)? = null,
) {
    fun lets(tap: Tap?) = tap != null && !(busy && tap is Tap.Send)
}

@Composable
fun BoxCard(
    sheet: Sheet,
    mood: Mood,
    back: (() -> Unit)?,
    tap: (Tap) -> Unit,
) {
    Column(
        Modifier
            .clip(round)
            .background(background)
            .border(1.dp, Color.White.copy(alpha = EDGE), round)
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (back != null) {
                Text(
                    "‹",
                    Modifier
                        .clickable(
                            onClickLabel = "Back",
                            onClick = back,
                        ).padding(horizontal = 12.dp, vertical = 4.dp),
                    color = lit,
                    fontSize = 20.sp,
                )
            }
            Text(
                sheet.title,
                Modifier.weight(1f).semantics { heading() },
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            if (mood.busy || mood.asking) Text("…", color = quiet, fontSize = 16.sp)
        }
        if (mood.undoLabel != null) {
            UndoRow(mood.undoLabel, mood.undo)
        }
        if (mood.words != null) Text(mood.words, color = warm, fontSize = 13.sp)
        sheet.items.forEach { Part(it, mood, tap) }
    }
}

@Composable
private fun UndoRow(
    label: String,
    undo: (() -> Unit)?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(chip)
            .background(warm.copy(alpha = FILL))
            .border(1.dp, warm.copy(alpha = EDGE), chip)
            .heightIn(min = touch)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, Modifier.weight(1f), color = warm, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        if (undo != null) {
            Text(
                "Undo",
                Modifier
                    .clip(chip)
                    .clickable(role = Role.Button, onClick = undo)
                    .heightIn(min = touch)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                color = lit,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun Part(
    item: Item,
    mood: Mood,
    tap: (Tap) -> Unit,
) {
    when (item) {
        is Words -> {
            val color = mapOf(Tone.PLAIN to Color.White, Tone.SOFT to quiet, Tone.WARN to warm).getValue(item.tone)
            Text(item.text, color = color, fontSize = 13.sp)
        }

        is Header -> {
            Text(
                item.text,
                Modifier.padding(top = 8.dp).semantics { heading() },
                color = quiet,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        is Pick -> {
            Line(item, mood, Modifier.fillMaxWidth(), tap)
        }

        is Chips -> {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item.picks.forEach { Chip(it, mood, tap) }
            }
        }

        is Buttons -> {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Line(item.name, mood, Modifier.weight(1f), tap)
                item.picks.forEach { Chip(it, mood, tap) }
            }
        }

        is Field -> {
            OutlinedTextField(
                value = item.value,
                onValueChange = { tap(Tap.Write(item.write(it))) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(item.hint) },
                singleLine = item.lines == 1,
                minLines = item.lines,
                maxLines = item.lines * 2,
            )
        }
    }
}

/** A whole line to tap: its name, a note under it, and a tick when it is the present choice. */
@Composable
private fun Line(
    pick: Pick,
    mood: Mood,
    modifier: Modifier,
    tap: (Tap) -> Unit,
) {
    val armed = mood.armed(pick.tap)
    val color =
        when {
            armed -> warm
            pick.on -> lit
            pick.tap == null -> quiet
            pick.sure != null -> lit
            else -> Color.White
        }
    Row(
        modifier
            .clip(chip)
            .tappable(pick, mood, tap)
            .heightIn(min = touch)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Dot(pick)
        Column(Modifier.weight(1f)) {
            Text(
                pick.sure?.takeIf { armed } ?: pick.name,
                color = color.faded(pick, mood),
                fontSize = 14.sp,
                fontWeight = if (pick.on || armed) FontWeight.Bold else FontWeight.Normal,
            )
            pick.note?.takeIf(String::isNotBlank)?.let { Text(it, color = quiet, fontSize = 12.sp) }
        }
        if (pick.on) Text("✓", color = lit, fontSize = 14.sp)
    }
}

@Composable
private fun Chip(
    pick: Pick,
    mood: Mood,
    tap: (Tap) -> Unit,
) {
    val edge = if (pick.on) lit else Color.White.copy(alpha = EDGE)
    Row(
        Modifier
            .clip(chip)
            .background(Color.White.copy(alpha = FILL))
            .border(1.dp, edge, chip)
            .tappable(pick, mood, tap)
            .heightIn(min = touch)
            .widthIn(min = touch)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        Dot(pick)
        val color = (if (pick.on) lit else Color.White).faded(pick, mood)
        // A line without a tap only shows something, but this has a button's edge.
        val dead = pick.tap == null && !pick.on
        Text(pick.name, color = if (dead) color.copy(alpha = FAINT) else color, fontSize = 13.sp)
    }
}

@Composable
private fun Dot(pick: Pick) {
    val color = pick.dot?.takeIf { it.matches(Regex("#[0-9a-fA-F]{6}")) } ?: return
    Spacer(Modifier.size(8.dp).background(Color(color.toColorInt()), CircleShape))
}

/** What can't be tapped now is faint, unless it only shows something. */
private fun Color.faded(
    pick: Pick,
    mood: Mood,
) = if (pick.on ||
    (pick.tap != null && mood.lets(pick.tap))
) {
    this
} else {
    copy(alpha = if (pick.tap == null) 1f else FAINT)
}

private fun Modifier.tappable(
    pick: Pick,
    mood: Mood,
    tap: (Tap) -> Unit,
): Modifier {
    val target = pick.tap ?: return semantics { selected = pick.on }
    return semantics { selected = pick.on }
        .clickable(enabled = mood.lets(target), role = Role.Button) { tap(target) }
}
