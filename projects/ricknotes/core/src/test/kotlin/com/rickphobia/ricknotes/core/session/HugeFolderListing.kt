package com.rickphobia.ricknotes.core.session

import java.io.IOException
import java.io.UncheckedIOException
import java.nio.file.Path
import java.util.stream.LongStream
import java.util.stream.Stream

/**
 * A folder of more unrelated files than the heap can hold as a list, then [last], read lazily as a
 * real listing is. A scan that collects every entry before filtering runs out of memory, while one
 * that filters as it reads finds [last].
 *
 * Each unrelated entry's path holds at least [PATH_BYTES] bytes, so the count fits any heap. The
 * bulk is in its folder part: its own name stays short, so matching it stays as quick as on a
 * real folder.
 */
internal class HugeFolderListing(
    private val last: String,
) : FolderListing {
    override fun open(folder: Path): Stream<Path> {
        val unrelated = Runtime.getRuntime().maxMemory() / PATH_BYTES + 1
        val deep = folder.resolve("d".repeat(PATH_BYTES))
        return Stream.concat(
            LongStream.range(0, unrelated).mapToObj { deep.resolve("notes $it.pdf") },
            Stream.of(folder.resolve(last)),
        )
    }

    private companion object {
        const val PATH_BYTES = 10_000
    }
}

/** A listing that reads [first] and then fails the way a removed SD card does. */
internal fun failingPartway(first: String) =
    FolderListing { folder ->
        Stream.of(folder.resolve(first), null).map {
            it ?: throw UncheckedIOException(IOException("the card was removed"))
        }
    }
