package ai.antigem.ui.drawer

import ai.antigem.data.attention.AttentionHub
import ai.antigem.data.preferences.PinnedChats
import ai.antigem.data.teams.ChatKind
import ai.antigem.domain.model.AgentKind
import ai.antigem.ui.components.rememberBouncyLazyScroll
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import top.yukonga.miuix.kmp.squircle.squircleSurface
import ai.antigem.theme.ChatType
import ai.antigem.theme.ModernUi
import ai.antigem.ui.components.ChatAnchor
import ai.antigem.ui.components.rememberChatAnchor
import ai.antigem.ui.components.chatAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import ai.antigem.ui.components.ChatContextMenu
import ai.antigem.ui.components.ChatDropdownMenu
import ai.antigem.ui.components.ChatMenuDivider
import ai.antigem.ui.components.ChatMenuRow
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import ai.antigem.ui.components.AgentLogo
import ai.antigem.ui.components.label
import ai.antigem.ui.teams.MemberFace
import ai.antigem.ui.teams.StackedMemberFaces
import ai.antigem.ui.teams.TeamsEmblemIcon
import android.util.Log
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.AppShortcut
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.outlined.Cloud
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import ai.antigem.ui.components.chatMenuWindowSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.remote.AgyHubClient
import ai.antigem.domain.model.Conversation
import androidx.compose.foundation.border
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import ai.antigem.theme.ClaudeTerracotta
import ai.antigem.theme.GeminiBlue
import androidx.compose.material.icons.outlined.Share
import ai.antigem.ui.components.ConversationExportHelper
import ai.antigem.ui.components.ConversationShareHelper
import ai.antigem.ui.components.DrawerEngineWarmingUpView
import ai.antigem.ui.components.SidebarChatListSkeleton
import kotlinx.coroutines.launch
import ai.antigem.i18n.L
import ai.antigem.ui.components.mergedIntoRow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import ai.antigem.ui.components.LocalTalkBackOn
import ai.antigem.ui.components.a11yMinTouchTarget

@Composable
internal fun ChatHistoryDrawer(
    pane: HistoryPaneState = rememberHistoryPaneState(),
    conversations: List<Conversation>,
    currentConversationId: String?,
    activeInstances: List<ai.antigem.data.remote.AgyActiveInstance> = emptyList(),
    isLoading: Boolean = false,
    hasReceivedInitialSync: Boolean = false,
    systemConnectionState: ai.antigem.data.remote.SystemConnectionState = ai.antigem.data.remote.SystemConnectionState.Offline,
    errorMessage: String? = null,
    isStreaming: Boolean = false,
    authInfo: AgyHubClient.AgyAuthInfo = AgyHubClient.AgyAuthInfo(),
    isAuthBusy: Boolean = false,
    groupByWorkspace: Boolean = false,
    onToggleGroupByWorkspace: (Boolean) -> Unit = {},
    /** Archive view: only archived chats are listed (otherwise only the others). */
    showArchived: Boolean = false,
    onToggleShowArchived: (Boolean) -> Unit = {},
    onRetry: () -> Unit = {},
    onSelectConversation: (String) -> Unit,
    onNewChat: () -> Unit,
    onDeleteConversation: (String) -> Unit,
    onForkConversation: (String) -> Unit = {},
    onTerminateInstance: (String) -> Unit = {},
    onOpenSettings: () -> Unit,
    /** Opens the floating theme picker over the pane. */
    onOpenThemes: (() -> Unit)? = null,
    /** Optional Connect to PC shortcut with its live connection state. */
    pcButton: (@Composable () -> Unit)? = null,
    onLogin: () -> Unit = {},
    onLogout: () -> Unit = {},
    onCheckAuth: () -> Unit = {},
    onCancelLogin: () -> Unit = {},
    isOpen: Boolean = true,
    waitingForUser: Boolean = false,
    loadHistoryMessages: (suspend (Conversation) -> List<ai.antigem.domain.model.ChatMessage>)? = null,
    /** One profile button for all enabled agents. */
    onOpenAccounts: (() -> Unit)? = null,
    /** Antigravity runs: its hub start-up and first sync drive the list's loading states. */
    agyEnabled: Boolean = true,
    claudeActions: ClaudeDrawerActions? = null,
    /** Jarvis (voice mode) is on: the agent menu includes Jarvis' hidden chats. */
    jarvisEnabled: Boolean = false,
    jarvisConversations: List<Conversation> = emptyList(),
    /** Starts a Jarvis text chat (the command center) with that agent, or Jarvis' own agent for null. */
    onNewJarvisChat: ((ai.antigem.domain.model.AgentKind?) -> Unit)? = null,
    enabledAgents: Set<ai.antigem.domain.model.AgentKind> = emptySet(),
    /** Teams is ready and has members or chats: adds the Teams menu choice and shows Group/Team chats in the list. */
    teamsEnabled: Boolean = false,
    teamChats: List<ai.antigem.data.teams.TeamChat> = emptyList(),
    selectedTeamChatId: String? = null,
    teamChatSpeaking: Map<String, Set<String>> = emptyMap(),
    teamChatUnread: Map<String, Int> = emptyMap(),
    onSelectTeamChat: ((String) -> Unit)? = null,
    onNewGroupChat: (() -> Unit)? = null,
    onNewMemberChat: (() -> Unit)? = null,
    onOpenTeamsHub: (() -> Unit)? = null,
    onDeleteTeamChat: ((String) -> Unit)? = null,
    onMuteTeamChat: ((String, Long) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val history = pane.history
    val state = pane.search ?: history
    val searching = pane.search != null
    val searchQuery = state.query
    val grouped = state.groupedOverride ?: groupByWorkspace
    val archived = state.archiveOverride ?: showArchived
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun startSearch() {
        if (pane.search == null) pane.search = history.search()
    }
    fun closeSearch() {
        if (pane.search != null) {
            pane.search = null
            focus.clearFocus()
            keyboard?.hide()
        }
    }
    var showFullSearchDialog by remember { mutableStateOf(false) }
    LaunchedEffect(isOpen) {
        if (!isOpen) {
            showFullSearchDialog = false
            if (!pane.revealed) closeSearch()
        }
    }
    // Let export and share jobs outlive the row menu.
    val scope = rememberCoroutineScope()
    var isInitialGracePeriod by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(3500)
        isInitialGracePeriod = false
    }
    var instanceToTerminate by remember {
        mutableStateOf<Pair<ai.antigem.data.remote.AgyActiveInstance, String>?>(
            null
        )
    }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showSigningInProgressDialog by remember { mutableStateOf(false) }
    var showExitConfirmDialog by remember { mutableStateOf(false) }
    var conversationToDelete by remember { mutableStateOf<Conversation?>(null) }
    val context = LocalContext.current
    // the Ubuntu chroot in use: the Exit dialog asks whether it stops too (preset from its exit setting)
    val chrootInUse = remember(showExitConfirmDialog) { ai.antigem.data.local.chroot.ChrootManager.isActiveNow() }
    var stopChrootOnExit by remember(showExitConfirmDialog) {
        mutableStateOf(ai.antigem.data.local.chroot.ChrootManager.isActiveNow() &&
            ai.antigem.data.local.chroot.ChrootManager.exitBehavior(context) != ai.antigem.data.local.chroot.ChrootExitBehavior.KEEP_RUNNING)
    }
    // pinned chats (app level, by conversation id) sit at the top of the list
    remember { PinnedChats.init(context) }
    val pinnedIds by PinnedChats.ids.collectAsState()

    val filter = state.filter
    val agentFilter = (filter.source as? HistorySource.Agent)?.kind
    val jarvisFilter = filter.source == HistorySource.Jarvis
    val teamsFilter = filter.source == HistorySource.Teams
    val teamVersion = if (teamsEnabled && (teamsFilter || searchQuery.isNotBlank())) {
        ai.antigem.data.teams.TeamCore.version.collectAsState().value
    } else 0L
    val options = HistoryOptions(filter, searchQuery, grouped, archived, state.parents, state.groups,
        teamsEnabled, teamVersion)
    val teamLookup = remember(teamsEnabled) {
        if (teamsEnabled) AndroidHistoryTeamLookup else HistoryTeamLookup.None
    }
    val snapshot = rememberHistorySnapshot(
        state, conversations, jarvisConversations, teamChats, pinnedIds, options, isOpen,
        teamLookup = teamLookup
    )
    val folders = snapshot.catalog.folders
    val jarvisIds = snapshot.catalog.jarvisIds
    val archivedIds = snapshot.catalog.archivedIds
    val candidates = snapshot.candidates
    val rows = snapshot.rows.items
    val count = snapshot.count
    val visibleAgents = remember(enabledAgents, snapshot.catalog.agents) {
        val base = enabledAgents.ifEmpty { snapshot.catalog.agents }
        AgentKind.entries.filter { it in base }
    }
    LaunchedEffect(visibleAgents, jarvisEnabled, teamsEnabled, filter, state) {
        if ((agentFilter != null && agentFilter !in visibleAgents && state.snapshot != null) ||
            (jarvisFilter && !jarvisEnabled) || (teamsFilter && !teamsEnabled)) {
            state.changeFilter(filter.copy(source = HistorySource.All))
        }
    }
    val rowMarker = ModernUi.marker
    val teamsHasUnread = remember(HistoryRef(teamChatUnread)) { teamChatUnread.values.any { it > 0 } }
    var teamChatToDelete by remember { mutableStateOf<ai.antigem.data.teams.TeamChat?>(null) }
    val currentTeam = remember(HistoryRef(teamChats), teamsEnabled, selectedTeamChatId) {
        if (teamsEnabled && selectedTeamChatId != null) teamChats.firstOrNull { it.id == selectedTeamChatId } else null
    }
    val currentKey = if (teamsEnabled && selectedTeamChatId != null) currentTeam?.let { teamRowKey(it, grouped) }
        else currentConversationId?.takeIf { it.isNotBlank() }
    val ancestors = remember(snapshot.navigation, currentConversationId, currentKey) {
        if (currentKey == currentConversationId && currentConversationId != null) snapshot.navigation.ancestors(currentConversationId)
        else emptyList()
    }
    val ready = state.snapshot != null && snapshot.input.options == options
    HistoryListEffects(isOpen, searching, state, snapshot, ready, currentKey, ancestors)
    // Read activity in the individual visible rows, not in the drawer's list builder.
    val attention = AttentionHub.chats.collectAsState(context = Dispatchers.Default)
    fun rememberRemoval(key: String) {
        state.removed = key to snapshot.rows.index(key)
    }
    // Keep the callback identities stable when another row changes.
    val select by rememberUpdatedState(onSelectConversation)
    val fork by rememberUpdatedState(onForkConversation)
    val openChat: (String) -> Unit = remember(pane, focus, keyboard) {
        { id -> closeSearch(); select(id) }
    }
    val forkChat: (String) -> Unit = remember(pane, focus, keyboard) {
        { id -> closeSearch(); fork(id) }
    }
    fun advanced() {
        startSearch()
        showFullSearchDialog = true
    }
    fun jumpToCurrent() {
        val source = when {
            currentTeam?.kind == ChatKind.SIDE -> HistorySource.Teams
            currentConversationId in jarvisIds && currentTeam == null -> HistorySource.Jarvis
            else -> HistorySource.All
        }
        val needsArchive = currentTeam == null && currentConversationId in archivedIds
        if (archived != needsArchive) onToggleShowArchived(needsArchive)
        if (snapshot.rows.index(currentKey) < 0 && !snapshot.navigation.hasHidden(currentKey)) {
            history.filter = HistoryFilter(source)
        }
        history.jump++
    }

    if (instanceToTerminate != null) {
        val (inst, title) = instanceToTerminate!!
        AlertDialog(
            onDismissRequest = { instanceToTerminate = null },
            title = { Text(L.drawer.chatHistoryDrawer.activeCliProcess, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column {
                    Text(
                        text = L.drawer.chatHistoryDrawer.aLiveAntigravityCliProcessIs,
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(L.drawer.chatHistoryDrawer.chatTitle(title), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(L.drawer.chatHistoryDrawer.modelModel(inst.model), fontSize = 12.sp)
                            Text(L.drawer.chatHistoryDrawer.uptimeUptimesecondsS(inst.uptimeSeconds), fontSize = 12.sp)
                            if (inst.pid > 0) {
                                Text(L.drawer.chatHistoryDrawer.pidPid(inst.pid), fontSize = 12.sp)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = L.drawer.chatHistoryDrawer.terminateThisInstanceToImmediatelyFree,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onTerminateInstance(inst.conversationId)
                        instanceToTerminate = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(L.drawer.chatHistoryDrawer.terminateFreeRam, fontSize = 13.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { instanceToTerminate = null }) {
                    Text(L.drawer.chatHistoryDrawer.keepRunning, fontSize = 13.sp)
                }
            }
        )
    }

    if (showSigningInProgressDialog) {
        AlertDialog(
            onDismissRequest = { showSigningInProgressDialog = false },
            title = {
                Text(
                    text = L.drawer.chatHistoryDrawer.signInInProgress,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = L.drawer.chatHistoryDrawer.aSignInRequestIsCurrently,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = {
                            showSigningInProgressDialog = false
                            onCheckAuth()
                        }
                    ) {
                        Text(L.drawer.chatHistoryDrawer.checkStatus)
                    }
                    Button(
                        onClick = {
                            showSigningInProgressDialog = false
                            onLogin()
                        }
                    ) {
                        Text(L.drawer.chatHistoryDrawer.signInAgain)
                    }
                }
            },
            dismissButton = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = {
                            showSigningInProgressDialog = false
                            onCancelLogin()
                        }
                    ) {
                        Text(L.common.later)
                    }
                    TextButton(onClick = { showSigningInProgressDialog = false }) {
                        Text(L.common.cancel)
                    }
                }
            }
        )
    }

    if (showExitConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showExitConfirmDialog = false },
            icon = {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PowerSettingsNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(24.dp)
                    )
                }
            },
            title = {
                Text(
                    text = L.drawer.chatHistoryDrawer.exitAntigem,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column {
                    Text(
                        text = if (chrootInUse) L.drawer.chatHistoryDrawer.doYouWantToExitThe
                        else L.drawer.chatHistoryDrawer.doYouWantToExitThe2,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 20.sp
                    )
                    // the Ubuntu chroot runs outside the app: keep it working, or stop it too (this exit only)
                    if (chrootInUse) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 8.dp).clickable { stopChrootOnExit = !stopChrootOnExit }
                                .semantics { role = Role.Checkbox; toggleableState = ToggleableState(stopChrootOnExit) }
                        ) {
                            Checkbox(checked = stopChrootOnExit, onCheckedChange = { stopChrootOnExit = it }, modifier = Modifier.mergedIntoRow())
                            Text(
                                if (stopChrootOnExit) L.drawer.chatHistoryDrawer.alsoStopTheUbuntuChrootIts
                                else L.drawer.chatHistoryDrawer.alsoStopTheUbuntuChrootOff,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showExitConfirmDialog = false
                        if (chrootInUse) {
                            val saved = ai.antigem.data.local.chroot.ChrootManager.exitBehavior(context)
                            ai.antigem.data.local.chroot.ChrootManager.exitOverride = when {
                                !stopChrootOnExit -> ai.antigem.data.local.chroot.ChrootExitBehavior.KEEP_RUNNING
                                saved != ai.antigem.data.local.chroot.ChrootExitBehavior.KEEP_RUNNING -> saved
                                else -> ai.antigem.data.local.chroot.ChrootExitBehavior.STOP_ALL
                            }
                        }
                        try {
                            ai.antigem.data.service.AntiGemService.stop(context)
                        } catch (e: Exception) {
                            Log.e("ChatHistoryDrawer", "Error stopping service", e)
                            try {
                                ai.antigem.data.local.LocalServerManager.forceKillAll()
                            } catch (_: Exception) {
                            }
                            try {
                                ai.antigem.data.local.LocalTerminalManager.closeAll()
                            } catch (_: Exception) {
                            }
                            (context as? android.app.Activity)?.finishAffinity()
                            android.os.Process.killProcess(android.os.Process.myPid())
                            kotlin.system.exitProcess(0)
                        }
                        try {
                            (context as? android.app.Activity)?.finishAffinity()
                        } catch (e: Exception) {
                            Log.e("ChatHistoryDrawer", "Error finishing activity", e)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PowerSettingsNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(L.drawer.chatHistoryDrawer.exitApp, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showExitConfirmDialog = false },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(L.common.cancel, fontSize = 13.5.sp)
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(18.dp)
        )
    }

    conversationToDelete?.let { target ->
        DeleteChatDialog(target, onDismiss = { conversationToDelete = null }) { id ->
            rememberRemoval(id)
            onDeleteConversation(id)
        }
    }
    teamChatToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { teamChatToDelete = null },
            title = { Text(L.teams.teamChat.deleteThisChat, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = { Text(L.teams.teamChat.itsLinesAreDeletedTheMembers, fontSize = 13.5.sp) },
            confirmButton = {
                TextButton(onClick = {
                    val id = target.id
                    teamChatToDelete = null
                    rememberRemoval(teamRowKey(target, grouped))
                    onDeleteTeamChat?.invoke(id)
                }) { Text(L.teams.teamChat.delete, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { teamChatToDelete = null }) { Text(L.teams.teamChat.cancel) } },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(18.dp)
        )
    }

    if (showProfileDialog) {
        ProfileDetailDialog(authInfo = authInfo, onDismiss = { showProfileDialog = false }, onLogout = onLogout)
    }
    if (showFullSearchDialog) {
        SearchChatsDialog(
            conversations = candidates, currentConversationId = currentConversationId,
            query = searchQuery, onQuery = state::changeQuery, folders = folders, loadMessages = loadHistoryMessages,
            onSelectConversation = openChat, onDismiss = { showFullSearchDialog = false }
        )
    }

    val noChats = count == 0 && ready
    val showStatusRow = noChats && isOpen
    val waitingForHub = agyEnabled && conversations.isEmpty() && noChats
    val warming = waitingForHub && (systemConnectionState.status == ai.antigem.data.remote.SystemStatus.STARTING ||
        systemConnectionState.status == ai.antigem.data.remote.SystemStatus.ACQUIRING_CSRF ||
        (systemConnectionState.status == ai.antigem.data.remote.SystemStatus.OFFLINE && isInitialGracePeriod))
    val loading = waitingForHub && (!hasReceivedInitialSync || isLoading) && errorMessage.isNullOrBlank()
    val bounce = rememberBouncyLazyScroll(state.list, edgeFeedback = true)
    val accounts: (() -> Unit)? = onOpenAccounts ?: if (agyEnabled) ({
        when {
            isAuthBusy -> showSigningInProgressDialog = true
            systemConnectionState.status == ai.antigem.data.remote.SystemStatus.READY -> showProfileDialog = true
            systemConnectionState.status == ai.antigem.data.remote.SystemStatus.UNAUTHENTICATED -> onLogin()
            systemConnectionState.status == ai.antigem.data.remote.SystemStatus.OFFLINE ||
                systemConnectionState.status == ai.antigem.data.remote.SystemStatus.ERROR -> onRetry()
            else -> onCheckAuth()
        }
    }) else null

    Scaffold(
        modifier = modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)),
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { HistoryHeader(state.list) { closeSearch(); onNewChat() } },
        bottomBar = {
            HistoryDock(
                state.list, isOpen, searchQuery, searching, resultCount = count,
                onStart = ::startSearch,
                onQuery = { value ->
                    startSearch()
                    pane.search?.changeQuery(value)
                },
                onClose = ::closeSearch,
                onAdvanced = ::advanced, onSettings = onOpenSettings, onThemes = onOpenThemes,
                onJump = if (currentKey != null) ::jumpToCurrent else null,
                onExit = { showExitConfirmDialog = true }
            )
        }
    ) { bars ->
        LazyColumn(
            state = state.list, modifier = Modifier.fillMaxSize().then(bounce.modifier),
            contentPadding = PaddingValues(
                start = 12.dp, end = 12.dp, top = bars.calculateTopPadding() + 4.dp,
                bottom = bars.calculateBottomPadding() + 4.dp
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            userScrollEnabled = bounce.userScrollEnabled, overscrollEffect = bounce.overscrollEffect
        ) {
            items(rows, key = { it.key }, contentType = { it.javaClass }) { row ->
                when (row) {
                    HistoryRow.Controls -> Column(Modifier.fillMaxWidth()) {
                        HistoryShortcuts(accounts, pcButton)
                        ChatHistoryFilters(
                            agents = visibleAgents, jarvisEnabled = jarvisEnabled, teamsEnabled = teamsEnabled,
                            teamsHasUnread = teamsHasUnread, folders = folders, filter = filter,
                            onFilter = state::changeFilter, grouped = grouped, archived = archived,
                            onToggleGrouping = {
                                if (searching) state.groupedOverride = !grouped else onToggleGroupByWorkspace(!grouped)
                            },
                            onToggleArchive = {
                                if (searching) state.archiveOverride = !archived else onToggleShowArchived(!archived)
                            }
                        )
                        if (archived) {
                            HistoryLink(L.drawer.chatHistoryDrawer.archivedChatsToplevelchatscount(count), L.drawer.chatHistoryDrawer.backToChats) {
                                if (searching) state.archiveOverride = false else onToggleShowArchived(false)
                            }
                        }
                        if (!archived) {
                            if (jarvisEnabled && jarvisFilter && onNewJarvisChat != null) {
                                JarvisNewChatRow(visibleAgents, onNewJarvisChat)
                            }
                            if (teamsEnabled && teamsFilter) {
                                TeamsDrawerQuickActions(onNewGroupChat, onNewMemberChat, onOpenTeamsHub)
                            }
                        }
                    }
                    is HistoryRow.Date -> HistorySection(row.section.label(), row === rows.getOrNull(1))
                    HistoryRow.Teams -> HistorySection(L.common.teams, row === rows.getOrNull(1))
                    HistoryRow.SideChats -> HistorySection(L.teams.drawer.sideChats, row === rows.getOrNull(1))
                    is HistoryRow.Workspace -> HistorySection(
                        when (row.folder) {
                            PINNED_GROUP -> L.drawer.chatHistoryDrawer.pinned
                            NO_FOLDER -> L.drawer.chatHistoryDrawer.general
                            else -> folders.labels[row.folder] ?: row.folder
                        }, row === rows.getOrNull(1), row
                    ) { state.toggleGroup(row.folder) }
                    is HistoryRow.More -> Text(
                        if (row.group.expanded) L.drawer.chatHistoryDrawer.showLess else L.drawer.chatHistoryDrawer.showValueMore(row.remaining),
                        modifier = Modifier.fillMaxWidth().clickable { state.toggleGroup(row.group.folder) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        fontSize = 12.5.sp, color = MaterialTheme.colorScheme.primary
                    )
                    is HistoryRow.Team -> {
                        val chat = row.chat
                        val side = chat.kind == ChatKind.SIDE
                        val pin = teamChatPinKey(chat.id)
                        TeamChatDrawerRow(
                            chat = chat, marker = rowMarker, state = state, rowKey = row.key,
                            isSelected = chat.id == selectedTeamChatId,
                            isSpeaking = chat.id in teamChatSpeaking, unread = teamChatUnread[chat.id] ?: 0,
                            isPinned = pin in pinnedIds,
                            onSelect = { closeSearch(); onSelectTeamChat?.invoke(chat.id) },
                            onTogglePin = if (side) null else ({ PinnedChats.setPinned(pin, pin !in pinnedIds) }),
                            onToggleMute = if (side) null else ({
                                val muted = chat.mutedUntil > System.currentTimeMillis()
                                onMuteTeamChat?.invoke(chat.id, if (muted) 0L else Long.MAX_VALUE)
                            }),
                            onOpenTeamsHub = onOpenTeamsHub,
                            onRequestDelete = if (chat.kind != ChatKind.TEAM && onDeleteTeamChat != null)
                                ({ teamChatToDelete = chat }) else null
                        )
                    }
                    is HistoryRow.Session -> {
                        val conv = row.chat
                        val selected = currentKey == conv.id
                        val instance = activeInstances.firstOrNull { it.conversationId == conv.id }
                        val status by remember(attention, conv.id, conv.agent) {
                            derivedStateOf {
                                attention.value[conv.id]?.takeIf { it.agent == conv.agent }?.let { it.state to it.isWaiting }
                            }
                        }
                        val running = (selected && isStreaming) || status?.first == AttentionHub.WORKING ||
                            (conv.isRunning && (systemConnectionState.isHubOnline || conv.agent != AgentKind.AGY))
                        val topLevel = conv.parentConversationId == null || conv.parentConversationId == conv.id
                        ChatHistoryItemRow(
                            row = row, state = state, scope = scope, marker = rowMarker,
                            isJarvis = conv.id in jarvisIds, isSelected = selected, activeInst = instance,
                            project = folders.path(conv), showProject = !grouped && filter.folder == null,
                            running = running,
                            waiting = (selected && waitingForUser) || status?.second == true,
                            failed = status?.first == AttentionHub.FAILED,
                            background = systemConnectionState.isHubOnline && !running &&
                                (conv.notFullyIdle || conv.hasActivity || instance != null),
                            onSelectConversation = openChat,
                            onForkConversation = forkChat,
                            onRequestDelete = { conversationToDelete = it },
                            isPinned = conv.id in pinnedIds,
                            onTogglePin = if (topLevel) ({ PinnedChats.setPinned(conv.id, conv.id !in pinnedIds) }) else null,
                            claudeActions = claudeActions,
                            onTerminateInstance = { inst, title -> instanceToTerminate = inst to title }
                        )
                    }
                }
            }
            if (showStatusRow) item(key = "history_status") {
                when {
                    warming -> DrawerEngineWarmingUpView()
                    loading -> SidebarChatListSkeleton()
                    conversations.isEmpty() && !errorMessage.isNullOrBlank() -> Column(
                        Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(L.drawer.chatHistoryDrawer.unableToLoadChats, style = MaterialTheme.typography.titleSmall)
                        Text(errorMessage, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        TextButton(onClick = onRetry) { Text(L.common.retry) }
                    }
                    else -> Text(
                        when {
                            searchQuery.isNotBlank() -> L.drawer.chatHistoryDrawer.noChatsMatchQueryTryDifferent(searchQuery)
                            filter.folder != null || agentFilter != null -> L.drawer.chatHistoryDrawer.noChatsInThisCategory
                            archived -> L.drawer.chatHistoryDrawer.noArchivedChatsArchiveAChat
                            jarvisFilter -> L.drawer.chatHistoryDrawer.noJarvisChatsYetStartOne
                            teamsFilter -> L.teams.drawer.noTeamChatsYet
                            else -> L.drawer.chatHistoryDrawer.noRecentChats
                        },
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 36.dp),
                        fontSize = 13.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryLink(label: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = ChatType.subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onClick) { Text(action, style = ChatType.subtitle) }
    }
}

@Composable
private fun HistorySection(
    title: String, first: Boolean, group: HistoryRow.Workspace? = null, toggle: () -> Unit = {}
) {
    val expandable = group?.expandable == true
    Row(
        Modifier.fillMaxWidth().semantics { heading() }
            .then(if (expandable) Modifier.clickable(role = Role.Button, onClick = toggle) else Modifier)
            .padding(start = 12.dp, end = 12.dp, top = if (first) 18.dp else 20.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (group != null && group.folder != PINNED_GROUP && group.folder != NO_FOLDER) {
            Icon(Icons.Default.Folder, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = ChatType.section, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (group != null) Text(group.count.toString(), style = ChatType.subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (expandable) Icon(if (group?.expanded == true) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
            null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private object AndroidHistoryTeamLookup : HistoryTeamLookup {
    override fun isMemberChat(chatId: String): Boolean =
        ai.antigem.data.teams.TeamCore.memberOfListedChat(chatId) != null

    override fun memberName(memberId: String): String? =
        ai.antigem.data.teams.TeamCore.member(memberId)?.name
}

private fun DateSection.label(): String = when (this) {
    DateSection.PINNED -> L.drawer.chatHistoryDrawer.pinned
    DateSection.TODAY -> L.drawer.chatHistoryDrawer.today
    DateSection.YESTERDAY -> L.drawer.chatHistoryDrawer.yesterday
    DateSection.WEEK -> L.drawer.chatHistoryDrawer.previous7Days
    DateSection.MONTH -> L.drawer.chatHistoryDrawer.previous30Days
    DateSection.OLDER -> L.drawer.chatHistoryDrawer.older
}

/** Optional session identity at the end of the row. */
@Composable
internal fun SessionMarker(
    marker: ModernUi.Marker,
    shortName: String,
    icon: @Composable (size: Dp, monochrome: Boolean) -> Unit
) {
    when (marker) {
        ModernUi.Marker.MONO -> icon(14.dp, true)
        ModernUi.Marker.COLOR -> icon(17.dp, false)
        ModernUi.Marker.NAME -> Text(
            shortName, modifier = Modifier.widthIn(max = 68.dp),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ModernUi.Marker.HIDDEN -> Unit
    }
}

@Composable
internal fun TeamMarker(marker: ModernUi.Marker, label: String, faces: @Composable (Dp) -> Unit) {
    SessionMarker(marker, label) { size, mono ->
        if (mono) TeamsEmblemIcon(size, MaterialTheme.colorScheme.onSurfaceVariant)
        else faces(size)
    }
}

@Composable
private fun SessionSurface(
    state: HistoryListState,
    key: String,
    anchor: ChatAnchor,
    selectedRow: Boolean,
    description: String,
    menuOpen: Boolean,
    onOpenMenu: (() -> Unit)?,
    onSelect: () -> Unit,
    indent: Dp = 0.dp,
    content: @Composable RowScope.() -> Unit
) {
    RestoreRowFocus(state, key, anchor.focus)
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(
        when {
            menuOpen -> colors.primary.copy(alpha = .16f)
            !selectedRow -> Color.Transparent
            colors.surface.luminance() < .5f -> Color.White.copy(alpha = .09f)
            else -> historyCardColor()
        }, tween(150), label = "History selection"
    )
    Row(
        Modifier.fillMaxWidth().padding(start = indent)
            .heightIn(min = 46.dp).chatAnchor(anchor, 14.dp, active = menuOpen)
            .squircleSurface(color = background, cornerRadius = 14.dp)
            .semantics {
                stateDescription = description
                selected = selectedRow
            }
            // combinedClickable supplies the single long-press haptic and cancels taps on drag.
            .combinedClickable(
                onLongClickLabel = if (onOpenMenu == null) null else L.common.options,
                onLongClick = onOpenMenu, onClick = onSelect
            )
            .a11yMinTouchTarget(LocalTalkBackOn.current)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
private fun RowScope.SessionTitle(
    title: String, selected: Boolean, subtitle: String?, status: String? = null,
    statusColor: Color = MaterialTheme.colorScheme.primary
) {
    Column(Modifier.weight(1f).padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            title, style = ChatType.history, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface
        )
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, style = ChatType.subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (status != null) Text(status, style = ChatType.subtitle, color = statusColor)
    }
}

@Composable
private fun StatusDot(color: Color) {
    Spacer(Modifier.padding(start = 8.dp).size(6.dp).background(color, CircleShape))
}

@Composable
private fun ChatHistoryItemRow(
    row: HistoryRow.Session,
    state: HistoryListState,
    scope: kotlinx.coroutines.CoroutineScope,
    isSelected: Boolean,
    marker: ModernUi.Marker,
    isJarvis: Boolean,
    activeInst: ai.antigem.data.remote.AgyActiveInstance?,
    project: String?,
    showProject: Boolean,
    running: Boolean,
    waiting: Boolean,
    failed: Boolean,
    background: Boolean,
    onSelectConversation: (String) -> Unit,
    onForkConversation: (String) -> Unit,
    onRequestDelete: (Conversation) -> Unit,
    onTerminateInstance: (ai.antigem.data.remote.AgyActiveInstance, String) -> Unit,
    isPinned: Boolean,
    onTogglePin: (() -> Unit)?,
    claudeActions: ClaudeDrawerActions?
) {
    val conv = row.chat
    val nested = row.depth > 0
    val dot = when {
        waiting -> ai.antigem.theme.AppColors.warning
        failed -> MaterialTheme.colorScheme.error
        running -> MaterialTheme.colorScheme.primary
        activeInst != null -> ai.antigem.theme.AppColors.success
        background -> ai.antigem.theme.AppColors.warning
        else -> null
    }
    var showActions by remember(conv.id) { mutableStateOf(false) }
    var showRename by remember(conv.id) { mutableStateOf(false) }
    val menuAnchor = rememberChatAnchor(conv.id)
    val member = if (nested || isJarvis) null else ai.antigem.data.teams.TeamCore.memberOfListedChat(conv.id)
    val agentLabel = conv.agent.label()
    val title = if (nested) conv.subagentRole?.takeIf { it.isNotBlank() } ?: conv.title else conv.title
    val rowTitle = if (member != null) "${member.name} · $title" else title
    val time = formatRelativeTime(conv.updatedAt)
    val details = marker != ModernUi.Marker.HIDDEN
    val subtitle = if (details) listOfNotNull(
        project?.takeIf { showProject && !nested }?.let { ai.antigem.data.remote.HostFileUri.name(it) }?.takeIf { it.isNotBlank() },
        time.takeIf { it.isNotBlank() }
    ).joinToString(" · ") else null
    val status = when {
        waiting -> L.jarvis.commandCenter.waitingForYou
        failed -> L.common.failed
        else -> null
    }
    val description = listOfNotNull(
        agentLabel, if (isJarvis) L.common.jarvis else null, if (conv.isCloud) L.drawer.chatHistoryDrawer.cloudChat else null,
        if (isPinned) L.drawer.chatHistoryDrawer.pinned else null,
        conv.title.takeIf { nested && it != title }, project, time.takeIf { !details && it.isNotBlank() },
        if (running && status == null) L.common.running else null
    ).joinToString(", ")
    Box {
        SessionSurface(
            state, row.key, menuAnchor, isSelected, description, showActions,
            onOpenMenu = if (conversationHasActions(conv)) ({ showActions = true }) else null,
            onSelect = { onSelectConversation(conv.id) }, indent = (row.depth.coerceAtMost(4) * 14).dp
        ) {
            if (nested) {
                Icon(Icons.AutoMirrored.Filled.CallSplit, L.drawer.chatHistoryDrawer.subagent,
                    Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
            }
            SessionTitle(rowTitle, isSelected, subtitle, status, dot ?: MaterialTheme.colorScheme.primary)
            if (row.children > 0) {
                Row(
                    Modifier.clip(CircleShape).clickable(role = Role.Button) { state.toggleParent(conv.id) }
                        .a11yMinTouchTarget(LocalTalkBackOn.current).heightIn(min = 36.dp).padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(row.children.toString(), style = ChatType.subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Icon(
                        if (row.expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        if (row.expanded) L.drawer.chatHistoryDrawer.collapseSubagents else L.drawer.chatHistoryDrawer.expandSubagents,
                        Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (details) {
                Spacer(Modifier.width(6.dp))
                when {
                    member != null -> TeamMarker(marker, L.common.teams) { size -> MemberFace(member, size) }
                    isJarvis -> SessionMarker(marker, L.common.jarvis) { size, mono ->
                        ai.antigem.ui.jarvis.JarvisBotIcon(
                            size, if (mono) MaterialTheme.colorScheme.onSurfaceVariant else ai.antigem.ui.jarvis.Cyan, jarvisTint(mono)
                        )
                    }
                    conv.isCloud -> SessionMarker(marker, L.drawer.chatHistoryDrawer.cloudChat) { size, mono ->
                        Icon(Icons.Outlined.Cloud, null, Modifier.size(size),
                            tint = if (mono) MaterialTheme.colorScheme.onSurfaceVariant else GeminiBlue)
                    }
                    else -> SessionMarker(marker, when (conv.agent) {
                        AgentKind.AGY -> "AGY"
                        AgentKind.CLAUDE -> L.common.claude
                        AgentKind.DSH -> "DSH"
                        else -> agentLabel
                    }) { size, mono -> AgentLogo(conv.agent, Modifier.size(size), monochrome = mono) }
                }
            }
            if (activeInst != null) {
                Box(
                    Modifier.clip(CircleShape).clickable(role = Role.Button) { onTerminateInstance(activeInst, conv.title) }
                        .semantics { contentDescription = L.drawer.chatHistoryDrawer.activeCliProcess }
                        .a11yMinTouchTarget(LocalTalkBackOn.current).size(36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Spacer(Modifier.size(6.dp).background(dot ?: ai.antigem.theme.AppColors.success, CircleShape))
                }
            } else if (dot != null) StatusDot(dot)
        }
        ChatContextMenu(
            anchor = menuAnchor, expanded = showActions, title = rowTitle, agentLabel = agentLabel,
            icon = { AgentLogo(conv.agent, Modifier.size(16.dp)) }, onDismiss = { showActions = false }
        ) {
            ChatMenuGroups(chatActionGroups(
                conv = conv, scope = scope, isPinned = isPinned, onTogglePin = onTogglePin,
                claudeActions = claudeActions, onForkConversation = onForkConversation,
                onRequestDelete = onRequestDelete, onRename = { showRename = true },
                onClose = { showActions = false }
            ))
        }
    }
    if (showRename && claudeActions != null) {
        RenameChatDialog(conv, claudeActions, onDismiss = { showRename = false })
    }
}

/** A chat has a menu (sidebar long press, chat header ⋮) unless it is a read-only chat of another agent than Claude Code. */
internal fun conversationHasActions(conv: Conversation): Boolean =
    !conv.readOnly || conv.agent == ai.antigem.domain.model.AgentKind.CLAUDE

/** Renames [conv] (every agent goes through [claudeActions]; AGY renames go to the daemon annotations). */
@Composable
internal fun RenameChatDialog(conv: Conversation, claudeActions: ClaudeDrawerActions, onDismiss: () -> Unit) {
    var newTitle by remember { mutableStateOf(conv.title) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L.drawer.chatHistoryDrawer.renameChat, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(value = newTitle, onValueChange = { newTitle = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
        },
        confirmButton = {
            TextButton(onClick = {
                claudeActions.rename(conv.id, newTitle)
                onDismiss()
            }, enabled = newTitle.isNotBlank()) { Text(L.common.save) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L.common.cancel) } }
    )
}

/**
 * A chat's actions in groups (organize · share and export · more · delete), for the sidebar's long-press menu and the
 * chat header's ⋮ menu. Each one calls [onClose] first. [scope] must outlive the menu: share and export run on it.
 * [onTogglePin] null (sub-agent chats) hides Pin.
 */
@Composable
internal fun chatActionGroups(
    conv: Conversation,
    scope: kotlinx.coroutines.CoroutineScope,
    isPinned: Boolean,
    onTogglePin: (() -> Unit)?,
    claudeActions: ClaudeDrawerActions?,
    onForkConversation: (String) -> Unit,
    onRequestDelete: (Conversation) -> Unit,
    onRename: () -> Unit,
    onClose: () -> Unit
): List<List<ChatAction>> {
    val copyText = ai.antigem.ui.components.rememberChatCopy()
    val context = LocalContext.current
    val snackbarHostState = ai.antigem.ui.components.LocalSnackbarHostState.current
    val isClaudeConv = conv.agent == ai.antigem.domain.model.AgentKind.CLAUDE
    // Claude Code and OpenCode chats: renamed, exported and shared through claudeActions (routed by agent)
    val isAgentConv = conv.agent != ai.antigem.domain.model.AgentKind.AGY
    fun action(icon: ImageVector, label: String, danger: Boolean = false, run: () -> Unit) =
        ChatAction(icon, label, danger) {
            onClose()
            run()
        }
    // organize · share and export · more · delete
    val organize = buildList {
        if (onTogglePin != null) add(action(Icons.Outlined.PushPin, if (isPinned) L.drawer.chatHistoryDrawer.unpin else L.drawer.chatHistoryDrawer.pinToTop) {
            onTogglePin()
            AppToastHelper.showToast(if (isPinned) L.drawer.chatHistoryDrawer.chatUnpinned else L.drawer.chatHistoryDrawer.chatPinned, ChatToastType.SUCCESS)
        })
        // every agent: AGY renames go to the daemon annotations
        if (claudeActions != null) add(action(Icons.Outlined.Edit, L.common.rename, run = onRename))
        if (claudeActions != null && !conv.readOnly) add(action(
            if (conv.archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
            if (conv.archived) L.drawer.chatHistoryDrawer.unarchive else L.drawer.chatHistoryDrawer.archive
        ) {
            claudeActions.archive(conv.id, !conv.archived)
            AppToastHelper.showToast(if (conv.archived) L.drawer.chatHistoryDrawer.chatUnarchived else L.drawer.chatHistoryDrawer.chatArchived, ChatToastType.SUCCESS)
        })
    }
    val share = buildList {
        add(action(Icons.Outlined.Share, L.common.share) {
            AppToastHelper.showToast(L.drawer.chatHistoryDrawer.preparingAntigemShare, ChatToastType.INFO)
            scope.launch(Dispatchers.IO) {
                ConversationShareHelper.shareConversation(
                    context = context,
                    conversationId = conv.id,
                    title = conv.title,
                    loadAgentMessages = claudeActions?.takeIf { isAgentConv }?.let { a -> suspend { a.loadMessages(conv.id) } },
                    snackbarHostState = snackbarHostState
                )
            }
        })
        add(action(Icons.Outlined.Description, L.drawer.chatHistoryDrawer.exportMarkdownMd) {
            AppToastHelper.showToast(L.drawer.chatHistoryDrawer.exportingMarkdown, ChatToastType.INFO)
            scope.launch(Dispatchers.IO) {
                ConversationExportHelper.exportConversation(
                    context = context,
                    conversationId = conv.id,
                    title = conv.title,
                    loadAgentMessages = claudeActions?.takeIf { isAgentConv }?.let { a -> suspend { a.loadMessages(conv.id) } },
                    format = ConversationExportHelper.ExportFormat.MARKDOWN,
                    snackbarHostState = snackbarHostState
                )
            }
        })
        add(action(Icons.Outlined.Code, L.drawer.chatHistoryDrawer.exportStandaloneHtml) {
            AppToastHelper.showToast(L.drawer.chatHistoryDrawer.exportingHtml, ChatToastType.INFO)
            scope.launch(Dispatchers.IO) {
                ConversationExportHelper.exportConversation(
                    context = context,
                    conversationId = conv.id,
                    title = conv.title,
                    loadAgentMessages = claudeActions?.takeIf { isAgentConv }?.let { a -> suspend { a.loadMessages(conv.id) } },
                    format = ConversationExportHelper.ExportFormat.HTML,
                    snackbarHostState = snackbarHostState
                )
            }
        })
        // an icon on the home screen that opens this chat (Settings → Home screen has widgets too)
        if (!conv.readOnly && conv.parentConversationId == null) add(action(Icons.Outlined.AppShortcut, L.common.addToHomeScreen) {
            ai.antigem.data.homescreen.HomeShortcuts.pinChat(context, conv.id, conv.agent, conv.title)
        })
    }
    val more = buildList {
        if (!conv.readOnly) add(action(Icons.AutoMirrored.Filled.CallSplit, L.drawer.chatHistoryDrawer.forkConversation) {
            onForkConversation(conv.id)
        })
        if (isClaudeConv && claudeActions != null && !conv.readOnly) add(action(Icons.Outlined.Refresh, L.drawer.chatHistoryDrawer.restartChat) {
            claudeActions.restart(conv.id) { msg ->
                scope.launch { android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show() }
            }
        })
        add(action(Icons.Outlined.ContentCopy, L.drawer.chatHistoryDrawer.copyConversationId) {
            if (copyText("Conversation ID", conv.id)) AppToastHelper.showToast(L.drawer.chatHistoryDrawer.conversationIdCopied, ChatToastType.SUCCESS)
        })
    }
    // a running subagent is still being written: the bridge refuses to delete it
    val delete = buildList {
        if (!conv.readOnly || !conv.isRunning) add(action(Icons.Default.Delete, L.drawer.chatHistoryDrawer.deleteConversation2, danger = true) {
            onRequestDelete(conv)
        })
    }
    return listOf(organize, share, more, delete).filter { it.isNotEmpty() }
}

/** Asks before deleting [targetConv] (sidebar long press and the chat header's ⋮ menu); a yes unpins it, then [onDelete]. */
@Composable
internal fun DeleteChatDialog(targetConv: Conversation, onDismiss: () -> Unit, onDelete: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(24.dp)
                )
            }
        },
        title = {
            Text(
                text = L.drawer.chatHistoryDrawer.deleteConversation,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Text(
                text = L.drawer.chatHistoryDrawer.areYouSureYouWantTo(targetConv.title.ifBlank { L.drawer.chatHistoryDrawer.thisConversation }),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 20.sp
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    val id = targetConv.id
                    onDismiss()
                    ai.antigem.data.preferences.PinnedChats.setPinned(id, false)
                    onDelete(id)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(L.common.delete, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(L.common.cancel, fontSize = 13.5.sp)
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(18.dp)
    )
}

/** One action in a chat's long-press menu or the chat header's ⋮ menu. */
internal class ChatAction(
    val icon: ImageVector,
    val label: String,
    val danger: Boolean,
    val onClick: () -> Unit
)

@Composable
private fun ChatMenuGroups(groups: List<List<ChatAction>>) {
    groups.forEachIndexed { index, group ->
        if (index > 0) ChatMenuDivider()
        group.forEach { action ->
            ChatMenuRow(action.label, action.icon, danger = action.danger, onClick = action.onClick)
        }
    }
}

/**
 * Global actions also work in an empty chat. Keep this composed after dismissal
 * for the confirmation dialogs and the lifetime of share and export jobs.
 */
@Composable
internal fun ChatHeaderActionsMenu(
    anchor: ChatAnchor,
    conv: Conversation?,
    expanded: Boolean,
    onDismiss: () -> Unit,
    singleAction: Boolean,
    globalActions: @Composable () -> Unit,
    claudeActions: ClaudeDrawerActions?,
    onForkConversation: (String) -> Unit,
    onDeleteConversation: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val pinnedIds by ai.antigem.data.preferences.PinnedChats.ids.collectAsState()
    var renameTarget by remember { mutableStateOf<Conversation?>(null) }
    var deleteTarget by remember { mutableStateOf<Conversation?>(null) }
    renameTarget?.let { target ->
        if (claudeActions != null) RenameChatDialog(target, claudeActions, onDismiss = { renameTarget = null })
    }
    deleteTarget?.let { target ->
        DeleteChatDialog(target, onDismiss = { deleteTarget = null }, onDelete = onDeleteConversation)
    }
    val windowHeight = chatMenuWindowSize().height
    val halfWindow = with(LocalDensity.current) { windowHeight.toDp() / 2 }
    ChatDropdownMenu(
        anchor = anchor,
        maxWidth = with(LocalDensity.current) {
            val base = if (singleAction) 176.dp else 248.dp
            (base * fontScale.coerceAtLeast(1f)).coerceAtMost(304.dp)
        },
        maxHeight = maxOf(720.dp, halfWindow),
        visual = { Icon(rememberSymbolPainter(MiuixIcons.Symbol.More), null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurface) },
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        // Both popup paths add 8 dp above and below the content. Leave
        // another 8 dp at each safe edge, including the keyboard edge.
        val minimum = if (conv == null) 0.dp else with(LocalDensity.current) {
            val bottom = windowHeight - WindowInsets.safeDrawing.getBottom(this)
            val available = (bottom - anchor.bounds.top).toDp() - 16.dp
            (minOf(halfWindow, available) - 16.dp).coerceAtLeast(0.dp)
        }
        // Miuix probes only the first eight direct children, including
        // dividers. One Column reports the height of every action group.
        Column(Modifier.fillMaxWidth().heightIn(min = minimum)) {
            globalActions()
            if (conv != null) {
                val topLevel = conv.parentConversationId == null || conv.parentConversationId == conv.id
                val isPinned = topLevel && conv.id in pinnedIds
                val groups = chatActionGroups(
                    conv = conv,
                    scope = scope,
                    isPinned = isPinned,
                    onTogglePin = if (topLevel) {
                        { ai.antigem.data.preferences.PinnedChats.setPinned(conv.id, !isPinned) }
                    } else null,
                    claudeActions = claudeActions,
                    onForkConversation = onForkConversation,
                    onRequestDelete = { deleteTarget = it },
                    onRename = { renameTarget = conv },
                    onClose = onDismiss
                )
                val title = (if (topLevel) null else conv.subagentRole?.takeIf { it.isNotBlank() }) ?: conv.title
                if (title.isNotBlank()) {
                    Text(
                        text = title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .semantics { heading() }
                    )
                }
                if (title.isNotBlank()) ChatMenuDivider()
                ChatMenuGroups(groups)
                // Teams: hand this chat to a member
                ai.antigem.ui.teams.TeamChatMenuItems(conv = conv, onClose = onDismiss)
            }
        }
    }
}

/** Claude-specific chat actions for the sidebar (Claude chats are loaded and renamed through the bridge). */
class ClaudeDrawerActions(
    val loadMessages: suspend (String) -> List<ai.antigem.domain.model.ChatMessage>,
    val rename: (String, String) -> Unit,
    /** Stops the chat's process (when idle) so its next message starts one with the current provider settings; the callback gets a message. */
    val restart: (String, (String) -> Unit) -> Unit,
    /** Archives (true) or unarchives (false) a chat of any agent. */
    val archive: (String, Boolean) -> Unit = { _, _ -> }
)


/**
 * The Jarvis tab's "New Jarvis chat" button. The chat opens like any new chat (pick the agent above the empty chat, the
 * model in the input bar); it only adds Jarvis' tools, guide and command strip.
 */
@Composable
private fun JarvisNewChatRow(
    @Suppress("UNUSED_PARAMETER") agents: List<ai.antigem.domain.model.AgentKind>,
    onNew: (ai.antigem.domain.model.AgentKind?) -> Unit
) {
    val accent = ai.antigem.ui.jarvis.Cyan
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.09f))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .clickable { onNew(null) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ai.antigem.ui.jarvis.JarvisBotIcon(26.dp, accent, animated = false)
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(L.drawer.chatHistoryDrawer.newJarvisChat, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text(
                L.drawer.chatHistoryDrawer.anyAgentAndModelGiveIt,
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), maxLines = 2
            )
        }
        Icon(Icons.Filled.Add, contentDescription = L.drawer.chatHistoryDrawer.newJarvisChat, tint = accent)
    }
}

/**
 * The Teams filter tab's quick actions header (mirrors [JarvisNewChatRow]):
 * primary card to start a new Group Chat, plus compact pills for Member DM & Teams Hub.
 */
@Composable
private fun TeamsDrawerQuickActions(
    onNewGroupChat: (() -> Unit)?,
    onNewMemberChat: (() -> Unit)?,
    onOpenTeamsHub: (() -> Unit)?
) {
    val accent = ai.antigem.ui.teams.TeamsAccent
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        if (onNewGroupChat != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.09f))
                    .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                    .clickable(onClick = onNewGroupChat)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ai.antigem.ui.teams.TeamsEmblemIcon(26.dp, accent)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = L.teams.drawer.newGroupChat,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = L.teams.drawer.chatWithMembersTogether,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        maxLines = 2
                    )
                }
                Icon(Icons.Filled.Add, contentDescription = L.teams.drawer.newGroupChat, tint = accent)
            }
        }
        if (onNewMemberChat != null || onOpenTeamsHub != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (onNewMemberChat != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onNewMemberChat)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Outlined.AddComment, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = L.teams.drawer.memberDm,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (onOpenTeamsHub != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenTeamsHub)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            ai.antigem.ui.teams.TeamsEmblemIcon(14.dp, accent)
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = L.teams.drawer.openTeams,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A Group or Team chat row inside the normal sidebar list, matching [ChatHistoryItemRow] geometry. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun TeamChatDrawerRow(
    state: HistoryListState,
    rowKey: String,
    chat: ai.antigem.data.teams.TeamChat,
    marker: ModernUi.Marker,
    isSelected: Boolean,
    isSpeaking: Boolean,
    unread: Int,
    isPinned: Boolean,
    onSelect: () -> Unit,
    onTogglePin: (() -> Unit)?,
    onToggleMute: (() -> Unit)?,
    onOpenTeamsHub: (() -> Unit)?,
    onRequestDelete: (() -> Unit)?
) {
    val kindLabel = when (chat.kind) {
        ai.antigem.data.teams.ChatKind.TEAM -> L.teams.drawer.teamLabel
        ai.antigem.data.teams.ChatKind.GROUP -> L.teams.drawer.groupLabel
        else -> L.teams.drawer.sideChats
    }
    val muted = chat.mutedUntil > System.currentTimeMillis()
    var showMenu by remember(chat.id) { mutableStateOf(false) }
    val menuAnchor = rememberChatAnchor(chat.id)
    val hasActions = onTogglePin != null || onToggleMute != null || onRequestDelete != null || onOpenTeamsHub != null

    val description = listOfNotNull(
        kindLabel, if (isSpeaking) L.common.running else null,
        if (isPinned) L.drawer.chatHistoryDrawer.pinned else null,
        formatRelativeTime(chat.updatedAt).takeIf { marker == ModernUi.Marker.HIDDEN && it.isNotBlank() }
    ).joinToString(", ")
    Box {
        SessionSurface(
            state, rowKey, menuAnchor, isSelected, description, showMenu,
            onOpenMenu = if (hasActions) ({ showMenu = true }) else null, onSelect = onSelect
        ) {
            val details = marker != ModernUi.Marker.HIDDEN
            SessionTitle(chat.title, isSelected, if (details) formatRelativeTime(chat.updatedAt) else null)
            if (details) {
                TeamMarker(marker, kindLabel) { size ->
                    val faces = remember(chat.memberIds) {
                        chat.memberIds.asSequence().mapNotNull { ai.antigem.data.teams.TeamCore.member(it) }.take(3).toList()
                    }
                    StackedMemberFaces(faces = faces, size = size)
                }
            }
            if (isSpeaking) StatusDot(MaterialTheme.colorScheme.primary)
            if (unread > 0) StatusDot(ai.antigem.ui.teams.TeamsAccent)
        }

        ChatContextMenu(
            anchor = menuAnchor,
            expanded = showMenu,
            title = chat.title,
            agentLabel = kindLabel,
            icon = { TeamsEmblemIcon(16.dp) },
            onDismiss = { showMenu = false }
        ) {
            if (onTogglePin != null) {
                ChatMenuRow(
                    if (isPinned) L.drawer.chatHistoryDrawer.unpin else L.drawer.chatHistoryDrawer.pinToTop,
                    Icons.Outlined.PushPin
                ) {
                    showMenu = false
                    onTogglePin()
                }
            }
            if (onToggleMute != null) {
                ChatMenuRow(
                    if (muted) L.teams.teamChat.unmute else L.teams.teamChat.muteUntilIUnmute,
                    if (muted) Icons.Outlined.NotificationsActive else Icons.Outlined.NotificationsOff
                ) {
                    showMenu = false
                    onToggleMute()
                }
            }
            if (onOpenTeamsHub != null) {
                ChatMenuRow(L.teams.drawer.openTeams, Icons.Outlined.Groups) {
                    showMenu = false
                    onOpenTeamsHub()
                }
            }
            if (onRequestDelete != null) {
                if (onTogglePin != null || onToggleMute != null || onOpenTeamsHub != null) ChatMenuDivider()
                ChatMenuRow(L.teams.teamChat.deleteChat, Icons.Default.Delete, danger = true) {
                    showMenu = false
                    onRequestDelete()
                }
            }
        }
    }
}
