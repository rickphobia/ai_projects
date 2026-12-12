package com.rickphobia.ricknotes.core.session

import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Keeps an [AutoSave] from writing over [file] when it changed on disk since [seen], what the
 * owner read on open, or since the save's own last write: the sync app may have brought down a
 * newer one. What is on disk is then kept whole as a Conflict copy beside it, before the save
 * writes the owner's contents under the file's name, so neither side is lost. That matches the
 * sync app's own "Rename oldest": the copy kept is the one changed earlier.
 */
internal class DiskGuard(
    private val file: Path,
    private var seen: SeenFile,
) {
    private val kept = mutableListOf<String>()

    /** The names of the Conflict copies kept, oldest first. */
    @get:Synchronized
    val copiesKept: List<String> get() = kept.toList()

    /**
     * Call just before writing the file. If it changed on disk, keeps what is there as a Conflict
     * copy at [nowMs] and tells [changed] its name, or null when the file was deleted. Either way
     * it is then taken as seen, so a write that fails and is retried doesn't keep it twice.
     *
     * @throws java.io.IOException if the file can't be checked or kept: then it must not be written.
     */
    @Synchronized
    fun keepChange(
        nowMs: Long,
        changed: (conflictCopy: String?) -> Unit,
    ) {
        if (!seen.changedOn(file)) return
        val onDisk = SeenFile.read(file)
        val copy = onDisk.bytes?.let { bytes -> conflictCopyFor(file, nowMs).also { writeSafely(it, bytes) } }
        seen = onDisk.seen
        val copyName = copy?.fileName?.toString()
        copyName?.let(kept::add)
        changed(copyName)
    }

    /** The file now holds [bytes], just written by the save. */
    @Synchronized
    fun wrote(bytes: ByteArray) {
        seen = SeenFile.written(file, bytes)
    }

    /** Something of the app's own, such as Keep the other, put [now] in place of the file. */
    @Synchronized
    fun replaced(now: SeenFile) {
        seen = now
    }
}

// Like FolderSync's own copies (`<name>.<time>.foldersync.old`), so both kinds sort and read alike.
private val COPY_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss").withZone(ZoneOffset.UTC)
private const val COPY_SUFFIX = ".ricknotes.old"

/**
 * A free name for a Conflict copy of [file] the app keeps at [nowMs]:
 * `<name>.<UTC time>.ricknotes.old`, with `-2`, `-3`… before `.ricknotes.old` when that is taken.
 * It starts with the file's name, so the sessions find it as they find the sync app's copies.
 */
internal fun conflictCopyFor(
    file: Path,
    nowMs: Long,
): Path {
    val stem = "${file.fileName}.${COPY_TIME.format(Instant.ofEpochMilli(nowMs))}"
    return generateSequence(1) { it + 1 }
        .map { n -> file.resolveSibling(if (n == 1) "$stem$COPY_SUFFIX" else "$stem-$n$COPY_SUFFIX") }
        .first { !Files.exists(it, LinkOption.NOFOLLOW_LINKS) }
}
