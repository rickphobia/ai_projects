package com.rickphobia.ricknotes

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.rickphobia.ricknotes.home.AddPdfDialog
import com.rickphobia.ricknotes.imports.AddPdf
import com.rickphobia.ricknotes.settings.CourseFoldersSetting

/**
 * Opens Android's file picker for a PDF to add; null while one is being copied in. Call it whatever
 * screen shows: after a restart the picker's answer can arrive with the Tabs open instead of home.
 */
@Composable
internal fun rememberPdfPicker(adding: AddPdf<*>): (() -> Unit)? {
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { adding.picked(it?.toString()) }
    return if (adding.copying) null else ({ picker.launch(arrayOf("application/pdf")) })
}

/** Over any screen [current]: asks for the picked PDF's folder, then opens the copy. */
@Composable
internal fun AddPdfRoute(
    adding: AddPdf<*>,
    current: Screen,
    storage: AppStorage<*>,
    courses: CourseFoldersSetting<*>,
    go: (Screen) -> Unit,
) {
    val studyFolder = current.studyFolder ?: return
    LaunchedEffect(adding.added) {
        val copy = adding.added ?: return@LaunchedEffect
        adding.opened()
        storage.open(copy)
        go(Screen.Document(studyFolder, sharedImage = (current as? Screen.Home)?.sharedImage))
    }
    if (adding.waiting != null) {
        AddPdfDialog(
            studyFolder = studyFolder,
            recentPaths = storage.recentDocuments::paths,
            courses = courses.folders,
            onPick = { adding.copyTo(studyFolder, it) },
            onCancel = adding::forget,
        )
    }
}
