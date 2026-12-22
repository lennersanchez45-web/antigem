package ai.antigem.ui.components

import ai.antigem.data.agent.opencode.OpenCodeBridgeClient
import ai.antigem.data.agent.opencode.OpenCodeCustomModel
import ai.antigem.data.agent.opencode.OpenCodeCustomProvider
import ai.antigem.data.local.FreeGateway
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.ui.teams.TeamsOverlayState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val PROVIDER_NAME = "Modelos gratis (FreeLLMAPI)"
private const val PLAN_PROMPT =
    "Actúa como orquestador. Propón cómo repartir esta tarea entre 2 o 3 agentes (quién hace qué, sin tocar " +
        "los mismos archivos) y espera mi confirmación antes de empezar. Tarea: "

/** Arenita: botón junto a la caja del chat con los proveedores y el equipo de agentes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProvidersButton(size: Dp, onSuggestPlan: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    IconButton({ open = true }, Modifier.size(size)) {
        Icon(Icons.Outlined.Hub, "Proveedores y equipo", Modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (!open) return
    ModalBottomSheet(onDismissRequest = { open = false }) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FreeModelsPanel()
            Section("Equipo de agentes") {
                Button(
                    { open = false; TeamsOverlayState.showNewMulti.value = true }, Modifier.fillMaxWidth()
                ) { Text("Crear equipo de 2 a 4 agentes") }
                OutlinedButton({ onSuggestPlan(PLAN_PROMPT); open = false }, Modifier.fillMaxWidth()) {
                    Text("Sugerir reparto de tareas")
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

/** Encender, poner claves y conectar al chat. Se usa en el chat y en Ajustes. */
@Composable
internal fun FreeModelsPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var token by remember { mutableStateOf<String?>(null) }
    var providers by remember { mutableStateOf(emptyList<FreeGateway.Provider>()) }
    var keys by remember { mutableStateOf(emptyList<FreeGateway.Key>()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var details by remember { mutableStateOf("") }
    var showDetails by remember { mutableStateOf(false) }
    var needsLogin by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<String?>(null) }
    var newKey by remember { mutableStateOf("") }

    fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "✗ ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    suspend fun reload(session: String) {
        providers = FreeGateway.providers(session)
        keys = FreeGateway.keys(session)
    }

    suspend fun enter(mail: String? = null, pass: String? = null) {
        val session = try {
            FreeGateway.signIn(context, mail, pass)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            needsLogin = true
            throw e
        }
        needsLogin = false
        token = session
        reload(session)
    }

    suspend fun connectChat(session: String) {
        val client = OpenCodeBridgeClient()
        val apiKey = FreeGateway.unifiedKey(session)
        // Actualiza el mismo proveedor en vez de crear uno nuevo cada vez.
        val old = client.customProviders().getOrThrow().firstOrNull { it.name == PROVIDER_NAME }
        client.saveCustomProvider(
            OpenCodeCustomProvider(
                id = old?.id.orEmpty(), name = PROVIDER_NAME, kind = "openai", base_url = "${FreeGateway.BASE}/v1",
                api_key = apiKey, models = listOf(OpenCodeCustomModel(id = "auto", name = "Automático"))
            )
        ).getOrThrow()
    }

    fun save(provider: FreeGateway.Provider) = work {
        val session = token ?: return@work
        FreeGateway.addKey(session, provider.id, newKey.trim())
        newKey = ""
        selected = null
        search = ""
        reload(session)
        message = try {
            connectChat(session)
            "✓ ${provider.name} guardado. En el chat elige OpenCode y el modelo «Automático»."
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "✓ ${provider.name} guardado, pero no se pudo conectar con OpenCode: ${e.message}"
        }
    }

    fun turnOn() = work {
        message = "Encendiendo… la primera vez tarda varios minutos."
        details = ""
        val result = LocalEnvironmentManager.executeScriptLive(context, "arenita-gateways", listOf("activar")) { line ->
            details = (details + line + "\n").takeLast(4000)
        }
        running = FreeGateway.isRunning()
        if (result.exitCode != 0 || !running) error("No se pudo encender. Toca «Ver detalles» y mándame una captura.")
        message = ""
        enter()
    }

    LaunchedEffect(Unit) {
        running = FreeGateway.isRunning()
        if (running) work { enter() }
    }

    Section(if (running) "Modelos gratis · encendido" else "Modelos gratis · apagado") {
        if (!running) {
            Button({ turnOn() }, Modifier.fillMaxWidth(), enabled = !busy) { Text("Encender") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodyMedium)
        if (details.isNotBlank()) {
            TextButton({ showDetails = !showDetails }) { Text(if (showDetails) "Ocultar detalles" else "Ver detalles") }
            if (showDetails) Text(details.takeLast(1500), style = MaterialTheme.typography.bodySmall)
        }
        if (needsLogin) {
            Text("Ya existe una cuenta en FreeLLMAPI. Entra con tu correo y contraseña.")
            OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("Correo") }, singleLine = true)
            OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Contraseña") },
                singleLine = true, visualTransformation = PasswordVisualTransformation())
            Button({ work { enter(email.trim(), password); message = "" } }, Modifier.fillMaxWidth(), enabled = !busy) {
                Text("Entrar")
            }
        }
    }

    if (token == null) return

    Section("Mis proveedores") {
        OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text("Buscar proveedor") }, singleLine = true)
        val shown = providers
            .filter { search.isBlank() || it.name.contains(search.trim(), ignoreCase = true) }
            .sortedByDescending { it.keys > 0 }
        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
            shown.forEach { provider ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .clickable { selected = provider.id.takeIf { it != selected }; newKey = "" },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(provider.name, Modifier.weight(1f))
                    if (provider.keys > 0) Icon(Icons.Outlined.CheckCircle, "Activo", tint = MaterialTheme.colorScheme.primary)
                }
                if (selected == provider.id) {
                    keys.filter { it.platform == provider.id }.forEach { key ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(key.masked, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            IconButton({
                                work { token?.let { FreeGateway.deleteKey(it, key.id); reload(it) } }
                            }) { Icon(Icons.Outlined.Delete, "Borrar clave") }
                        }
                    }
                    OutlinedTextField(newKey, { newKey = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(if (provider.keyless) "Clave (opcional)" else "Pega tu clave") },
                        visualTransformation = PasswordVisualTransformation())
                    Button({ save(provider) }, Modifier.fillMaxWidth(), enabled = !busy && (provider.keyless || newKey.isNotBlank())) {
                        Text("Guardar")
                    }
                }
            }
        }
        Text("Puedes poner varias claves. Si una se queda sin cuota, pasa a la siguiente y la conversación sigue.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
