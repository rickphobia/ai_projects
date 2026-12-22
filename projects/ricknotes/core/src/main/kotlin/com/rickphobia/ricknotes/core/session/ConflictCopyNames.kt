package com.rickphobia.ricknotes.core.session

import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * The names a Conflict copy of a file can have, matched exactly so another file's copy never
 * counts, even when that file's name starts with this one's. Three forms:
 *
 * - the app's own, kept by a save: `<name>.<UTC time>.ricknotes.old`, with `-2`, `-3`… before
 *   `.ricknotes.old` when that is taken. When that would be too long for the filesystem, `<name>`
 *   is cut to fit and ends with `~` and 8 hex digits of the full name's SHA-256, so two long names
 *   that start alike still get copies of their own;
 * - FolderSync's: `<name>.<UTC time>.foldersync.old` (seen on the tablet);
 * - the ticket's guess at the sync app's: `<name less its extension> (<n>).<extension>`.
 */
internal object ConflictCopyNames {
    /** A free name for a Conflict copy of [file] the app keeps at [nowMs], in the app's own form. */
    fun free(
        file: Path,
        nowMs: Long,
    ): Path {
        val time = COPY_TIME.format(Instant.ofEpochMilli(nowMs))
        return generateSequence(1) { it + 1 }
            .map { n -> file.resolveSibling(AppCopy(time, n).nameFor(file.fileName.toString())) }
            .first { !Files.exists(it, LinkOption.NOFOLLOW_LINKS) }
    }

    /** True when [candidate] is named as a Conflict copy of the file named [fileName]. */
    fun isCopyOf(
        fileName: String,
        candidate: String,
    ): Boolean = formOf(fileName, candidate) != null

    /**
     * The name the Conflict copy [copyName] of the file [from] takes when that file is renamed to
     * [to], in the same form, or null when [copyName] isn't a copy of [from].
     */
    fun renamed(
        copyName: String,
        from: String,
        to: String,
    ): String? = formOf(from, copyName)?.nameFor(to)

    private fun formOf(
        fileName: String,
        candidate: String,
    ): CopyForm? = formsOf(candidate).firstOrNull { it.nameFor(fileName) == candidate }

    // Every form [name] could be in, each read from its end; which file it belongs to is checked by
    // building that file's name in the same form and comparing the whole name.
    private fun formsOf(name: String): List<CopyForm> =
        listOfNotNull(
            APP_COPY.matchEntire(name)?.let { match ->
                val (time, number) = match.destructured
                AppCopy(time, number.ifEmpty { "1" }.toInt())
            },
            SYNC_COPY.matchEntire(name)?.let { SyncCopy(it.groupValues[1]) },
            NUMBERED_COPY.matchEntire(name)?.let { NumberedCopy(it.groupValues[1].toInt(), it.groupValues[2]) },
        )

    private interface CopyForm {
        /** The name a copy of the file named [fileName] has in this form, or null if it can't have one. */
        fun nameFor(fileName: String): String?
    }

    private class AppCopy(
        private val time: String,
        private val number: Int,
    ) : CopyForm {
        override fun nameFor(fileName: String): String {
            val ending = ".$time${if (number == 1) "" else "-$number"}$APP_SUFFIX"
            return baseFitting(fileName, MAX_COPY_BYTES - utf8Size(ending)) + ending
        }
    }

    private class SyncCopy(
        private val time: String,
    ) : CopyForm {
        override fun nameFor(fileName: String): String = "$fileName.$time$SYNC_SUFFIX"
    }

    private class NumberedCopy(
        private val number: Int,
        private val extension: String,
    ) : CopyForm {
        override fun nameFor(fileName: String): String? =
            fileName
                .takeIf { it.endsWith(".$extension") }
                ?.let { "${it.removeSuffix(".$extension")} ($number).$extension" }
    }

    // [fileName], or when it is longer than [maxBytes] in UTF-8, its start cut at a character
    // boundary and marked with a hash of the whole name, together exactly [maxBytes] or less.
    private fun baseFitting(
        fileName: String,
        maxBytes: Int,
    ): String {
        if (utf8Size(fileName) <= maxBytes) return fileName
        val mark = "$SHORTENED_MARK${sha256Hex(fileName).take(HASH_HEX_DIGITS)}"
        val room = (maxBytes - utf8Size(mark)).coerceAtLeast(0)
        val kept = StringBuilder()
        var used = 0
        var index = 0
        while (index < fileName.length) {
            val codePoint = fileName.codePointAt(index)
            val character = String(Character.toChars(codePoint))
            val size = utf8Size(character)
            if (used + size > room) break
            kept.append(character)
            used += size
            index += Character.charCount(codePoint)
        }
        return "$kept$mark"
    }

    private fun utf8Size(text: String): Int = text.toByteArray(Charsets.UTF_8).size

    private fun sha256Hex(text: String): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    // The longest name ext4 and f2fs allow.
    private const val MAX_NAME_BYTES = 255

    // A copy is written through its hidden temporary file, `.<copy name>.tmp`, which must fit too.
    private val MAX_COPY_BYTES = MAX_NAME_BYTES - ".".length - TEMPORARY_SUFFIX.length

    private const val APP_SUFFIX = ".ricknotes.old"
    private const val SYNC_SUFFIX = ".foldersync.old"
    private const val SHORTENED_MARK = "~"
    private const val HASH_HEX_DIGITS = 8

    // Like FolderSync's own copies, so both kinds sort and read alike.
    private val COPY_TIME: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss").withZone(ZoneOffset.UTC)
    private const val TIME_PATTERN = """\d{4}-\d{2}-\d{2}_\d{2}\.\d{2}\.\d{2}"""
    private val APP_COPY = Regex(""".*\.($TIME_PATTERN)(?:-(\d{1,9}))?\.ricknotes\.old""")
    private val SYNC_COPY = Regex(""".*\.($TIME_PATTERN)\.foldersync\.old""")
    private val NUMBERED_COPY = Regex(""".* \((\d{1,9})\)\.([^.]+)""")
}
