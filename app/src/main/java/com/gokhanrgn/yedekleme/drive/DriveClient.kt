package com.gokhanrgn.yedekleme.drive

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class DriveFile(val id: String, val name: String, val size: Long, val properties: Map<String, String>)

/** Drive REST v3 için küçük bir istemci. Çağrılar IO iş parçacığında yapılmalıdır. */
class DriveClient(private val context: Context) {
    private var token: String? = null

    private suspend fun open(url: String, method: String): HttpURLConnection {
        val t = token ?: DriveAuth.token(context).also { token = it }
        return (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 30_000
            readTimeout = 120_000
            setRequestProperty("Authorization", "Bearer $t")
        }
    }

    /** 401 alınırsa jetonu yenileyip bir kez daha dener. */
    private suspend fun <T> request(
        url: String,
        method: String,
        prepare: (HttpURLConnection) -> Unit = {},
        read: (HttpURLConnection) -> T
    ): T {
        repeat(2) { attempt ->
            val c = open(url, method)
            try {
                prepare(c)
                val code = c.responseCode
                if (code == 401 && attempt == 0) {
                    token?.let { DriveAuth.invalidate(context, it) }
                    token = null
                } else if (code !in 200..299) {
                    val body = c.errorStream?.bufferedReader()?.readText().orEmpty()
                    throw IOException("Drive hatası $code: ${body.take(200)}")
                } else {
                    return read(c)
                }
            } finally {
                c.disconnect()
            }
        }
        throw IOException("Drive yetkilendirmesi başarısız.")
    }

    private fun writeJson(c: HttpURLConnection, json: JSONObject) {
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        c.outputStream.use { it.write(json.toString().toByteArray()) }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun quote(s: String) = s.replace("\\", "\\\\").replace("'", "\\'")

    suspend fun list(parentId: String? = null, name: String? = null): List<DriveFile> {
        val q = buildList {
            add("trashed = false")
            parentId?.let { add("'${quote(it)}' in parents") }
            name?.let { add("name = '${quote(it)}'") }
        }.joinToString(" and ")
        val out = mutableListOf<DriveFile>()
        var page: String? = null
        do {
            val url = "$API/files?q=${enc(q)}&pageSize=1000&spaces=drive" +
                "&fields=${enc("nextPageToken,files(id,name,size,appProperties)")}" +
                (page?.let { "&pageToken=${enc(it)}" } ?: "")
            val json = request(url, "GET") { JSONObject(it.inputStream.bufferedReader().readText()) }
            val files = json.optJSONArray("files") ?: JSONArray()
            for (i in 0 until files.length()) {
                val f = files.getJSONObject(i)
                val p = f.optJSONObject("appProperties")
                val props = mutableMapOf<String, String>()
                p?.keys()?.forEach { props[it] = p.getString(it) }
                out.add(DriveFile(f.getString("id"), f.getString("name"), f.optLong("size"), props))
            }
            page = json.optString("nextPageToken").ifEmpty { null }
        } while (page != null)
        return out
    }

    suspend fun folder(name: String, parentId: String? = null): String {
        list(parentId ?: "root", name).firstOrNull()?.let { return it.id }
        return createFolder(name, parentId)
    }

    suspend fun createFolder(name: String, parentId: String?): String {
        val meta = JSONObject().put("name", name).put("mimeType", "application/vnd.google-apps.folder")
        parentId?.let { meta.put("parents", JSONArray().put(it)) }
        return request("$API/files?fields=id", "POST", { writeJson(it, meta) }) {
            JSONObject(it.inputStream.bufferedReader().readText()).getString("id")
        }
    }

    /** Büyük dosyaları belleğe almadan yükler (resumable oturum). */
    suspend fun upload(
        name: String,
        parentId: String,
        mime: String,
        length: Long,
        properties: Map<String, String> = emptyMap(),
        source: () -> InputStream
    ) {
        val meta = JSONObject().put("name", name).put("parents", JSONArray().put(parentId))
        if (properties.isNotEmpty()) meta.put("appProperties", JSONObject(properties))
        val session = request(
            "$UPLOAD/files?uploadType=resumable", "POST",
            { c ->
                c.setRequestProperty("X-Upload-Content-Type", mime)
                c.setRequestProperty("X-Upload-Content-Length", length.toString())
                writeJson(c, meta)
            }
        ) { it.getHeaderField("Location") ?: throw IOException("Yükleme oturumu açılamadı.") }

        request(session, "PUT", { c ->
            c.doOutput = true
            c.setRequestProperty("Content-Type", mime)
            c.setFixedLengthStreamingMode(length)
            c.outputStream.use { out -> source().use { it.copyTo(out, 64 * 1024) } }
        }) { }
    }

    suspend fun download(fileId: String, target: OutputStream) {
        request("$API/files/$fileId?alt=media", "GET") { c -> c.inputStream.use { it.copyTo(target, 64 * 1024) } }
    }

    suspend fun delete(fileId: String) {
        request("$API/files/$fileId", "DELETE") { }
    }

    private companion object {
        const val API = "https://www.googleapis.com/drive/v3"
        const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
    }
}
