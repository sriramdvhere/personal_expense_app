package com.personal.expensemanager.data.local.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.personal.expensemanager.data.local.dao.ExpenseDao
import com.personal.expensemanager.data.local.entity.ExpenseEntity
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File
import java.io.IOException

@Database(entities = [ExpenseEntity::class], version = 1, exportSchema = false)
@TypeConverters(Converters::class)
abstract class ExpenseDatabase : RoomDatabase() {

    abstract fun expenseDao(): ExpenseDao

    companion object {
        const val DATABASE_NAME = "expenses.db"
        private val SQLITE_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

        fun create(context: Context): ExpenseDatabase {
            System.loadLibrary("sqlcipher")
            val passphrase = DatabaseKeyManager.getOrCreatePassphrase(context)
            migratePlaintextDatabaseIfNeeded(context, DATABASE_NAME, passphrase)
            val factory = SupportOpenHelperFactory(passphrase)
            return Room.databaseBuilder(context, ExpenseDatabase::class.java, DATABASE_NAME)
                .openHelperFactory(factory)
                .fallbackToDestructiveMigration()
                .build()
        }

        internal fun isPlaintextSqliteFile(file: File): Boolean {
            if (!file.exists() || file.length() < SQLITE_HEADER.size) return false
            val header = ByteArray(SQLITE_HEADER.size)
            val read = file.inputStream().use { it.read(header) }
            return read == SQLITE_HEADER.size && header.contentEquals(SQLITE_HEADER)
        }

        /**
         * Upgrades an existing unencrypted SQLite database to SQLCipher in place
         * using sqlcipher_export, preserving all tables, indices, data, and user_version.
         */
        private fun migratePlaintextDatabaseIfNeeded(
            context: Context,
            dbName: String,
            passphrase: ByteArray
        ) {
            val dbFile = context.getDatabasePath(dbName)
            if (!isPlaintextSqliteFile(dbFile)) return

            val tempEncryptedFile = File(dbFile.parentFile, "$dbName.encrypted.tmp")
            if (tempEncryptedFile.exists()) {
                tempEncryptedFile.delete()
            }

            val passphraseStr = String(passphrase, Charsets.US_ASCII)
            val escapedPath = tempEncryptedFile.absolutePath.replace("'", "''")
            val escapedKey = passphraseStr.replace("'", "''")

            val plaintextDb = SQLiteDatabase.openOrCreateDatabase(
                dbFile,
                ByteArray(0),
                null,
                null,
                null
            )
            try {
                // Fold any pending WAL entries into the main file before exporting.
                plaintextDb.rawQuery("PRAGMA wal_checkpoint(FULL);", null).use { it.moveToFirst() }
                val userVersion = plaintextDb.rawQuery("PRAGMA user_version;", null).use { cursor ->
                    if (cursor.moveToFirst()) cursor.getInt(0) else 0
                }
                plaintextDb.execSQL("ATTACH DATABASE '$escapedPath' AS encrypted KEY '$escapedKey';")
                try {
                    plaintextDb.rawQuery("SELECT sqlcipher_export('encrypted');", null).use {
                        it.moveToFirst()
                    }
                    plaintextDb.execSQL("PRAGMA encrypted.user_version = $userVersion;")
                } finally {
                    plaintextDb.execSQL("DETACH DATABASE encrypted;")
                }
            } catch (e: Exception) {
                tempEncryptedFile.delete()
                throw IOException("Failed to migrate existing database to encrypted format", e)
            } finally {
                plaintextDb.close()
            }

            // Remove old plaintext journal/WAL files and atomically swap the encrypted DB in.
            val walFile = File("${dbFile.path}-wal")
            val shmFile = File("${dbFile.path}-shm")
            val journalFile = File("${dbFile.path}-journal")

            if (!tempEncryptedFile.renameTo(dbFile)) {
                tempEncryptedFile.delete()
                throw IOException("Failed to replace plaintext database with encrypted copy")
            }
            walFile.delete()
            shmFile.delete()
            journalFile.delete()
        }
    }
}
