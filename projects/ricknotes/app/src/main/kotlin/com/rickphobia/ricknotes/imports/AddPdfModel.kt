package com.rickphobia.ricknotes.imports

import android.app.Application
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rickphobia.ricknotes.adapters.settings.SharedPreferencesSettingsSource

/** Keeps [adding], and the copy it runs, going while the activity is recreated by a rotation. */
class AddPdfModel(
    application: Application,
) : AndroidViewModel(application) {
    val adding =
        AddPdf(SharedPreferencesSettingsSource.open(application)) { uri, folder, opened, done ->
            PdfCopyIn(application, viewModelScope).start(uri.toUri(), folder, opened, done)
        }
}
