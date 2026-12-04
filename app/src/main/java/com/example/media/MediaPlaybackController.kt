package com.example.media

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.data.model.MediaSourceType
import com.example.data.model.MediaTrack
import com.example.data.model.MediaType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class MediaPlaybackState(
    val playlist: List<MediaTrack> = emptyList(),
    val currentIndex: Int = -1,
    val currentTrack: MediaTrack? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatEnabled: Boolean = false,
    val errorMessage: String? = null
)

class MediaPlaybackController(context: Context) {
    private val appContext = context.applicationContext
    val exoPlayer: ExoPlayer = ExoPlayer.Builder(appContext).build()

    private val _state = MutableStateFlow(MediaPlaybackState())
    val state: StateFlow<MediaPlaybackState> = _state.asStateFlow()

    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private var progressJob: Job? = null

    init {
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.value = _state.value.copy(isPlaying = isPlaying)
                if (isPlaying) startProgressLoop() else progressJob?.cancel()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    _state.value = _state.value.copy(
                        durationMs = exoPlayer.duration.coerceAtLeast(0L),
                        errorMessage = null
                    )
                } else if (playbackState == Player.STATE_ENDED) {
                    if (_state.value.repeatEnabled) {
                        exoPlayer.seekTo(0L)
                        exoPlayer.play()
                    } else if (_state.value.currentTrack?.mediaType == MediaType.AUDIO) {
                        playNext()
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                _state.value = _state.value.copy(
                    isPlaying = false,
                    errorMessage = "เล่นสื่อไม่ได้: ${error.localizedMessage ?: "รูปแบบไฟล์หรือไม่สามารถเข้าถึงลิงก์ได้"}"
                )
            }
        })
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (true) {
                _state.value = _state.value.copy(
                    positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                )
                delay(500L)
            }
        }
    }

    fun setInitialPlaylistIfEmpty(tracks: List<MediaTrack>) {
        if (_state.value.playlist.isEmpty() && tracks.isNotEmpty()) {
            _state.value = _state.value.copy(playlist = tracks)
        }
    }

    fun addAndPlayTrack(track: MediaTrack) {
        val resolvedTrack = if (track.sourceType == MediaSourceType.GOOGLE_DRIVE) {
            track.copy(uriString = normalizeGoogleDriveUrl(track.uriString))
        } else {
            track
        }
        val currentList = _state.value.playlist.toMutableList()
        val existingIdx = currentList.indexOfFirst { it.uriString == resolvedTrack.uriString }
        val targetIdx = if (existingIdx >= 0) {
            existingIdx
        } else {
            currentList.add(0, resolvedTrack)
            0
        }
        _state.value = _state.value.copy(playlist = currentList)
        playAtIndex(targetIdx)
    }

    fun playAtIndex(index: Int) {
        val list = _state.value.playlist
        if (index !in list.indices) return
        val track = list[index]
        _state.value = _state.value.copy(
            currentIndex = index,
            currentTrack = track,
            positionMs = 0L,
            durationMs = 0L,
            errorMessage = null
        )
        val playableUri = normalizeGoogleDriveUrl(track.uriString)
        val mediaItem = MediaItem.fromUri(Uri.parse(playableUri))
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    fun togglePlayPause() {
        val current = _state.value
        if (current.currentTrack == null) {
            if (current.playlist.isNotEmpty()) playAtIndex(0)
            return
        }
        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
    }

    fun play() {
        if (_state.value.currentTrack == null) {
            val firstAudio = _state.value.playlist.indexOfFirst { it.mediaType == MediaType.AUDIO }
            if (firstAudio >= 0) playAtIndex(firstAudio)
            else if (_state.value.playlist.isNotEmpty()) playAtIndex(0)
        } else {
            exoPlayer.play()
        }
    }

    fun pause() {
        exoPlayer.pause()
    }

    fun playNext() {
        val list = _state.value.playlist
        if (list.isEmpty()) return
        val nextIdx = if (_state.value.shuffleEnabled && list.size > 1) {
            (list.indices - _state.value.currentIndex).random()
        } else {
            (_state.value.currentIndex + 1) % list.size
        }
        playAtIndex(nextIdx)
    }

    fun playPrevious() {
        val list = _state.value.playlist
        if (list.isEmpty()) return
        val prevIdx = if (_state.value.currentIndex <= 0) list.lastIndex else _state.value.currentIndex - 1
        playAtIndex(prevIdx)
    }

    fun seekTo(positionMs: Long) {
        exoPlayer.seekTo(positionMs.coerceAtLeast(0L))
        _state.value = _state.value.copy(positionMs = positionMs.coerceAtLeast(0L))
    }

    fun toggleShuffle() {
        _state.value = _state.value.copy(shuffleEnabled = !_state.value.shuffleEnabled)
    }

    fun toggleRepeat() {
        _state.value = _state.value.copy(repeatEnabled = !_state.value.repeatEnabled)
    }

    fun clearError() {
        _state.value = _state.value.copy(errorMessage = null)
    }

    fun normalizeGoogleDriveUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        // Convert https://drive.google.com/file/d/<FILE_ID>/view... to direct stream endpoint
        val regex = Regex("drive\\.google\\.com/file/d/([a-zA-Z0-9_-]+)")
        val match = regex.find(trimmed)
        if (match != null) {
            val fileId = match.groupValues[1]
            return "https://drive.google.com/uc?export=download&id=$fileId"
        }
        val openIdRegex = Regex("drive\\.google\\.com/open\\?id=([a-zA-Z0-9_-]+)")
        val openMatch = openIdRegex.find(trimmed)
        if (openMatch != null) {
            val fileId = openMatch.groupValues[1]
            return "https://drive.google.com/uc?export=download&id=$fileId"
        }
        return trimmed
    }

    fun release() {
        progressJob?.cancel()
        exoPlayer.release()
    }
}
