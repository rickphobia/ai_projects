package com.rickphobia.ricknotes.sendto

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.presets.LoadedPresets
import com.rickphobia.ricknotes.core.presets.Preset
import com.rickphobia.ricknotes.core.presets.PresetsFile
import com.rickphobia.ricknotes.export.copyName
import com.rickphobia.ricknotes.ink.InkSessions
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.toolbar.MenuOverPage
import com.rickphobia.ricknotes.toolbar.ToolIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val MENU_WIDTH = 360.dp

/** What the open menu offers: the Presets, and the other Pane's PDF when Both Panes can go. */
private class SendToMenu(
    val presets: LoadedPresets,
    val otherPane: File?,
)

/**
 * Send to: a menu of the Presets under each target app. The Presets file in [studyFolder] is read
 * each time the menu opens, so edits synced from the laptop show at once; a broken file's problem
 * shows at the top of the menu. When [otherPane] gives the other Pane's PDF as the menu opens, a
 * This Document / Both Panes choice comes first, on This Document each time. The last two rows export
 * with ink; [export] reads the Document's ink and Pictures for it, and is null until the ink has loaded.
 */
@Composable
fun SendToButton(
    pdf: File,
    otherPane: () -> File?,
    studyFolder: String,
    export: ExportSource?,
) {
    val scope = rememberCoroutineScope()
    val exportRun = rememberInkExportRun()
    val chooseCopy = rememberCopyPicker(exportRun)
    var menu by remember { mutableStateOf<SendToMenu?>(null) }
    var bothPanes by remember { mutableStateOf(false) }
    Box {
        ToolIcon(R.drawable.ic_send, stringResource(R.string.send_to), {
            val other = otherPane()
            bothPanes = false
            scope.launch {
                val presets = withContext(Dispatchers.IO) { PresetsFile(File(studyFolder).toPath()).load() }
                presets.problem?.let { AppLog.w("Presets: $it") }
                menu = SendToMenu(presets, other)
            }
        })
        MenuOverPage(
            expanded = menu != null,
            onDismissRequest = { menu = null },
            modifier = Modifier.widthIn(max = MENU_WIDTH),
        ) {
            menu?.let { open ->
                open.presets.problem?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                open.otherPane?.let { other ->
                    BothPanesChoice(pdf, other, bothPanes) { bothPanes = it }
                    HorizontalDivider()
                }
                val other = open.otherPane?.takeIf { bothPanes }
                PresetsByTarget(open.presets) { target, preset ->
                    menu = null
                    exportRun.send(
                        listOf(SendDocument(pdf, export)) + listOfNotNull(other?.let(::otherPaneDocument)),
                        target,
                        preset,
                    )
                }
                HorizontalDivider()
                // With Both Panes chosen too, it exports the Document Send to was opened from.
                ExportChoices(enabled = export != null) { save ->
                    menu = null
                    val picker = if (save) chooseCopy else null
                    export?.let { exportRun.start(pdf, it.assetsFolder, it.snapshot(), picker) }
                }
            }
        }
        exportRun.Dialog()
    }
}

@Composable
private fun ExportChoices(
    enabled: Boolean,
    choose: (save: Boolean) -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(R.string.export_with_ink)) },
        enabled = enabled,
        onClick = { choose(false) },
    )
    DropdownMenuItem(
        text = { Text(stringResource(R.string.export_save_copy)) },
        enabled = enabled,
        onClick = { choose(true) },
    )
}

// Keep the exact file that was exported, even if the Activity is recreated while picking.
@Composable
private fun rememberCopyPicker(run: InkExportRun): (File) -> Unit {
    var pending by rememberSaveable { mutableStateOf<File?>(null) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
            val pdf = pending
            pending = null
            if (uri != null && pdf != null) run.save(pdf, uri)
        }
    return { pdf ->
        pending = pdf
        try {
            picker.launch(copyName(pdf))
        } catch (e: ActivityNotFoundException) {
            pending = null
            run.saveFailed(e)
        }
    }
}

// The other Pane shows [pdf], so its session is open once its ink has loaded.
private fun otherPaneDocument(pdf: File): SendDocument {
    val session = InkSessions.session(pdf)
    return SendDocument(pdf, session?.let { ExportSource(it.assetsFolder.toFile(), it::snapshot) })
}

/** This Document, or Both Panes naming [pdf] and [other] without `.pdf`. */
@Composable
private fun BothPanesChoice(
    pdf: File,
    other: File,
    bothPanes: Boolean,
    choose: (Boolean) -> Unit,
) {
    Column(modifier = Modifier.selectableGroup()) {
        ChoiceRow(stringResource(R.string.send_this_document), selected = !bothPanes) { choose(false) }
        ChoiceRow(
            stringResource(R.string.send_both_panes, pdf.nameWithoutExtension, other.nameWithoutExtension),
            selected = bothPanes,
        ) { choose(true) }
    }
}

@Composable
private fun ChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
                .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The row takes the tap, so the button itself needs none.
        RadioButton(selected = selected, onClick = null)
        Text(label, modifier = Modifier.padding(start = 8.dp))
    }
}

/** Each target app's heading over every Preset; picking one sends with it. */
@Composable
private fun PresetsByTarget(
    loaded: LoadedPresets,
    send: (SendTarget, Preset) -> Unit,
) {
    SendTarget.entries.forEachIndexed { index, target ->
        if (index > 0) HorizontalDivider()
        Text(
            text = stringResource(R.string.send_to_target, target.label),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        loaded.presets.forEach { preset ->
            val ink = if (preset.inkOn) R.string.preset_with_ink else R.string.preset_no_ink
            DropdownMenuItem(text = { Text(stringResource(ink, preset.name)) }, onClick = { send(target, preset) })
        }
    }
}
