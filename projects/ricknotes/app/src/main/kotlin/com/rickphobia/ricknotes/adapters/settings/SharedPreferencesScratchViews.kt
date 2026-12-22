package com.rickphobia.ricknotes.adapters.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.viewer.ScratchView
import com.rickphobia.ricknotes.viewer.ScratchViews
import java.io.File

/** Keeps how each Document's scratch panel was left in a private file of its own. */
class SharedPreferencesScratchViews(
    private val preferences: SharedPreferences,
) : ScratchViews {
    override fun load(documentPath: String): ScratchView? {
        val stored = preferences.getString(documentPath, null) ?: return null
        return ScratchView.decode(stored).also {
            if (it == null) AppLog.w("ignoring unreadable scratch panel state for ${File(documentPath).name}")
        }
    }

    override fun save(
        documentPath: String,
        view: ScratchView,
    ) {
        preferences.edit { putString(documentPath, view.encode()) }
    }

    companion object {
        private const val FILE_NAME = "scratch_views"

        fun open(context: Context) =
            SharedPreferencesScratchViews(context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE))
    }
}
