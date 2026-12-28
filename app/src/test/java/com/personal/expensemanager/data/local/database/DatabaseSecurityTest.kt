package com.personal.expensemanager.data.local.database

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DatabaseSecurityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun toHexAsciiBytes_encodesBytesAsLowercaseHex() {
        val input = byteArrayOf(0x00, 0x0f, 0x1a, 0xff.toByte())
        val encoded = String(DatabaseKeyManager.toHexAsciiBytes(input), Charsets.US_ASCII)
        assertEquals("000f1aff", encoded)
    }

    @Test
    fun toHexAsciiBytes_32ByteKeyProduces64HexChars() {
        val input = ByteArray(32) { it.toByte() }
        val encoded = DatabaseKeyManager.toHexAsciiBytes(input)
        assertEquals(64, encoded.size)
        assertTrue(String(encoded, Charsets.US_ASCII).all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun isPlaintextSqliteFile_detectsSqliteHeader() {
        val file = tempFolder.newFile("plain.db")
        file.writeBytes("SQLite format 3\u0000extra bytes".toByteArray(Charsets.US_ASCII))
        assertTrue(ExpenseDatabase.isPlaintextSqliteFile(file))
    }

    @Test
    fun isPlaintextSqliteFile_returnsFalseForEncryptedOrRandomBytes() {
        val file = tempFolder.newFile("encrypted.db")
        file.writeBytes(ByteArray(64) { (it * 7 + 13).toByte() })
        assertFalse(ExpenseDatabase.isPlaintextSqliteFile(file))
    }

    @Test
    fun isPlaintextSqliteFile_returnsFalseForMissingOrShortFile() {
        val missing = tempFolder.root.resolve("missing.db")
        assertFalse(ExpenseDatabase.isPlaintextSqliteFile(missing))

        val shortFile = tempFolder.newFile("short.db")
        shortFile.writeBytes("SQLite".toByteArray(Charsets.US_ASCII))
        assertFalse(ExpenseDatabase.isPlaintextSqliteFile(shortFile))
    }
}
