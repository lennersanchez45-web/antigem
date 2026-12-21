package ai.antigem.ui.onboarding

import ai.antigem.data.preferences.TerminalLauncherManager
import ai.antigem.data.updater.AppUpdateInfo
import ai.antigem.domain.model.AgentKind
import ai.antigem.i18n.L
import ai.antigem.i18n.LanguageManager
import ai.antigem.i18n.LanguageRepo
import ai.antigem.theme.AppColors
import ai.antigem.theme.isAppInDarkTheme
import ai.antigem.ui.agents.AgentMark
import ai.antigem.ui.agents.AgentSelector
import ai.antigem.ui.components.AppPermissionsCard
import ai.antigem.ui.components.ArenitaPreview
import ai.antigem.ui.components.chatGlass
import ai.antigem.ui.components.label
import ai.antigem.ui.components.rememberAppPermissionsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ------------------------------------------------------------------ welcome

/**
 * The first page: what AntiGem is, the language button (top corner; opens [onOpenLanguage]), a suggestion to use the
 * phone's own language when the community has translated the app into it, and a newer app version when there is one.
 */
@Composable
internal fun WelcomeStep(updateInfo: AppUpdateInfo?, onOpenUpdate: () -> Unit, onOpenLanguage: () -> Unit, onNext: () -> Unit) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { runCatching { LanguageManager.refreshList() } } }
    val current = LanguageManager.languages.firstOrNull { it.id == LanguageManager.currentId }
    val currentLabel = current?.let { it.nativeName.ifBlank { it.name } } ?: "English"

    // the phone speaks another language: is the app translated into it? (only then is the list fetched)
    val phoneLanguage = remember { java.util.Locale.getDefault().language.lowercase() }
    LaunchedEffect(phoneLanguage) {
        if (phoneLanguage.isNotEmpty() && phoneLanguage != LanguageManager.ENGLISH) LanguageRepo.refresh(maxAgeMs = 10 * 60_000L)
    }
    val suggestion = if (phoneLanguage.isEmpty() || phoneLanguage == LanguageManager.ENGLISH || LanguageManager.currentId != LanguageManager.ENGLISH) null
    else LanguageRepo.packs.filter { it.code.substringBefore('-').substringBefore('_').lowercase() == phoneLanguage }.maxByOrNull { it.percent }
    var switching by remember { mutableStateOf(false) }

    SetupBody(
        centerContent = true,
        top = { page -> WelcomeLanguageButton(page, currentLabel, onOpenLanguage) },
        bottom = {
            SetupPrimaryButton(L.settings.fullScreenLocalToolsInstaller.getStarted, onNext, icon = Icons.AutoMirrored.Filled.ArrowForward)
        }
    ) {
        WelcomeLogo()
        Spacer(Modifier.height(16.dp))
        Text(
            L.onboarding.steps.welcomeTitle,
            fontSize = 30.sp,
            lineHeight = 36.sp,
            letterSpacing = (-.65).sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() }.staggerIn(0)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            L.onboarding.steps.welcomeSubtitle,
            fontSize = 15.sp,
            lineHeight = 21.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp).staggerIn(1)
        )
        Spacer(Modifier.height(24.dp))
        Column(
            Modifier.fillMaxWidth().staggerIn(2)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, SetupShape)
                .padding(16.dp)
        ) {
            FeatureRow(Icons.Outlined.SmartToy, L.onboarding.steps.featureAgentsTitle, L.onboarding.steps.featureAgentsText)
            Spacer(Modifier.height(14.dp))
            FeatureRow(Icons.Outlined.Terminal, L.onboarding.steps.featureLinuxTitle, L.onboarding.steps.featureLinuxText)
            Spacer(Modifier.height(14.dp))
            FeatureRow(Icons.Outlined.Tune, L.onboarding.steps.featureChoiceTitle, L.onboarding.steps.featureChoiceText)
        }
        AnimatedVisibility(visible = suggestion != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            val pack = suggestion
            if (pack != null) {
                SetupCard(Modifier.padding(top = 12.dp), tint = MaterialTheme.colorScheme.primary) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RowIcon(Icons.Outlined.Translate)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(L.onboarding.steps.languageSuggest(pack.label), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AppColors.onBackground)
                            Text(L.onboarding.steps.languageSuggestPercent(pack.percent), fontSize = 12.sp, color = AppColors.textSecondary)
                        }
                        Spacer(Modifier.width(8.dp))
                        if (switching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else SetupTextButton(L.onboarding.steps.useLanguage, {
                            switching = true
                            scope.launch { useLanguagePack(pack); switching = false }
                        }, Modifier)
                    }
                }
            }
        }
        if (updateInfo != null) {
            SetupCard(Modifier.padding(top = 12.dp).staggerIn(3), tint = AppColors.info) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RowIcon(Icons.Outlined.SystemUpdate, AppColors.info)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(L.onboarding.steps.updateAvailable(updateInfo.versionName), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AppColors.onBackground)
                        Text(L.onboarding.steps.updateFirst, fontSize = 12.sp, color = AppColors.textSecondary)
                    }
                    Spacer(Modifier.width(8.dp))
                    SetupTextButton(L.common.update, onOpenUpdate, Modifier)
                }
            }
        }
    }
}

@Composable
internal fun FeatureRow(icon: ImageVector, title: String, text: String) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = colors.onSurface)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
            Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = colors.onSurfaceVariant)
        }
    }
}

// ------------------------------------------------------------------ permissions

/** Step 1: notifications (needed: the agents keep working in the background), files and microphone (optional). */
@Composable
internal fun PermissionsStep(onNext: () -> Unit) {
    val state = rememberAppPermissionsState()
    SetupPage(
        icon = Icons.Outlined.NotificationsActive,
        title = L.onboarding.steps.permsTitle,
        subtitle = L.onboarding.steps.permsSubtitle,
        bottom = {
            // one button: asks for notifications first, then goes on
            SetupPrimaryButton(
                text = if (state.notification) L.common.continueText else L.onboarding.steps.allowNotifications,
                onClick = { if (state.notification) onNext() else state.requestNotification() },
                icon = if (state.notification) Icons.AutoMirrored.Filled.ArrowForward else Icons.Outlined.NotificationsActive
            )
        }
    ) {
        AppPermissionsCard(state, Modifier.staggerIn(2), panel = Modifier.chatGlass(SetupShape)) { onAllow ->
            PermissionAllowButton(onAllow)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            L.components.appPermissions.youCanChangeTheseAnytimeIn,
            fontSize = 12.sp,
            color = AppColors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.staggerIn(3)
        )
    }
}

// ------------------------------------------------------------------ agents

/** Step 3: which agents the app runs (the same cards as Settings → Agents). Applied when the setup finishes. */
@Composable
internal fun AgentsStep(selected: Set<AgentKind>, onSelect: (Set<AgentKind>) -> Unit, waitingForPlace: Boolean, onNext: () -> Unit) {
    SetupPage(
        icon = null,
        hero = {
            BoxWithConstraints {
                val markSize = ((maxWidth - 36.dp) / AgentKind.entries.size).coerceIn(12.dp, 28.dp)
                Row(
                    Modifier.chatGlass(CircleShape).padding(8.dp).clearAndSetSemantics { },
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AgentKind.entries.forEach { AgentMark(it, size = markSize) }
                }
            }
        },
        title = L.agents.setupUi.chooseYourAgents,
        subtitle = L.agents.setupUi.tickTheCodingAgentsYouWant,
        bottom = {
            SetupPrimaryButton(
                text = when (selected.size) {
                    0 -> L.agents.setupUi.pickAtLeastOneAgent
                    1 -> L.agents.setupUi.continueWithValue(selected.first().label())
                    else -> L.agents.setupUi.continueWithSelectedcountAgents(selected.size)
                },
                enabled = selected.isNotEmpty(),
                onClick = onNext
            )
        }
    ) {
        AgentSelector(selected, onSelect, modifier = Modifier.staggerIn(2), allowEmpty = true) {
            Modifier.chatGlass(SetupShape)
        }
        if (waitingForPlace) {
            Spacer(Modifier.height(12.dp))
            Text(L.onboarding.steps.agentsLater, fontSize = 12.sp, lineHeight = 17.sp, color = AppColors.textSecondary, textAlign = TextAlign.Center)
        }
    }
}

// ------------------------------------------------------------------ look

/** Step 4 follows the current system appearance until a card is picked. */
@Composable
internal fun LookStep(
    onThemeMode: (String) -> Unit,
    gemmy: Boolean,
    onGemmy: (Boolean) -> Unit,
    terminalIcon: Boolean,
    terminalStyle: String,
    onTerminal: (Boolean, String) -> Unit,
    onNext: () -> Unit
) {
    SetupPage(
        icon = Icons.Outlined.Palette,
        title = L.onboarding.steps.lookTitle,
        subtitle = L.onboarding.steps.lookSubtitle,
        bottom = { SetupPrimaryButton(L.common.continueText, onNext, icon = Icons.AutoMirrored.Filled.ArrowForward) }
    ) {
        SetupModePicker(onThemeMode)
        Spacer(Modifier.height(18.dp))
        SetupCard(Modifier.staggerIn(3)) {
            SetupSwitchRow(
                title = L.onboarding.gemmyIntro.showGemmy,
                subtitle = if (gemmy) L.onboarding.gemmyIntro.itWillFloatOnYourScreens else L.onboarding.gemmyIntro.itStaysHidden,
                checked = gemmy,
                onChange = onGemmy,
                leading = {
                    Box(Modifier.size(56.dp).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
                        ArenitaPreview(zoom = 0.85f, modifier = Modifier.alpha(if (gemmy) 1f else 0.4f))
                    }
                }
            )
            HorizontalDivider(Modifier.padding(vertical = 14.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .1f))
            SetupSwitchRow(
                title = L.onboarding.terminalLauncherOnboarding.standaloneTerminalAppIcon,
                subtitle = L.onboarding.terminalLauncherOnboarding.placesADedicatedIconInYour,
                checked = terminalIcon,
                onChange = { onTerminal(it, terminalStyle) },
                leading = {
                    Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Terminal, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
            )
            AnimatedVisibility(visible = terminalIcon, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        TerminalLauncherManager.STYLE_ANTITERM to "AntiTerm",
                        TerminalLauncherManager.STYLE_TERMUX to L.common.termux
                    ).forEach { (style, name) ->
                        val on = terminalStyle == style
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent,
                            border = BorderStroke(if (on) 1.5.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else AppColors.border.copy(alpha = 0.6f)),
                            modifier = Modifier.weight(1f).setupGlass(16)
                                .selectable(selected = on, role = Role.RadioButton) { onTerminal(true, style) }
                        ) {
                            Text(
                                name,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                color = if (on) MaterialTheme.colorScheme.primary else AppColors.onBackground,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ done

/**
 * The last page: a check drawn in, one burst of confetti, a short vibration, and what was set up, row by row. The
 * only place that says "You're all set". [onFinish] opens the app (or Settings on the server / PC page).
 */
@Composable
internal fun DoneStep(
    linux: FirstSetup.Linux?,
    agents: Set<AgentKind>,
    gemmy: Boolean,
    terminalIcon: Boolean,
    finishing: Boolean,
    onFinish: () -> Unit
) {
    val view = LocalView.current
    LaunchedEffect(Unit) {
        delay(620)
        confirmHaptic(view)
    }
    Box(Modifier.fillMaxSize()) {
        SetupPage(
            icon = null,
            tint = AppColors.success,
            hero = { AnimatedCheckMark(size = 120.dp, color = AppColors.success) },
            title = L.settings.fullScreenLocalToolsInstaller.youreAllSet,
            subtitle = L.onboarding.steps.doneSubtitle,
            bottom = {
                SetupPrimaryButton(
                    text = when (linux) {
                        FirstSetup.Linux.SERVER -> L.onboarding.steps.setUpServerMode
                        FirstSetup.Linux.PC -> L.settings.dialog.connectToPc
                        else -> L.onboarding.steps.startUsing
                    },
                    enabled = !finishing,
                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                    onClick = onFinish
                )
            }
        ) {
            SetupCard(Modifier.staggerIn(2)) {
                val rows = buildList {
                    add(
                        Triple(
                            L.onboarding.steps.sumLinux,
                            when (linux) {
                                FirstSetup.Linux.INSTALLED -> L.onboarding.steps.sumLinuxInstalled
                                FirstSetup.Linux.CHROOT -> L.common.ubuntuChroot
                                FirstSetup.Linux.SERVER -> L.onboarding.steps.sumLinuxServer
                                FirstSetup.Linux.PC -> L.onboarding.steps.sumLinuxPc
                                FirstSetup.Linux.SKIPPED, null -> L.onboarding.steps.sumLinuxSkipped
                            },
                            linux == FirstSetup.Linux.INSTALLED || linux == FirstSetup.Linux.CHROOT
                        )
                    )
                    add(Triple(L.settings.dialog.agents, agents.joinToString(", ") { it.label() }, true))
                    add(Triple(L.common.theme, if (isAppInDarkTheme()) L.settings.dialog.dark else L.settings.dialog.light, true))
                    add(Triple(L.onboarding.steps.sumGemmy, if (gemmy) L.common.on else L.common.off, true))
                    add(Triple(L.onboarding.steps.sumTerminalIcon, if (terminalIcon) L.common.on else L.common.off, true))
                }
                rows.forEachIndexed { i, (label, value, ok) ->
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 2.dp), color = AppColors.border.copy(alpha = 0.4f))
                    SummaryRow(label, value, ok, Modifier.staggerIn(3 + i))
                }
            }
            if (linux == FirstSetup.Linux.SERVER || linux == FirstSetup.Linux.PC) {
                Spacer(Modifier.height(12.dp))
                Text(
                    if (linux == FirstSetup.Linux.SERVER) L.onboarding.steps.doneNextServer else L.onboarding.steps.doneNextPc,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    color = AppColors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.staggerIn(10)
                )
            }
        }
        ConfettiBurst()
    }
}

/** One line of the summary: a check (or "!" for something left to do), what, and what was picked. */
@Composable
private fun SummaryRow(label: String, value: String, ok: Boolean, modifier: Modifier = Modifier) {
    val tint = if (ok) AppColors.success else AppColors.warning
    Row(modifier.fillMaxWidth().padding(vertical = 8.dp).semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            if (ok) Icon(Icons.Default.Check, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
            else Text("!", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = tint)
        }
        Spacer(Modifier.width(12.dp))
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = AppColors.onBackground, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(
            value,
            fontSize = 13.sp,
            color = AppColors.textSecondary,
            textAlign = TextAlign.End,
            lineHeight = 18.sp,
            modifier = Modifier.weight(1.3f)
        )
    }
}
