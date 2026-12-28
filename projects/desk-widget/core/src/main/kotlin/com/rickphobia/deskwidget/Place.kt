package com.rickphobia.deskwidget

/** A rectangle in pixels of the screen. */
data class Edges(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
)

data class Spot(
    val x: Int,
    val y: Int,
)

/**
 * Where a box of [width] x [height] goes: under the tapped place [anchor] or, without room there, above it, and always
 * whole inside [room], which ends at the keyboard. The box is measured with [room] as its limit, so it always fits.
 */
fun place(
    anchor: Edges?,
    room: Edges,
    width: Int,
    height: Int,
    gap: Int,
): Spot {
    if (anchor == null) {
        return Spot((room.left + room.right - width) / 2, (room.top + room.bottom - height) / 2)
    }
    val under = anchor.bottom + gap
    val over = anchor.top - gap - height
    val y =
        when {
            under + height <= room.bottom -> under

            over >= room.top -> over

            // Neither side has the room, so it covers part of the tapped place, from the side with more of it.
            room.bottom - anchor.bottom >= anchor.top - room.top -> room.bottom - height

            else -> room.top
        }
    // The box starts where the tapped place starts, or ends where it ends when that is on the right half.
    val right = anchor.left + anchor.right > room.left + room.right
    val x = if (right) anchor.right - width else anchor.left
    return Spot(inside(x, room.left, room.right - width), inside(y, room.top, room.bottom - height))
}

private fun inside(
    value: Int,
    low: Int,
    high: Int,
) = value.coerceIn(low, maxOf(low, high))
