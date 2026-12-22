package ai.antigem.ui.components

import ai.antigem.data.agent.opencode.OpenCodeBridgeClient
import ai.antigem.data.agent.opencode.OpenCodeCustomModel
import ai.antigem.data.agent.opencode.OpenCodeCustomProvider
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.ui.teams.TeamsOverlayState
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private const val GATEWAY = "http://127.0.0.1:3001"
private const val PROVIDER_NAME = "Modelos gratis (FreeLLMAPI)"
private const val PLAN_PROMPT =
    "Actúa como orquestador. Propón cómo repartir esta tarea entre 2 o 3 agentes (quién hace qué, sin tocar " +
        "los mismos archivos) y espera mi confirmación antes de empezar. Tarea: "

/** Arenita: botón junto a la caja del chat con los proveedores y el equipo de agentes. */
@Composable
internal fun ProvidersButton(size: Dp, onSuggestPlan: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    IconButton({ open = true }, Modifier.size(size)) {
        Icon(Icons.Outlined.Hub, "Proveedores y equipo", Modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open) ProvidersSheet(onDismiss = { open = false }, onSuggestPlan = onSuggestPlan)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProvidersSheet(onDismiss: () -> Unit, onSuggestPlan: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun activate() {
        busy = true
        status = "Preparando… la primera vez tarda varios minutos. No cierres este panel."
        scope.launch {
            val result = LocalEnvironmentManager.executeScriptLive(context, "arenita-gateways", listOf("activar")) { line ->
                if (line.isNotBlank()) status = line
            }
            status = if (result.exitCode == 0) "✓ Modelos gratis encendidos." else "✗ Falló. Último mensaje: $status"
            busy = false
        }
    }

    fun connect() {
        busy = true
        scope.launch {
            val client = OpenCodeBridgeClient()
            val result = client.customProviders().mapCatching { list ->
                // Actualiza el mismo proveedor en vez de crear uno nuevo cada vez.
                val old = list.firstOrNull { it.name == PROVIDER_NAME }
                client.saveCustomProvider(
                    OpenCodeCustomProvider(
                        id = old?.id.orEmpty(), name = PROVIDER_NAME, kind = "openai", base_url = "$GATEWAY/v1",
                        api_key = key.trim(), models = listOf(OpenCodeCustomModel(id = "auto", name = "Automático"))
                    )
                ).getOrThrow()
            }
            status = result.fold(
                { key = ""; "✓ Listo. Elige OpenCode y el modelo «Automático»." },
                { "✗ No se pudo conectar: ${it.message}" }
            )
            busy = false
        }
    }

    fun openPanel() = context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GATEWAY)))

    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() }) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Modelos gratis", style = MaterialTheme.typography.titleMedium)
            Button({ activate() }, Modifier.fillMaxWidth(), enabled = !busy) { Text("1. Encender") }
            OutlinedButton({ openPanel() }, Modifier.fillMaxWidth()) { Text("2. Poner mis claves de proveedores") }
            OutlinedTextField(
                value = key, onValueChange = { key = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text("3. Clave unificada (freellmapi-…)") }, visualTransformation = PasswordVisualTransformation()
            )
            Button({ connect() }, Modifier.fillMaxWidth(), enabled = !busy && key.isNotBlank()) { Text("Conectar al chat") }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
            Text("Si un proveedor se queda sin cuota, pasa solo al siguiente y la conversación sigue.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            HorizontalDivider()
            Text("Equipo de agentes", style = MaterialTheme.typography.titleMedium)
            OutlinedButton(
                { onDismiss(); TeamsOverlayState.showNewMulti.value = true },
                Modifier.fillMaxWidth(), enabled = !busy
            ) { Text("Crear equipo de 2 a 4 agentes") }
            OutlinedButton({ onSuggestPlan(PLAN_PROMPT); onDismiss() }, Modifier.fillMaxWidth(), enabled = !busy) {
                Text("Sugerir reparto de tareas")
            }
        }
    }
}
