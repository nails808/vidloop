package com.loopvid.tv

import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.app.Activity
import android.view.KeyEvent
import android.view.View
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

class MainActivity : Activity() {
    private var player: ExoPlayer? = null
    private var playerView: PlayerView? = null
    private var isForeground = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility = IMMERSIVE_FLAGS

        val view = PlayerView(this).apply {
            useController = false
            isFocusable = false
            isFocusableInTouchMode = false
            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
        }
        playerView = view
        setContentView(view)
        initialisePlayer()
    }

    override fun onResume() {
        super.onResume()
        isForeground = true
        window.decorView.systemUiVisibility = IMMERSIVE_FLAGS
        val activePlayer = player
        if (activePlayer == null) {
            initialisePlayer()
        } else {
            if (activePlayer.playbackState == Player.STATE_ENDED) {
                activePlayer.seekToDefaultPosition()
            }
            activePlayer.play()
        }
    }

    override fun onPause() {
        isForeground = false
        player?.playWhenReady = false
        super.onPause()
    }

    override fun onDestroy() {
        playerView?.player = null
        player?.release()
        player = null
        playerView = null
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            window.decorView.systemUiVisibility = IMMERSIVE_FLAGS
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            val activePlayer = player
            if (activePlayer != null &&
                (activePlayer.playbackState == Player.STATE_IDLE ||
                    activePlayer.playbackState == Player.STATE_ENDED ||
                    !activePlayer.isPlaying)
            ) {
                if (activePlayer.playbackState == Player.STATE_ENDED) {
                    activePlayer.seekToDefaultPosition()
                }
                activePlayer.play()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun initialisePlayer() {
        if (player != null) return

        val resourceId = resources.getIdentifier("video", "raw", packageName)
        if (resourceId == 0) {
            Log.e(TAG, "Bundled video missing. Add app/src/main/res/raw/video.mp4 and rebuild.")
            return
        }

        val newPlayer = ExoPlayer.Builder(this).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED && isForeground) {
                        Log.i(TAG, "Playback ended in foreground; restarting video.")
                        seekToDefaultPosition()
                        play()
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    Log.e(TAG, "Bundled video playback failed.", error)
                }
            })
            setMediaItem(MediaItem.fromUri(Uri.parse("android.resource://$packageName/$resourceId")))
            prepare()
            playWhenReady = true
        }
        player = newPlayer
        playerView?.player = newPlayer
    }

    private companion object {
        const val TAG = "Loopvid"
        const val IMMERSIVE_FLAGS =
            (View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
    }
}
