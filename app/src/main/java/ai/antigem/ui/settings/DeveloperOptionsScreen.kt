package ai.antigem.ui.settings

import ai.antigem.BuildConfig
import ai.antigem.data.debug.DeveloperOptions
import ai.antigem.i18n.L
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.connections.ConnectionColumn
import ai.antigem.i18n.LanguageManager
import ai.antigem.ui.settings.search.SearchableSetting
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.automirrored.outlined.Subject
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings → Developer options (unlocked in About: the version, 7 taps). The master switch on top; beta updates that
 * stay on; Diagnostics & Performance, the app log and runtime info (pages of their own); a few testing tools.
 * [onTurnedOff]: the master switch went off (the page is gone); [onCloseSettings] closes Settings (replaying the setup).
 */
@Composable
internal fun DeveloperOptionsScreen(
    onNavigate: (SettingsSection) -> Unit,
    onTurnedOff: () -> Unit,
    onCloseSettings: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmReplay by remember { mutableStateOf(false) }
    var confirmRestart by remember { mutableStateOf(false) }

    if (confirmReplay) {
        AlertDialog(
            onDismissRequest = { confirmReplay = false },
            title = { Text(L.settings.developer.replaySetup) },
            text = { Text(L.settings.developer.replaySetupConfirm) },
            confirmButton = {
                Button(
                    onClick = {
                        confirmReplay = false
                        scope.launch { replaySetup(context); onCloseSettings() }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) { Text(L.settings.developer.replay, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirmReplay = false }) { Text(L.common.cancel) } }
        )
    }
    if (confirmRestart) {
        AlertDialog(
            onDismissRequest = { confirmRestart = false },
            title = { Text(L.settings.developer.restartApp) },
            text = { Text(L.settings.developer.restartConfirm) },
            confirmButton = {
                Button(
                    onClick = { confirmRestart = false; restartApp(context) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) { Text(L.common.restart, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirmRestart = false }) { Text(L.common.cancel) } }
        )
    }

    ConnectionColumn {
        // the master switch
        SettingsCardRow {
            SearchableSetting(
                SettingsSection.DEVELOPER, L.settings.developer.master, hint = L.settings.developer.masterHint,
                keywords = "developer mode debug hide"
            ) {
                DevSwitchRow(L.settings.developer.master, L.settings.developer.masterHint, DeveloperOptions.enabled) { on ->
                    scope.launch {
                        DeveloperOptions.setEnabled(context, on)
                        if (!on) {
                            if (LanguageManager.pseudo) LanguageManager.showPseudo(false)
                            ai.antigem.data.debug.PerfMeter.switchTo(false)
                            onTurnedOff()
                        }
                    }
                }
            }
        }

        SettingsCardRow {
            SearchableSetting(SettingsSection.DEVELOPER, L.settings.systemPages.updatesDisplay) {
                SettingsGroupLabel(L.settings.systemPages.updatesDisplay)
            }
            if (!BuildConfig.IS_ALPHA) SearchableSetting(
                SettingsSection.DEVELOPER, L.settings.developer.alwaysBeta, hint = L.settings.developer.alwaysBetaHint,
                keywords = "beta preview testing stable channel"
            ) {
                DevSwitchRow(L.settings.developer.alwaysBeta, L.settings.developer.alwaysBetaHint, DeveloperOptions.alwaysBetaSaved) { on ->
                    DeveloperOptions.setAlwaysBeta(context, on)
                }
            }
            if (!BuildConfig.IS_ALPHA) SettingsRule()
            SearchableSetting(
                SettingsSection.DEVELOPER, L.settings.developer.perfMeter, hint = L.settings.developer.perfMeterHint,
                keywords = "cpu process manager memory ram performance task overlay"
            ) {
                DevSwitchRow(L.settings.developer.perfMeter, L.settings.developer.perfMeterHint, ai.antigem.data.debug.PerfMeter.enabled) { on ->
                    ai.antigem.data.debug.PerfMeter.switchTo(on)
                }
            }
            SettingsRule()
            SearchableSetting(
                SettingsSection.DEVELOPER, L.settings.developer.pseudo, hint = L.settings.developer.pseudoHint,
                keywords = "translation language untranslated layout i18n"
            ) {
                DevSwitchRow(L.settings.developer.pseudo, L.settings.developer.pseudoHint, LanguageManager.pseudo) { on ->
                    scope.launch {
                        // en.json is read once (off the main thread), then the table is built from it
                        withContext(Dispatchers.Default) { LanguageManager.source() }
                        LanguageManager.showPseudo(on)
                    }
                }
            }
        }
        ai.antigem.ui.settings.home.DirectoryLinks(
            SettingsSection.DIAGNOSTICS to Icons.Outlined.Speed,
            SettingsSection.DEV_LOGS to Icons.AutoMirrored.Outlined.Subject,
            SettingsSection.DEV_RUNTIME to Icons.Outlined.Memory, open = onNavigate
        )
        SettingsCardRow {
            SearchableSetting(SettingsSection.DEVELOPER, L.settings.systemPages.actions) {
                SettingsGroupLabel(L.settings.systemPages.actions)
            }
            SearchableSetting(
                SettingsSection.DEVELOPER, L.settings.developer.replaySetup, hint = L.settings.developer.replaySetupHint,
                keywords = "onboarding welcome first launch"
            ) {
                DevActionRow(L.settings.developer.replaySetup, L.settings.developer.replaySetupHint, L.settings.developer.replay) {
                    confirmReplay = true
                }
            }
            SettingsRule()
            SearchableSetting(
                SettingsSection.DEVELOPER, L.settings.developer.resetNotices, hint = L.settings.developer.resetNoticesHint,
                keywords = "tips dialogs once reset"
            ) {
                DevActionRow(L.settings.developer.resetNotices, L.settings.developer.resetNoticesHint, L.settings.developer.showAgain) {
                    scope.launch {
                        val prefs = ai.antigem.data.preferences.AuthPreferences(context.applicationContext)
                        prefs.setHasSeenTerminalLauncherOnboarding(false)
                        ai.antigem.ui.onboarding.FirstSetup.showMenuTipAgain()
                        Toast.makeText(context, L.settings.developer.resetNoticesDone, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            SettingsRule()
            SearchableSetting(
                SettingsSection.DEVELOPER, L.settings.developer.restartApp, hint = L.settings.developer.restartHint,
                keywords = "reload relaunch kill"
            ) {
                DevActionRow(L.settings.developer.restartApp, L.settings.developer.restartHint, L.common.restart) {
                    confirmRestart = true
                }
            }
        }
    }
}

/** The setup again, its answers filled in from how the app is now (so finishing it unchanged keeps everything). */
private suspend fun replaySetup(context: Context) {
    val app = context.applicationContext
    val prefs = ai.antigem.data.preferences.AuthPreferences(app)
    val agents = ai.antigem.data.agent.AgentPreferences.enabledSync(app)
    val gemmy = prefs.isGemmyEnabled.first()
    val savedStyle = prefs.terminalLauncherStyle.first()
    val launcher = ai.antigem.data.preferences.TerminalLauncherManager
    ai.antigem.ui.onboarding.FirstSetup.replay(agents, gemmy, launcher.isLauncherEnabled(app), launcher.getLauncherStyle(app, savedStyle))
}

/** Closes the app and opens it again (as the network inspector's restart does). */
private fun restartApp(context: Context) {
    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    context.startActivity(Intent.makeRestartActivityTask(intent.component))
    Runtime.getRuntime().exit(0)
}

@Composable
internal fun DevCardTitle(icon: ImageVector, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Text(title, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DevSwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) =
    SettingsSwitch(title, checked, onChange, hint = subtitle, compact = true)

/** A tool: title and what it does, the whole row is the button ([action] names it, on the right and for TalkBack). */
@Composable
private fun DevActionRow(title: String, subtitle: String, action: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClickLabel = action, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, fontSize = 11.5.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
        }
        Text(action, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
    }
}
