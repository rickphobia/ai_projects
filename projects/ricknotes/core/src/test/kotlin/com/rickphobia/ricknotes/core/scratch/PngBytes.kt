package com.rickphobia.ricknotes.core.scratch

import java.nio.ByteBuffer

/** The parts of a PNG this module looks at: its header and its last chunk, with [filling] bytes between. */
internal fun pngBytes(
    width: Int = 600,
    height: Int = 200,
    filling: Int = 40,
): ByteArray {
    val end = byteArrayOf(0, 0, 0, 0, 0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(), 0x42, 0x60, 0x82.toByte())
    val header = ByteBuffer.allocate(24)
    header.putLong(-0x76afb1b8f2f5e5f6L).putInt(13).putInt(0x49484452)
    header.putInt(width).putInt(height)
    return header.array() + ByteArray(filling) + end
}
