package ai.antigem.data.agent.alphacode

import ai.antigem.data.agent.opencode.bool
import ai.antigem.data.agent.opencode.obj
import ai.antigem.data.agent.opencode.str
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.AgyBridgeService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

val AlphaCodeJson = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

@Serializable
data class AlphaCodeJobDto(
    val kind: String = "",
    val running: Boolean = false,
    val exit_code: Int? = null,
    val log: String = ""
)

@Serializable
data class AlphaCodeStatusDto(
    val success: Boolean = false,
    val disabled: Boolean = false,
    val installed: Boolean = false,
    val version: String = "",
    val binary: String = "",
    val pinned_version: String = "",
    val platform: String = "",
    val custom_bin: Boolean = false,
    val error: String? = null,
    val job: AlphaCodeJobDto? = null
)

@Serializable
data class AlphaCodeLaunchDto(
    val success: Boolean = false,
    val command: String = "",
    val version: String = "",
    val not_installed: Boolean = false,
    val error: String? = null,
    val disabled: Boolean = false
)

/** Talks to the bridge's `/api/alphacode` endpoints (install/status/launch). */
class AlphaCodeBridgeClient(private val bridge: AgyBridgeService = AgyBridgeService.instance) {
    private val jsonType = "application/json".toMediaType()
    private val client by lazy { bridge.client.newBuilder().readTimeout(120, TimeUnit.SECONDS).build() }

    private fun url(path: String) = AuthPreferences.currentBridgeHttpUrl.trimEnd('/') + "/api/alphacode" + path

    private suspend fun execute(request: Request): String = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error(text.trim().take(200).ifBlank { "HTTP ${resp.code}" })
            text
        }
    }

    private fun get(path: String) = Request.Builder().url(url(path)).get().build()
    private fun post(path: String) = Request.Builder().url(url(path))
        .post(AlphaCodeJson.encodeToJsonElement(JsonObject(emptyMap())).toString().toRequestBody(jsonType)).build()

    private fun parse(text: String): JsonObject = AlphaCodeJson.parseToJsonElement(text).obj()
        ?: error("bad answer from the server")

    suspend fun status(): Result<AlphaCodeStatusDto> = runCatching {
        val o = parse(execute(get("/status")))
        if (o.bool("success") != true) error(o.str("error") ?: "AlphaCode status failed")
        AlphaCodeJson.decodeFromJsonElement(AlphaCodeStatusDto.serializer(), o as JsonElement)
    }

    suspend fun cliJob(kind: String): Result<AlphaCodeJobDto?> = runCatching {
        val path = if (kind == "job") "/cli/job" else "/cli/$kind"
        val o = parse(execute(post(path)))
        if (o.bool("success") != true) error(o.str("error") ?: "AlphaCode $kind failed")
        o["job"]?.let { AlphaCodeJson.decodeFromJsonElement(AlphaCodeJobDto.serializer(), it) }
    }

    suspend fun launch(): Result<AlphaCodeLaunchDto> = runCatching {
        val o = parse(execute(post("/launch")))
        if (o.bool("success") != true && o.bool("not_installed") != true) error(o.str("error") ?: "AlphaCode launch failed")
        AlphaCodeJson.decodeFromJsonElement(AlphaCodeLaunchDto.serializer(), o as JsonElement)
    }
}
