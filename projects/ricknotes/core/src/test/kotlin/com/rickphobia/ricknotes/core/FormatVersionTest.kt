package com.rickphobia.ricknotes.core

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.inkfile.InkFileCodec
import com.rickphobia.ricknotes.core.revisionlog.EntryKind
import com.rickphobia.ricknotes.core.revisionlog.Grade
import com.rickphobia.ricknotes.core.revisionlog.MistakeCategory
import com.rickphobia.ricknotes.core.revisionlog.RevisionLogCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Going back to an older version must open every page (README, "A new file format"). That the version on the
 * tablet reads what this one writes is checked in CI, by `.github/scripts/ricknotes-format-check.sh`.
 */
class FormatVersionTest {
    @Test
    fun `the app reads every format it writes`() {
        assertTrue(InkFileCodec.FORMAT_VERSION <= InkFileCodec.READS_UP_TO)
        assertTrue(RevisionLogCodec.FORMAT_VERSION <= RevisionLogCodec.READS_UP_TO)
    }

    @Test
    fun `the names written in the files are those of the current formats`() {
        val names =
            listOf(Tool.entries, PageBackground.entries, EntryKind.entries, MistakeCategory.entries, Grade.entries)
                .map { entries -> entries.joinToString(" ") { it.name } }

        assertEquals(
            "An older app can't open a file with a name it doesn't know, so a new name is a new format: " +
                "follow \"A new file format\" in the README, then add the name here.",
            listOf(
                "PEN HIGHLIGHTER",
                "BLANK LINED GRID DOTTED",
                "MISTAKE KEY_POINT",
                "CONCEPT ALGEBRA CARELESS MISREAD DIDNT_UNDERSTAND",
                "AGAIN GOOD",
            ),
            names,
        )
    }
}
