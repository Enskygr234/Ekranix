package com.ekranix.tv

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.ekranix.tv.databinding.ActivityPlayerBinding
import com.google.android.gms.cast.framework.CastContext

@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {

    private lateinit var b: ActivityPlayerBinding
    private var player: ExoPlayer? = null
    private var triedHls = false

    // Chromecast: oturum açıkken yayın TV'de oynar, telefondaki oynatıcı durur
    private var castContext: CastContext? = null
    private var castPlayer: CastPlayer? = null
    private val casting get() = castPlayer?.isCastSessionAvailable == true

    private val sessionListener = object : SessionAvailabilityListener {
        override fun onCastSessionAvailable() {
            ChannelStore.current?.let(::castChannel)
        }

        override fun onCastSessionUnavailable() {
            b.castInfo.isVisible = false
            b.playerView.player = player
            playCurrent()
        }
    }

    private val castListener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            val ch = ChannelStore.current ?: return
            b.error.text = getString(R.string.cast_error, ch.name)
            b.error.isVisible = true
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_READY) b.error.isVisible = false
        }
    }

    private val hideOverlay = Runnable { b.overlay.animate().alpha(0f).setDuration(400).start() }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_READY) b.error.isVisible = false
        }

        override fun onPlayerError(error: PlaybackException) {
            val ch = ChannelStore.current ?: return
            // Uzantısız adreslerde biçim tahmin edilemezse bir de HLS olarak dene
            if (!triedHls && !ch.url.contains(".m3u8", ignoreCase = true)) {
                triedHls = true
                prepare(ch, forceHls = true)
            } else {
                b.error.text = getString(R.string.error_play, ch.name, error.errorCodeName)
                b.error.isVisible = true
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(b.root)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        castContext = Cast.context(this)
        Cast.setUpButton(this, b.castButton)
    }

    override fun onStart() {
        super.onStart()
        player = ExoPlayer.Builder(this).build().also {
            it.addListener(listener)
            it.playWhenReady = true
            b.playerView.player = it
        }
        castPlayer = castContext?.let { ctx ->
            CastPlayer(ctx).also {
                it.addListener(castListener)
                it.setSessionAvailabilityListener(sessionListener)
            }
        }
        playCurrent()
    }

    override fun onStop() {
        super.onStop()
        b.overlay.removeCallbacks(hideOverlay)
        b.playerView.player = null
        player?.release()
        player = null
        // Cast oyuncusunu bırakmak TV'deki yayını durdurmaz; uygulama kapansa da TV oynamaya devam eder
        castPlayer?.let {
            it.setSessionAvailabilityListener(null)
            it.removeListener(castListener)
            it.release()
        }
        castPlayer = null
    }

    private fun playCurrent() {
        val ch = ChannelStore.current ?: run { finish(); return }
        triedHls = false
        if (casting) castChannel(ch) else prepare(ch, forceHls = false)
    }

    private fun castChannel(ch: Channel) {
        val cp = castPlayer ?: return
        player?.stop()
        b.playerView.player = cp
        b.error.isVisible = false
        val device = castContext?.sessionManager?.currentCastSession?.castDevice?.friendlyName
        b.castInfo.text = getString(R.string.casting_to, device ?: getString(R.string.cast_tv))
        b.castInfo.isVisible = true
        cp.setMediaItem(Cast.mediaItem(ch))
        cp.prepare()
        cp.playWhenReady = true
        showOverlay(ch)
    }

    private fun prepare(ch: Channel, forceHls: Boolean) {
        val p = player ?: return
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(ch.userAgent ?: PlaylistRepository.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        ch.referrer?.let { http.setDefaultRequestProperties(mapOf("Referer" to it)) }

        val item = MediaItem.Builder()
            .setUri(ch.url)
            .apply { if (forceHls) setMimeType(MimeTypes.APPLICATION_M3U8) }
            .build()
        val source = DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http))
            .createMediaSource(item)

        b.error.isVisible = false
        p.setMediaSource(source)
        p.prepare()
        showOverlay(ch)
    }

    private fun showOverlay(ch: Channel) {
        val pos = ChannelStore.index + 1
        val total = ChannelStore.channels.size
        b.overlayNumber.text = getString(R.string.channel_position, pos, total)
        b.overlayName.text = ch.name
        b.overlay.removeCallbacks(hideOverlay)
        b.overlay.animate().cancel()
        b.overlay.alpha = 1f
        b.overlay.postDelayed(hideOverlay, 3500)
    }

    private fun zap(delta: Int) {
        if (ChannelStore.channels.size < 2) return
        ChannelStore.move(delta)
        playCurrent()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_CHANNEL_UP -> { zap(+1); return true }
                KeyEvent.KEYCODE_CHANNEL_DOWN -> { zap(-1); return true }
                KeyEvent.KEYCODE_DPAD_UP -> if (!b.playerView.isControllerFullyVisible) { zap(-1); return true }
                KeyEvent.KEYCODE_DPAD_DOWN -> if (!b.playerView.isControllerFullyVisible) { zap(+1); return true }
            }
        }
        return super.dispatchKeyEvent(event)
    }
}
