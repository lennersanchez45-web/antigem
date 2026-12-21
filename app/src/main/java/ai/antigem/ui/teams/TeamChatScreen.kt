package ai.antigem.ui.teams

import ai.antigem.theme.ChatType
import ai.antigem.theme.LocalChatType
import ai.antigem.ui.chat.ChatFrame
import ai.antigem.ui.chat.ChatJumpButton
import ai.antigem.ui.components.ChatMenuDivider
import ai.antigem.ui.components.ChatMenuRow
import ai.antigem.ui.components.ChatPickerSheet
import ai.antigem.ui.components.ComposerAction
import ai.antigem.ui.components.ComposerButton
import ai.antigem.ui.components.ComposerEditor
import ai.antigem.ui.components.LocalChatPage
import ai.antigem.ui.components.composerPanel
import ai.antigem.ui.components.rememberBouncyLazyScroll
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch

import ai.antigem.ui.components.AppDropdownMenu
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Feedback
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.teams.ChatKind
import ai.antigem.data.teams.ChatLine
import ai.antigem.data.teams.Member
import ai.antigem.data.teams.TeamChat
import ai.antigem.data.teams.TeamCore
import ai.antigem.data.teams.chats.ChatEngine
import ai.antigem.data.teams.health.MemberHealth
import ai.antigem.i18n.L
import ai.antigem.theme.AppColors
import ai.antigem.ui.chat.ChatViewModel
import ai.antigem.ui.components.accent
import ai.antigem.ui.components.mergedIntoRow
import ai.antigem.ui.components.toggleRowSemantics

/** The drawer and Teams use the same conversation, with different navigation actions. */
@Composable
fun TeamChatMainScaffold(
    vm: ChatViewModel,
    chatId: String,
    isVisible: Boolean,
    historyOpen: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onBottomAreaTopChanged: (Float?) -> Unit,
    onOpenDrawer: () -> Unit,
    onNewChat: () -> Unit,
    onChatDeleted: () -> Unit
) {
    TeamChatHost(
        vm = vm,
        chatId = chatId,
        isVisible = isVisible,
        onBack = null,
        historyOpen = historyOpen,
        expanded = expanded,
        onExpandedChange = onExpandedChange,
        onBottomAreaTopChanged = onBottomAreaTopChanged,
        onOpenDrawer = onOpenDrawer,
        onNewChat = onNewChat,
        onChatDeleted = onChatDeleted
    )
}

/** A group, team chat or side chat on its own page inside TeamsScreen. */
@Composable
fun TeamChatPage(
    chatId: String,
    isVisible: Boolean,
    onBack: () -> Unit,
    vm: ChatViewModel? = null
) {
    var expanded by remember(chatId) { mutableStateOf(false) }
    TeamChatHost(
        vm = vm,
        chatId = chatId,
        isVisible = isVisible,
        expanded = expanded,
        onExpandedChange = { expanded = it },
        onBack = onBack,
        onOpenDrawer = null,
        onNewChat = null,
        onChatDeleted = onBack
    )
}

@Composable
private fun TeamChatHost(
    vm: ChatViewModel?,
    chatId: String,
    isVisible: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    historyOpen: Boolean = false,
    onBottomAreaTopChanged: (Float?) -> Unit = {},
    onBack: (() -> Unit)?,
    onOpenDrawer: (() -> Unit)?,
    onNewChat: (() -> Unit)?,
    onChatDeleted: () -> Unit
) {
    val version by TeamCore.version.collectAsState()
    val speakingMap by ChatEngine.speaking.collectAsState()
    val chat = remember(chatId, version) { TeamCore.chat(chatId) }
    if (chat == null) {
        LaunchedEffect(isVisible) { if (isVisible) onChatDeleted() }
        return
    }
    val members = remember(chat.memberIds, version) { chat.memberIds.mapNotNull { TeamCore.member(it) } }
    val isSpeaking = !speakingMap[chatId].isNullOrEmpty()
    val muted = chat.mutedUntil > System.currentTimeMillis()
    var people by remember(chatId) { mutableStateOf(false) }
    var confirmDelete by remember(chatId) { mutableStateOf(false) }
    var folderDialog by remember(chatId) { mutableStateOf(false) }
    val kind = when (chat.kind) {
        ChatKind.TEAM -> L.teams.drawer.teamLabel
        ChatKind.SIDE -> L.teams.drawer.sideChats
        else -> L.teams.drawer.groupLabel
    }
    val subtitle = listOfNotNull(
        kind,
        L.teams.multiAgent.badge.takeIf { chat.parallel },
        chat.folder?.takeIf { it.isNotBlank() }?.let { "📁 " + ai.antigem.data.local.StoragePaths.shortPath(it) },
        if (members.size == 1) L.teams.teamChat.oneMember else L.teams.teamChat.membersCount(members.size),
        L.teams.drawer.muted.takeIf { muted }
    ).joinToString(" · ")

    key(chatId) {
        TeamChatContent(
            chatId, isVisible, vm = vm, expanded = expanded, onExpandedChange = onExpandedChange,
            historyOpen = historyOpen, onBottomAreaTopChanged = onBottomAreaTopChanged,
            header = {
                TeamsHeader(
                    title = chat.title, onNavigate = onOpenDrawer ?: requireNotNull(onBack),
                    drawer = onOpenDrawer != null, onNewChat = onNewChat,
                    moreLabel = L.teams.teamChat.more, onTitle = { people = true },
                    subtitle = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (isSpeaking) Box(Modifier.size(7.dp).background(AppColors.success, CircleShape))
                            StackedMemberFaces(members, 18.dp)
                            Text(subtitle, style = ChatType.project, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                ) { close ->
                    ChatMenuRow(L.teams.teamChat.membersHere, Icons.Outlined.Groups) { close(); people = true }
                    if (chat.kind != ChatKind.SIDE) {
                        ChatMenuRow(
                            if (chat.parallel) L.teams.multiAgent.turnOffMultiAgent else L.teams.multiAgent.turnOnMultiAgent,
                            Icons.Outlined.Bolt
                        ) {
                            close()
                            TeamCore.setChatParallel(chatId, !chat.parallel)
                        }
                        ChatMenuRow(
                            chat.folder?.takeIf { it.isNotBlank() }?.let { L.teams.multiAgent.changeProjectFolder } ?: L.teams.multiAgent.projectFolder,
                            Icons.Outlined.FolderOpen
                        ) { close(); folderDialog = true }
                    }
                    if (muted) {
                        ChatMenuRow(L.teams.teamChat.unmute, Icons.Outlined.NotificationsActive) {
                            close()
                            TeamCore.muteChat(chatId, 0)
                        }
                    } else {
                        ChatMenuRow(L.teams.teamChat.muteFor1Hour, Icons.Outlined.NotificationsOff) {
                            close()
                            TeamCore.muteChat(chatId, System.currentTimeMillis() + 3_600_000L)
                        }
                        ChatMenuRow(L.teams.teamChat.muteFor8Hours, Icons.Outlined.NotificationsOff) {
                            close()
                            TeamCore.muteChat(chatId, System.currentTimeMillis() + 8 * 3_600_000L)
                        }
                        ChatMenuRow(L.teams.teamChat.muteUntilIUnmute, Icons.Outlined.NotificationsOff) {
                            close()
                            TeamCore.muteChat(chatId, Long.MAX_VALUE)
                        }
                    }
                    if (onOpenDrawer != null) ChatMenuRow(L.teams.teamChat.openTeamsHub, Icons.Outlined.Groups) {
                        close()
                        TeamsNav.open()
                    }
                    if (chat.kind != ChatKind.TEAM) {
                        ChatMenuDivider()
                        ChatMenuRow(L.teams.teamChat.deleteChat, Icons.Outlined.DeleteOutline, danger = true) {
                            close()
                            confirmDelete = true
                        }
                    }
                }
            }
        )
    }

    if (people) {
        MembersControlSheet(chatId = chatId, vm = vm, onDismiss = { people = false })
    }
    if (folderDialog) {
        ProjectFolderDialog(current = chat.folder, onDismiss = { folderDialog = false }) { folder ->
            TeamCore.setChatFolder(chatId, folder)
            folderDialog = false
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(L.teams.teamChat.deleteThisChat) },
            text = { Text(L.teams.teamChat.itsLinesAreDeletedTheMembers) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    TeamCore.deleteChat(chatId)
                    onChatDeleted()
                }) { Text(L.teams.teamChat.delete, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(L.teams.teamChat.cancel) } }
        )
    }
}

/** Upgraded bottom sheet for the chat's members: live status, active agent/model, 1-tap Edit/Model switch, and Hold toggle. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MembersControlSheet(chatId: String, vm: ChatViewModel?, onDismiss: () -> Unit) {
    val version by TeamCore.version.collectAsState()
    val chat = remember(chatId, version) { TeamCore.chat(chatId) } ?: return
    val members = remember(chat.memberIds, version) { chat.memberIds.mapNotNull { TeamCore.member(it) } }
    ChatPickerSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .padding(bottom = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                Text(
                    text = L.teams.teamChat.membersHere,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (members.size == 1) L.teams.teamChat.oneMember else L.teams.teamChat.membersCount(members.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = L.teams.teamChat.aMemberSwitchedOffIsOn,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            )
            Spacer(Modifier.height(10.dp))
            members.forEach { m ->
                val h = remember(m, version, vm) { vm?.let { MemberHealth.check(it, m) } ?: TeamCore.health(m.id) }
                val working = remember(m.id, version) { TeamCore.isWorking(m.id) }
                val activeHere = m.id !in chat.holds
                val agentColor = m.agentKind.accent()
                val modelShort = (h?.model?.ifBlank { m.talk.model } ?: m.talk.model)
                    .substringAfterLast('/')
                    .ifBlank { L.teams.member.defaultModel }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        1.dp,
                        if (h != null && !h.ok && !m.paused) MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleRowSemantics(activeHere, { on -> ChatEngine.hold(chatId, m.id, !on) })
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MemberFace(
                            member = m,
                            size = 38.dp,
                            state = faceStateOf(m.id, m.paused || !activeHere, working, h?.ok != false)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (m.id == chat.hostId) L.teams.teamChat.nameHost(m.name) else m.name,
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
                                    color = agentColor.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = MemberHealth.agentName(m.agentKind),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = agentColor,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            val statusLine = when {
                                h != null && !h.ok && !m.paused -> h.reason
                                m.paused -> L.common.paused
                                working -> TeamCore.stateLine(m.id).replaceFirstChar { it.uppercase() }
                                else -> listOf(m.role, modelShort).filter { it.isNotBlank() }.joinToString(" · ")
                            }
                            Text(
                                text = statusLine,
                                fontSize = 12.sp,
                                color = if (h != null && !h.ok && !m.paused) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        // 1-tap jump to edit member's model / provider / agent
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (h != null && !h.ok && !m.paused) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button) {
                                    onDismiss()
                                    TeamsNav.openEdit(m.id)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Tune,
                                    contentDescription = L.teams.teamChat.editModel,
                                    tint = if (h != null && !h.ok && !m.paused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = L.teams.teamChat.editModel,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (h != null && !h.ok && !m.paused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        Switch(
                            checked = activeHere,
                            onCheckedChange = { on -> ChatEngine.hold(chatId, m.id, !on) },
                            modifier = Modifier.mergedIntoRow()
                        )
                    }
                }
            }
        }
    }
}

/** Shared feed for the drawer, standalone group or side chat, and a team's Chat tab. */
@Composable
internal fun TeamChatContent(
    chatId: String,
    isVisible: Boolean,
    vm: ChatViewModel?,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    header: @Composable () -> Unit,
    introduction: (@Composable () -> Unit)? = null,
    historyOpen: Boolean = false,
    onBottomAreaTopChanged: (Float?) -> Unit = {}
) {
    val version by TeamCore.version.collectAsState()
    val chat = remember(chatId, version) { TeamCore.chat(chatId) } ?: return
    val lines = remember(chatId, version) { TeamCore.lines(chatId) }
    val members = remember(chat.memberIds, version) { chat.memberIds.mapNotNull { TeamCore.member(it) } }
    // Target a separate end marker so even a reply taller than the viewport ends above the input.
    val tail = lines.size.coerceAtLeast(1) + if (introduction == null) 0 else 1
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = if (lines.isEmpty()) 0 else tail)
    val scope = rememberCoroutineScope()
    val input = rememberTextFieldState()
    val focus = remember { FocusRequester() }
    var replySeq by rememberSaveable { mutableStateOf<Long?>(null) }
    var mentionBarForced by remember { mutableStateOf(false) }
    fun mention(name: String) {
        val updated = insertMention(TextFieldValue(input.text.toString(), input.selection), name)
        input.edit {
            replace(0, length, updated.text)
            selection = updated.selection
        }
        mentionBarForced = false
        focus.requestFocus()
    }

    DisposableEffect(chatId, isVisible) {
        if (isVisible) TeamsNav.viewing(chatId)
        onDispose { TeamsNav.notViewing(chatId) }
    }
    val newest = lines.lastOrNull()?.seq
    LaunchedEffect(newest, isVisible) {
        if (isVisible) {
            TeamCore.markRead(chatId)
            ai.antigem.data.teams.attention.TeamNotifier.clear(chatId)
        }
    }
    // Sample the old viewport before the new rows are measured. A full history
    // window can receive another message without changing its item count.
    var previous by remember { mutableStateOf(newest) }
    if (newest != previous) {
        val follow = previous == null || (!listState.canScrollForward && !listState.isScrollInProgress)
        SideEffect {
            previous = newest
            if (follow && newest != null) listState.requestScrollToItem(tail)
        }
    }
    BackHandler(enabled = isVisible && expanded) { onExpandedChange(false) }
    LaunchedEffect(expanded) { if (expanded) onBottomAreaTopChanged(null) }
    val reply = replySeq?.let { seq -> lines.firstOrNull { it.seq == seq } }
    val backdrop = LocalChatPage.current
    CompositionLocalProvider(LocalChatPage provides backdrop.takeUnless { expanded }) {
        ChatFrame(
            expanded = expanded, listState = listState, historyOpen = historyOpen,
            header = { if (!expanded) header() }, suggestions = {}, viewerVisible = isVisible,
            footer = {
                TeamChatComposer(
                    chat, members, input, focus, expanded, onExpandedChange, reply,
                    cancelReply = { replySeq = null }, mentionBarForced = mentionBarForced,
                    toggleMentions = { mentionBarForced = !mentionBarForced }, mention = ::mention,
                    onPosted = {
                        replySeq = null
                        mentionBarForced = false
                        onExpandedChange(false)
                        listState.requestScrollToItem(tail + 1)
                    }
                )
            }
        ) { edges ->
            val bounce = rememberBouncyLazyScroll(listState, edgeFeedback = true)
            BoxWithConstraints(Modifier.fillMaxSize()) {
                // The blank conversation shares the list so a long row of mentions can scroll.
                val compact = maxHeight < 420.dp
                val welcomeHeight = if (introduction == null) (maxHeight - 25.dp).coerceAtLeast(0.dp) else 0.dp
                LazyColumn(
                    modifier = Modifier.fillMaxSize().then(edges.listModifier()).then(bounce.modifier),
                    state = listState, contentPadding = edges.contentPadding,
                    userScrollEnabled = bounce.userScrollEnabled, overscrollEffect = bounce.overscrollEffect
                ) {
                    if (introduction != null) item("office") { introduction() }
                    if (lines.isEmpty()) item("empty") {
                        Box(Modifier.fillMaxWidth().heightIn(min = welcomeHeight), contentAlignment = Alignment.Center) {
                            TeamChatEmptyState(chat, members, compact, ::mention)
                        }
                    }
                    items(lines, key = { it.seq }) { line ->
                        CompositionLocalProvider(LocalChatType provides ChatType.answer) {
                            LineRow(line, lines, vm, onReply = { replySeq = line.seq })
                        }
                    }
                    item("tail") { Spacer(Modifier.height(1.dp)) }
                }
            }
            ChatJumpButton(listState, expanded, onBottomAreaTopChanged, promptNavigation = {}) {
                scope.launch { listState.scrollToItem(tail) }
            }
        }
    }
}

@Composable
private fun TeamChatComposer(
    chat: TeamChat,
    members: List<Member>,
    input: TextFieldState,
    focus: FocusRequester,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    reply: ChatLine?,
    cancelReply: () -> Unit,
    mentionBarForced: Boolean,
    toggleMentions: () -> Unit,
    mention: (String) -> Unit,
    onPosted: () -> Unit
) {
    val chatId = chat.id
    val speakingMap by ChatEngine.speaking.collectAsState()
    val queuedMap by ChatEngine.queued.collectAsState()
    val speaking = speakingMap[chatId].orEmpty().mapNotNull { TeamCore.member(it) }
    val text = input.text.toString()
    val lastWord = text.take(input.selection.min).takeLastWhile { !it.isWhitespace() }
    val typingMention = lastWord.startsWith("@")
    val task = text.trimStart().startsWith("/task ", ignoreCase = true)
    val action = when {
        text.isBlank() -> if (speaking.isEmpty()) ComposerAction.Inactive else ComposerAction.Stop
        speaking.isNotEmpty() && !task -> ComposerAction.Queue
        else -> ComposerAction.Send
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val accessoryLimit = minOf(maxHeight * .6f, (maxHeight - 120.dp).coerceAtLeast(0.dp))
        Column(Modifier.fillMaxWidth().then(if (expanded) Modifier.fillMaxHeight() else Modifier)) {
            Column(Modifier.fillMaxWidth().heightIn(max = accessoryLimit)
                .verticalScroll(rememberScrollState(), reverseScrolling = true)) {
                TeamChatAccessories(
                    chat, members, speaking, queuedMap[chatId].orEmpty(),
                    lastWord, mentionBarForced, mention, reply, cancelReply
                )
            }
            Column(
                Modifier.fillMaxWidth().weight(1f, fill = expanded)
                    .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 10.dp)
                    .composerPanel(voice = false, cancelling = false)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                ComposerEditor(
                    state = input, hint = L.teams.teamChat.messagePlaceholder(chat.title),
                    requester = focus, paste = Modifier, expanded = expanded, onExpandedChange = onExpandedChange,
                    voice = false, cancelling = false, pickerVisible = false, restoreEditor = false,
                    modifier = Modifier.weight(1f, fill = expanded)
                )
                Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = toggleMentions) {
                        Icon(Icons.Outlined.AlternateEmail, L.teams.teamChat.mention,
                            tint = if (mentionBarForced || typingMention) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface)
                    }
                    Box(Modifier.weight(1f)) {
                        Row(
                            Modifier.height(48.dp).clip(RoundedCornerShape(20.dp))
                                .clickable(role = Role.Button) {
                                    if (!task) {
                                        val command = "/task " + text.trimStart()
                                        input.edit {
                                            replace(0, length, command)
                                            selection = TextRange(command.length)
                                        }
                                    }
                                    focus.requestFocus()
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val ink = if (task) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            Icon(Icons.AutoMirrored.Outlined.Assignment, null, Modifier.size(20.dp), tint = ink)
                            Spacer(Modifier.width(6.dp))
                            Text(L.teams.teamChat.taskShortcut, style = ChatType.effort, color = ink,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (speaking.isNotEmpty() && action != ComposerAction.Stop) {
                        ComposerButton(ComposerAction.Stop, null, false, Modifier.size(48.dp)) {
                            ChatEngine.stop(chatId)
                        }
                    }
                    ComposerButton(action, null, false, Modifier.size(48.dp)) {
                        if (action == ComposerAction.Stop) ChatEngine.stop(chatId)
                        else if (text.isNotBlank()) {
                            ChatEngine.postUser(chatId, text.trim(), reply?.seq)
                            input.edit { replace(0, length, "") }
                            onPosted()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TeamChatAccessories(
    chat: TeamChat, chatMembers: List<Member>, speaking: List<Member>, queued: List<String>,
    lastWord: String, mentionBarForced: Boolean, mention: (String) -> Unit,
    replyTo: ChatLine?, cancelReply: () -> Unit
) {
    val chatId = chat.id
    val typingMention = lastWord.startsWith("@")
    if (chat.kind == ChatKind.SIDE) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
            shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Text(L.teams.teamChat.aSideChatBetweenColleaguesYou, style = ChatType.section,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
        }
    }
    // Live working / speaking pill
    AnimatedVisibility(
        visible = speaking.isNotEmpty(),
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        if (speaking.isNotEmpty()) {
            val pulse = rememberInfiniteTransition(label = "speakingPulse")
            val dotAlpha by pulse.animateFloat(
                initialValue = 0.35f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "dotAlpha"
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StackedMemberFaces(speaking.take(3), 24.dp)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.size(7.dp).clip(CircleShape).background(AppColors.success.copy(alpha = dotAlpha)))
                    Spacer(Modifier.width(6.dp))
                    if (speaking.size == 1) {
                        val sp = speaking.first()
                        val busyElsewhere = TeamCore.stateLine(sp.id).let { it != "in ${chat.title}" && it.startsWith("in ") }
                        Text(
                            text = if (busyElsewhere) L.teams.teamChat.nameWillAnswerWhenFreeState(sp.name, TeamCore.stateLine(sp.id))
                            else L.teams.teamChat.nameIsAnswering(sp.name),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Text(
                            text = L.teams.teamChat.namesAreAnswering(speaking.joinToString(", ") { it.name }),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    // Queued user messages
    if (queued.isNotEmpty()) {
        LazyRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(queued.size) { i ->
                AssistChip(
                    onClick = { ChatEngine.dropQueued(chatId, i) },
                    shape = RoundedCornerShape(20.dp),
                    colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    label = { Text(queued[i].take(40), maxLines = 1, fontSize = 12.sp) },
                    trailingIcon = {
                        Icon(Icons.Outlined.Close, contentDescription = L.teams.teamChat.removeFromTheQueue, modifier = Modifier.size(15.dp))
                    }
                )
            }
        }
    }

    // @mention suggestions (when typing @ or when toggled by the @ button)
    val showMentions = typingMention || mentionBarForced
    AnimatedVisibility(
        visible = showMentions && chatMembers.isNotEmpty(),
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        val query = if (typingMention) lastWord.drop(1) else ""
        val filteredMembers = chatMembers.filter { it.name.startsWith(query, ignoreCase = true) }
        val showAll = "all".startsWith(query, ignoreCase = true)
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(filteredMembers, key = { it.id }) { m ->
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(role = Role.Button) {
                            mention(m.name)
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(start = 5.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MemberFace(m, 20.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("@${m.name}", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            if (showAll) {
                item(key = "mention_all") {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(role = Role.Button) {
                                mention("all")
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TeamsEmblemIcon(15.dp, MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(5.dp))
                            Text("@all", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    // Reply preview bar
    AnimatedVisibility(
        visible = replyTo != null,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut()
    ) {
        replyTo?.let { r ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 3.dp)
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.width(3.dp).height(20.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.primary))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = L.teams.teamChat.replyingToSpeakernameValue(speakerName(r), r.text.take(60)),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(onClick = cancelReply, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = L.teams.teamChat.cancelReply, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TeamChatEmptyState(
    chat: TeamChat,
    members: List<Member>,
    compact: Boolean,
    onPickMention: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .widthIn(max = 620.dp).fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = if (compact) 12.dp else 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        StackedMemberFaces(faces = members, size = if (compact) 52.dp else 68.dp)
        Spacer(Modifier.height(if (compact) 8.dp else 14.dp))
        Text(
            text = chat.title,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (chat.kind == ChatKind.TEAM) L.teams.teamChat.theTeamChatWriteToThe
            else L.teams.teamChat.writeToStartNameAsksOne,
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (members.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                members.forEach { m ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(role = Role.Button) { onPickMention(m.name) }
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 5.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MemberFace(m, 22.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("@${m.name}", fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                if (members.size > 1) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(role = Role.Button) { onPickMention("all") }
                    ) {
                        Text(
                            text = "@all",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun speakerName(l: ChatLine) = when (l.speaker) {
    "user" -> "you"
    "core" -> "Arenita"
    else -> TeamCore.member(l.speaker)?.name ?: L.teams.teamChat.aFormerMember
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LineRow(l: ChatLine, all: List<ChatLine>, vm: ChatViewModel?, onReply: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var showActions by remember { mutableStateOf(false) }
    var tellWrong by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val replied = l.replyTo?.let { r -> all.firstOrNull { it.seq == r } }

    when (l.speaker) {
        "core" -> if (l.taskRef != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button) { TeamsNav.openTask(l.taskRef) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Assignment, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = l.text,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
        } else {
            val isFailure = l.text.contains("could not answer", ignoreCase = true) ||
                l.text.contains("can't answer", ignoreCase = true) ||
                l.text.contains("failed", ignoreCase = true)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isFailure) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                ) {
                    Text(
                        text = l.text,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = if (isFailure) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }

        "user" -> Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
            horizontalAlignment = Alignment.End
        ) {
            Box {
                Column(
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 5.dp))
                        .background(AppColors.userBubble)
                        .combinedClickable(
                            onClick = { showActions = !showActions },
                            onLongClick = { menu = true }
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    replied?.let {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(bottom = 4.dp)
                        ) {
                            Box(Modifier.width(2.5.dp).height(14.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.primary))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "${speakerName(it)}: ${it.text.take(40)}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Text(
                        text = l.text,
                        style = ChatType.user,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                LineMenu(menu, l, onDismiss = { menu = false }, onReply = onReply, onTellWrong = {}, context = context)
            }
            AnimatedVisibility(visible = showActions, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Row(
                    modifier = Modifier.padding(top = 4.dp, end = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SmallActionIcon(Icons.Outlined.ContentCopy, L.teams.teamChat.copy) {
                        if (ai.antigem.data.clipboard.SafeClipboard.copy(context, L.teams.teamChat.teamChat, l.text)) {
                            ai.antigem.ui.components.AppToastHelper.showToast(L.teams.teamChat.copied, ai.antigem.ui.components.ChatToastType.INFO)
                        }
                        showActions = false
                    }
                }
            }
        }

        else -> {
            val m = TeamCore.member(l.speaker)
            val agentColor = m?.agentKind?.accent() ?: MaterialTheme.colorScheme.primary
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = { showActions = !showActions },
                        onLongClick = { menu = true }
                    )
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
            ) {
                // Member header row: face + name + subtle role/agent badge + relative time
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (m != null) MemberFace(m, 26.dp) else Spacer(Modifier.size(26.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = m?.name ?: L.teams.teamChat.aFormerMember,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (m != null) {
                        val badge = m.role.ifBlank { MemberHealth.agentName(m.agentKind) }
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = agentColor.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = badge,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = agentColor,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = shortLineTime(l.createdAt),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    )
                }

                // Editorial message body (matches MessageBubble assistant typography)
                Box(modifier = Modifier.fillMaxWidth().padding(start = 34.dp, top = 4.dp)) {
                    Column(Modifier.fillMaxWidth()) {
                        ai.antigem.ui.components.MarkdownContent(content = l.text)

                        l.digest?.let { digest ->
                            Spacer(Modifier.height(6.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Build,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = digest,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        l.reactions?.let { r ->
                            Spacer(Modifier.height(4.dp))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            ) {
                                Text(
                                    text = if (r == "up") "👍 ${L.teams.teamChat.good}" else "👎 ${L.teams.teamChat.notGood}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }

                        // Compact tap-to-reveal inline actions (Reply, Copy, 👍, 👎, Tell what was wrong)
                        AnimatedVisibility(
                            visible = showActions,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            Row(
                                modifier = Modifier.padding(top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SmallActionIcon(Icons.AutoMirrored.Outlined.Reply, L.teams.teamChat.reply) {
                                    showActions = false
                                    onReply()
                                }
                                SmallActionIcon(Icons.Outlined.ContentCopy, L.teams.teamChat.copy) {
                                    if (ai.antigem.data.clipboard.SafeClipboard.copy(context, L.teams.teamChat.teamChat, l.text)) {
                                        ai.antigem.ui.components.AppToastHelper.showToast(L.teams.teamChat.copied, ai.antigem.ui.components.ChatToastType.INFO)
                                    }
                                    showActions = false
                                }
                                if (m != null) {
                                    val g = ai.antigem.data.teams.growth.Growth
                                    SmallActionIcon(
                                        Icons.Outlined.ThumbUp,
                                        L.teams.teamChat.good,
                                        active = l.reactions == "up"
                                    ) {
                                        g.react(l.seq, if (l.reactions == "up") null else "up")
                                        showActions = false
                                    }
                                    SmallActionIcon(
                                        Icons.Outlined.ThumbDown,
                                        L.teams.teamChat.notGood,
                                        active = l.reactions == "down"
                                    ) {
                                        g.react(l.seq, if (l.reactions == "down") null else "down")
                                        showActions = false
                                    }
                                    SmallActionIcon(Icons.Outlined.Feedback, L.teams.teamChat.tellNameWhatWasWrong(m.name)) {
                                        showActions = false
                                        tellWrong = true
                                    }
                                }
                            }
                        }
                    }
                    LineMenu(menu, l, onDismiss = { menu = false }, onReply = onReply, onTellWrong = { tellWrong = true }, context = context)
                }
            }

            if (tellWrong && m != null) {
                TellWrongDialog(m.name, onDismiss = { tellWrong = false }) { feedback ->
                    tellWrong = false
                    ai.antigem.data.teams.growth.Growth.tellWrong(l.seq, feedback)
                    ai.antigem.ui.components.AppToastHelper.showToast(
                        L.teams.teamChat.nameGetsThisInTheNext(m.name),
                        ai.antigem.ui.components.ChatToastType.INFO
                    )
                }
            }
        }
    }
}

@Composable
private fun SmallActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    active: Boolean = false,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, modifier = Modifier.size(28.dp)) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            modifier = Modifier.size(15.dp)
        )
    }
}

private fun shortLineTime(at: Long): String {
    if (at <= 0L) return ""
    val diff = (System.currentTimeMillis() - at).coerceAtLeast(0L)
    val mins = diff / 60_000L
    val hours = diff / 3_600_000L
    val days = diff / 86_400_000L
    return when {
        mins < 1 -> "now"
        hours < 1 -> "${mins}m"
        days < 1 -> "${hours}h"
        else -> "${days}d"
    }
}

/** Long-press → "Tell Raj what was wrong": a short correction kept for the member's next turn (nothing runs now). */
@Composable
private fun TellWrongDialog(name: String, onDismiss: () -> Unit, onSend: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L.teams.teamChat.tellNameWhatWasWrong(name)) },
        text = {
            Column {
                Text(L.teams.teamChat.nameGetsThisInTheNext(name), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    maxLines = 5,
                    placeholder = { Text(L.teams.teamChat.whatWasWrongInALine) }
                )
            }
        },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onSend(text.trim()) }) { Text(L.teams.teamChat.send) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L.teams.teamChat.cancel) } }
    )
}

@Composable
private fun LineMenu(open: Boolean, l: ChatLine, onDismiss: () -> Unit, onReply: () -> Unit, onTellWrong: () -> Unit, context: android.content.Context) {
    AppDropdownMenu(expanded = open, onDismissRequest = onDismiss, shape = RoundedCornerShape(12.dp)) {
        TeamCore.member(l.speaker)?.let { m ->
            val g = ai.antigem.data.teams.growth.Growth
            if (l.reactions != "up") DropdownMenuItem(text = { Text(L.teams.teamChat.good) }, onClick = { onDismiss(); g.react(l.seq, "up") })
            if (l.reactions != "down") DropdownMenuItem(text = { Text(L.teams.teamChat.notGood) }, onClick = { onDismiss(); g.react(l.seq, "down") })
            if (l.reactions != null) DropdownMenuItem(text = { Text(L.teams.teamChat.removeReaction) }, onClick = { onDismiss(); g.react(l.seq, null) })
            DropdownMenuItem(text = { Text(L.teams.teamChat.tellNameWhatWasWrong(m.name)) }, onClick = { onDismiss(); onTellWrong() })
        }
        if (l.speaker != "user") DropdownMenuItem(text = { Text(L.teams.teamChat.reply) }, onClick = { onDismiss(); onReply() })
        DropdownMenuItem(text = { Text(L.teams.teamChat.copy) }, onClick = {
            onDismiss()
            if (ai.antigem.data.clipboard.SafeClipboard.copy(context, L.teams.teamChat.teamChat, l.text)) {
                ai.antigem.ui.components.AppToastHelper.showToast(L.teams.teamChat.copied, ai.antigem.ui.components.ChatToastType.INFO)
            }
        })
    }
}

/** Complete the token at the caret, preserving any message that follows it. */
internal fun insertMention(input: TextFieldValue, name: String): TextFieldValue {
    val left = input.text.take(input.selection.min)
    val word = left.takeLastWhile { !it.isWhitespace() }
    val replacing = word.startsWith("@")
    val before = if (replacing) left.dropLast(word.length) else left
    val separator = if (before.isEmpty() || before.last().isWhitespace()) "" else " "
    val prefix = "$before$separator@$name "
    val right = input.text.drop(input.selection.max)
    val after = if (replacing) right.dropWhile { it.isLetterOrDigit() || it == '-' || it == '_' } else right
    return TextFieldValue(prefix + after.trimStart(' '), TextRange(prefix.length))
}
