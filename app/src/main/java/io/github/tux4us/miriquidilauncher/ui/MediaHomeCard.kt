// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.tux4us.miriquidilauncher.R
import io.github.tux4us.miriquidilauncher.home.HomeMedia
import io.github.tux4us.miriquidilauncher.home.MediaSource
import io.github.tux4us.miriquidilauncher.music.MusicViewModel
import io.github.tux4us.miriquidilauncher.podcasts.PodcastsViewModel
import kotlinx.coroutines.delay

/** Abstand, in dem geprüft wird, ob inzwischen ein Wiedergabedienst gestartet wurde (z. B. per Kopfhörertaste). */
private const val ATTACH_MS = 2_000L

private val MediaText = Color.White
private val MediaTextMuted = Color.White.copy(alpha = 0.72f)
private val MediaTrack = Color.White.copy(alpha = 0.22f)

/**
 * Glas-Card der Startseite für laufende oder pausierte Wiedergabe. Der Zustand wird erst hier gelesen, damit die
 * fortlaufende Position nicht die ganze Startseite neu zeichnet. Tippen auf den Titel öffnet die zugehörige Scope.
 */
@Composable
fun MediaHomeCard(
    podcastsViewModel: PodcastsViewModel,
    musicViewModel: MusicViewModel,
    visible: Boolean,
    onOpen: (Scope) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(visible, lifecycle) {
        if (!visible) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                podcastsViewModel.attachIfRunning()
                musicViewModel.attachIfRunning()
                delay(ATTACH_MS)
            }
        }
    }
    val podcasts by podcastsViewModel.state.collectAsStateWithLifecycle()
    val music by musicViewModel.state.collectAsStateWithLifecycle()
    val episode = podcasts.player
    val track = music.player
    val cards = HomeMedia.cards(
        podcastLoaded = episode.resumable,
        podcastPlaying = episode.playing,
        musicLoaded = track.active && track.resumable,
        musicPlaying = track.playing,
    )
    if (cards.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        cards.forEach { source ->
            when (source) {
                MediaSource.Podcast -> PlaybackCard(
                    title = episode.title,
                    subtitle = episode.subtitle,
                    progress = progressOf(episode.positionMs, episode.durationMs),
                    onOpen = { onOpen(Scope.Podcasts) },
                    onStop = podcastsViewModel::stopPlayback,
                ) {
                    SkipButton(stringResource(R.string.podcasts_rewind)) { podcastsViewModel.skip(-10_000) }
                    PlayPauseButton(episode.playing, podcastsViewModel::togglePlay)
                    SkipButton(stringResource(R.string.podcasts_forward)) { podcastsViewModel.skip(30_000) }
                }
                MediaSource.Music -> PlaybackCard(
                    title = track.title,
                    subtitle = track.subtitle,
                    // Radio ist ein Live-Stream ohne Dauer und ohne Sprungtasten.
                    progress = if (track.live) null else progressOf(track.positionMs, track.durationMs),
                    onOpen = { onOpen(Scope.Music) },
                    onStop = musicViewModel::stop,
                ) {
                    if (!track.live) {
                        TransportButton(R.drawable.ic_skip_previous, stringResource(R.string.music_previous), true, musicViewModel::previous)
                    }
                    PlayPauseButton(track.playing, musicViewModel::togglePlay)
                    if (!track.live) {
                        TransportButton(R.drawable.ic_skip_next, stringResource(R.string.music_next), track.hasNext, musicViewModel::next)
                    }
                }
            }
        }
    }
}

private fun progressOf(positionMs: Long, durationMs: Long): Float? =
    if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else null

@Composable
private fun PlaybackCard(
    title: String,
    subtitle: String,
    progress: Float?,
    onOpen: () -> Unit,
    onStop: () -> Unit,
    controls: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable(onClick = onOpen).padding(vertical = 4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MediaText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MediaTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onStop) {
                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.home_media_stop), tint = MediaTextMuted)
            }
        }
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
                color = MediaText,
                trackColor = MediaTrack,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) { controls() }
    }
}

@Composable
private fun PlayPauseButton(playing: Boolean, onClick: () -> Unit) {
    TransportButton(
        icon = if (playing) R.drawable.ic_pause else R.drawable.ic_play,
        label = stringResource(if (playing) R.string.music_pause else R.string.music_play),
        enabled = true,
        onClick = onClick,
    )
}

@Composable
private fun TransportButton(icon: Int, label: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            painter = painterResource(icon),
            contentDescription = label,
            tint = if (enabled) MediaText else MediaTextMuted.copy(alpha = 0.3f),
            modifier = Modifier.size(30.dp),
        )
    }
}

@Composable
private fun SkipButton(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(label, color = MediaText) }
}
