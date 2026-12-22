package com.doodleflow.core.common.file

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/** Short-lived files handed to or received from other apps: camera shots and shared pictures. */
object ExchangeFiles {
    /** An empty slot for a file called [name]. Each [purpose] keeps only its latest file. */
    fun create(context: Context, purpose: String, name: String): File {
        val directory = File(context.cacheDir, "exchange/$purpose")
        directory.deleteRecursively()
        directory.mkdirs()
        return File(directory, name)
    }

    fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
}
