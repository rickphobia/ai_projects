package com.rickphobia.ricknotes.core.revisionlog

import com.rickphobia.ricknotes.core.session.SeenFile
import java.io.IOException
import java.nio.file.Path

/** A Revision log as read from its file, or null if there is none yet, and the file as it was then. */
internal class ReadLog(
    val log: RevisionLog?,
    val seen: SeenFile,
)

/**
 * Reads the Revision log in [file]. [readAgain] gets the first error when only a later read worked.
 *
 * @throws RevisionLogDamaged if it is there but can't be read.
 */
internal fun readLog(
    file: Path,
    readAgain: (IOException) -> Unit,
): ReadLog {
    val name = file.fileName.toString()
    val contents =
        try {
            SeenFile.read(file, readAgain = readAgain)
        } catch (e: IOException) {
            throw RevisionLogDamaged(name, "can't read it", e)
        }
    val log = contents.bytes?.let { RevisionLogCodec.decode(String(it, Charsets.UTF_8), name) }
    return ReadLog(log, contents.seen)
}
