package ai.antigem.ui.teams

import ai.antigem.data.local.StoragePaths
import ai.antigem.data.teams.Access
import ai.antigem.data.teams.TeamCore
import ai.antigem.data.teams.health.MemberHealth
import ai.antigem.domain.model.AgentKind
import ai.antigem.i18n.L
import ai.antigem.ui.components.mergedIntoRow
import ai.antigem.ui.components.rememberFilePickerLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Maximum agents working at once in one multi-agent chat. */
private const val MAX_AGENTS = 4

private data class AgentSlot(val agent: AgentKind, val model: String = "", val effort: String = "")

/**
 * New multi-agent chat: 2–4 agents work at the same time on one shared project folder, answering together instead of
 * taking turns. Existing members can be picked (including two members with the same agent and different models) and new
 * agent/model pairs can be added on the fly.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MultiAgentDialog(onDismiss: () -> Unit, onCreated: (String) -> Unit) {
    val members by TeamCore.members.collectAsState()
    val enabled by TeamCore.vm.enabledAgents.collectAsState()
    val agents = remember(enabled) { AgentKind.entries.filter { it != AgentKind.LOCAL && it in enabled } }
    var title by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(emptySet<String>()) }
    var slots by remember { mutableStateOf(emptyList<AgentSlot>()) }
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberFilePickerLauncher(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) StoragePaths.treeUriToPath(uri)?.let { folder = it }
    }
    fun updateSlot(index: Int, change: (AgentSlot) -> AgentSlot) {
        slots = slots.mapIndexed { i, s -> if (i == index) change(s) else s }
    }
    val total = picked.size + slots.size
    val isGit = remember(folder.trim()) { folder.trim().isNotEmpty() && StoragePaths.isGitRepo(folder.trim()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L.teams.multiAgent.newMultiAgent) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Text(L.teams.multiAgent.explanation, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) {
                    Text(L.teams.multiAgent.parallelWarning, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(10.dp))
                }
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(L.teams.team.nameOptional) },
                    singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                OutlinedTextField(value = folder, onValueChange = { folder = it }, label = { Text(L.teams.multiAgent.sharedProjectFolder) },
                    singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { picker.launch(null) }) {
                        Icon(Icons.Outlined.FolderOpen, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L.teams.multiAgent.chooseFolder)
                    }
                    if (folder.isNotBlank()) TextButton(onClick = { folder = "" }) { Text(L.teams.multiAgent.clearFolder) }
                }
                if (folder.isNotBlank()) {
                    Text(
                        if (isGit) "🔀 " + L.teams.multiAgent.gitReminder else "⚠ " + L.teams.multiAgent.notGitReminder,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isGit) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                    )
                }
                if (members.isNotEmpty()) {
                    Text(L.teams.multiAgent.existingMembers, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 8.dp))
                    members.forEach { m ->
                        val checked = m.id in picked
                        val canPick = checked || total < MAX_AGENTS
                        Row(Modifier.fillMaxWidth().toggleable(value = checked, enabled = canPick, role = Role.Checkbox) {
                            picked = if (checked) picked - m.id else picked + m.id
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = checked, onCheckedChange = { on ->
                                picked = if (on) picked + m.id else picked - m.id
                            }, enabled = canPick, modifier = Modifier.mergedIntoRow())
                            MemberFace(m, 26.dp)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(m.name)
                                Text(
                                    listOf(MemberHealth.agentName(m.agentKind),
                                        m.talk.model.substringAfterLast('/').ifBlank { L.teams.memberEditor.agentsDefault }).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                Text(L.teams.multiAgent.addAgents, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 10.dp))
                slots.forEachIndexed { index, slot ->
                    Surface(
                        shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    ) {
                        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(L.teams.multiAgent.agentNumber(index + 1), fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f))
                                TextButton(onClick = { slots = slots.filterIndexed { i, _ -> i != index } }) {
                                    Text(L.teams.multiAgent.remove)
                                }
                            }
                            if (agents.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    agents.forEach { a ->
                                        FilterChip(selected = slot.agent == a, onClick = {
                                            updateSlot(index) { it.copy(agent = a, model = "", effort = "") }
                                        }, label = { Text(MemberHealth.agentName(a)) })
                                    }
                                }
                            }
                            ModelPicker(
                                TeamCore.vm, slot.agent, L.teams.multiAgent.model, slot.model, slot.effort,
                                { model -> updateSlot(index) { it.copy(model = model, effort = "") } },
                                { effort -> updateSlot(index) { it.copy(effort = effort) } }
                            )
                        }
                    }
                }
                if (total < MAX_AGENTS) {
                    TextButton(
                        onClick = {
                            val a = agents.firstOrNull() ?: AgentKind.CLAUDE
                            slots = slots + AgentSlot(a)
                        },
                        enabled = agents.isNotEmpty()
                    ) {
                        Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L.teams.multiAgent.addAgent)
                    }
                }
                Text(L.teams.multiAgent.needAtLeastTwo, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(enabled = total >= 2, onClick = {
                if (total < 2) {
                    error = L.teams.multiAgent.needAtLeastTwo
                    return@TextButton
                }
                val names = HashSet<String>()
                val ids = ArrayList<String>()
                members.filter { it.id in picked }.forEach { ids += it.id }
                var failure: String? = null
                for (slot in slots) {
                    val base = TeamCore.cleanName(MemberHealth.agentName(slot.agent)).ifEmpty { "Agent" }
                    var name = base
                    var n = 2
                    while (members.any { it.name.equals(name, true) } || names.any { it.equals(name, true) }) {
                        name = base + n
                        n++
                    }
                    val made = TeamCore.createMember(TeamCore.NewMember(
                        name = name, agent = slot.agent, model = slot.model, effort = slot.effort, access = Access.EDIT
                    )).getOrElse { failure = it.message; null } ?: break
                    names += made.name
                    ids += made.id
                }
                if (failure != null) {
                    error = failure
                    return@TextButton
                }
                TeamCore.createGroup(title, ids, hostId = ids.firstOrNull(), parallel = true, folder = folder)
                    .onSuccess { onDismiss(); onCreated(it.id) }
                    .onFailure { error = it.message }
            }) { Text(L.teams.team.create) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L.teams.team.cancel) } }
    )
}

/** Shared project folder of a chat: typed or picked from the phone's storage. */
@Composable
fun ProjectFolderDialog(current: String?, onDismiss: () -> Unit, onSave: (String?) -> Unit) {
    var folder by remember { mutableStateOf(current.orEmpty()) }
    val isGit = remember(folder.trim()) { folder.trim().isNotEmpty() && StoragePaths.isGitRepo(folder.trim()) }
    val picker = rememberFilePickerLauncher(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) StoragePaths.treeUriToPath(uri)?.let { folder = it }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L.teams.multiAgent.projectFolder) },
        text = {
            Column {
                Text(L.teams.multiAgent.folderExplanation, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(value = folder, onValueChange = { folder = it }, label = { Text(L.teams.multiAgent.sharedProjectFolder) },
                    singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { picker.launch(null) }) {
                        Icon(Icons.Outlined.FolderOpen, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L.teams.multiAgent.chooseFolder)
                    }
                    if (folder.isNotBlank()) TextButton(onClick = { folder = "" }) { Text(L.teams.multiAgent.clearFolder) }
                }
                if (folder.isNotBlank()) {
                    Text(
                        if (isGit) "🔀 " + L.teams.multiAgent.gitReminder else "⚠ " + L.teams.multiAgent.notGitReminder,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isGit) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(folder.trim().ifBlank { null }) }) { Text(L.teams.team.save) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L.teams.team.cancel) } }
    )
}
