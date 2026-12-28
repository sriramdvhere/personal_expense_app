package com.personal.expensemanager.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val FILENAME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")

fun generateExportFileName(): String {
    val timestamp = LocalDateTime.now().format(FILENAME_FORMATTER)
    return "expenses_$timestamp.csv"
}

fun writeCsvToUri(context: Context, uri: Uri, content: String): Boolean {
    val outputStream = context.contentResolver.openOutputStream(uri, "wt") ?: return false
    outputStream.use { stream ->
        stream.write(content.toByteArray(Charsets.UTF_8))
    }
    return true
}

fun buildShareChooserIntent(uri: Uri): Intent {
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/csv"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return Intent.createChooser(shareIntent, "Share exported CSV")
}
