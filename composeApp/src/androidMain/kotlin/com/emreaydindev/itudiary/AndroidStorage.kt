@file:Suppress("DEPRECATION") // security-crypto is deprecated without a successor; it still wraps the Keystore correctly.

package com.emreaydindev.itudiary

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.provider.OpenableColumns
import android.util.AtomicFile
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.emreaydindev.itudiary.data.DocumentAccess
import com.emreaydindev.itudiary.data.FileStore
import com.emreaydindev.itudiary.data.PickedDocument
import com.emreaydindev.itudiary.data.SecretStore
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AndroidFiles(context: Context) : FileStore {
    private val root = File(context.filesDir, "data")

    fun file(path: String) = File(root, path)

    override suspend fun read(path: String): ByteArray? = withContext(Dispatchers.IO) {
        // AtomicFile falls back to the last complete version after an interrupted write.
        val atomic = AtomicFile(file(path))
        if (atomic.baseFile.exists() || File(atomic.baseFile.path + ".bak").exists()) atomic.readFully() else null
    }

    override suspend fun write(path: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val target = file(path)
        target.parentFile?.mkdirs()
        val atomic = AtomicFile(target)
        val stream = atomic.startWrite()
        try {
            stream.write(bytes)
            atomic.finishWrite(stream)
        } catch (e: Exception) {
            atomic.failWrite(stream)
            throw e
        }
    }

    override suspend fun delete(path: String) {
        withContext(Dispatchers.IO) { AtomicFile(file(path)).delete() }
    }
}

/** Preferences encrypted with a key held in the Android Keystore. */
class AndroidSecrets(private val context: Context) : SecretStore {
    private val prefs: SharedPreferences by lazy {
        try {
            open()
        } catch (_: Exception) {
            // The Keystore key is gone (phone reset, moved data), so the file can't be read by anyone.
            context.deleteSharedPreferences(NAME)
            open()
        }
    }

    private fun open() = EncryptedSharedPreferences.create(
        context,
        NAME,
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    override fun get(key: String): String? = prefs.getString(key, null)

    override fun set(key: String, value: String?) {
        prefs.edit().apply { if (value == null) remove(key) else putString(key, value) }.commit()
    }

    private companion object {
        const val NAME = "secrets"
    }
}

class AndroidDocuments(private val context: Context, private val files: AndroidFiles) : DocumentAccess {

    override suspend fun pick(): PickedDocument? {
        val uri = MainActivity.open?.pickDocument() ?: return null
        return withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            bytes?.let { PickedDocument(name ?: uri.lastPathSegment ?: "file", it) }
        }
    }

    override fun open(path: String): Boolean {
        val file = files.file(path)
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(FileProvider.getUriForFile(context, "${context.packageName}.files", file), type)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    override suspend fun pdfText(path: String): String? = withContext(Dispatchers.IO) {
        PDFBoxResourceLoader.init(context)
        PDDocument.load(files.file(path)).use { PDFTextStripper().getText(it) }
    }
}
