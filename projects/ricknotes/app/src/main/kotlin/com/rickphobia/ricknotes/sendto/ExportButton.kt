package com.rickphobia.ricknotes.sendto

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.toolbar.ToolIcon
import java.io.File

/**
 * Exports [pdf] with its ink in one tap through the Share sheet, behind its progress dialog with
 * Cancel. [export] reads the Document's ink and Pictures, and is null until the ink has loaded.
 */
@Composable
fun ExportButton(
    pdf: File,
    export: ExportSource?,
) {
    val exportRun = rememberInkExportRun()
    ToolIcon(
        R.drawable.ic_export,
        stringResource(R.string.export_with_ink),
        export?.let { source ->
            { exportRun.start(pdf, source.assetsFolder, source.snapshot()) }
        },
    )
    exportRun.Dialog()
}
