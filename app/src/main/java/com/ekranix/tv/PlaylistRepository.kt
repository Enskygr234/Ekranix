package com.ekranix.tv

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Kanal kaynağını yönetir. Üç tür desteklenir:
 *  - M3U / M3U Plus adresi
 *  - Xtream Codes (sunucu + kullanıcı adı + şifre)
 *  - Cihazdan seçilen M3U dosyası
 * Hepsi önbellekte M3U olarak saklanır ve aynı ayrıştırıcıdan geçer.
 */
class PlaylistRepository(private val context: Context) {

    data class Xtream(val server: String, val user: String, val pass: String, val hls: Boolean)

    private val prefs = context.getSharedPreferences("ekranix", Context.MODE_PRIVATE)
    private val cache = File(context.filesDir, "playlist.m3u")

    val type: String?
        get() = prefs.getString(KEY_TYPE, null)
            ?: prefs.getString(KEY_SOURCE, null)?.let { if (it == LOCAL) TYPE_LOCAL else TYPE_M3U }

    val hasSource: Boolean get() = type != null

    val m3uUrl: String?
        get() = if (type == TYPE_M3U) prefs.getString(KEY_SOURCE, null) else null

    val xtream: Xtream?
        get() {
            val server = prefs.getString(KEY_XT_SERVER, null) ?: return null
            return Xtream(
                server,
                prefs.getString(KEY_XT_USER, "").orEmpty(),
                prefs.getString(KEY_XT_PASS, "").orEmpty(),
                prefs.getBoolean(KEY_XT_HLS, false),
            )
        }

    val favorites: Set<String>
        get() = prefs.getStringSet(KEY_FAVS, emptySet()).orEmpty()

    fun toggleFavorite(url: String) {
        val set = favorites.toMutableSet()
        if (!set.add(url)) set.remove(url)
        prefs.edit().putStringSet(KEY_FAVS, set).apply()
    }

    /** M3U adresi kaydeder; get.php?username=…&password=… ise Xtream olarak tanır. */
    fun setUrl(url: String) {
        val xt = parseXtreamUrl(url.trim())
        if (xt != null) {
            setXtream(xt)
            return
        }
        prefs.edit().putString(KEY_TYPE, TYPE_M3U).putString(KEY_SOURCE, url.trim()).apply()
        cache.delete()
    }

    fun setXtream(x: Xtream) {
        prefs.edit()
            .putString(KEY_TYPE, TYPE_XTREAM)
            .putString(KEY_XT_SERVER, normalizeServer(x.server))
            .putString(KEY_XT_USER, x.user.trim())
            .putString(KEY_XT_PASS, x.pass.trim())
            .putBoolean(KEY_XT_HLS, x.hls)
            .apply()
        cache.delete()
    }

    suspend fun importFromUri(uri: Uri) = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() }
            ?: throw IOException("Dosya okunamadı")
        cache.writeText(text)
        prefs.edit().putString(KEY_TYPE, TYPE_LOCAL).putString(KEY_SOURCE, LOCAL).apply()
    }

    suspend fun load(forceRefresh: Boolean): List<Channel> = withContext(Dispatchers.IO) {
        val text = when (type) {
            null -> return@withContext emptyList()
            TYPE_LOCAL -> cache.readText()
            else -> if (!forceRefresh && cache.exists()) cache.readText() else fetch().also { cache.writeText(it) }
        }
        M3uParser.parse(text)
    }

    private fun fetch(): String = when (type) {
        TYPE_XTREAM -> xtreamToM3u(xtream ?: throw IOException("Xtream bilgileri eksik"))
        else -> download(m3uUrl ?: throw IOException("Liste adresi yok"))
    }

    // ---------- Xtream Codes ----------

    private fun xtreamToM3u(x: Xtream): String {
        val base = "${x.server}/player_api.php?username=${Uri.encode(x.user)}&password=${Uri.encode(x.pass)}"

        val info = runCatching { JSONObject(download(base)) }
            .getOrElse { throw IOException("Sunucu Xtream Codes yanıtı vermedi. Adresi kontrol et.") }
        val user = info.optJSONObject("user_info")
            ?: throw IOException("Sunucu Xtream Codes yanıtı vermedi")
        if (user.optInt("auth", 0) != 1) throw IOException("Kullanıcı adı veya şifre hatalı")
        val status = user.str("status")
        if (status.isNotEmpty() && !status.equals("Active", ignoreCase = true)) {
            throw IOException("Hesap aktif değil ($status)")
        }

        val cats = JSONArray(download("$base&action=get_live_categories"))
        val catNames = HashMap<String, String>()
        for (i in 0 until cats.length()) {
            val c = cats.optJSONObject(i) ?: continue
            catNames[c.str("category_id")] = c.str("category_name")
        }

        val streams = JSONArray(download("$base&action=get_live_streams"))
        val ext = if (x.hls) "m3u8" else "ts"
        val userPath = Uri.encode(x.user)
        val passPath = Uri.encode(x.pass)
        val sb = StringBuilder(streams.length() * 160).append("#EXTM3U\n")
        for (i in 0 until streams.length()) {
            val s = streams.optJSONObject(i) ?: continue
            val id = s.str("stream_id")
            if (id.isEmpty()) continue
            val group = catNames[s.str("category_id")].orEmpty().attr()
            val logo = s.str("stream_icon").attr()
            val name = s.str("name").replace('\n', ' ').trim()
            sb.append("#EXTINF:-1 tvg-logo=\"").append(logo)
                .append("\" group-title=\"").append(group).append("\",").append(name).append('\n')
            sb.append(x.server).append("/live/").append(userPath).append('/').append(passPath)
                .append('/').append(id).append('.').append(ext).append('\n')
        }
        return sb.toString()
    }

    private fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key)

    private fun String.attr() = replace('"', '\'').replace('\n', ' ')

    // ---------- HTTP ----------

    private fun download(address: String): String {
        var url = URL(address)
        repeat(5) {
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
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
                if (code == 401 || code == 403) throw IOException("Erişim reddedildi (HTTP $code)")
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
        const val TYPE_M3U = "m3u"
        const val TYPE_LOCAL = "local"
        const val TYPE_XTREAM = "xtream"
        const val USER_AGENT = "Ekranix/0.2 (Android)"

        private const val KEY_TYPE = "type"
        private const val KEY_SOURCE = "source"
        private const val KEY_FAVS = "favorites"
        private const val KEY_XT_SERVER = "xt_server"
        private const val KEY_XT_USER = "xt_user"
        private const val KEY_XT_PASS = "xt_pass"
        private const val KEY_XT_HLS = "xt_hls"

        fun normalizeServer(raw: String): String {
            var s = raw.trim().trimEnd('/')
            if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) s = "http://$s"
            return s
        }

        /** http://sunucu:8080/get.php?username=a&password=b&type=m3u_plus&output=ts → Xtream */
        fun parseXtreamUrl(url: String): Xtream? {
            val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
            val path = uri.path.orEmpty()
            if (!path.endsWith("get.php") && !path.endsWith("player_api.php")) return null
            val user = uri.getQueryParameter("username") ?: return null
            val pass = uri.getQueryParameter("password") ?: return null
            val scheme = uri.scheme ?: "http"
            val authority = uri.encodedAuthority ?: return null
            val output = uri.getQueryParameter("output").orEmpty().lowercase()
            return Xtream("$scheme://$authority", user, pass, hls = output == "m3u8" || output == "hls")
        }
    }
}
