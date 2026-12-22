package com.rickphobia.ricknotes.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.studyfolder.CourseFolders
import com.rickphobia.ricknotes.core.studyfolder.StudyFolder
import com.rickphobia.ricknotes.imports.AddPdf
import java.nio.file.Path

/** Asks which folder of [studyFolder] the picked PDF goes in, starting where [AddPdf.startFolder] says. */
@Composable
internal fun AddPdfDialog(
    studyFolder: String,
    recentPaths: () -> List<String>,
    courses: CourseFolders,
    onPick: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val folder = remember(studyFolder) { StudyFolder(Path.of(studyFolder)) }
    val title = stringResource(R.string.add_pdf_to)
    WhenListed(folder, recentPaths, title, onCancel) { listing ->
        val start = AddPdf.startFolder(courses, listing.recent)
        FolderPickerDialog(
            tree = listing.tree,
            question = FolderQuestion(title, stringResource(R.string.add_pdf_here), start),
            onDismiss = onCancel,
            onPick = onPick,
        )
    }
}
