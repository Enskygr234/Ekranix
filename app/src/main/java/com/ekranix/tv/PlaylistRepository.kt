package com.ekranix.tv

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class PlaylistRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("ekranix", Context.MODE_PRIVATE)
    private val cache = File(context.filesDir, "playlist.m3u")

    /** Liste adresi; dosyadan içe aktarıldıysa [LOCAL]. */
    var source: String?
        get() = prefs.getString(KEY_SOURCE, null)
        private set(value) = prefs.edit().putString(KEY_SOURCE, value).apply()

    val hasSource: Boolean get() = !source.isNullOrBlank()

    val favorites: Set<String>
        get() = prefs.getStringSet(KEY_FAVS, emptySet()).orEmpty()

    fun toggleFavorite(url: String) {
        val set = favorites.toMutableSet()
        if (!set.add(url)) set.remove(url)
        prefs.edit().putStringSet(KEY_FAVS, set).apply()
    }

    fun setUrl(url: String) {
        source = url.trim()
        cache.delete()
    }

    suspend fun importFromUri(uri: Uri) = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() }
            ?: throw IOException("Dosya okunamadı")
        cache.writeText(text)
        source = LOCAL
    }

    suspend fun load(forceRefresh: Boolean): List<Channel> = withContext(Dispatchers.IO) {
        val src = source ?: return@withContext emptyList()
        val text = if (src == LOCAL || (!forceRefresh && cache.exists())) {
            cache.readText()
        } else {
            download(src).also { cache.writeText(it) }
        }
        M3uParser.parse(text)
    }

    private fun download(address: String): String {
        var url = URL(address)
        repeat(5) {
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    // http <-> https yönlendirmelerini elle takip et
                    url = URL(url, conn.getHeaderField("Location") ?: throw IOException("Yönlendirme hatası"))
                    return@repeat
                }
                if (code !in 200..299) throw IOException("Sunucu hatası: HTTP $code")
                return conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
        throw IOException("Çok fazla yönlendirme")
    }

    companion object {
        const val LOCAL = "local"
        const val USER_AGENT = "Ekranix/0.1 (Android)"
        private const val KEY_SOURCE = "source"
        private const val KEY_FAVS = "favorites"
    }
}
