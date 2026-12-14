package org.jellyfin.mobile.player.source

private const val SEGMENT = 0x18538067L
private const val SEEK_HEAD = 0x114D9B74L
private const val SEEK = 0x4DBBL
private const val SEEK_ID = 0x53ABL
private const val SEEK_POSITION = 0x53ACL
private const val TRACKS = 0x1654AE6BL
private const val CLUSTER = 0x1F43B675L

private const val MAX_ID_LENGTH = 4
private const val MAX_SIZE_LENGTH = 8
private const val BYTE_MASK = 0xFF

/**
 * MKV dont la liste des pistes est rangée après l'image et le son : le lecteur intégré ne va pas la chercher
 * à la fin du fichier et charge sans fin. [head] est le début du fichier, [fileSize] sa taille.
 */
fun hasTracksAfterMedia(head: ByteArray, fileSize: Long): Boolean {
    val reader = EbmlReader(head)
    var element = reader.next()
    while (element != null && element.id != SEGMENT) {
        reader.skip(element)
        element = reader.next()
    }
    element ?: return false

    // À l'intérieur du Segment, jusqu'à la liste des pistes ou à la première image
    var child = reader.next()
    while (child != null && child.id != TRACKS) {
        if (child.id == CLUSTER) return true
        if (child.id == SEEK_HEAD) {
            val tracks = reader.tracksPosition(child)
            if (tracks != null) return tracks > fileSize / 2
        } else {
            reader.skip(child)
        }
        child = reader.next()
    }
    return false
}

private class EbmlElement(val id: Long, val start: Int, val size: Long)

private class EbmlReader(private val bytes: ByteArray) {
    private var position = 0

    /** L'élément à la position courante, le curseur placé sur son contenu. Null au bout de ce qui a été lu. */
    fun next(): EbmlElement? {
        val id = number(MAX_ID_LENGTH, keepMarker = true) ?: return null
        val size = number(MAX_SIZE_LENGTH, keepMarker = false) ?: return null
        return EbmlElement(id, position, size)
    }

    fun skip(element: EbmlElement) {
        position = (element.start + element.size).coerceIn(position.toLong(), bytes.size.toLong()).toInt()
    }

    /** La position des pistes annoncée par l'index, le curseur laissé après l'index. */
    fun tracksPosition(seekHead: EbmlElement): Long? {
        val end = seekHead.start + seekHead.size
        var tracks: Long? = null
        while (position < end) {
            val seek = next() ?: break
            if (seek.id == SEEK) tracks = tracksTarget(seek) ?: tracks
            skip(seek)
        }
        skip(seekHead)
        return tracks
    }

    /** La position annoncée par cette entrée d'index, si c'est celle des pistes. */
    private fun tracksTarget(seek: EbmlElement): Long? {
        var id: Long? = null
        var target: Long? = null
        while (position < seek.start + seek.size) {
            val field = next() ?: break
            if (field.id == SEEK_ID) id = unsigned(field)
            if (field.id == SEEK_POSITION) target = unsigned(field)
            skip(field)
        }
        return target.takeIf { id == TRACKS }
    }

    private fun unsigned(element: EbmlElement): Long? {
        if (element.size > Long.SIZE_BYTES || element.start + element.size > bytes.size) return null
        return (element.start until element.start + element.size.toInt()).fold(0L) { value, index ->
            (value shl Byte.SIZE_BITS) or byte(index).toLong()
        }
    }

    private fun byte(index: Int): Int = bytes[index].toInt() and BYTE_MASK

    /** Entier à longueur variable d'EBML : le nombre de zéros de tête du premier octet donne sa longueur. */
    private fun number(maxLength: Int, keepMarker: Boolean): Long? {
        if (position >= bytes.size) return null
        val first = byte(position)
        val length = Integer.numberOfLeadingZeros(first) - (Int.SIZE_BITS - Byte.SIZE_BITS) + 1
        if (length > maxLength || position + length > bytes.size) return null
        val marker = 1 shl (Byte.SIZE_BITS - length)
        var value = (if (keepMarker) first else first and marker.inv()).toLong()
        for (offset in 1 until length) value = (value shl Byte.SIZE_BITS) or byte(position + offset).toLong()
        position += length
        return value
    }
}
