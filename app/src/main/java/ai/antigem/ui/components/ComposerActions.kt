// Adapted from Mangi-11/Eta 0fbbd4b, AgentChatInputBar.kt, 2026-12-16, GPL-3.0.
package ai.antigem.ui.components

import ai.antigem.domain.model.ModelQuota
import ai.antigem.i18n.L
import ai.antigem.theme.AppColors
import ai.antigem.theme.ChatType
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Send
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

internal enum class ComposerAction { Inactive, Record, Transcribe, Send, Queue, Stop }

@Composable
internal fun ComposerActions(
    name: String,
    quota: ModelQuota?,
    familyColor: Color,
    onModel: () -> Unit,
    onAttach: () -> Unit,
    onCall: (() -> Unit)?,
    callActive: Boolean,
    onDictate: (() -> Unit)?,
    action: ComposerAction,
    blocked: String?,
    warning: Boolean,
    separateStop: Boolean,
    onStop: () -> Unit,
    onSuggestPlan: (String) -> Unit,
    onPrimary: () -> Unit
) {
    val button = if (rememberTalkBackOn()) 48.dp else 40.dp
    val colors = MaterialTheme.colorScheme
    val choices = LocalComposerChoices.current
    val feedback = androidx.compose.ui.platform.LocalHapticFeedback.current
    val callLabel = if (callActive) L.components.chatInputBar.openVoiceCall else L.components.chatInputBar.startVoiceCall
    val dictateLabel = L.components.chatInputBar.liveDictation
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val modelSpace = with(LocalDensity.current) { 96.sp.toDp() }
        val buttons = 4 + (if (separateStop) 1 else 0) + (if (onCall != null) 1 else 0) + (if (onDictate != null) 1 else 0)
        val overflow = onCall != null && onDictate != null && maxWidth < button * buttons + modelSpace
        val reserved = button * (if (overflow) buttons - 1 else buttons)
        val narrow = maxWidth - reserved < minOf(80.dp, modelSpace)
        val stacked = narrow && maxHeight >= 132.dp
        val model: @Composable (Modifier) -> Unit = { space ->
            Surface(
                onClick = {
                    feedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick)
                    onModel()
                },
                modifier = space.heightIn(min = 48.dp)
                    .then(if (choices == null) Modifier else Modifier.chatAnchor(choices.model, 14.dp)),
                shape = RoundedCornerShape(14.dp), color = Color.Transparent
            ) {
                ComposerModelLabel(name, quota, familyColor)
            }
        }
        Column {
            if (stacked) model(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                // Tiny floating windows can scroll secondary tools without moving Stop or Send.
                Row(
                    Modifier.weight(1f).then(if (narrow) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AttachButton(button, onAttach)
                    AgentControlsButton(button)
                    ProvidersButton(button, onSuggestPlan)
                    if (!stacked) model(if (narrow) Modifier.width(modelSpace) else Modifier.weight(1f))
                    if (overflow && onCall != null && onDictate != null) {
                        val anchor = rememberChatAnchor()
                        var open by remember(anchor) { mutableStateOf(false) }
                        IconButton({ open = true }, Modifier.size(button).chatAnchor(anchor, button / 2)) {
                            Icon(Icons.Default.MoreHoriz, "$callLabel, $dictateLabel", Modifier.size(24.dp).chatAnchorContent(anchor),
                                tint = if (callActive) colors.primary else colors.onSurface)
                        }
                        ChatDropdownMenu(anchor, open, { open = false }, visual = { Icon(Icons.Default.MoreHoriz, null) }) {
                            ChatMenuRow(callLabel, Icons.Rounded.HeadsetMic, active = callActive) { open = false; onCall() }
                            ChatMenuRow(dictateLabel, Icons.Rounded.GraphicEq) { open = false; onDictate() }
                        }
                    } else {
                        if (onCall != null) {
                            IconButton(onCall, Modifier.size(button).semantics { if (callActive) stateDescription = L.common.active }) {
                                Icon(Icons.Rounded.HeadsetMic, callLabel, Modifier.size(24.dp),
                                    tint = if (callActive) colors.primary else colors.onSurfaceVariant)
                            }
                        }
                        if (onDictate != null) {
                            IconButton(onDictate, Modifier.size(button)) {
                                Icon(Icons.Rounded.GraphicEq, dictateLabel, Modifier.size(24.dp), tint = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (separateStop) {
                    ComposerButton(ComposerAction.Stop, null, false, Modifier.size(button), onStop)
                }
                ComposerButton(action, blocked, warning, Modifier.size(button), onPrimary)
            }
        }
    }
}

@Composable
internal fun ComposerButton(
    action: ComposerAction,
    blocked: String?,
    warning: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val muted = blocked != null || action == ComposerAction.Inactive
    val fill by animateColorAsState(
        when {
            muted -> colors.onSurface.copy(alpha = if (colors.surface.luminance() < .5f) .10f else .06f)
            action == ComposerAction.Stop -> colors.onSurface
            warning -> AppColors.warning
            else -> colors.primary
        }, tween(160), label = "Composer action"
    )
    val ink = when {
        muted -> colors.onSurfaceVariant
        action == ComposerAction.Stop -> colors.surface
        warning -> if (AppColors.warning.luminance() > .18f) Color.Black else Color.White
        else -> colors.onPrimary
    }
    val label = when (action) {
        ComposerAction.Stop -> L.common.stop
        ComposerAction.Queue -> L.queue.add
        ComposerAction.Record -> L.components.chatInputBar.recordVoiceNote
        ComposerAction.Transcribe -> L.components.chatInputBar.recordAndTranscribe
        else -> L.common.send
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(Modifier.size(32.dp).background(fill, CircleShape), contentAlignment = Alignment.Center) {
            AnimatedContent(
                targetState = action,
                transitionSpec = {
                    (fadeIn(tween(130)) + scaleIn(tween(160), initialScale = .72f)) togetherWith
                        (fadeOut(tween(90)) + scaleOut(tween(110), targetScale = .72f))
                },
                contentAlignment = Alignment.Center,
                label = "Composer glyph"
            ) { glyph ->
                when (glyph) {
                    ComposerAction.Stop -> Icon(rememberSymbolPainter(MiuixIcons.Symbol.Close1), null, Modifier.size(15.dp), tint = ink)
                    ComposerAction.Queue -> Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, Modifier.size(20.dp), tint = ink)
                    ComposerAction.Record, ComposerAction.Transcribe -> Icon(Icons.Rounded.Mic, null, Modifier.size(20.dp), tint = ink)
                    else -> Icon(rememberSymbolPainter(MiuixIcons.Symbol.Send), null, Modifier.size(17.dp), tint = ink)
                }
            }
        }
        // Only the glyph animates. Replacing this target cancels a down in progress
        // if, for example, the agent finishes before a finger lifts from Queue.
        key(action, blocked, warning) {
            Box(Modifier.matchParentSize().clip(CircleShape)
                .clickable(enabled = action != ComposerAction.Inactive, role = Role.Button, onClick = onClick)
                .semantics {
                    contentDescription = label
                    if (blocked != null) stateDescription = blocked
                })
        }
    }
}

/** Use the space actually left by controls, voice and queue actions, including in a floating window. */
@Composable
private fun ComposerModelLabel(name: String, quota: ModelQuota?, familyColor: Color) {
    val left = quota?.pillRemaining
    val pct = quota?.pillText
    val density = androidx.compose.ui.platform.LocalDensity.current
    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = 3.dp).chatAnchorContent(LocalComposerChoices.current?.model),
        contentAlignment = Alignment.CenterStart
    ) {
        val stacked = left != null && pct != null && maxWidth < with(density) { 154.sp.toDp() }
        val showChevron = maxWidth >= with(density) { 96.sp.toDp() }
        val showIcon = maxWidth >= with(density) { 190.sp.toDp() }
        @Composable
        fun QuotaLabel() {
            if (quota != null && left != null && pct != null) {
                Text(
                    if (quota.pillIsWeekly) "7d $pct" else pct,
                    fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold,
                    color = lerp(ai.antigem.ui.models.quotaLeftColor(left), AppColors.onBackground, .22f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clearAndSetSemantics {
                        contentDescription = if (quota.pillIsWeekly) L.components.a11y.quotaLeftWeekly(pct)
                            else L.components.a11y.quotaLeft(pct)
                    }
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (showIcon) {
                Icon(Icons.Outlined.AutoAwesome, null, tint = familyColor, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
            }
            Column(Modifier.weight(1f, fill = false)) {
                Text(
                    name, modifier = Modifier.clearAndSetSemantics {
                        contentDescription = "$name, ${L.components.chatInputBar.switchModel}"
                    }, style = ChatType.effort, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (stacked) QuotaLabel()
            }
            if (!stacked && pct != null) {
                Spacer(Modifier.width(5.dp))
                QuotaLabel()
            }
            if (showChevron) {
                Spacer(Modifier.width(3.dp))
                Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

