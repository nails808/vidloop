package com.loopvid.tv

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.app.Activity
import android.view.KeyEvent
import android.view.View
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.loopvid.tv.updater.AppUpdater

class MainActivity : Activity() {
    private var player: ExoPlayer? = null
    private var playerView: PlayerView? = null
    private var appUpdater: AppUpdater? = null
    private var isForeground = false
    private var lastWatchdogPosition = -1L
    private var stalledTicks = 0
    private var errorRestartCount = 0
    private val modeToggleTracker = DigitSequenceTracker()
    private val watchdogHandler = Handler(Looper.getMainLooper())
    private val delayedErrorRestart = Runnable { restartPlayback() }
    private val playbackWatchdog = object : Runnable {
        override fun run() {
            checkForStalledPlayback()
            if (isForeground) watchdogHandler.postDelayed(this, WATCHDOG_INTERVAL_MS)
        }
    }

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
        appUpdater = AppUpdater(this).also { it.checkForUpdate() }
    }

    override fun onResume() {
        super.onResume()
        isForeground = true
        window.decorView.systemUiVisibility = IMMERSIVE_FLAGS
        watchdogHandler.removeCallbacks(playbackWatchdog)
        watchdogHandler.post(playbackWatchdog)
        val activePlayer = player
        if (activePlayer == null) {
            initialisePlayer()
        } else if (activePlayer.playbackState == Player.STATE_ENDED) {
            restartPlayback()
        } else {
            activePlayer.play()
        }
    }

    override fun onPause() {
        isForeground = false
        watchdogHandler.removeCallbacks(playbackWatchdog)
        watchdogHandler.removeCallbacks(delayedErrorRestart)
        player?.playWhenReady = false
        super.onPause()
    }

    override fun onDestroy() {
        appUpdater?.close()
        appUpdater = null
        watchdogHandler.removeCallbacksAndMessages(null)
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

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val digit = digitForKeyCode(event.keyCode)
            if (digit != null && modeToggleTracker.onDigit(digit, SystemClock.uptimeMillis())) {
                startActivity(Intent(this, AltModeActivity::class.java))
                return true
            }
        }
        return super.dispatchKeyEvent(event)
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
                    restartPlayback()
                } else {
                    activePlayer.play()
                }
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
            // Restart with prepare() so the raw data source and decoder are reset at each loop.
            repeatMode = Player.REPEAT_MODE_OFF
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    Log.i(
                        TAG,
                        "Playback state=$playbackState position=$currentPosition duration=$duration " +
                            "playWhenReady=$playWhenReady isPlaying=$isPlaying",
                    )
                    if (playbackState == Player.STATE_ENDED && isForeground) restartPlayback()
                }

                override fun onIsPlayingChanged(playing: Boolean) {
                    if (playing) errorRestartCount = 0
                }

                override fun onPlayerError(error: PlaybackException) {
                    Log.e(TAG, "Bundled video playback failed.", error)
                    if (isForeground && errorRestartCount < MAX_ERROR_RESTARTS) {
                        errorRestartCount++
                        watchdogHandler.removeCallbacks(delayedErrorRestart)
                        watchdogHandler.postDelayed(delayedErrorRestart, ERROR_RESTART_DELAY_MS)
                    }
                }
            })
            setMediaItem(MediaItem.fromUri(Uri.parse("android.resource://$packageName/$resourceId")))
            prepare()
            playWhenReady = true
        }
        player = newPlayer
        playerView?.player = newPlayer
    }

    private fun restartPlayback() {
        val activePlayer = player
        if (!isForeground || activePlayer == null) return
        Log.i(TAG, "Restarting video from the beginning.")
        watchdogHandler.removeCallbacks(delayedErrorRestart)
        stalledTicks = 0
        lastWatchdogPosition = -1L
        activePlayer.stop()
        activePlayer.seekToDefaultPosition()
        activePlayer.prepare()
        activePlayer.playWhenReady = true
    }

    private fun checkForStalledPlayback() {
        val activePlayer = player
        if (activePlayer != null &&
            activePlayer.playWhenReady &&
            activePlayer.playbackState == Player.STATE_READY &&
            !activePlayer.isPlaying
        ) {
            val position = activePlayer.currentPosition
            stalledTicks = if (position == lastWatchdogPosition) stalledTicks + 1 else 0
            lastWatchdogPosition = position
            if (stalledTicks >= MAX_STALLED_TICKS) {
                Log.w(TAG, "Playback stalled at $position ms; restarting video.")
                restartPlayback()
            }
        } else {
            stalledTicks = 0
            lastWatchdogPosition = activePlayer?.currentPosition ?: -1L
        }
    }

    private companion object {
        const val TAG = "Loopvid"
        const val WATCHDOG_INTERVAL_MS = 1_000L
        const val MAX_STALLED_TICKS = 3
        const val ERROR_RESTART_DELAY_MS = 1_500L
        const val MAX_ERROR_RESTARTS = 3
        const val IMMERSIVE_FLAGS =
            (View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
    }
}
