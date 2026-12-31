package com.dragon.floral.ui

import com.dragon.floral.data.Loc
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private data class HelpTopic(
    val title: String,
    val icon: ImageVector,
    val lines: List<String>,
)

private val helpTopics: List<HelpTopic>
    get() = listOf(
    HelpTopic(
        title = Loc.t("Your library"),
        icon = Icons.Rounded.LibraryMusic,
        lines = listOf(
            Loc.t("Import music from the + button or the Home page. Floral copies Opus, MP3 and WAV files into its own folder, so the library stays clean."),
            Loc.t("Every song can have a small pack file beside it with lyrics, artwork and song info. Search looks in titles, artists, albums and file names."),
            Loc.t("The heart button saves favorites. Playlists live under the Playlists filter in the Library tab."),
        ),
    ),
    HelpTopic(
        title = Loc.t("Import from YouTube"),
        icon = Icons.Rounded.AutoAwesome,
        lines = listOf(
            Loc.t("Open the + menu and pick “Import YouTube playlist”. Paste a playlist or video link."),
            Loc.t("Floral downloads only the audio stream and keeps it as Opus, so files stay small and play well."),
            Loc.t("You can close the progress dialog and keep using the app. A notice at the top shows the import until it finishes."),
        ),
    ),
    HelpTopic(
        title = Loc.t("Lyrics"),
        icon = Icons.Rounded.FormatQuote,
        lines = listOf(
            Loc.t("Open Now Playing, then the Lyrics panel. Fetch lyrics online, import an LRC file, or write your own."),
            Loc.t("Tap any synced line to jump to that part of the song."),
            Loc.t("If lines show too early or too late, open the lyrics menu and pick “Lyrics offset…”. The offset is saved for that song and also works on the always-on screen."),
            Loc.t("Saved lyrics and song info are written into the song pack. On Opus files they are also embedded in the file tags."),
        ),
    ),
    HelpTopic(
        title = Loc.t("Always-on display"),
        icon = Icons.Rounded.NightsStay,
        lines = listOf(
            Loc.t("When the screen turns off while music plays, Floral can show its own black always-on player with a dimmed cover, controls and lyrics."),
            Loc.t("Choose Auto, Low, Medium or High AOD brightness in Settings. Auto follows the light sensor and the time of day."),
            Loc.t("On newer Android versions, pick Floral as the screen saver in system Display settings so the system starts Floral's AOD itself."),
            Loc.t("For reliable always-on playback, allow full-screen alerts, battery unrestricted use and notifications for Floral."),
            Loc.t("Swipe up on the always-on screen for lyrics, swipe down to hide them, swipe left or right for the next or previous song, and tap to wake Floral."),
        ),
    ),
    HelpTopic(
        title = Loc.t("Gestures"),
        icon = Icons.Rounded.Gesture,
        lines = listOf(
            Loc.t("In Now Playing, swipe the cover card left or right to change songs, or swipe it down to close the player."),
            Loc.t("In the Library, swipe a song's menu to play next, add to queue, add to a playlist, set artwork, detect song info or favorite it."),
            Loc.t("Leave the app idle for 15 seconds while music plays to fade into the AMOLED idle screen. Swipe up there for lyrics and tap to wake."),
        ),
    ),
    HelpTopic(
        title = Loc.t("Updates"),
        icon = Icons.Rounded.Download,
        lines = listOf(
            Loc.t("Floral checks for updates in the background but never downloads them by itself."),
            Loc.t("When a new version arrives, a notice appears on the Home page and a notification is sent. After that, the update stays in Settings."),
            Loc.t("Before downloading, Floral shows the size of the small patch and the full APK. Small patches download much faster and use less data."),
        ),
    ),
)

/** Full-screen help and tutorial. Also shown once after the first name prompt. */
@Composable
fun HelpScreen(
    onClose: () -> Unit,
    closeLabel: String = Loc.t("Start using Floral"),
) {
    val palette = floralColors
    BackHandler { onClose() }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = palette.background,
            contentColor = palette.textPrimary,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FloralIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = Loc.t("Close help"),
                        onClick = onClose,
                        tint = palette.textPrimary,
                        size = 44.dp,
                        iconSize = 23.dp,
                    )
                    Spacer(Modifier.width(6.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = Loc.t("HELP & TUTORIAL"),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.accent,
                        )
                        Text(
                            text = Loc.t("How Floral works"),
                            style = MaterialTheme.typography.headlineMedium,
                            color = palette.textPrimary,
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(helpTopics.size) { index ->
                        val topic = helpTopics[index]
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = palette.surface,
                            border = BorderStroke(1.dp, palette.divider.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = topic.icon,
                                        contentDescription = null,
                                        tint = palette.accent,
                                        modifier = Modifier.size(19.dp),
                                    )
                                    Spacer(Modifier.width(9.dp))
                                    Text(
                                        text = topic.title,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = palette.textPrimary,
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                topic.lines.forEach { line ->
                                    Row(
                                        modifier = Modifier.padding(bottom = 8.dp),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .padding(top = 7.dp)
                                                .size(5.dp)
                                                .background(palette.accent, CircleShape),
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            text = line,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = palette.textSecondary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Surface(
                    onClick = onClose,
                    shape = RoundedCornerShape(50),
                    color = palette.accent,
                    contentColor = palette.onAccent,
                    modifier = Modifier
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                        .fillMaxWidth(),
                ) {
                    Text(
                        text = closeLabel,
                        modifier = Modifier.padding(vertical = 13.dp),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }
    }
}

