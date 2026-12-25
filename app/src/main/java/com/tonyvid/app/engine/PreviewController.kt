package com.tonyvid.app.engine

import android.content.Context
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.effect.MultipleInputVideoGraph
import com.tonyvid.core.model.Project
import com.tonyvid.core.model.outputSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Plays the project on screen. Must be used from the main thread.
 *
 * Preview renders at a reduced size (short side [PREVIEW_SHORT_SIDE]) to stay smooth; export
 * renders at full quality through the same composition mapping.
 */
@UnstableApi
class PreviewController(private val context: Context, private val scope: CoroutineScope) {

    /** Video picture-in-picture needs Media3's multi-input pipeline; the player is rebuilt when that changes. */
    private var multiInput = false
    // Created in the init block at the end of the class, once the listener and state exist.
    private val _player: MutableStateFlow<CompositionPlayer>
    val playerFlow: StateFlow<CompositionPlayer> get() = _player
    val player: CompositionPlayer get() = _player.value

    private fun createPlayer(multi: Boolean): CompositionPlayer =
        CompositionPlayer.Builder(context)
            .apply { if (multi) setVideoGraphFactory(MultipleInputVideoGraph.Factory()) }
            .build()
            .also { it.addListener(playerListener) }

    private val _positionUs = MutableStateFlow(0L)
    val positionUs: StateFlow<Long> = _positionUs.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    /** Light stand-in copies of 4K/8K clips, used only by the preview. */
    val proxies = ProxyManager(context, scope)

    private var hasComposition = false
    private var durationUs = 0L
    private var lastProject: Project? = null
    private val textStore = TextStore(emptyList())
    private var ticker: Job? = null

    private val playerListener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _isPlaying.value = isPlaying
                if (isPlaying) startTicker() else stopTicker()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) _positionUs.value = durationUs
            }

            override fun onPlayerError(error: PlaybackException) {
                _error.value = error.message ?: "Playback error"
            }
        }

    /** Loads the project, keeping the current position. */
    fun setProject(project: Project) {
        proxies.ensure(project)
        val last = lastProject
        lastProject = project
        textStore.set(project.texts)
        // Text-only edits (wording, style, position) update the overlays in place.
        if (hasComposition && last != null && onlyTextContentChanged(last, project)) {
            if (!player.isPlaying) player.experimentalRedrawLastFrame()
            return
        }
        val needMulti = CompositionFactory.hasVideoLayers(project)
        if (needMulti != multiInput) {
            multiInput = needMulti
            stopTicker()
            val old = _player.value
            old.removeListener(playerListener)
            old.release()
            _player.value = createPlayer(needMulti)
            hasComposition = false
        }
        val size = outputSize(project.canvas.aspectRatio, PREVIEW_SHORT_SIDE)
        val composition = CompositionFactory.build(context, project, size, PREVIEW_FRAME_RATE, textStore, uriOf = proxies::uriFor)
        durationUs = project.durationUs
        if (composition == null) {
            player.pause()
            hasComposition = false
            _positionUs.value = 0
            return
        }
        val wasPlaying = player.playWhenReady
        val startUs = _positionUs.value.coerceIn(0, (durationUs - 1).coerceAtLeast(0))
        _error.value = null
        player.setComposition(composition, startUs / 1000)
        player.prepare()
        player.playWhenReady = wasPlaying
        hasComposition = true
        _positionUs.value = startUs
    }

    /** Reloads the current project, e.g. when a stand-in copy becomes ready. */
    fun reload() {
        val p = lastProject ?: return
        lastProject = null
        setProject(p)
    }

    private fun onlyTextContentChanged(a: Project, b: Project): Boolean =
        a.texts.map { it.id } == b.texts.map { it.id } &&
            a.copy(texts = emptyList(), exportSettings = b.exportSettings, updatedAtMs = 0, name = "") ==
            b.copy(texts = emptyList(), updatedAtMs = 0, name = "")

    fun togglePlay() {
        if (!hasComposition) return
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED || _positionUs.value >= durationUs - 50_000) seekTo(0)
            player.play()
        }
    }

    fun pause() = player.pause()

    fun play() {
        if (hasComposition) player.play()
    }

    /** Silences the preview, e.g. while recording voiceover so the mic doesn't pick it up. */
    fun setMuted(muted: Boolean) {
        player.volume = if (muted) 0f else 1f
    }

    fun seekTo(timeUs: Long) {
        val clamped = timeUs.coerceIn(0, durationUs.coerceAtLeast(0))
        _positionUs.value = clamped
        if (hasComposition) player.seekTo(clamped / 1000)
    }

    /** Scrubbing mode makes seeks during a timeline drag faster, at some cost to accuracy. */
    fun setScrubbing(enabled: Boolean) {
        if (hasComposition) player.setScrubbingModeEnabled(enabled)
    }

    fun clearError() {
        _error.value = null
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                _positionUs.value = player.currentPosition * 1000
                delay(16)
            }
        }
    }

    private fun stopTicker() {
        ticker?.cancel()
        ticker = null
        if (hasComposition) _positionUs.value = player.currentPosition * 1000
    }

    fun release() {
        stopTicker()
        player.release()
    }

    init {
        _player = MutableStateFlow(createPlayer(false))
    }

    companion object {
        const val PREVIEW_SHORT_SIDE = 720
        const val PREVIEW_FRAME_RATE = 30
    }
}
