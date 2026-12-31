package com.dragon.floral.ui

import com.dragon.floral.data.Loc
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dragon.floral.data.Track
import com.dragon.floral.data.UpdateManager
import com.dragon.floral.data.formatDuration
import java.util.Calendar

@Composable
fun HomeScreen(
    library: LibraryUiState,
    userName: String?,
    currentTrack: Track?,
    playCounts: Map<String, Long>,
    lastPlayed: Map<String, Long>,
    favorites: Set<String>,
    showUpdateBanner: Boolean,
    updateRelease: UpdateManager.ReleaseInfo?,
    updateStatus: UpdateManager.Status,
    bottomPadding: Dp,
    onDismissUpdateNotice: () -> Unit,
    onStartUpdate: () -> Unit,
    onOpenSettings: () -> Unit,
    onImportMusic: () -> Unit,
    onOpenYouTubeImport: () -> Unit,
    onBrowseLibrary: () -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    onOpenNowPlaying: () -> Unit,
) {
    val palette = floralColors
    val tracks = library.tracks
    val recentTracks = remember(tracks, lastPlayed) {
        tracks.filter { (lastPlayed[it.key] ?: 0L) > 0L }
            .sortedByDescending { lastPlayed[it.key] ?: 0L }
            .take(6)
    }
    val mostPlayed = remember(tracks, playCounts) {
        tracks.filter { (playCounts[it.key] ?: 0L) > 0L }
            .sortedWith(
                compareByDescending<Track> { playCounts[it.key] ?: 0L }
                    .thenBy { it.title.lowercase() },
            )
            .take(6)
    }
    val recentlyAdded = remember(tracks) {
        tracks.sortedWith(
            compareByDescending<Track> { it.dateAddedSec }
                .thenBy { it.title.lowercase() },
        ).take(6)
    }
    val favoriteTracks = remember(tracks, favorites) {
        tracks.filter { it.key in favorites }.take(6)
    }

    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val greeting = when (hour) {
        in 5..11 -> Loc.t("Good morning")
        in 12..17 -> Loc.t("Good afternoon")
        in 18..21 -> Loc.t("Good evening")
        else -> Loc.t("Still up")
    }
    val updateActive = updateStatus.stage == UpdateManager.Stage.DOWNLOADING ||
        updateStatus.stage == UpdateManager.Stage.APPLYING ||
        updateStatus.stage == UpdateManager.Stage.INSTALLING

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item(key = "homeHeader") {
            Column(modifier = Modifier.padding(horizontal = 8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FloralMark(
                        modifier = Modifier.size(28.dp),
                        tint = palette.accent,
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = "FLORAL",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (userName.isNullOrBlank()) greeting else "$greeting, $userName",
                    style = MaterialTheme.typography.headlineLarge,
                    color = palette.textPrimary,
                )
                Spacer(Modifier.height(6.dp))
                val summary = when {
                    library.isLoading && tracks.isEmpty() -> Loc.t("Gathering your music…")
                    tracks.isEmpty() -> Loc.t("No music yet")
                    else -> {
                        val songLabel = if (tracks.size == 1) Loc.t("1 song") else Loc.f("%d songs", tracks.size)
                        val played = lastPlayed.size
                        if (played > 0) Loc.f("%s · %d played recently", songLabel, played) else songLabel
                    }
                }
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                )
                Spacer(Modifier.height(8.dp))
            }
        }

        if (updateRelease != null && showUpdateBanner) {
            item(key = "updateBanner") {
                UpdateBanner(
                    release = updateRelease,
                    status = updateStatus,
                    active = updateActive,
                    onDismiss = onDismissUpdateNotice,
                    onStartUpdate = onStartUpdate,
                    onOpenSettings = onOpenSettings,
                )
            }
        }

        if (tracks.isEmpty()) {
            item(key = "emptyHome") {
                if (!(library.isLoading && tracks.isEmpty())) {
                    HomeEmptyState(
                        onImportMusic = onImportMusic,
                        onOpenYouTubeImport = onOpenYouTubeImport,
                    )
                }
            }
        } else {
            if (currentTrack != null) {
                item(key = "continue") {
                    ContinueCard(track = currentTrack, onOpen = onOpenNowPlaying)
                }
            }

            item(key = "quickActions") {
                QuickActions(
                    onImportMusic = onImportMusic,
                    onOpenYouTubeImport = onOpenYouTubeImport,
                    onBrowseLibrary = onBrowseLibrary,
                )
            }

            if (recentTracks.isNotEmpty()) {
                item(key = "recentHeader") {
                    SectionHeader(Loc.t("Recently played"), Loc.f("%d of %d", recentTracks.size, tracks.size))
                }
                items(recentTracks) { track ->
                    val index = recentTracks.indexOf(track)
                    HomeTrackRow(
                        track = track,
                        isFavorite = track.key in favorites,
                        trailing = relativeTime(lastPlayed[track.key] ?: 0L),
                        onClick = { onPlay(recentTracks, index) },
                    )
                }
            }

            if (mostPlayed.isNotEmpty()) {
                item(key = "mostHeader") {
                    SectionHeader(Loc.t("Most played"), Loc.t("Your favorites in heavy rotation"))
                }
                items(mostPlayed) { track ->
                    val count = playCounts[track.key] ?: 0L
                    HomeTrackRow(
                        track = track,
                        isFavorite = track.key in favorites,
                        trailing = if (count == 1L) Loc.t("1 play") else Loc.f("%d plays", count),
                        onClick = { onPlay(mostPlayed, mostPlayed.indexOf(track)) },
                    )
                }
            }

            if (recentTracks.isEmpty() && mostPlayed.isEmpty()) {
                item(key = "emptyHistory") {
                    EmptyHistoryCard(onBrowseLibrary = onBrowseLibrary)
                }
            }

            if (favoriteTracks.isNotEmpty()) {
                item(key = "favoritesHeader") {
                    SectionHeader(Loc.t("Favorites"), Loc.f("%d saved", favorites.size))
                }
                items(favoriteTracks) { track ->
                    HomeTrackRow(
                        track = track,
                        isFavorite = true,
                        trailing = formatDuration(track.durationMs),
                        onClick = { onPlay(favoriteTracks, favoriteTracks.indexOf(track)) },
                    )
                }
            }

            item(key = "addedHeader") {
                SectionHeader(Loc.t("Recently added"), Loc.t("Newest songs first"))
            }
            items(recentlyAdded) { track ->
                HomeTrackRow(
                    track = track,
                    isFavorite = track.key in favorites,
                    trailing = formatDuration(track.durationMs),
                    onClick = { onPlay(recentlyAdded, recentlyAdded.indexOf(track)) },
                )
            }
        }
    }
}

@Composable
private fun UpdateBanner(
    release: UpdateManager.ReleaseInfo,
    status: UpdateManager.Status,
    active: Boolean,
    onDismiss: () -> Unit,
    onStartUpdate: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val palette = floralColors
    val hasPatch = release.patchUrl != null
    val sizeText = if (hasPatch) {
        Loc.f("Small update %s · Full APK %s", UpdateManager.formatSize(release.patchSize), UpdateManager.formatSize(release.apkSize))
    } else {
        Loc.f("Full update %s", UpdateManager.formatSize(release.apkSize))
    }
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = palette.accentSoft,
        contentColor = palette.textPrimary,
        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = Loc.f("Floral %s is ready", release.version),
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = sizeText,
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
            )
            if (active) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = status.text.ifBlank { Loc.t("Updating…") },
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.accent,
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(50)),
                    color = palette.accent,
                    trackColor = palette.accent.copy(alpha = 0.2f),
                )
            } else {
                Spacer(Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        onClick = onStartUpdate,
                        shape = RoundedCornerShape(50),
                        color = palette.accent,
                        contentColor = palette.onAccent,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(Loc.t("Update now"), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Surface(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(50),
                        color = androidx.compose.ui.graphics.Color.Transparent,
                        contentColor = palette.accent,
                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.4f)),
                    ) {
                        Text(
                            text = Loc.t("Details"),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Surface(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(50),
                        color = androidx.compose.ui.graphics.Color.Transparent,
                        contentColor = palette.textSecondary,
                    ) {
                        Text(
                            text = Loc.t("Later"),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinueCard(track: Track, onOpen: () -> Unit) {
    val palette = floralColors
    val hapticClick = rememberHapticClick()
    Surface(
        onClick = { hapticClick(onOpen) },
        shape = RoundedCornerShape(22.dp),
        color = palette.surface,
        contentColor = palette.textPrimary,
        border = BorderStroke(1.dp, palette.divider.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrackArtwork(track = track, size = 52.dp, cornerRadius = 14.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = Loc.t("CONTINUE"),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.accent,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(palette.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = Loc.t("Open now playing"),
                    tint = palette.accent,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun QuickActions(
    onImportMusic: () -> Unit,
    onOpenYouTubeImport: () -> Unit,
    onBrowseLibrary: () -> Unit,
) {
    val palette = floralColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QuickActionChip(Loc.t("Import music"), Icons.Rounded.Add, onImportMusic)
        QuickActionChip("YouTube", Icons.Rounded.AutoAwesome, onOpenYouTubeImport)
        QuickActionChip(Loc.t("All songs"), Icons.Rounded.LibraryMusic, onBrowseLibrary)
    }
}

@Composable
private fun QuickActionChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    val palette = floralColors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = palette.surface,
        contentColor = palette.textPrimary,
        border = BorderStroke(1.dp, palette.divider.copy(alpha = 0.8f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
private fun SectionHeader(title: String, caption: String) {
    val palette = floralColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .padding(top = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = palette.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = caption,
            style = MaterialTheme.typography.labelMedium,
            color = palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun HomeTrackRow(
    track: Track,
    isFavorite: Boolean,
    trailing: String,
    onClick: () -> Unit,
) {
    val palette = floralColors
    val hapticClick = rememberHapticClick()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(role = Role.Button, onClickLabel = Loc.f("Play %s", track.title)) { hapticClick(onClick) }
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackArtwork(track = track, size = 48.dp, cornerRadius = 13.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            TrackBadges(
                track = track,
                isFavorite = isFavorite,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = trailing,
            style = MaterialTheme.typography.labelMedium,
            color = palette.textSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun HomeEmptyState(
    onImportMusic: () -> Unit,
    onOpenYouTubeImport: () -> Unit,
) {
    val palette = floralColors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .padding(top = 32.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(92.dp)
                .clip(CircleShape)
                .background(palette.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            FloralMark(modifier = Modifier.size(52.dp), tint = palette.accent)
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = Loc.t("Welcome to Floral"),
            style = MaterialTheme.typography.headlineMedium,
            color = palette.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = Loc.t("Bring in your own Opus, MP3 or WAV files, or import a YouTube playlist as Opus. Your songs, lyrics and recent plays will show up here."),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        Spacer(Modifier.height(20.dp))
        Surface(
            onClick = onImportMusic,
            shape = RoundedCornerShape(50),
            color = palette.accent,
            contentColor = palette.onAccent,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(Loc.t("Import music"), style = MaterialTheme.typography.labelLarge)
            }
        }
        Spacer(Modifier.height(10.dp))
        Surface(
            onClick = onOpenYouTubeImport,
            shape = RoundedCornerShape(50),
            color = androidx.compose.ui.graphics.Color.Transparent,
            contentColor = palette.accent,
            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
        ) {
            Text(
                text = Loc.t("Import from YouTube"),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 11.dp),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun EmptyHistoryCard(onBrowseLibrary: () -> Unit) {
    val palette = floralColors
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.surface,
        contentColor = palette.textPrimary,
        border = BorderStroke(1.dp, palette.divider.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = Loc.t("Nothing played yet"),
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = Loc.t("Play any song and it will show up in Recently played and Most played."),
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
            )
            Spacer(Modifier.height(12.dp))
            Surface(
                onClick = onBrowseLibrary,
                shape = RoundedCornerShape(50),
                color = palette.accentSoft,
                contentColor = palette.accent,
            ) {
                Text(
                    text = Loc.t("Browse library"),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

private fun relativeTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return ""
    val diff = System.currentTimeMillis() - timestampMs
    val minutes = diff / 60_000L
    return when {
        minutes < 1L -> Loc.t("Just now")
        minutes < 60L -> Loc.f("%dm ago", minutes)
        minutes < 24L * 60L -> Loc.f("%dh ago", minutes / 60L)
        minutes < 7L * 24L * 60L -> Loc.f("%dd ago", minutes / (24L * 60L))
        else -> Loc.f("%dmo ago", minutes / (30L * 24L * 60L))
    }
}
