package com.ww.panghu

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem as ExoItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView

@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {
    private var player: ExoPlayer? = null
    private lateinit var api: Api
    private lateinit var id: String
    private var mode = "direct"
    private var triedHls = false
    private var resumeAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        setContentView(R.layout.activity_player)
        api = Api.get(this)
        id = intent.getStringExtra(EXTRA_ID) ?: run { finish(); return }
        val forced = intent.getStringExtra(EXTRA_MODE)
        mode = forced ?: if (api.store.playMode == "hls") "hls" else "direct"
        triedHls = mode == "hls" || api.store.playMode == "direct"
        resumeAt = savedInstanceState?.getLong("pos") ?: 0L
        findViewById<TextView>(R.id.playerTitle).text = intent.getStringExtra(EXTRA_TITLE) ?: ""
        hideBars()
    }

    private fun hideBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun build() {
        val pv = findViewById<PlayerView>(R.id.playerView)
        val msg = findViewById<TextView>(R.id.playerMsg)
        val ds = OkHttpDataSource.Factory(api.http)
        val p = ExoPlayer.Builder(this).setMediaSourceFactory(DefaultMediaSourceFactory(ds))
            .setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000).build()
        player = p
        pv.player = p
        pv.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v ->
            findViewById<View>(R.id.playerTitle).visibility = v
            if (v != View.VISIBLE) hideBars()
        })
        p.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                if (!triedHls) {
                    triedHls = true; mode = "hls"
                    msg.visibility = View.VISIBLE; msg.text = "原画播放失败，切换到兼容模式…"
                    val pos = p.currentPosition
                    p.setMediaItem(item(), pos); p.prepare(); p.play()
                } else {
                    msg.visibility = View.VISIBLE
                    msg.text = "播放失败：${error.errorCodeName}\n${error.cause?.message ?: ""}"
                }
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) msg.visibility = View.GONE
            }
        })
        p.setMediaItem(item(), resumeAt)
        p.prepare()
        p.playWhenReady = true
    }

    private fun item(): ExoItem {
        val b = ExoItem.Builder()
        if (mode == "hls") b.setUri(api.hlsUrl(id)).setMimeType(MimeTypes.APPLICATION_M3U8)
        else b.setUri(api.directStreamUrl(id))
        return b.build()
    }

    override fun onStart() { super.onStart(); if (player == null) build() }
    override fun onStop() {
        super.onStop()
        player?.let { resumeAt = it.currentPosition; it.release() }
        player = null
    }
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putLong("pos", player?.currentPosition ?: resumeAt) }

    companion object {
        const val EXTRA_ID = "id"; const val EXTRA_TITLE = "title"; const val EXTRA_MODE = "mode"
        fun start(ctx: Context, id: String, title: String, mode: String? = null) {
            ctx.startActivity(Intent(ctx, PlayerActivity::class.java).putExtra(EXTRA_ID, id).putExtra(EXTRA_TITLE, title).apply { if (mode != null) putExtra(EXTRA_MODE, mode) })
        }
    }
}
