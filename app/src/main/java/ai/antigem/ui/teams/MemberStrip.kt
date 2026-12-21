package ai.antigem.ui.teams

import ai.antigem.ui.components.AppModalBottomSheet
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.teams.ChatKind
import ai.antigem.data.teams.Member
import ai.antigem.data.teams.TeamChat
import ai.antigem.data.teams.TeamCore
import ai.antigem.data.teams.health.MemberHealth
import ai.antigem.i18n.L
import ai.antigem.theme.AppColors
import ai.antigem.ui.chat.ChatViewModel
import kotlinx.coroutines.launch

/**
 * Compact collapsible member pill above the input bar on a member's DM chat.
 * Collapsed by default (~28dp pill) so it barely takes vertical space; tapping expands a sleek
 * card with role, live state and shortcuts to the profile and unlink action.
 */
@Composable
fun TeamMemberStrip(vm: ChatViewModel, chatId: String?) {
    val version by TeamCore.version.collectAsState()
    val pending by TeamCore.pending.collectAsState()
    val m = remember(chatId, version, pending) { if (TeamCore.attached) TeamCore.memberOfChat(chatId) else null } ?: return
    val agent by vm.activeAgent.collectAsState()
    val model by vm.selectedModelId.collectAsState()
    val h = remember(m, version, agent, model) { MemberHealth.check(vm, TeamCore.screenMember(m, agent), dm = true) }
    val working = remember(m.id, version) { TeamCore.isWorking(m.id) }
    val isNew = chatId != null && chatId in pending
    var expanded by remember(chatId, m.id) { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(if (expanded) 180f else 0f, label = "memberPillChevron")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val pillBorder = when {
                !h.ok && !m.paused -> MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                expanded -> TeamsAccent.copy(alpha = 0.55f)
                else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            }
            val pillBg = when {
                !h.ok && !m.paused -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                expanded -> TeamsAccent.copy(alpha = 0.10f)
                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = pillBg,
                border = BorderStroke(1.dp, pillBorder),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(role = Role.Button) { expanded = !expanded }
            ) {
                Row(
                    modifier = Modifier.padding(start = 5.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MemberFace(m, 20.dp, faceStateOf(m.id, m.paused, working, h.ok))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = m.name,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isNew) {
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = L.teams.memberStrip.newTag,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TeamsAccent
                        )
                    } else if (working) {
                        Spacer(Modifier.width(5.dp))
                        Box(Modifier.size(6.dp).clip(CircleShape).background(AppColors.success))
                    } else if (!h.ok && !m.paused) {
                        Spacer(Modifier.width(5.dp))
                        Box(Modifier.size(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error))
                    }
                    Spacer(Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp).rotate(chevronRotation)
                    )
                }
            }

            if (isNew) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { TeamCore.unlinkEmptyChat(chatId) }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = L.teams.memberStrip.unlink,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 2.dp)
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MemberFace(m, 36.dp, faceStateOf(m.id, m.paused, working, h.ok))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = listOf(m.name, m.role).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val modelShort = h.model.substringAfterLast('/').ifBlank { L.teams.member.defaultModel }
                            val statusText = when {
                                isNew -> L.teams.memberStrip.newChatWithNameYourFirst(m.name)
                                m.paused -> L.common.paused
                                working -> TeamCore.stateLine(m.id).replaceFirstChar { it.uppercase() }
                                !h.ok -> L.teams.memberStrip.cantWorkReason(h.reason)
                                else -> "${MemberHealth.agentName(agent)} · $modelShort"
                            }
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                color = if (!h.ok && !m.paused) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MemberActionChip(
                            icon = Icons.Outlined.Person,
                            label = L.teams.memberStrip.profile,
                            onClick = { expanded = false; TeamsNav.open(m.id) }
                        )
                        if (isNew) {
                            MemberActionChip(
                                icon = Icons.Outlined.Close,
                                label = L.teams.memberStrip.unlink,
                                onClick = { expanded = false; TeamCore.unlinkEmptyChat(chatId) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemberActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    accent: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (accent) TeamsAccent else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (accent) TeamsAccent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, if (accent) TeamsAccent.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (accent) TeamsAccent else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/** New-chat picker. The normal composer owns the agent and model. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeamNewChatSheet(
    onPickMember: (Member) -> Unit,
    linkedMemberId: String?,
    onDismiss: () -> Unit,
    onSelectGroupChat: (String) -> Unit,
    onNewGroupChat: () -> Unit,
    onNewMultiAgent: () -> Unit,
    onOpenTeamsHub: () -> Unit
) {
    val members by TeamCore.members.collectAsState()
    val version by TeamCore.version.collectAsState()
    val chats = remember(version) {
        if (TeamCore.attached) TeamCore.chats().filter { it.kind != ChatKind.SIDE } else emptyList()
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    AppModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            // Sheet Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(TeamsAccent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    TeamsEmblemIcon(20.dp, TeamsAccent)
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = L.teams.picker.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (members.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = TeamsAccent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, TeamsAccent.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(role = Role.Button) { onDismiss(); onNewGroupChat() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, tint = TeamsAccent, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = L.teams.picker.newGroup,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TeamsAccent
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(role = Role.Button) { onDismiss(); onOpenTeamsHub() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = L.teams.picker.hub,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                item(key = "multi_agent") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = TeamsAccent.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, TeamsAccent.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .clickable(role = Role.Button) { onDismiss(); onNewMultiAgent() }
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Bolt, null, tint = TeamsAccent, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(L.teams.multiAgent.newMultiAgent, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface)
                                Text(L.teams.multiAgent.sheetHint, fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                if (members.isNotEmpty()) {
                    item(key = "hdr_members") { SheetSectionHeader(title = L.teams.screen.people) }
                    items(members, key = { "m_" + it.id }) { m ->
                        SheetMemberRow(m, version, selected = m.id == linkedMemberId) {
                            onDismiss()
                            onPickMember(m)
                        }
                    }
                }

                if (chats.isNotEmpty()) {
                    item(key = "hdr_chats") {
                        SheetSectionHeader(
                            title = L.teams.picker.groupAndTeamChats,
                            dotColor = TeamsAccent,
                            topPadding = if (members.isNotEmpty()) 12.dp else 2.dp
                        )
                    }
                    items(chats, key = { "c_" + it.id }) { ch ->
                        SheetGroupChatRow(ch = ch, version = version) {
                            onDismiss()
                            onSelectGroupChat(ch.id)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetSectionHeader(
    title: String,
    dotColor: androidx.compose.ui.graphics.Color? = null,
    topPadding: androidx.compose.ui.unit.Dp = 4.dp
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 6.dp, top = topPadding, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dotColor != null) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = title.uppercase(),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
        )
    }
}

@Composable
private fun SheetMemberRow(
    m: Member,
    version: Long,
    selected: Boolean,
    onClick: () -> Unit
) {
    val working = remember(m.id, version) { TeamCore.isWorking(m.id) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) TeamsAccent.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (selected) TeamsAccent.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MemberFace(m, 38.dp, faceStateOf(m.id, m.paused, working, true))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = m.name,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (m.paused || m.role.isNotBlank()) {
                    Text(
                        text = if (m.paused) L.common.paused else m.role,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(TeamsAccent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = L.teams.picker.selected,
                        tint = androidx.compose.ui.graphics.Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetGroupChatRow(ch: TeamChat, version: Long, onClick: () -> Unit) {
    val faces = remember(ch.memberIds, version) { ch.memberIds.mapNotNull { TeamCore.member(it) }.take(3) }
    val unread = remember(ch, version) { TeamCore.unread(ch) }
    val last = remember(ch.id, version) { TeamCore.lines(ch.id, 1).lastOrNull() }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StackedMemberFaces(faces = faces, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = ch.title,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = TeamsAccent.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = if (ch.kind == ChatKind.TEAM) L.teams.drawer.teamLabel else L.teams.drawer.groupLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TeamsAccent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
                val preview = last?.let { l ->
                    val who = when (l.speaker) {
                        "user" -> "You"
                        "core" -> "Arenita"
                        else -> TeamCore.member(l.speaker)?.name ?: ""
                    }
                    "$who: ${l.text}"
                } ?: if (ch.memberIds.size == 1) L.teams.teamChat.oneMember else L.teams.teamChat.membersCount(ch.memberIds.size)
                Text(
                    text = preview,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (unread > 0) {
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(8.dp).clip(CircleShape).background(TeamsAccent))
            }
        }
    }
}

/** Compact overlapping face stack used in group chat rows, headers, and pickers. */
@Composable
fun StackedMemberFaces(
    faces: List<Member>,
    size: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    if (faces.isEmpty()) {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(TeamsAccent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            TeamsEmblemIcon(size * 0.62f, TeamsAccent)
        }
        return
    }
    if (faces.size == 1) {
        MemberFace(faces[0], size, modifier = modifier)
        return
    }
    val shown = faces.take(3)
    val faceSize = if (shown.size == 2) size * 0.68f else size * 0.60f
    val step = (size - faceSize) / (shown.size - 1).coerceAtLeast(1)
    Box(modifier = modifier.size(size)) {
        shown.forEachIndexed { idx, member ->
            MemberFace(
                member = member,
                size = faceSize,
                modifier = Modifier.padding(start = step * idx, top = step * idx)
            )
        }
    }
}

/** Lightweight overlay triggers for Teams pickers opened from ChatScreen or the sidebar. */
object TeamsOverlayState {
    val showNewChatPicker = kotlinx.coroutines.flow.MutableStateFlow(false)
    val showNewGroup = kotlinx.coroutines.flow.MutableStateFlow(false)
    val showNewMulti = kotlinx.coroutines.flow.MutableStateFlow(false)
    val showMemberPick = kotlinx.coroutines.flow.MutableStateFlow(false)
}

/** Hosts the New Chat Teams picker sheet, New Group dialog, and Member DM picker inside ChatScreen. */
@Composable
fun TeamsMainOverlays(
    vm: ChatViewModel,
    currentChatId: String?
) {
    val showPicker by TeamsOverlayState.showNewChatPicker.collectAsState()
    val showNewGroup by TeamsOverlayState.showNewGroup.collectAsState()
    val showNewMulti by TeamsOverlayState.showNewMulti.collectAsState()
    val showMemberPick by TeamsOverlayState.showMemberPick.collectAsState()
    val members by TeamCore.members.collectAsState()
    val pending by TeamCore.pending.collectAsState()
    val version by TeamCore.version.collectAsState()
    val linkedMemberId = remember(currentChatId, pending, version) {
        if (TeamCore.attached) TeamCore.memberOfChat(currentChatId)?.id else null
    }
    val scope = rememberCoroutineScope()

    if (showPicker) {
        TeamNewChatSheet(
            onPickMember = { m -> scope.launch { TeamsNav.startChatWith(vm, m) } },
            linkedMemberId = linkedMemberId,
            onDismiss = { TeamsOverlayState.showNewChatPicker.value = false },
            onSelectGroupChat = { chatId -> TeamsNav.openChatInMain(chatId) },
            onNewGroupChat = { TeamsOverlayState.showNewGroup.value = true },
            onNewMultiAgent = { TeamsOverlayState.showNewMulti.value = true },
            onOpenTeamsHub = { TeamsNav.open() }
        )
    }
    if (showNewGroup) {
        GroupDialog(
            onDismiss = { TeamsOverlayState.showNewGroup.value = false },
            onCreated = { chatId ->
                TeamsOverlayState.showNewGroup.value = false
                TeamsNav.openChatInMain(chatId)
            }
        )
    }
    if (showNewMulti) {
        MultiAgentDialog(
            onDismiss = { TeamsOverlayState.showNewMulti.value = false },
            onCreated = { chatId ->
                TeamsOverlayState.showNewMulti.value = false
                TeamsNav.openChatInMain(chatId)
            }
        )
    }
    if (showMemberPick) {
        MemberPickDialog(
            members = members,
            onDismiss = { TeamsOverlayState.showMemberPick.value = false }
        ) { m ->
            TeamsOverlayState.showMemberPick.value = false
            scope.launch { TeamsNav.startChatWith(vm, m) }
        }
    }
}
