package ai.antigem.ui.settings

import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.ui.components.FreeModelsPanel
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Arenita: Modelos gratis. FreeLLMAPI + OmniRoute embebidos en la APK (assets/bin/arenita-gateways). */
@Composable
internal fun FreeModelsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var log by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }

    fun run(vararg args: String) {
        if (running) return
        running = true
        log = ""
        scope.launch {
            val result = LocalEnvironmentManager.executeScriptLive(context, "arenita-gateways", args.toList()) { line ->
                log += line + "\n"
            }
            log += if (result.exitCode == 0) "\n✓ Listo.\n" else "\n✗ Terminó con código ${result.exitCode}. Mirá el registro de arriba.\n"
            running = false
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FreeModelsPanel()
        TextButton(onClick = { advanced = !advanced }, modifier = Modifier.fillMaxWidth()) {
            Text(if (advanced) "Ocultar opciones avanzadas" else "Opciones avanzadas (OmniRoute y Arena)")
        }
        if (!advanced) return@Column
        OutlinedButton(onClick = { run("instalar", "omniroute") }, enabled = !running, modifier = Modifier.fillMaxWidth()) {
            Text("Instalar OmniRoute (más pesado)")
        }
        OutlinedButton(onClick = { run("iniciar", "omniroute") }, enabled = !running, modifier = Modifier.fillMaxWidth()) {
            Text("Iniciar OmniRoute")
        }
        OutlinedButton(
            onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("http://127.0.0.1:20128"))) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Abrir panel OmniRoute") }
        Text("Arena", style = MaterialTheme.typography.titleMedium)
        Text("Conectá los modelos de Arena a OpenCode, Claude Code y Codex con tu cuenta. Arena API cobra créditos por uso; revisá tu saldo antes de usar.")
        Button(onClick = { run("arena") }, enabled = !running, modifier = Modifier.fillMaxWidth()) {
            Text("Conectar Arena (automático)")
        }
        OutlinedButton(
            onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://platform.arena.ai"))) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Abrir panel de Arena (cuenta y saldo)") }
        OutlinedButton(onClick = { run("arena-config") }, enabled = !running, modifier = Modifier.fillMaxWidth()) {
            Text("Ver configuración de Arena")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { run("estado") }, enabled = !running, modifier = Modifier.weight(1f)) { Text("Estado") }
            OutlinedButton(onClick = { run("config") }, enabled = !running, modifier = Modifier.weight(1f)) { Text("Configuración") }
        }
        if (running) LinearProgressIndicator(Modifier.fillMaxWidth())
        Card(Modifier.fillMaxWidth()) {
            Text(
                log.ifBlank { "…" },
                Modifier.padding(12.dp),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Text(
            "En la terminal también funciona: bash ~/arenita-gateways.sh estado",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
