package ai.antigem.data.agent.alphacode

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AlphaCodeState(
    val installed: Boolean = false,
    val version: String = "",
    val binary: String = "",
    val pinnedVersion: String = "",
    val platform: String = "",
    val customBin: Boolean = false,
    val disabled: Boolean = false,
    val error: String? = null,
    val job: AlphaCodeJobDto? = null
) {
    /** True while an install/update/remove job is running on the bridge. */
    val busy: Boolean get() = job?.running == true
}

/** Owns AlphaCode's install/status on the bridge and resolves the command to run in the embedded terminal. */
class AlphaCodeManager(
    private val scope: CoroutineScope,
    private val client: AlphaCodeBridgeClient = AlphaCodeBridgeClient()
) {
    private val _state = MutableStateFlow(AlphaCodeState())
    val state: StateFlow<AlphaCodeState> = _state.asStateFlow()

    private var pollJob: Job? = null

    fun refresh() {
        scope.launch {
            client.status().onSuccess { dto ->
                _state.value = AlphaCodeState(
                    installed = dto.installed,
                    version = dto.version,
                    binary = dto.binary,
                    pinnedVersion = dto.pinned_version,
                    platform = dto.platform,
                    customBin = dto.custom_bin,
                    disabled = dto.disabled,
                    error = dto.error,
                    job = dto.job
                )
                if (dto.job?.running == true) pollJob()
            }.onFailure { e ->
                _state.value = _state.value.copy(error = e.message?.take(200))
            }
        }
    }

    /** Starts an install / update / remove on the bridge and follows its log until it finishes. */
    fun startCliJob(kind: String) {
        scope.launch {
            client.cliJob(kind).onSuccess { job ->
                if (job != null) _state.value = _state.value.copy(job = job, error = null)
                pollJob()
            }.onFailure { e ->
                _state.value = _state.value.copy(error = e.message?.take(200))
            }
        }
    }

    private fun pollJob() {
        if (pollJob?.isActive == true) return
        pollJob = scope.launch {
            while (true) {
                delay(1000)
                val job = client.cliJob("job").getOrNull()
                _state.value = _state.value.copy(job = job)
                if (job?.running != true) {
                    refresh()
                    break
                }
            }
        }
    }

    /** The shell command that starts AlphaCode in the terminal, or null when it is not installed yet. */
    suspend fun launchCommand(): Result<String> = client.launch().map { dto ->
        val bin = dto.command.trim()
        if (bin.isEmpty()) error(dto.error ?: "AlphaCode binary not found")
        // single-quote the path so spaces in a home directory are safe
        "'" + bin.replace("'", "'\\''") + "'"
    }
}
