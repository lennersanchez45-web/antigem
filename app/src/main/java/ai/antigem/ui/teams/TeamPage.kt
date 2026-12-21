package ai.antigem.ui.teams

import ai.antigem.ui.components.ChatMenuDivider
import ai.antigem.ui.components.ChatMenuRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.runtime.key

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.antigem.data.teams.ChatKind
import ai.antigem.data.teams.Member
import ai.antigem.data.teams.TeamCore
import ai.antigem.data.teams.chats.ChatEngine
import ai.antigem.data.teams.health.MemberHealth
import ai.antigem.ui.chat.ChatViewModel
import ai.antigem.ui.components.PetPreview
import ai.antigem.ui.components.pet.PetKind
import ai.antigem.ui.components.pet.PetLook
import ai.antigem.i18n.L
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import ai.antigem.ui.components.mergedIntoRow

/** Keep the office in each scrollable tab so it can move clear of the editor. */
@Composable
fun TeamPage(vm: ChatViewModel, teamId: String, isVisible: Boolean, onBack: () -> Unit, onMember: (String) -> Unit, onTask: (String) -> Unit) {
    val teams by TeamCore.teams.collectAsState()
    val version by TeamCore.version.collectAsState()
    val team = teams.firstOrNull { it.id == teamId }
    if (team == null) {
        val active = ai.antigem.ui.navigation.LocalBranchActive.current
        LaunchedEffect(active) {
            if (active) {
                ai.antigem.ui.components.AppToastHelper.showToast(L.teams.screen.targetUnavailable)
                onBack()
            }
        }
        return
    }
    val members = remember(team, version) { team.members.mapNotNull { TeamCore.member(it) } }
    val chatId = remember(team.id, version) { TeamCore.chats().firstOrNull { it.kind == ChatKind.TEAM && it.teamId == team.id }?.id }
    var tab by rememberSaveable { mutableStateOf(0) }
    val pager = rememberPagerState(initialPage = tab) { 4 }
    LaunchedEffect(pager.currentPage) { tab = pager.currentPage }
    var expanded by remember(chatId) { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    if (exporting) ExportDialog(listOf(team.id), team.name) { exporting = false }
    var edit by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    TeamsPager(
        pager, listOf(L.teams.team.chat, L.teams.team.board, L.teams.team.people, L.teams.team.notes),
        team.name, onBack, L.teams.team.more,
        chatFirst = true, expanded = expanded,
        actions = { close ->
            ChatMenuRow(L.teams.team.editTeam, Icons.Outlined.Edit) { close(); edit = true }
            ChatMenuRow(if (team.paused) L.teams.team.resumeTeam else L.teams.team.pauseTeam) {
                close()
                TeamCore.setTeamPaused(team.id, !team.paused)
            }
            ChatMenuRow(L.teams.team.exportTeam) { close(); exporting = true }
            ChatMenuDivider()
            ChatMenuRow(L.teams.team.deleteTeam, Icons.Outlined.DeleteOutline, danger = true) {
                close()
                confirmDelete = true
            }
        }
    ) { page, bars ->
        val active = isVisible && pager.currentPage == page
        val office: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                OfficeStrip(vm, members, team.lead, chatId, active, onMember)
                if (team.purpose.isNotBlank()) Text(team.purpose, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
        when (page) {
            0 -> if (chatId != null) key(chatId) {
                TeamChatContent(
                    chatId, active, vm, expanded, onExpandedChange = { expanded = it },
                    header = { Spacer(Modifier.height(bars.calculateTopPadding())) }, introduction = office
                )
            } else Box(Modifier.fillMaxSize().padding(bars)) { office() }
            1 -> TasksList(team.id, version, onTask, bars, office)
            2 -> TeamsList(bars, office) {
                itemsIndexed(members, key = { _, member -> member.id }) { index, member ->
                    TeamsRow(index == 0, index == members.lastIndex) {
                        PersonRow(vm, member, version, L.teams.homeLists.lead.takeIf { member.id == team.lead }) {
                            onMember(member.id)
                        }
                    }
                }
            }
            else -> TeamNotes(team.id, version, bars, office)
        }
    }
    if (edit) TeamDialog(existing = team, onDismiss = { edit = false })
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(L.teams.team.deleteName(team.name)) },
        text = { Text(L.teams.team.theTeamItsChatAndIts) },
        confirmButton = { TextButton(onClick = { confirmDelete = false; TeamCore.deleteTeam(team.id); onBack() }) { Text(L.teams.team.delete) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(L.teams.team.cancel) } }
    )
}

/**
 * The office strip (docs/teams/07-pets.md § 3): the members' pets in a row. A member at work moves (its pet plays,
 * only while the page is visible); the others hold still. Its state line sits under it; tap → its page.
 */
@Composable
private fun OfficeStrip(vm: ChatViewModel, members: List<Member>, lead: String?, chatId: String?, isVisible: Boolean, onMember: (String) -> Unit) {
    val version by TeamCore.version.collectAsState()
    val speaking by ChatEngine.speaking.collectAsState()
    LazyRow(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
        items(members, key = { it.id }) { m ->
            val working = remember(m.id, version) { TeamCore.isWorking(m.id) } || (chatId != null && speaking[chatId]?.contains(m.id) == true)
            val h = remember(m, version) { MemberHealth.check(vm, m) }
            Column(Modifier.width(72.dp).clickable { onMember(m.id) }, horizontalAlignment = Alignment.CenterHorizontally) {
                if (working && isVisible && m.look.kind == "pet") {
                    val kind = runCatching { PetKind.valueOf(m.look.pet) }.getOrDefault(PetKind.ARENITA)
                    PetPreview(kind = kind, look = PetLook(palette = m.look.colorSet), modifier = Modifier.size(52.dp), zoom = 1.2f,
                        interactive = false, showBubble = false, haptics = false, live = true)
                } else MemberFace(m, 52.dp, faceStateOf(m.id, m.paused, working, h.ok))
                Text(m.name + if (m.id == lead) " ★" else "", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                Text(
                    when {
                        m.paused -> L.teams.homeLists.paused
                        working -> "working"
                        !h.ok -> L.teams.team.cantWork
                        else -> L.teams.member.ready
                    },
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TeamNotes(teamId: String, version: Long, bars: PaddingValues, office: @Composable () -> Unit) {
    var text by remember(teamId, version) { mutableStateOf(TeamCore.files.readTeamNotes(teamId)) }
    var dirty by remember(teamId) { mutableStateOf(false) }
    val needs by ai.antigem.data.teams.safety.TeamNeeds.items.collectAsState()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bars).padding(16.dp)) {
        office()
        // the lead's rule suggestions for this team (Accept puts them in the notes, docs/teams/05-growth.md)
        needs.filter { it.kind == "rule" && it.itemId == teamId }.forEach { NeedRow(it) }
        Text(L.teams.team.teamNotesHowThisTeamWorks,
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = text, onValueChange = { text = it; dirty = true }, minLines = 6, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(L.teams.team.forExampleEveryApiChangeGets) })
        if (dirty) TextButton(onClick = { TeamCore.writeTeamNotes(teamId, text.trim() + "\n"); dirty = false }) { Text(L.teams.team.save) }
    }
}

/** New team / edit team: name, purpose, lead, members. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TeamDialog(existing: ai.antigem.data.teams.Team?, onDismiss: () -> Unit, onCreated: (String) -> Unit = {}) {
    val members by TeamCore.members.collectAsState()
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var purpose by remember { mutableStateOf(existing?.purpose.orEmpty()) }
    var picked by remember { mutableStateOf(existing?.members?.toSet() ?: emptySet()) }
    var lead by remember { mutableStateOf(existing?.lead) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) L.teams.team.newTeam else L.teams.team.editTeam) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(L.teams.team.name) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = purpose, onValueChange = { purpose = it }, label = { Text(L.teams.team.whatThisTeamDoes) }, modifier = Modifier.fillMaxWidth())
                Text(L.teams.team.members, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                members.forEach { m ->
                    // TalkBack: one item (name, checked, checkbox); touch is as before
                    Row(Modifier.fillMaxWidth().toggleable(value = m.id in picked, role = Role.Checkbox) { picked = if (m.id in picked) picked - m.id else picked + m.id }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = m.id in picked, onCheckedChange = { picked = if (it) picked + m.id else picked - m.id }, modifier = Modifier.mergedIntoRow())
                        MemberFace(m, 26.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(m.name)
                    }
                }
                if (picked.isNotEmpty()) {
                    Text(L.teams.team.leadAnswersTheTeamChatSplits, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        members.filter { it.id in picked }.forEach { m -> FilterChip(selected = lead == m.id, onClick = { lead = m.id }, label = { Text(m.name) }) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val leadId = lead?.takeIf { it in picked } ?: picked.firstOrNull()
                if (existing == null) TeamCore.createTeam(name, purpose, leadId, picked.toList()).onSuccess { onDismiss(); onCreated(it.id) }.onFailure { error = it.message }
                else TeamCore.updateTeam(existing.copy(name = name.trim(), purpose = purpose.trim(), lead = leadId, members = picked.toList()))
                    .onSuccess { onDismiss() }.onFailure { error = it.message }
            }) { Text(if (existing == null) L.teams.team.create else L.teams.team.save) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L.teams.team.cancel) } }
    )
}

/** New group chat: who is in it and who hosts it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GroupDialog(onDismiss: () -> Unit, onCreated: (String) -> Unit) {
    val members by TeamCore.members.collectAsState()
    var title by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(emptySet<String>()) }
    var host by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L.teams.team.newGroup) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(L.teams.team.nameOptional) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                members.forEach { m ->
                    // TalkBack: one item (name, checked, checkbox); touch is as before
                    Row(Modifier.fillMaxWidth().toggleable(value = m.id in picked, role = Role.Checkbox) { picked = if (m.id in picked) picked - m.id else picked + m.id }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = m.id in picked, onCheckedChange = { picked = if (it) picked + m.id else picked - m.id }, modifier = Modifier.mergedIntoRow())
                        MemberFace(m, 26.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(m.name)
                    }
                }
                if (picked.size > 1) {
                    Text(L.teams.team.hostAnswersWhenNobodyIsNamed, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        members.filter { it.id in picked }.forEach { m -> FilterChip(selected = host == m.id, onClick = { host = m.id }, label = { Text(m.name) }) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                TeamCore.createGroup(title, members.filter { it.id in picked }.map { it.id }, host).onSuccess { onDismiss(); onCreated(it.id) }.onFailure { error = it.message }
            }) { Text(L.teams.team.create) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L.teams.team.cancel) } }
    )
}
