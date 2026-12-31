package com.dragon.floral.ui

import com.dragon.floral.data.AppLanguage
import com.dragon.floral.data.Loc
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dragon.floral.data.AodBrightnessMode
import com.dragon.floral.data.UpdateManager

@Composable
fun SettingsScreen(
    userName: String?,
    currentVersion: String,
    updateRelease: UpdateManager.ReleaseInfo?,
    updateStatus: UpdateManager.Status,
    lastCheckMessage: String,
    aodBrightnessMode: AodBrightnessMode,
    hapticsEnabled: Boolean,
    historyCount: Int,
    language: AppLanguage,
    detectedCountry: String?,
    bottomPadding: Dp,
    onCheckUpdate: () -> Unit,
    onStartUpdate: () -> Unit,
    onSetAodBrightnessMode: (AodBrightnessMode) -> Unit,
    onSetHaptics: (Boolean) -> Unit,
    onSetLanguage: (AppLanguage) -> Unit,
    onSetName: (String) -> String?,
    onOpenHelp: () -> Unit,
    onClearHistory: () -> Unit,
) {
    val palette = floralColors
    var nameDialogOpen by remember { mutableStateOf(false) }
    var clearDialogOpen by remember { mutableStateOf(false) }
    val active = updateStatus.stage == UpdateManager.Stage.CHECKING ||
        updateStatus.stage == UpdateManager.Stage.DOWNLOADING ||
        updateStatus.stage == UpdateManager.Stage.APPLYING ||
        updateStatus.stage == UpdateManager.Stage.INSTALLING

    if (nameDialogOpen) {
        var input by remember(userName) { mutableStateOf(userName.orEmpty()) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { nameDialogOpen = false },
            shape = RoundedCornerShape(26.dp),
            containerColor = palette.surface,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textPrimary,
            title = {
                Text(
                    text = Loc.t("Your name"),
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.textPrimary,
                )
            },
            text = {
                Column {
                    OutlinedTextField(
                        value = input,
                        onValueChange = {
                            input = it
                            error = null
                        },
                        singleLine = true,
                        label = { Text(Loc.t("Name or nickname")) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    error?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.heart,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val problem = onSetName(input)
                        if (problem == null) nameDialogOpen = false else error = problem
                    },
                    enabled = input.isNotBlank(),
                ) {
                    Text(Loc.t("Save"), fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { nameDialogOpen = false }) { Text(Loc.t("Cancel")) }
            },
        )
    }

    if (clearDialogOpen) {
        AlertDialog(
            onDismissRequest = { clearDialogOpen = false },
            shape = RoundedCornerShape(26.dp),
            containerColor = palette.surface,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textPrimary,
            title = {
                Text(
                    text = Loc.t("Clear listening history?"),
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.textPrimary,
                )
            },
            text = {
                Text(
                    text = Loc.t("Recently played and Most played will be reset. Your music, playlists and favorites stay."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        clearDialogOpen = false
                        onClearHistory()
                    },
                ) {
                    Text(Loc.t("Clear"), fontWeight = FontWeight.SemiBold, color = palette.heart)
                }
            },
            dismissButton = {
                TextButton(onClick = { clearDialogOpen = false }) { Text(Loc.t("Cancel")) }
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "settingsHeader") {
            Column(modifier = Modifier.padding(horizontal = 8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FloralMark(modifier = Modifier.size(28.dp), tint = palette.accent)
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = Loc.t("FLORAL SETTINGS"),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = Loc.t("Settings"),
                    style = MaterialTheme.typography.headlineLarge,
                    color = palette.textPrimary,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = Loc.t("Updates, always-on display, feedback and help."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                )
            }
        }

        item(key = "language") {
            SettingsCard(title = Loc.t("Language"), icon = Icons.Rounded.Language) {
                Text(
                    text = Loc.t("Picks Spanish (Mexico) when your internet location is in Mexico. You can change it any time."),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                )
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppLanguage.entries.forEach { lang ->
                        val selectedLang = lang == language
                        val langLabel = when (lang) {
                            AppLanguage.AUTO -> Loc.t("Auto (by location)")
                            AppLanguage.ENGLISH -> Loc.t("English")
                            AppLanguage.SPANISH_MX -> Loc.t("Español (México)")
                        }
                        Surface(
                            onClick = { if (!selectedLang) onSetLanguage(lang) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selectedLang) palette.accentSoft else palette.surfaceMuted.copy(alpha = 0.6f),
                            contentColor = palette.textPrimary,
                            border = if (selectedLang) BorderStroke(1.dp, palette.accent.copy(alpha = 0.4f)) else null,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = langLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (selectedLang) palette.accent else palette.textPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                if (selectedLang) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = Loc.t("Selected"),
                                        tint = palette.accent,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = detectedCountry?.let { Loc.f("Detected location: %s", it) }
                        ?: Loc.t("Detected location: unknown"),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                )
            }
        }

        item(key = "updates") {
            SettingsCard(title = Loc.t("Updates"), icon = Icons.Rounded.Download) {
                Text(
                    text = "Floral $currentVersion",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = Loc.t("Updates never download by themselves. Floral tells you when one is ready."),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                )
                if (updateRelease != null) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = palette.accentSoft,
                        contentColor = palette.textPrimary,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = Loc.f("Version %s is ready", updateRelease.version),
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (updateRelease.patchUrl != null) {
                                    Loc.f("Small patch: %s\nFull APK: %s", UpdateManager.formatSize(updateRelease.patchSize), UpdateManager.formatSize(updateRelease.apkSize))
                                } else {
                                    Loc.f("Full APK: %s", UpdateManager.formatSize(updateRelease.apkSize))
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary,
                            )
                            if (active) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = updateStatus.text.ifBlank { Loc.t("Updating…") },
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
                                SettingsActionButton(
                                    text = if (updateRelease.patchUrl != null) {
                                        Loc.f("Update now · %s", UpdateManager.formatSize(updateRelease.patchSize))
                                    } else {
                                        Loc.f("Update now · %s", UpdateManager.formatSize(updateRelease.apkSize))
                                    },
                                    icon = Icons.Rounded.Download,
                                    primary = true,
                                    onClick = onStartUpdate,
                                )
                            }
                        }
                    }
                }
                if (updateStatus.stage == UpdateManager.Stage.FAILED) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = updateStatus.text.ifBlank { Loc.t("Update failed") },
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.heart,
                    )
                }
                if (!active) {
                    Spacer(Modifier.height(12.dp))
                    SettingsActionButton(
                        text = if (updateRelease != null) Loc.t("Check again") else Loc.t("Check for updates"),
                        icon = Icons.Rounded.Refresh,
                        primary = false,
                        onClick = onCheckUpdate,
                    )
                }
                if (lastCheckMessage.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = lastCheckMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                    )
                }
            }
        }

        item(key = "aod") {
            SettingsCard(title = Loc.t("Always-on display brightness"), icon = Icons.Rounded.AutoAwesome) {
                Text(
                    text = if (aodBrightnessMode == AodBrightnessMode.AUTO) {
                        Loc.t("Auto follows the light around you and the time of day: dim at night and in the dark, brighter in daylight.")
                    } else {
                        aodBrightnessMode.description + "."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                )
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AodBrightnessMode.entries.forEach { mode ->
                        val selected = mode == aodBrightnessMode
                        Surface(
                            onClick = { if (!selected) onSetAodBrightnessMode(mode) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) palette.accentSoft else palette.surfaceMuted.copy(alpha = 0.6f),
                            contentColor = palette.textPrimary,
                            border = if (selected) BorderStroke(1.dp, palette.accent.copy(alpha = 0.4f)) else null,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (selected) palette.accent else palette.textPrimary,
                                    )
                                    Text(
                                        text = mode.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.textSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = Loc.t("Selected"),
                                        tint = palette.accent,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "haptics") {
            SettingsCard(title = Loc.t("Haptics"), icon = Icons.Rounded.Vibration) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = Loc.t("Touch feedback"),
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = Loc.t("A small vibration when you tap buttons and songs."),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = hapticsEnabled,
                        onCheckedChange = onSetHaptics,
                    )
                }
            }
        }

        item(key = "personal") {
            SettingsCard(title = Loc.t("Personal"), icon = Icons.Rounded.Edit) {
                SettingsRow(
                    title = if (userName.isNullOrBlank()) Loc.t("Set your name") else Loc.f("Name: %s", userName.orEmpty()),
                    subtitle = Loc.t("How Floral greets you on Home"),
                    onClick = { nameDialogOpen = true },
                )
                Spacer(Modifier.height(6.dp))
                SettingsRow(
                    title = Loc.t("Listening history"),
                    subtitle = if (historyCount == 0) Loc.t("No songs played yet") else Loc.f("%d songs in your history", historyCount),
                    enabled = historyCount > 0,
                    onClick = { clearDialogOpen = true },
                )
            }
        }

        item(key = "help") {
            SettingsCard(title = Loc.t("Help and tutorial"), icon = Icons.Rounded.HelpOutline) {
                Text(
                    text = Loc.t("Learn how import, lyrics, gestures and the always-on display work. Open it again any time."),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                )
                Spacer(Modifier.height(12.dp))
                SettingsActionButton(
                    text = Loc.t("Open help and tutorial"),
                    icon = Icons.Rounded.HelpOutline,
                    primary = true,
                    onClick = onOpenHelp,
                )
            }
        }

        item(key = "about") {
            SettingsCard(title = Loc.t("About"), icon = Icons.Rounded.History) {
                Text(
                    text = "Floral $currentVersion · ${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.RELEASE}",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit,
) {
    val palette = floralColors
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = palette.surface,
        contentColor = palette.textPrimary,
        border = BorderStroke(1.dp, palette.divider.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val palette = floralColors
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        color = palette.surfaceMuted.copy(alpha = if (enabled) 0.6f else 0.35f),
        contentColor = palette.textPrimary,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) palette.textPrimary else palette.textTertiary,
            )
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        }
    }
}

@Composable
private fun SettingsActionButton(
    text: String,
    icon: ImageVector,
    primary: Boolean,
    onClick: () -> Unit,
) {
    val palette = floralColors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (primary) palette.accent else androidx.compose.ui.graphics.Color.Transparent,
        contentColor = if (primary) palette.onAccent else palette.accent,
        border = if (primary) null else BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(text = text, style = MaterialTheme.typography.labelLarge)
        }
    }
}
