/*
 * Synthetic disc images for the disc tests.
 *
 * These mirror `tools/fixtures/make_fixtures.py`, which writes the same structure to disk for the
 * emulator work; here the image is built in memory so a test can change one byte and see what the
 * parser says.
 *
 * Layout of the default 0x8000-byte image:
 *   0x0000  disc header (0x440): game id, revision, title, magic, DOL and FST pointers
 *   0x2440  apploader header (0x20): body at 0x14, trailer at 0x18
 *   0x3000  main.dol: 0x100 header, one 0x200-byte section at file offset 0x100
 *   0x4000  file table (0x100)
 *   0x5000  opening.bnr (0x1860)
 *   0x7000  common/battle.dat (0x100), 0x7200 common/party.dat (0x80)
 *
 * dataEnd() = 0x7280 and, being smaller than the file, the image is not trimmed.
 */

package dev.stonedmodder.colosseum.core.disc

internal object DiscFixtures {

    const val SIZE = 0x8000
    const val FST_OFFSET = 0x4000
    const val FST_SIZE = 0x100
    const val DOL_OFFSET = 0x3000
    const val DOL_BYTES = 0x300
    const val BANNER_OFFSET = 0x5000
    const val BANNER_BYTES = 0x1860
    const val DATA_END = 0x7280

    fun iso(
        gameId: String = "GC6E01",
        revision: Int = 0,
        title: String = "Pokemon Colosseum",
        size: Int = SIZE
    ): ByteArray {
        val image = ByteArray(size)
        // Disc header.
        putLatin1(image, 0, gameId)
        image[7] = revision.toByte()
        putU32be(image, 0x1C, 0xC2339F3DL)
        putLatin1(image, 0x20, title)
        putU32be(image, 0x420, DOL_OFFSET.toLong())
        putU32be(image, 0x424, FST_OFFSET.toLong())
        putU32be(image, 0x428, FST_SIZE.toLong())

        // Apploader: header at 0x2440, 0x100 bytes of body and 0x40 of trailer.
        putU32be(image, 0x2440 + 0x14, 0x100)
        putU32be(image, 0x2440 + 0x18, 0x40)

        // main.dol: a 0x100-byte header and one section at file offset 0x100, 0x200 bytes long.
        putU32be(image, DOL_OFFSET + 0, 0x100)
        putU32be(image, DOL_OFFSET + 0x90, 0x200)

        // File table: root, opening.bnr, common/, common/battle.dat, common/party.dat.
        val fst = FST_OFFSET
        putU32be(image, fst + 8, 5)
        entry(image, fst, index = 0, type = 1, nameOffset = 0, offsetOrEnd = 0, size = 5)
        entry(image, fst, index = 1, type = 0, nameOffset = 0, offsetOrEnd = BANNER_OFFSET.toLong(), size = BANNER_BYTES.toLong())
        entry(image, fst, index = 2, type = 1, nameOffset = 12, offsetOrEnd = 0, size = 5)
        entry(image, fst, index = 3, type = 0, nameOffset = 19, offsetOrEnd = 0x7000, size = 0x100)
        entry(image, fst, index = 4, type = 0, nameOffset = 30, offsetOrEnd = 0x7200, size = 0x80)
        val names = "opening.bnr\u0000common\u0000battle.dat\u0000party.dat\u0000"
        names.toByteArray(Charsets.ISO_8859_1).copyInto(image, fst + 5 * 12)

        if (size >= BANNER_OFFSET + BANNER_BYTES) {
            banner().copyInto(image, BANNER_OFFSET)
        }
        if (size >= 0x7280) {
            image.fill(0x5A.toByte(), 0x7000, 0x7100)
            image.fill(0x5B.toByte(), 0x7200, 0x7280)
        }
        return image
    }

    /**
     * A 96×32 RGB5A3 banner behind the 0x60-byte IMET header.
     *
     * The first four pixels are the four cases the decoder has to get right: opaque white, clear
     * black, RGB4A3 white and RGB555 blue.
     */
    fun banner(): ByteArray {
        val bytes = ByteArray(BANNER_BYTES)
        "IMET".toByteArray(Charsets.ISO_8859_1).copyInto(bytes, 0)
        val pixels = intArrayOf(0xFFFF, 0x0000, 0x7FFF, 0x801F)
        for ((index, value) in pixels.withIndex()) {
            bytes[Banner.HEADER_BYTES + index * 2] = (value shr 8).toByte()
            bytes[Banner.HEADER_BYTES + index * 2 + 1] = value.toByte()
        }
        // The rest: a vertical gradient so a decoded image is not uniformly one colour.
        var at = Banner.HEADER_BYTES + pixels.size * 2
        for (y in 0 until Banner.HEIGHT) {
            for (x in pixels.size until Banner.WIDTH) {
                val value = 0x8000 or ((x * 31 / (Banner.WIDTH - 1)) shl 5) or (y * 31 / (Banner.HEIGHT - 1))
                bytes[at++] = (value shr 8).toByte()
                bytes[at++] = value.toByte()
            }
        }
        return bytes
    }

    /**
     * A CISO around [iso]: 0x8000 header, block map of one byte per block, then the stored blocks
     * in order. Blocks in [skipped] are left out of the file and marked 0 in the map, which is what
     * a trimmed CISO looks like.
     */
    fun ciso(iso: ByteArray, blockSize: Int, skipped: Set<Int> = emptySet()): ByteArray {
        require(iso.size % blockSize == 0) { "The test image must divide into whole blocks." }
        val count = iso.size / blockSize
        val header = ByteArray(0x8000)
        "CISO".toByteArray(Charsets.ISO_8859_1).copyInto(header, 0)
        putU32le(header, 4, blockSize.toLong())
        header[8] = 1 // compression type, and the first block's map byte
        var stored = 0
        val body = java.io.ByteArrayOutputStream()
        for (block in 0 until count) {
            if (block in skipped) continue
            header[8 + block] = 1
            body.write(iso, block * blockSize, blockSize)
            stored++
        }
        return header + body.toByteArray()
    }

    fun memory(bytes: ByteArray): ByteSource = MemoryByteSource(bytes)

    /** A [ByteSource] over an in-memory image. */
    class MemoryByteSource(private val bytes: ByteArray) : ByteSource {
        override fun size(): Long = bytes.size.toLong()

        override fun read(offset: Long, length: Int): ByteArray {
            if (offset < 0 || length < 0 || offset + length > bytes.size) {
                throw DiscReadException("The game disc file ended early.")
            }
            return bytes.copyOfRange(offset.toInt(), offset.toInt() + length)
        }
    }

    private fun entry(
        image: ByteArray,
        fst: Int,
        index: Int,
        type: Int,
        nameOffset: Int,
        offsetOrEnd: Long,
        size: Long
    ) {
        putU32be(image, fst + index * 12, (type.toLong() shl 24) or nameOffset.toLong())
        putU32be(image, fst + index * 12 + 4, offsetOrEnd)
        putU32be(image, fst + index * 12 + 8, size)
    }

    fun putLatin1(bytes: ByteArray, offset: Int, text: String) {
        text.toByteArray(Charsets.ISO_8859_1).copyInto(bytes, offset)
    }

    fun putU32be(bytes: ByteArray, offset: Int, value: Long) {
        bytes[offset] = (value shr 24).toByte()
        bytes[offset + 1] = (value shr 16).toByte()
        bytes[offset + 2] = (value shr 8).toByte()
        bytes[offset + 3] = value.toByte()
    }

    fun putU32le(bytes: ByteArray, offset: Int, value: Long) {
        bytes[offset] = value.toByte()
        bytes[offset + 1] = (value shr 8).toByte()
        bytes[offset + 2] = (value shr 16).toByte()
        bytes[offset + 3] = (value shr 24).toByte()
    }
}
