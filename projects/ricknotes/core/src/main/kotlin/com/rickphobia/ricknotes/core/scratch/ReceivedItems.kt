package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.session.writeSafely
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.security.MessageDigest

/**
 * What the receiver sent for the Document [pdf], in the app's private folder [root], until the folder
 * sync brings the same files. Nothing here is ever written into the Study folder.
 */
class ReceivedItems(
    root: Path,
    pdf: Path,
) {
    private val pad = ScratchStore(pdf).folder
    private val folder = folderFor(root, pdf)
    private val cursorFile = folder.resolve("cursor")

    val asked: Path = folder.resolve(AskedQuestions.FOLDER)
    val replies: Path = folder.resolve(Replies.FOLDER)
    val lessons: Path = folder.resolve(Lessons.FOLDER)

    /** Where [Asks] keeps the pictures of what the student asked. */
    val asks: Path = folder.resolve(Asks.FOLDER)

    /** Where [AiItems] keeps what was read. */
    val aiRecord: Path = folder.resolve("ai-panel.json")

    /** Where [AskedQuestions] notes those passed over. */
    val skipRecord: Path = folder.resolve("skipped.json")

    /** Where [AwaitedAnswers] keeps the taps that wait. */
    val waitingRecord: Path = folder.resolve("waiting.json")

    /** Where the receiver's last answer said to go on from, or null to ask for everything it has. */
    fun cursor(): Long? =
        try {
            Files
                .readAllBytes(cursorFile)
                .decodeToString()
                .toLongOrNull()
        } catch (_: NoSuchFileException) {
            null
        }

    /**
     * Keeps every item of [answer] and only then moves the cursor on, so a crash or a full disk in
     * between means asking again, not losing one. What is here already, or came by the sync, is left.
     */
    @Throws(IOException::class)
    internal fun store(answer: NewItems) =
        // Two Panes can show one Document, and both then ask for it.
        synchronized(lock) {
            for (item in answer.items) {
                val own =
                    when (item.kind) {
                        NewItem.Kind.ASKED -> asked
                        NewItem.Kind.REPLY -> replies
                        NewItem.Kind.LESSON -> lessons
                    }
                item.png?.let { keep(own, item.id + PICTURE, it) }
                item.text?.let { keep(own, item.id + WORDS, it.encodeToByteArray()) }
                item.drawing?.let { keep(own, item.id + DRAWING, it.encodeToByteArray()) }
                TopicFile(item.topic, item.topicNumbers)
                    .takeUnless { it.isEmpty }
                    ?.let { keep(own, item.id + TOPIC, it.encode().encodeToByteArray()) }
            }
            Files.createDirectories(folder)
            writeSafely(cursorFile, answer.next.toString().encodeToByteArray())
        }

    private fun keep(
        own: Path,
        name: String,
        bytes: ByteArray,
    ) {
        val size = bytes.size.toLong()
        if (arrivedFile(pad.resolve(own.fileName).resolve(name))?.isWhole(size) == true) return
        if (arrivedFile(own.resolve(name))?.bytes == size) return
        Files.createDirectories(own)
        writeSafely(own.resolve(name), bytes)
    }

    companion object {
        private val lock = Any()

        /** The Document at [from] is now at [to], and what was received for it goes along. */
        @Throws(IOException::class)
        fun renamed(
            root: Path,
            from: Path,
            to: Path,
        ) = synchronized(lock) {
            val old = folderFor(root, from)
            val new = folderFor(root, to)
            // One left by an earlier Document of that name is of no use to this one.
            if (Files.exists(new) &&
                !new.toFile().deleteRecursively()
            ) {
                throw IOException("couldn't clear ${new.fileName}")
            }
            if (Files.exists(old)) Files.move(old, new, ATOMIC_MOVE)
        }

        // A hash: a path has slashes, and can be longer than a file's name may be.
        private fun folderFor(
            root: Path,
            pdf: Path,
        ): Path {
            val hash = MessageDigest.getInstance("SHA-256").digest(pdf.toString().encodeToByteArray())
            return root.resolve(hash.joinToString("") { "%02x".format(it) })
        }
    }
}
