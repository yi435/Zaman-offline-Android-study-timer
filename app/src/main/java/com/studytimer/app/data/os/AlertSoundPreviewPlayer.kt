package com.studytimer.app.data.os

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.studytimer.app.domain.model.AlertChannelResolver
import com.studytimer.app.domain.model.CompletionSound

/**
 * Plays short, bounded audible previews for built-in completion sounds and user-imported local
 * sounds. The same player handles foreground timer cues using notification audio attributes.
 * It stops prior playback before starting a new clip and auto-stops
 * after [MAX_PREVIEW_DURATION_MS] so long audio clips never keep looping.
 */
class AlertSoundPreviewPlayer(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var ringtone: Ringtone? = null
    private val autoStopRunnable = Runnable { stop() }

    fun playPreview(
        sound: CompletionSound,
        customSoundFileName: String? = null,
        onError: (String) -> Unit = {},
    ) = play(sound, customSoundFileName, AudioAttributes.USAGE_MEDIA, onError)

    fun playStudyAudio(trackId: String, volume: Float, onError: (String) -> Unit) {
        stop()
        val track = StudyAudioStorage.trackFile(appContext, trackId)
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        playWithMediaPlayer(
            audioAttributes = attributes,
            configureDataSource = {
                it.setDataSource(track.absolutePath)
                it.setVolume(volume, volume)
            },
            onError = onError,
        )
    }

    fun playTimerCue(sound: CompletionSound, customSoundFileName: String?) =
        play(sound, customSoundFileName, AudioAttributes.USAGE_NOTIFICATION) { message ->
            Log.w("ZamanTimerCue", message)
        }

    private fun play(
        sound: CompletionSound,
        customSoundFileName: String?,
        usage: Int,
        onError: (String) -> Unit,
    ) {
        stop()
        if (sound == CompletionSound.SILENT) return

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(usage)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        when (sound) {
            CompletionSound.SYSTEM_DEFAULT -> {
                val defaultUri = RingtoneManager.getActualDefaultRingtoneUri(appContext, RingtoneManager.TYPE_NOTIFICATION)
                if (defaultUri == null) {
                    onError("No system default notification sound is configured.")
                    return
                }
                val r = runCatching { RingtoneManager.getRingtone(appContext, defaultUri) }.getOrNull()
                if (r == null) {
                    onError("Unable to preview the system notification sound.")
                    return
                }
                runCatching {
                    r.audioAttributes = audioAttributes
                    ringtone = r
                    r.play()
                    if (r.isPlaying) {
                        mainHandler.postDelayed(autoStopRunnable, MAX_PREVIEW_DURATION_MS)
                    } else {
                        stop()
                        onError("The phone did not play its default notification sound.")
                    }
                }.onFailure {
                    stop()
                    onError("Unable to play system sound preview.")
                }
            }

            CompletionSound.GENTLE_CHIME, CompletionSound.SOFT_BELL -> {
                val uriStr = AlertChannelResolver.bundledSoundUriString(appContext.packageName, sound)
                if (uriStr == null) {
                    onError("Sound resource unavailable.")
                    return
                }
                playWithMediaPlayer(
                    audioAttributes = audioAttributes,
                    configureDataSource = { it.setDataSource(appContext, Uri.parse(uriStr)) },
                    onError = onError,
                )
            }

            CompletionSound.CUSTOM -> {
                val file = CustomSoundStorage.soundFile(appContext, customSoundFileName)
                if (file == null) {
                    onError("No imported sound file available to preview.")
                    return
                }
                playWithMediaPlayer(
                    audioAttributes = audioAttributes,
                    configureDataSource = { it.setDataSource(file.absolutePath) },
                    onError = onError,
                )
            }

            CompletionSound.SILENT -> Unit
        }
    }

    private fun playWithMediaPlayer(
        audioAttributes: AudioAttributes,
        configureDataSource: (MediaPlayer) -> Unit,
        onError: (String) -> Unit,
    ) {
        val player = MediaPlayer()
        try {
            player.setAudioAttributes(audioAttributes)
            configureDataSource(player)
            player.setOnCompletionListener { if (mediaPlayer === it) stop() }
            player.setOnPreparedListener {
                if (mediaPlayer === it) {
                    runCatching {
                        it.start()
                        mainHandler.postDelayed(autoStopRunnable, MAX_PREVIEW_DURATION_MS)
                    }.onFailure {
                        stop()
                        onError("Unable to play this sound.")
                    }
                }
            }
            player.setOnErrorListener { failedPlayer, _, _ ->
                if (mediaPlayer === failedPlayer) {
                    stop()
                    onError("Unable to play this sound.")
                }
                true
            }
            mediaPlayer = player
            player.prepareAsync()
        } catch (_: Exception) {
            if (mediaPlayer === player) stop() else runCatching { player.release() }
            onError("Unable to open this sound.")
        }
    }

    fun stop() {
        mainHandler.removeCallbacks(autoStopRunnable)
        ringtone?.let { r ->
            runCatching { r.stop() }
        }
        ringtone = null
        mediaPlayer?.let { mp ->
            runCatching { mp.release() }
        }
        mediaPlayer = null
    }

    companion object {
        private const val MAX_PREVIEW_DURATION_MS = 4_000L
    }
}
