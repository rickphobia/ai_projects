package com.rickphobia.ricknotes.core.session

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime

/** A clock that only moves when the test says so, running whatever falls due. */
private class ManualClock : Clock {
    private var now = 0L
    private val tasks = mutableListOf<Pair<Long, () -> Unit>>()

    override fun nowMs(): Long = now

    override fun schedule(
        delayMs: Long,
        task: () -> Unit,
    ): Scheduled {
        val entry = now + delayMs to task
        tasks.add(entry)
        return Scheduled { tasks.remove(entry) }
    }

    fun advance(ms: Long) {
        val until = now + ms
        while (true) {
            val next = tasks.filter { it.first <= until }.minByOrNull { it.first } ?: break
            tasks.remove(next)
            now = next.first
            next.second()
        }
        now = until
    }
}

private class FailureCounter : SaveListener {
    var failures = 0

    override fun saveFailed(error: InkSaveFailed) {
        failures++
    }
}

// Records each file found changed on disk at a save, with the Conflict copy kept of it.
private class DiskChanges : SaveListener {
    val changes = mutableListOf<Pair<String, String?>>()

    override fun changedOnDisk(
        fileName: String,
        conflictCopy: String?,
    ) {
        changes.add(fileName to conflictCopy)
    }
}

/**
 * The smallest owner of an [AutoSave]: one line of text, as a Revision log session will own its
 * Entries. Drives [AutoSave] the way its owners do, reading the file on open.
 */
private class TextOwner(
    file: Path,
    clock: Clock,
    listener: SaveListener,
    readOnly: Boolean = false,
    encode: (String) -> ByteArray = { it.toByteArray() },
) {
    private val loaded = SeenFile.read(file)
    private var text = loaded.bytes?.let { String(it) } ?: ""
    val saving =
        AutoSave(file, loaded.seen.takeIf { !readOnly }, clock, listener, snapshot = { text }, encode = encode)

    fun set(newText: String) =
        synchronized(saving.lock) {
            text = newText
            saving.changed()
        }
}

class AutoSaveTest {
    @get:Rule val folder = TemporaryFolder()

    private val clock = ManualClock()
    private val file: Path by lazy { folder.root.toPath().resolve("revision_log.json") }
    private val temporaryFile: Path get() = file.resolveSibling(".revision_log.json.tmp")
    private val versionsFolder: Path get() = file.resolveSibling(VersionStore.FOLDER)

    private fun owner(
        listener: SaveListener = object : SaveListener {},
        readOnly: Boolean = false,
        encode: (String) -> ByteArray = { it.toByteArray() },
    ) = TextOwner(file, clock, listener, readOnly, encode)

    // Fails with [failure] while [failing] is true, then encodes as the real owners do.
    private class FlakyEncoder(
        private val failure: () -> Throwable,
    ) : (String) -> ByteArray {
        var failing = true

        override fun invoke(text: String): ByteArray = if (failing) throw failure() else text.toByteArray()
    }

    private fun assertEncodeFailureIsRetried(failure: () -> Throwable) {
        val listener = FailureCounter()
        val encoder = FlakyEncoder(failure)
        val owner = owner(listener, encode = encoder)
        owner.set("first")

        clock.advance(AutoSave.SAVE_DELAY_MS)

        assertEquals(SaveStatus.FAILED, owner.saving.status)
        assertEquals(1, listener.failures)
        assertFalse(Files.exists(file))

        // Exactly one retry is waiting: it runs once, 5 seconds later, not before.
        clock.advance(AutoSave.RETRY_DELAY_MS - 1)
        assertEquals(1, listener.failures)
        clock.advance(1)
        assertEquals(2, listener.failures)

        // The retry saves the latest contents, not the ones that failed, and clears "Not saved".
        owner.set("second")
        encoder.failing = false
        clock.advance(AutoSave.RETRY_DELAY_MS)

        assertEquals("second", contents())
        assertEquals(SaveStatus.SAVED, owner.saving.status)
        assertEquals(2, listener.failures)
    }

    private fun versions(): List<String> =
        if (Files.isDirectory(versionsFolder)) {
            Files.list(versionsFolder).use { files ->
                files
                    .iterator()
                    .asSequence()
                    .map { it.fileName.toString() }
                    .sorted()
                    .toList()
            }
        } else {
            emptyList()
        }

    private fun contents() = String(Files.readAllBytes(file))

    // The files beside [file] that the sync app sees: not the app's hidden temporary files or Versions.
    private fun visibleFiles(): List<String> =
        Files.list(file.parent).use { files ->
            files
                .iterator()
                .asSequence()
                .map { it.fileName.toString() }
                .filter { !it.startsWith(".") }
                .sorted()
                .toList()
        }

    private fun conflictCopies(): List<String> = visibleFiles().filter { it != file.fileName.toString() }

    private fun contentsOf(name: String) = String(Files.readAllBytes(file.resolveSibling(name)))

    @Test
    fun `a change is saved 2 seconds after the last one, or at once when forced`() {
        val owner = owner()
        owner.set("one")
        clock.advance(AutoSave.SAVE_DELAY_MS - 1)
        owner.set("two")
        clock.advance(AutoSave.SAVE_DELAY_MS - 1)
        assertFalse("saved before 2 s had passed since the last change", Files.exists(file))
        assertEquals(SaveStatus.PENDING, owner.saving.status)

        clock.advance(1)
        assertEquals("two", contents())
        assertEquals(SaveStatus.SAVED, owner.saving.status)

        owner.set("three")
        owner.saving.saveNow()
        assertEquals("three", contents())
        assertEquals(SaveStatus.SAVED, owner.saving.status)
    }

    @Test
    fun `a failed save leaves the old file whole, and is retried until it works`() {
        val listener = FailureCounter()
        val owner = owner(listener)
        owner.set("old")
        owner.saving.saveNow()
        // A folder where the temporary file goes makes every write fail, as a full disk would.
        Files.createDirectory(temporaryFile)
        Files.writeString(temporaryFile.resolve("keep"), "x")

        owner.set("new")
        clock.advance(AutoSave.SAVE_DELAY_MS)

        assertEquals("old", contents())
        assertEquals(SaveStatus.FAILED, owner.saving.status)
        assertEquals(1, listener.failures)

        clock.advance(AutoSave.RETRY_DELAY_MS)
        assertEquals("old", contents())
        assertEquals(2, listener.failures)

        temporaryFile.toFile().deleteRecursively()
        clock.advance(AutoSave.RETRY_DELAY_MS)

        assertEquals("new", contents())
        assertEquals(SaveStatus.SAVED, owner.saving.status)
    }

    @Test
    fun `an encoder that throws marks the save failed and retries it`() {
        assertEncodeFailureIsRetried { IllegalStateException("bad stroke") }
    }

    @Test
    fun `running out of memory while encoding marks the save failed and retries it`() {
        assertEncodeFailureIsRetried { OutOfMemoryError("big document") }
    }

    @Test
    fun `a failed save is retried on its own, with no new change`() {
        val listener = FailureCounter()
        val encoder = FlakyEncoder { IllegalStateException("bad stroke") }
        val owner = owner(listener, encode = encoder)
        owner.set("only")
        clock.advance(AutoSave.SAVE_DELAY_MS)
        assertEquals(SaveStatus.FAILED, owner.saving.status)

        encoder.failing = false
        clock.advance(AutoSave.RETRY_DELAY_MS)

        assertEquals("only", contents())
        assertEquals(SaveStatus.SAVED, owner.saving.status)
        assertEquals(1, listener.failures)
    }

    @Test
    fun `a read-only file is never written`() {
        Files.writeString(file, "{ damaged")
        val owner = owner(readOnly = true)

        owner.saving.saveNow()
        clock.advance(AutoSave.SAVE_DELAY_MS)

        assertEquals("{ damaged", contents())
    }

    @Test
    fun `a Version is taken on open and, while changing, at most every 15 minutes before a save`() {
        Files.writeString(file, "start")
        clock.advance(1_000)
        val owner = owner()
        owner.saving.takeVersion()
        val minute = 60_000L
        repeat(40) { i ->
            owner.set("minute $i")
            clock.advance(minute)
        }

        // On open (1 s), then at the first save at least 15 minutes after the last Version.
        val expected = listOf(1_000L, 15 * minute + 3_000, 30 * minute + 3_000)
        assertEquals(expected.map { "revision_log.json.$it.version" }.sorted(), versions())
        assertEquals("start", String(Files.readAllBytes(versionsFolder.resolve("revision_log.json.1000.version"))))
    }

    @Test
    fun `a Version holds the file as it was before the save that took it`() {
        val owner = owner()
        owner.set("before")
        owner.saving.saveNow()
        val beforeSave = Files.readAllBytes(file)
        clock.advance(AutoSave.VERSION_INTERVAL_MS)

        owner.set("after")
        owner.saving.saveNow()

        assertArrayEquals(beforeSave, Files.readAllBytes(versionsFolder.resolve(versions().single())))
        assertEquals("after", contents())
    }

    @Test
    fun `no Version is taken when there is no file yet`() {
        owner().saving.takeVersion()

        assertTrue(versions().isEmpty())
    }

    @Test
    fun `a file changed on disk since the last save is kept as a Conflict copy, and the save takes the name`() {
        val listener = DiskChanges()
        val owner = owner(listener)
        owner.set("mine 1")
        owner.saving.saveNow()
        Files.writeString(file, "from the sync app")

        owner.set("mine 2")
        owner.saving.saveNow()

        assertEquals("mine 2", contents())
        assertEquals(listOf("revision_log.json.1970-01-01_00.00.00.ricknotes.old"), conflictCopies())
        assertEquals("from the sync app", contentsOf(conflictCopies().single()))
        assertEquals(listOf("revision_log.json" to conflictCopies().single()), listener.changes)
        assertEquals(SaveStatus.SAVED, owner.saving.status)
    }

    @Test
    fun `a file changed on disk since it was read on open is kept as a Conflict copy`() {
        Files.writeString(file, "on open")
        val owner = owner()
        Files.writeString(file, "from the sync app, longer")

        owner.set("mine")
        owner.saving.saveNow()

        assertEquals("mine", contents())
        assertEquals("from the sync app, longer", contentsOf(conflictCopies().single()))
    }

    @Test
    fun `the app's own saves never look like a change on disk`() {
        Files.writeString(file, "on open")
        val listener = DiskChanges()
        val owner = owner(listener)

        repeat(5) { i ->
            owner.set("save $i")
            clock.advance(AutoSave.SAVE_DELAY_MS)
        }

        assertEquals("save 4", contents())
        assertEquals(emptyList<String>(), conflictCopies())
        assertEquals(emptyList<Pair<String, String?>>(), listener.changes)
    }

    @Test
    fun `a file whose time changed but whose bytes are the same is not a change on disk`() {
        val owner = owner()
        owner.set("mine 1")
        owner.saving.saveNow()
        // As a sync app may do after uploading it: the same bytes, a new time.
        val touched = Files.getLastModifiedTime(file).toMillis() + 3_600_000
        Files.setLastModifiedTime(file, FileTime.fromMillis(touched))

        owner.set("mine 2")
        owner.saving.saveNow()

        assertEquals("mine 2", contents())
        assertEquals(emptyList<String>(), conflictCopies())
    }

    @Test
    fun `a file deleted on disk is written again, with nothing to keep`() {
        val listener = DiskChanges()
        val owner = owner(listener)
        owner.set("mine 1")
        owner.saving.saveNow()
        Files.delete(file)

        owner.set("mine 2")
        owner.saving.saveNow()

        assertEquals("mine 2", contents())
        assertEquals(emptyList<String>(), conflictCopies())
        assertEquals(listOf<Pair<String, String?>>("revision_log.json" to null), listener.changes)
    }

    @Test
    fun `a file that appeared on disk after open is kept as a Conflict copy`() {
        val owner = owner()
        Files.writeString(file, "from the sync app")

        owner.set("mine")
        owner.saving.saveNow()

        assertEquals("mine", contents())
        assertEquals("from the sync app", contentsOf(conflictCopies().single()))
    }

    @Test
    fun `two changes on disk in the same second make two Conflict copies, neither written over`() {
        val owner = owner()
        owner.set("mine 1")
        owner.saving.saveNow()
        Files.writeString(file, "sync 1, longer")
        owner.set("mine 2")
        owner.saving.saveNow()
        Files.writeString(file, "sync 2, longer still")

        owner.set("mine 3")
        owner.saving.saveNow()

        assertEquals("mine 3", contents())
        assertEquals(
            listOf("sync 1, longer", "sync 2, longer still"),
            conflictCopies().map { contentsOf(it) }.sorted(),
        )
    }

    @Test
    fun `a change on disk of the same size is caught by its time`() {
        val owner = owner()
        owner.set("mine 1")
        owner.saving.saveNow()
        val saved = Files.getLastModifiedTime(file)
        Files.writeString(file, "sync 1")
        // Set, not left to the clock: the write may land in the same tick as the save.
        Files.setLastModifiedTime(file, FileTime.fromMillis(saved.toMillis() + 1))

        owner.set("mine 2")
        owner.saving.saveNow()

        assertEquals("mine 2", contents())
        assertEquals(listOf("sync 1"), conflictCopies().map { contentsOf(it) })
    }

    @Test
    fun `a save that fails after keeping the Conflict copy keeps no second copy when it is retried`() {
        val listener = FailureCounter()
        val owner = owner(listener)
        owner.set("mine 1")
        owner.saving.saveNow()
        Files.writeString(file, "from the sync app")
        // A folder where the temporary file goes makes the file's own write fail, as a full disk would.
        Files.createDirectory(temporaryFile)
        Files.writeString(temporaryFile.resolve("keep"), "x")

        owner.set("mine 2")
        owner.saving.saveNow()

        assertEquals(SaveStatus.FAILED, owner.saving.status)
        assertEquals("from the sync app", contents())
        assertEquals("from the sync app", contentsOf(conflictCopies().single()))

        temporaryFile.toFile().deleteRecursively()
        clock.advance(AutoSave.RETRY_DELAY_MS)

        assertEquals(SaveStatus.SAVED, owner.saving.status)
        assertEquals("mine 2", contents())
        assertEquals(listOf("from the sync app"), conflictCopies().map { contentsOf(it) })
    }

    @Test
    fun `nothing is kept or written when there are no changes to save`() {
        val owner = owner()
        owner.set("mine")
        owner.saving.saveNow()
        Files.writeString(file, "from the sync app")

        owner.saving.saveNow()

        assertEquals("from the sync app", contents())
        assertEquals(emptyList<String>(), conflictCopies())
    }
}
