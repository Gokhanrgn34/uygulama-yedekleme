package com.gokhanrgn.yedekleme.backup

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.gokhanrgn.yedekleme.drive.DriveClient
import com.gokhanrgn.yedekleme.drive.DriveFile

object PhotoBackup {
    private class Photo(val uri: Uri, val name: String, val mime: String, val key: String)

    private fun photos(context: Context): List<Photo> {
        val columns = arrayOf(
            MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.MIME_TYPE, MediaStore.Images.Media.SIZE
        )
        return context.queryJson(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, columns).map { o ->
            val name = o.optString(MediaStore.Images.Media.DISPLAY_NAME, "foto.jpg")
            Photo(
                ContentUris.withAppendedId(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, o.getLong(MediaStore.Images.Media._ID)
                ),
                name,
                o.optString(MediaStore.Images.Media.MIME_TYPE, "image/jpeg"),
                fingerprint(name, o.optLong(MediaStore.Images.Media.SIZE))
            )
        }
    }

    // appProperties değeri en fazla ~120 bayt olabildiği için özet kullanılır.
    private fun fingerprint(name: String, size: Long) =
        java.security.MessageDigest.getInstance("SHA-256").digest("$name|$size".toByteArray())
            .joinToString("") { "%02x".format(it) }.take(40)

    /** Yalnızca Drive'da olmayan fotoğrafları yükler. (yüklenen adet, bayt, hata adedi) */
    suspend fun backup(
        context: Context,
        drive: DriveClient,
        folderId: String,
        progress: suspend (Int, Int) -> Unit
    ): Triple<Int, Long, Int> {
        val done = drive.list(folderId).mapNotNull { it.properties["key"] }.toHashSet()
        val pending = photos(context).filter { done.add(it.key) }
        val withLocation = context.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        var count = 0
        var bytes = 0L
        var failed = 0
        pending.forEachIndexed { index, p ->
            progress(index + 1, pending.size)
            try {
                val uri = if (withLocation) MediaStore.setRequireOriginal(p.uri) else p.uri
                val length = context.contentResolver.openAssetFileDescriptor(uri, "r")!!.use { it.length }
                check(length >= 0)
                drive.upload(p.name, folderId, p.mime, length, mapOf("key" to p.key)) {
                    context.contentResolver.openInputStream(uri)!!
                }
                count++
                bytes += length
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                failed++
            }
        }
        return Triple(count, bytes, failed)
    }

    suspend fun restore(
        context: Context,
        drive: DriveClient,
        files: List<DriveFile>,
        progress: suspend (Int, Int) -> Unit
    ): Int {
        val existing = photos(context).map { it.key }.toHashSet()
        val pending = files.filter { it.properties["key"] !in existing }
        var added = 0
        pending.forEachIndexed { index, file ->
            progress(index + 1, pending.size)
            val ext = file.name.substringAfterLast('.', "jpg").lowercase()
            val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "image/jpeg"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/GeriYuklenen")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Fotoğraf oluşturulamadı: ${file.name}")
            try {
                context.contentResolver.openOutputStream(uri)!!.use { drive.download(file.id, it) }
                context.contentResolver.update(
                    uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null
                )
                added++
            } catch (e: Exception) {
                context.contentResolver.delete(uri, null, null)
                throw e
            }
        }
        return added
    }
}
