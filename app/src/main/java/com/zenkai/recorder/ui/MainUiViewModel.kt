package com.zenkai.recorder.ui

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import com.zenkai.recorder.media.Item

/** What the viewer route shows: a file, whether trimming opens at once, whether it came from outside. */
data class ViewerRequest(
    val item: Item,
    val trim: Boolean = false,
    val outside: Boolean = false,
)

/**
 * Dedicated ExoPlayer holder scoped to [MainUiViewModel]:
 * - Survives configuration changes (orientation / fold / window resize) without re-creating the player.
 * - Uses `SeekParameters.EXACT` for frame-accurate stepping.
 * - Always releases on viewer close or ViewModel clear.
 */
class ExoPlayerHolder {
    private var player: ExoPlayer? = null
    private var boundUri: Uri? = null

    @OptIn(UnstableApi::class)
    fun acquire(context: Context, uri: Uri): ExoPlayer {
        val current = player
        if (current != null && boundUri == uri) return current
        release()
        val created = ExoPlayer.Builder(context.applicationContext).build().apply {
            setSeekParameters(SeekParameters.EXACT)
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            playWhenReady = true
        }
        player = created
        boundUri = uri
        return created
    }

    fun pause() {
        player?.pause()
    }

    fun release() {
        runCatching { player?.release() }
        player = null
        boundUri = null
    }
}

/**
 * Process-death & configuration-change resilient UI state holder for MainActivity.
 * - Lightweight navigation indices live in [SavedStateHandle] (survive process death).
 * - [overlayHost], [playerHolder], and [activeViewer] survive configuration changes (rotation / fold / resize)
 *   without placing heavy objects into `rememberSaveable`.
 */
class MainUiViewModel(
    private val savedState: SavedStateHandle,
) : ViewModel() {
    companion object {
        private const val KEY_TAB = "selected_tab"
        private const val KEY_SETTINGS_SUB = "settings_sub_open"
    }

    val overlayHost = ZenkaiOverlayHostState()
    val playerHolder = ExoPlayerHolder()

    var activeViewer by mutableStateOf<ViewerRequest?>(null)
        private set

    val initialTab: Int
        get() = (savedState.get<Int>(KEY_TAB) ?: 0).coerceIn(0, 3)

    var settingsSubOpen by mutableStateOf(savedState.get<Boolean>(KEY_SETTINGS_SUB) ?: false)
        private set

    fun onTabSelected(index: Int) {
        savedState[KEY_TAB] = index.coerceIn(0, 3)
    }

    fun onSettingsSubChanged(open: Boolean) {
        settingsSubOpen = open
        savedState[KEY_SETTINGS_SUB] = open
    }

    fun openViewer(request: ViewerRequest) {
        if (activeViewer?.item?.uri != request.item.uri) {
            playerHolder.release()
        }
        activeViewer = request
    }

    fun pauseViewer() {
        playerHolder.pause()
    }

    fun closeViewer(expectedUri: Uri? = null) {
        if (expectedUri != null && activeViewer?.item?.uri != expectedUri) return
        playerHolder.release()
        activeViewer = null
    }

    override fun onCleared() {
        playerHolder.release()
        super.onCleared()
    }
}
