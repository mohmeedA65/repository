package com.example.importing

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.ui.i18n.AppLocalization
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Builds an Excel file off the main thread and opens the share sheet for it. */
suspend fun shareExcelFile(context: Context, namePrefix: String, build: () -> ByteArray): Boolean = try {
    val uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        // Clients' details shouldn't pile up in the cache.
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val file = File(dir, "${namePrefix}_$stamp.xlsx")
        file.writeBytes(build())
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(
        Intent.createChooser(send, AppLocalization.tr("حفظ أو إرسال ملف Excel", "Save or send the Excel file"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
    true
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    false
}
