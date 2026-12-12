package com.rickphobia.ricknotes.core.session

import java.nio.file.Path

/**
 * One session per file, counted by what shows it: a Document session by the Tabs showing the
 * Document, so two Tabs of one PDF (in either Pane) share its ink and its undo history, and a
 * Revision log session by the screens using it. Each entry is the app's [H], which holds the
 * session found with [sessionOf], keyed by a path (the PDF's, or the Course folder's).
 *
 * Closing the last user saves on [saveThread] and ends the session once it is saved, so the next
 * open reads the file again: anything the sync app brought down meanwhile is seen. Until it is
 * saved it keeps retrying, and opening it again gets the same session back with every change,
 * instead of reading a file that is about to be replaced.
 *
 * An entry is only ever removed as the exact object it was when the close was queued: a close that
 * runs late never ends a newer session opened for the same path in the meantime.
 */
class SharedSessions<H : Any>(
    private val sessionOf: (H) -> SavingSession,
    private val saveThread: (() -> Unit) -> Unit,
) {
    private class Entry<H>(
        val held: H,
    ) {
        // The Tabs or screens showing it.
        var users = 0

        // Tabs moving to the other Pane, counted in [users] until they open there.
        var handedOver = 0
    }

    private val entries = mutableMapOf<Path, Entry<H>>()

    /** The open session of [path], or a new one from [open] (which may be slow), for one more Tab or screen. */
    @Synchronized
    fun open(
        path: Path,
        open: () -> H,
    ): H {
        val entry = entries.getOrPut(path) { Entry(open()) }
        if (entry.handedOver > 0) entry.handedOver-- else entry.users++
        return entry.held
    }

    /**
     * A Tab of [pdf] is moving to another Pane: its old place closes before the new one opens, so
     * this keeps the session (and its undo history) for the next [open] instead of saving and
     * ending it in between. Does nothing when [pdf] isn't open.
     */
    @Synchronized
    fun handOver(pdf: Path) {
        val entry = entries[pdf] ?: return
        entry.users++
        entry.handedOver++
    }

    /**
     * One Tab or screen of [path] closed. When it was the last, saves, ends the session if that
     * worked, and tells [closed] whether everything was saved.
     */
    fun close(
        path: Path,
        closed: (saved: Boolean) -> Unit,
    ) {
        val entry =
            synchronized(this) {
                val entry = checkNotNull(entries[path]) { "closing ${path.fileName}, which is not open" }
                entry.users--
                entry.takeIf { it.users == 0 }
            } ?: return
        saveThread {
            val session = sessionOf(entry.held)
            session.saveNow()
            val saved = session.status == SaveStatus.SAVED
            // Reopened while it saved: the new Tab or screen keeps it. Already let go and opened
            // again: the newer session is another entry, which this close must not end.
            synchronized(this) { if (saved && entry.users == 0) entries.remove(path, entry) }
            closed(saved)
        }
    }

    /** True while a Tab or screen shows [path], or its session is not yet saved. */
    @Synchronized
    fun isOpen(path: Path): Boolean = path in entries

    /** The open session of [path] without counting a Tab, or null when it isn't open. */
    @Synchronized
    fun held(path: Path): H? = entries[path]?.held

    /** Every open session, shown or still saving, without counting a Tab. */
    @Synchronized
    fun allHeld(): List<H> = entries.values.map { it.held }
}
