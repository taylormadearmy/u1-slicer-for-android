package com.u1.slicer.ui.printer

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import com.u1.slicer.network.MoonrakerTimelapses
import com.u1.slicer.network.TimelapseClip
import com.u1.slicer.network.TimelapsePlayback
import java.io.IOException
import java.io.InputStream

/** Opaque playback URI. Only the authenticated fixed-clip reader can access the printer. */
private val playbackUri: Uri = Uri.parse("timelapse://local/recording")

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
private class ClipSource(private val playback: TimelapsePlayback) : BaseDataSource(true) {
    private var input: InputStream? = null
    private var remaining = C.LENGTH_UNSET.toLong()

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val stream = playback.open(dataSpec.position)
        input = stream.input
        remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
            stream.remaining ?: C.LENGTH_UNSET.toLong()
        } else minOf(dataSpec.length, stream.remaining ?: dataSpec.length)
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val limit = if (remaining < 0) length else minOf(length.toLong(), remaining).toInt()
        val count = try {
            requireNotNull(input).read(buffer, offset, limit)
        } catch (_: IOException) {
            throw IOException("Interrupted recording")
        }
        if (count < 0) {
            if (remaining > 0) throw IOException("Incomplete recording")
            return C.RESULT_END_OF_INPUT
        }
        if (remaining > 0) remaining -= count
        bytesTransferred(count)
        return count
    }

    override fun getUri(): Uri? = playbackUri.takeIf { input != null }
    override fun close() {
        val stream = input ?: return
        input = null
        try {
            stream.close()
        } finally {
            transferEnded()
        }
    }
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
@Composable
internal fun TimelapsePlayer(client: MoonrakerTimelapses, clip: TimelapseClip, onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var failed by remember { mutableStateOf(false) }
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    DisposableEffect(client, clip, lifecycle) {
        val stream = client.playback(clip)
        val source = ProgressiveMediaSource.Factory(DataSource.Factory { ClipSource(stream) })
            .createMediaSource(MediaItem.Builder().setUri(playbackUri).setMimeType(clip.mimeType).build())
        val exo = ExoPlayer.Builder(context).build().apply {
            volume = 0f
            addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) { failed = true }
            })
            setMediaSource(source)
            prepare()
            playWhenReady = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        player = exo
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) exo.pause()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            stream.release()
            exo.release()
        }
    }
    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().padding(12.dp), shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(12.dp).verticalScroll(rememberScrollState())) {
                Text(clip.filename, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (failed) {
                    Text("Could not play this recording. Check the connection or save it to try another player.")
                } else {
                    AndroidView(
                        // Preserve enough controller space on narrow phones. Otherwise
                        // the central play button intercepts taps on the seek bar.
                        modifier = Modifier.fillMaxWidth().height(with(LocalConfiguration.current) {
                            (screenWidthDp.dp * 9 / 16).coerceAtMost(screenHeightDp.dp - 132.dp).coerceAtLeast(260.dp)
                        }),
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                setShowNextButton(false)
                                setShowPreviousButton(false)
                                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                            }
                        },
                        update = { it.player = player },
                        onRelease = { it.player = null },
                    )
                }
                TextButton(onClick = onBack) { Text("Back to recordings") }
            }
        }
    }
}
