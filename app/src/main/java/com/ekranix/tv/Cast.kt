package com.ekranix.tv

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.view.View
import androidx.mediarouter.app.MediaRouteButton
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastButtonFactory
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider

/** Google Cast ayarları: yayını Google'ın hazır oynatıcısıyla (Default Media Receiver) açar. */
class CastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions =
        CastOptions.Builder()
            .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
            .setStopReceiverApplicationWhenEndingSession(true)
            .build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}

object Cast {

    /**
     * Cast kullanılabiliyorsa CastContext döner. Android TV'de (zaten ekran o) ya da
     * Google Play Hizmetleri olmayan cihazlarda null döner, uygulama çökmeden devam eder.
     */
    fun context(ctx: Context): CastContext? {
        if (ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)) return null
        return try {
            @Suppress("DEPRECATION")
            CastContext.getSharedInstance(ctx)
        } catch (t: Throwable) {
            null
        }
    }

    /** Yayın düğmesini bağlar; Cast yoksa gizler. Ağda cihaz yoksa düğme kendiliğinden gizlenir. */
    fun setUpButton(ctx: Context, button: MediaRouteButton) {
        if (context(ctx) == null) {
            button.visibility = View.GONE
            return
        }
        CastButtonFactory.setUpMediaRouteButton(ctx.applicationContext, button)
    }

    /** Kanalı Chromecast'in anlayacağı MediaItem'a çevirir (MIME türü zorunlu). */
    fun mediaItem(ch: Channel): MediaItem {
        val url = castUrl(ch.url)
        val path = Uri.parse(url).path.orEmpty().lowercase()
        val mime = when {
            path.endsWith(".m3u8") || url.contains(".m3u8", ignoreCase = true) -> MimeTypes.APPLICATION_M3U8
            path.endsWith(".mpd") -> MimeTypes.APPLICATION_MPD
            path.endsWith(".mp4") || path.endsWith(".m4v") -> MimeTypes.VIDEO_MP4
            path.endsWith(".webm") -> MimeTypes.VIDEO_WEBM
            path.endsWith(".mkv") -> MimeTypes.VIDEO_MATROSKA
            path.endsWith(".ts") -> MimeTypes.VIDEO_MP2T
            else -> MimeTypes.APPLICATION_M3U8 // uzantısız canlı yayınlar çoğunlukla HLS
        }
        val meta = MediaMetadata.Builder()
            .setTitle(ch.name)
            .setSubtitle(ch.group)
            .apply { if (ch.logo.isNotBlank()) setArtworkUri(Uri.parse(ch.logo)) }
            .build()
        return MediaItem.Builder()
            .setUri(url)
            .setMimeType(mime)
            .setMediaMetadata(meta)
            .build()
    }

    /**
     * Chromecast ham MPEG-TS canlı yayınını açamaz. Xtream canlı adreslerinde (/live/…/123.ts)
     * sunucu aynı kanalı HLS olarak da verdiği için uzantıyı .m3u8 yapıyoruz.
     */
    private fun castUrl(url: String): String {
        val uri = Uri.parse(url)
        val path = uri.path.orEmpty()
        if (!path.contains("/live/") || !path.endsWith(".ts", ignoreCase = true)) return url
        return uri.buildUpon().path(path.dropLast(3) + ".m3u8").build().toString()
    }
}
