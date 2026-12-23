package com.abaan.wrap.shared.backup

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackupLimitsTest {
    @Test
    fun onlyPlainReceiptNamesAreAccepted() {
        assertTrue(BackupLimits.isReceiptName("3f2b9c1e-7a4d-4e8b-9c2a-1d5e6f7a8b9c.jpg"))
        assertTrue(BackupLimits.isReceiptName("r.jpg"))
        // Paths that would reach other files in the app, like its database.
        assertFalse(BackupLimits.isReceiptName("../databases/wrap.db"))
        assertFalse(BackupLimits.isReceiptName("..\\databases\\wrap.db"))
        assertFalse(BackupLimits.isReceiptName("sub/r.jpg"))
        assertFalse(BackupLimits.isReceiptName("/data/data/com.abaan.wrap/databases/wrap.db"))
        assertFalse(BackupLimits.isReceiptName(".jpg"))
        assertFalse(BackupLimits.isReceiptName(""))
        assertFalse(BackupLimits.isReceiptName("photo.png"))
        assertFalse(BackupLimits.isReceiptName("a".repeat(65) + ".jpg"))
    }

    @Test
    fun onlyJpegContentCountsAsAPhoto() {
        assertTrue(BackupLimits.looksLikeJpeg(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
        assertFalse(BackupLimits.looksLikeJpeg("#!/bin/sh".encodeToByteArray()))
        assertFalse(BackupLimits.looksLikeJpeg(byteArrayOf(0xFF.toByte(), 0xD8.toByte())))
    }

    @Test
    fun readsWithinTheLimit() {
        val data = ByteArray(200_000) { (it % 251).toByte() }
        assertContentEquals(data, BackupLimits.readUpTo(200_000, reader(data)))
    }

    @Test
    fun stopsAFileThatIsTooBig() {
        // A zip bomb unpacks to far more than its size; reading stops as soon as the limit is passed.
        var produced = 0L
        val endless: (ByteArray) -> Int = { buffer ->
            produced += buffer.size
            buffer.size
        }
        assertFailsWith<InvalidBackupException> { BackupLimits.readUpTo(1_000_000, endless) }
        assertTrue(produced < 1_000_000 + 64 * 1024 + 1)
    }

    private fun reader(data: ByteArray): (ByteArray) -> Int {
        var position = 0
        return { buffer ->
            if (position >= data.size) {
                -1
            } else {
                val count = minOf(buffer.size, data.size - position, 7_000)
                data.copyInto(buffer, 0, position, position + count)
                position += count
                count
            }
        }
    }
}
