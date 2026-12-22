package com.rickphobia.ricknotes.adapters.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.viewer.ScratchView
import com.rickphobia.ricknotes.viewer.ScratchViews
import java.io.File

/** Keeps how each Document's scratch panel was left in each Pane, in a private file of its own. */
class SharedPreferencesScratchViews(
    private val preferences: SharedPreferences,
) : ScratchViews {
    override fun load(
        documentPath: String,
        pane: Int,
    ): ScratchView? {
        val stored = preferences.getString(key(documentPath, pane), null) ?: return null
        return ScratchView.decode(stored).also {
            if (it == null) AppLog.w("ignoring unreadable scratch panel state for ${File(documentPath).name}")
        }
    }

    override fun save(
        documentPath: String,
        pane: Int,
        view: ScratchView,
    ) {
        preferences.edit { putString(key(documentPath, pane), view.encode()) }
    }

    companion object {
        private const val FILE_NAME = "scratch_views"

        private fun key(
            documentPath: String,
            pane: Int,
        ) = "$pane:$documentPath"

        fun open(context: Context) =
            SharedPreferencesScratchViews(context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE))
    }
}
