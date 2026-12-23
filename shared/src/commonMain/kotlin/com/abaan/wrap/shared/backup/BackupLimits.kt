package com.abaan.wrap.shared.backup

/**
 * Limits for reading a backup file, which can come from anywhere (a download, a chat). Real backups
 * are far below them; they stop a broken or crafted file from filling the phone or running it out
 * of memory, and keep receipt files to plain JPEG photos with plain names.
 */
object BackupLimits {
    /** wrap.json: years of work is a few megabytes. */
    const val MAX_DATA_BYTES = 20L * 1024 * 1024

    /** One receipt photo; the app saves them at 1600 pixels, a few hundred kilobytes. */
    const val MAX_RECEIPT_BYTES = 15L * 1024 * 1024

    const val MAX_RECEIPTS = 10_000

    /** All receipt photos together. */
    const val MAX_TOTAL_BYTES = 1024L * 1024 * 1024

    /** Rows in any one table, and characters in any one piece of text. */
    const val MAX_ROWS = 100_000
    const val MAX_TEXT_LENGTH = 10_000

    // The app names receipts "<random id>.jpg". Nothing else, so no folders and no "..".
    private val receiptName = Regex("^[A-Za-z0-9_-]{1,64}\\.jpg$")

    /** True for a name the app could have given a receipt photo. */
    fun isReceiptName(name: String): Boolean = receiptName.matches(name)

    /** JPEG files start with the bytes FF D8 FF. */
    fun looksLikeJpeg(bytes: ByteArray): Boolean =
        bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()

    /**
     * Reads everything [read] gives (it fills the buffer and returns how many bytes, or -1 at the
     * end), refusing to go past [limit] bytes so a huge or zip-bomb entry can't use up memory.
     */
    fun readUpTo(limit: Long, read: (ByteArray) -> Int): ByteArray {
        val chunks = mutableListOf<ByteArray>()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            total += count
            if (total > limit) throw InvalidBackupException("Backup has a file over ${limit / (1024 * 1024)} MB")
            chunks += buffer.copyOf(count)
        }
        val result = ByteArray(total.toInt())
        var offset = 0
        chunks.forEach { chunk ->
            chunk.copyInto(result, offset)
            offset += chunk.size
        }
        return result
    }
}
