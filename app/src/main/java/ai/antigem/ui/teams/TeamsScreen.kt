package ai.antigem.ui.teams

import ai.antigem.theme.ChatType
import ai.antigem.theme.EtaSurface
import ai.antigem.theme.LocalChatScheme
import ai.antigem.ui.chat.chatDrawingInsets
import ai.antigem.ui.components.ChatDropdownMenu
import ai.antigem.ui.components.ChatMenuDivider
import ai.antigem.ui.components.ChatMenuRow
import ai.antigem.ui.components.ChatSymbolButton
import ai.antigem.ui.components.ChatWindow
import ai.antigem.ui.components.LocalChatPage
import ai.antigem.ui.components.chatAnchor
import ai.antigem.ui.components.chatAnchorContent
import ai.antigem.ui.components.navigationPillGlass
import ai.antigem.ui.components.rememberChatAnchor
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import ai.antigem.ui.navigation.BackBranch
import ai.antigem.ui.navigation.ChatTarget
import ai.antigem.ui.navigation.WindowVisit
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.antigem.data.teams.Member
import ai.antigem.data.teams.TeamCore
import ai.antigem.data.teams.TeamSession
import ai.antigem.ui.chat.ChatViewModel
import kotlinx.coroutines.launch
import ai.antigem.i18n.L
import ai.antigem.ui.components.rememberFilePickerLauncher
import androidx.activity.result.contract.ActivityResultContracts

/** Where the Teams page is (a small stack: back goes one step). */
sealed interface TeamsRoute {
    data object Home : TeamsRoute
    data class MemberPage(val id: String) : TeamsRoute
    data class Edit(val id: String?) : TeamsRoute
    data class TeamRoute(val id: String) : TeamsRoute
    data class ChatRoute(val id: String) : TeamsRoute
    data class TaskRoute(val id: String) : TeamsRoute
    data object Routines : TeamsRoute
    /** A team from a template (null) or an imported file, for the user to review. */
    data class Plan(val imported: ai.antigem.data.teams.share.TeamPlan?) : TeamsRoute
}

/** The Teams page (docs/teams/08-ui.md): People and Chats; a member's page; the member editor; Settings → Teams. */
@Composable
internal fun TeamsScreen(
    vm: ChatViewModel,
    visit: WindowVisit,
    isVisible: Boolean,
    onClose: () -> Unit,
    onShowChat: (ChatTarget) -> Unit
) {
    val startupState by TeamCore.startupState.collectAsState()
    if (startupState != TeamCore.StartupState.READY) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.statusBarsPadding()) {
                TeamsTopBar(title = L.teams.screen.teams, onBack = onClose)
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (startupState == TeamCore.StartupState.STORAGE_UNAVAILABLE) {
                        Text(L.teams.screen.storageUnavailable)
                        TextButton(onClick = TeamCore::retryStartup) { Text(L.common.retry) }
                    } else {
                        Text(L.common.loading)
                    }
                }
            }
        }
        return
    }
    val navigation = ai.antigem.ui.navigation.LocalWindowNavigation.current
    val stack = requireNotNull(visit.teamsHistory)
    val step = stack.top
    val visible by rememberUpdatedState(isVisible)
    val states = rememberSaveableStateHolder()
    fun pop(owner: Long) {
        if (visible) stack.pop(owner, onClose)
    }
    BackHandler(enabled = isVisible && stack.canPop && !stack.needs) { pop(step.id) }
    val scope = rememberCoroutineScope()
    val openChat: (TeamSession) -> Unit = { session ->
        if (visible && step == stack.top) onShowChat(ChatTarget(session.nativeChatId, session.agent))
    }
    val newChat: (Member) -> Unit = { member ->
        scope.launch {
            if (visible && step == stack.top && TeamsNav.startChatWith(vm, member) && visible && step == stack.top) {
                vm.currentConversation.value?.let { onShowChat(ChatTarget(it.id, it.agent)) }
            }
        }
    }
    if (isVisible && stack.needs) NeedsDialog { stack.needs = false }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        AnimatedContent(
            targetState = step,
            transitionSpec = {
                val forward = targetState.id > initialState.id && initialState.route !is TeamsRoute.Edit
                (slideInHorizontally { w -> if (forward) w else -w }) togetherWith (slideOutHorizontally { w -> if (forward) -w else w })
            },
            label = "teams"
        ) { page ->
            val active = isVisible && page.id == step.id && !stack.needs
            fun push(route: TeamsRoute) { if (visible) stack.push(page.id, route) }
            val back = { pop(page.id) }
            DisposableEffect(page.id) {
                onDispose { if (!stack.contains(page.id)) states.removeState(page.id) }
            }
            BackBranch(active) {
                states.SaveableStateProvider(page.id) {
                    val body: @Composable () -> Unit = {
                        when (val r = page.route) {
                            TeamsRoute.Home -> TeamsHome(
                                vm = vm, onClose = back, onNeeds = { stack.needs = true },
                                onMember = { push(TeamsRoute.MemberPage(it)) },
                                onNewMember = { push(TeamsRoute.Edit(null)) },
                                onSettings = { if (active) navigation.settings(ai.antigem.ui.settings.SettingsSection.TEAMS) },
                                onOpenChat = openChat, onNewChat = newChat,
                                onTeam = { push(TeamsRoute.TeamRoute(it)) }, onChatRoute = { push(TeamsRoute.ChatRoute(it)) },
                                onTask = { push(TeamsRoute.TaskRoute(it)) }, onRoutines = { push(TeamsRoute.Routines) },
                                onPlan = { push(TeamsRoute.Plan(it)) }
                            )
                            is TeamsRoute.MemberPage -> MemberPage(
                                vm = vm, memberId = r.id, onBack = back,
                                onEdit = { push(TeamsRoute.Edit(r.id)) }, onOpenChat = openChat, onNewChat = newChat,
                                onDeleted = back
                            )
                            is TeamsRoute.Edit -> MemberEditor(vm = vm, memberId = r.id, onDone = { created ->
                                if (visible && stack.top.id == page.id) {
                                    val showCreated = stack.canPop && r.id == null && created != null
                                    back()
                                    if (showCreated && created != null) stack.push(stack.top.id, TeamsRoute.MemberPage(created))
                                }
                            })
                            is TeamsRoute.Plan -> TeamPlanPage(vm = vm, imported = r.imported, onBack = back, onCreated = { back() })
                            TeamsRoute.Routines -> RoutinesPage(onBack = back, onChat = { push(TeamsRoute.ChatRoute(it)) })
                            is TeamsRoute.TeamRoute -> TeamPage(vm, r.id, active, back,
                                onMember = { push(TeamsRoute.MemberPage(it)) }, onTask = { push(TeamsRoute.TaskRoute(it)) })
                            is TeamsRoute.ChatRoute -> TeamChatPage(vm = vm, chatId = r.id, isVisible = active, onBack = back)
                            is TeamsRoute.TaskRoute -> TaskPage(vm = vm, taskId = r.id, onBack = back,
                                onTask = { push(TeamsRoute.TaskRoute(it)) },
                                onOpenWork = { sid -> TeamCore.sessionRow(sid)?.let(openChat) })
                        }
                    }
                    when (page.route) {
                        TeamsRoute.Home, is TeamsRoute.TeamRoute, is TeamsRoute.ChatRoute -> EtaSurface(LocalChatScheme.current) {
                            val agent by vm.newChatAgent.collectAsState()
                            ChatWindow(
                                visible = active, pageVisible = active, conversation = "teams:${page.id}",
                                agent = agent
                            ) { body() }
                        }
                        else -> body()
                    }
                }
            }
        }
    }
}

@Composable
private fun TeamsHome(
    vm: ChatViewModel, onClose: () -> Unit, onNeeds: () -> Unit, onMember: (String) -> Unit, onNewMember: () -> Unit, onSettings: () -> Unit,
    onOpenChat: (TeamSession) -> Unit, onNewChat: (Member) -> Unit, onTeam: (String) -> Unit, onChatRoute: (String) -> Unit,
    onTask: (String) -> Unit, onRoutines: () -> Unit, onPlan: (ai.antigem.data.teams.share.TeamPlan?) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var exportAll by remember { mutableStateOf(false) }
    // Import a team: the file is only read here; the review page makes nothing until Create
    val importer = rememberFilePickerLauncher(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { context.contentResolver.openInputStream(uri)?.use { String(it.readBytes()) } ?: error("empty") }
            .mapCatching { ai.antigem.data.teams.share.TeamShare.parse(it).getOrThrow() }
            .fold({ onPlan(it) }, { ai.antigem.ui.components.AppToastHelper.showToast(L.teams.screen.couldntReadItError(it.message ?: ""), ai.antigem.ui.components.ChatToastType.ERROR) })
    }
    if (exportAll) ExportDialog(emptyList(), L.teams.screen.everyone) { exportAll = false }
    val members by TeamCore.members.collectAsState()
    val version by TeamCore.version.collectAsState()
    var tab by rememberSaveable { mutableStateOf(0) }
    val pager = rememberPagerState(initialPage = tab) { 4 }
    LaunchedEffect(pager.currentPage) { tab = pager.currentPage }
    var pickFor by remember { mutableStateOf(false) }
    var newTeam by remember { mutableStateOf(false) }
    var newGroup by remember { mutableStateOf(false) }
    var newMulti by remember { mutableStateOf(false) }
    var newTask by remember { mutableStateOf(false) }
    val company by TeamCore.company.collectAsState()
    val notices: @Composable () -> Unit = {
        HeldStrip()
        NeedsStrip(onNeeds)
    }
    TeamsPager(
        pager, listOf(L.teams.screen.people, L.teams.screen.chats, L.teams.screen.tasks, L.teams.screen.activity),
        L.teams.screen.teams, onClose, L.teams.screen.more,
        actions = { close ->
            ChatMenuRow(L.teams.screen.routines) { close(); onRoutines() }
            ChatMenuRow(L.teams.screen.importATeam) { close(); importer.launch(arrayOf("*/*")) }
            if (members.isNotEmpty()) ChatMenuRow(L.teams.screen.exportEveryone) { close(); exportAll = true }
            ChatMenuRow(L.teams.screen.settings, Icons.Outlined.Settings) { close(); onSettings() }
            ChatMenuDivider()
            ChatMenuRow(if (company.paused) L.teams.screen.resumeEveryone else L.teams.screen.pauseEveryone) {
                close()
                TeamCore.setPausedAll(!company.paused)
            }
        },
        bottomBar = {
            val anchor = rememberChatAnchor()
            var open by remember(anchor) { mutableStateOf(false) }
            val label = if (members.isEmpty()) L.teams.screen.newMember else L.teams.screen.new
            val shape = RoundedCornerShape(28.dp)
            Box(Modifier.fillMaxWidth()
                .windowInsetsPadding(chatDrawingInsets().only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(16.dp), contentAlignment = Alignment.CenterEnd) {
                Row(
                    Modifier.heightIn(min = 52.dp).chatAnchor(anchor, 26.dp)
                        .navigationPillGlass(shape, LocalChatPage.current).clip(shape)
                        .clickable(role = Role.Button) { open = true }
                        .chatAnchorContent(anchor).padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(label, style = ChatType.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                ChatDropdownMenu(anchor, open, { open = false }, visual = { Icon(Icons.Outlined.Add, null) }) {
                    ChatMenuRow(L.teams.screen.newMember) { open = false; onNewMember() }
                    ChatMenuRow(L.teams.multiAgent.newMultiAgent) { open = false; newMulti = true }
                    ChatMenuRow(L.teams.screen.fromATemplate) { open = false; onPlan(null) }
                    if (members.isNotEmpty()) {
                        ChatMenuRow(L.teams.screen.newTeam, Icons.Outlined.Groups) { open = false; newTeam = true }
                        ChatMenuRow(L.teams.screen.newGroupChat) { open = false; newGroup = true }
                        ChatMenuRow(L.teams.screen.newTask) { open = false; newTask = true }
                        ChatMenuRow(L.teams.screen.chatWithAMember) { open = false; pickFor = true }
                    }
                }
            }
        }
    ) { page, bars ->
        when (page) {
            0 -> PeopleByTeam(vm, members, version, onMember, onNewMember, onTeam, bars, notices)
            1 -> ChatsAll(members, version, onOpenChat, onChatRoute, bars, notices)
            2 -> TasksList(null, version, onTask, bars, notices)
            else -> ActivityFeed(version, bars, notices)
        }
    }
    if (newTeam) TeamDialog(existing = null, onDismiss = { newTeam = false }, onCreated = onTeam)
    if (newGroup) GroupDialog(onDismiss = { newGroup = false }, onCreated = onChatRoute)
    if (newMulti) MultiAgentDialog(onDismiss = { newMulti = false }, onCreated = onChatRoute)
    if (newTask) NewTaskDialog(onDismiss = { newTask = false }, onCreated = onTask)
    if (pickFor) MemberPickDialog(members, onDismiss = { pickFor = false }) { m -> pickFor = false; onNewChat(m) }
}

@Composable
fun TeamsTopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChatSymbolButton(MiuixIcons.Symbol.ChevronBackward, L.teams.screen.back, onBack)
        Text(title, style = ChatType.title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

@Composable
fun TopicRow(m: Member, s: TeamSession, showName: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (showName) {
            MemberFace(m, 36.dp)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(if (showName) m.name else topicTitle(s), style = if (showName) ChatType.history else MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(if (showName) topicTitle(s) else null, relativeTime(maxOf(s.lastTurnAt, s.createdAt)),
                    if (s.freshCount > 0) L.teams.screen.startedFreshFreshcount(s.freshCount) else null).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
    if (!showName) HorizontalDivider(Modifier.padding(start = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
}

/** A DM topic's name: the chat's own title from its agent, else when it started. */
fun topicTitle(s: TeamSession): String {
    val conv = runCatching { TeamCore.vm.allConversations.value.firstOrNull { it.id == s.nativeChatId } }.getOrNull()
    return conv?.title?.takeIf { it.isNotBlank() && it != "New Chat" && !it.startsWith("◆") } ?: L.teams.screen.chatFromRelativetime(relativeTime(s.createdAt))
}

fun relativeTime(at: Long): String {
    if (at <= 0) return ""
    val d = System.currentTimeMillis() - at
    return when {
        d < 60_000 -> L.teams.screen.justNow
        d < 3_600_000 -> L.teams.screen.valueMinAgo(d / 60_000)
        d < 86_400_000 -> L.teams.screen.valueHAgo(d / 3_600_000)
        else -> L.teams.screen.valueDAgo(d / 86_400_000)
    }
}

@Composable
fun MemberPickDialog(members: List<Member>, onDismiss: () -> Unit, onPick: (Member) -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(L.teams.screen.cancel) } },
        title = { Text(L.teams.screen.chatWith) },
        text = {
            if (members.isEmpty()) Text(L.teams.screen.createAMemberFirst)
            else LazyColumn {
                items(members, key = { it.id }) { m ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(m) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        MemberFace(m, 36.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(m.name, style = MaterialTheme.typography.titleSmall)
                            if (m.role.isNotBlank()) Text(m.role,
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    )
}
