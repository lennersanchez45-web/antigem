package ai.antigem.data.local

import android.content.Context
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** Arenita: habla con el FreeLLMAPI que corre en el teléfono, para no tener que abrir su página. */
object FreeGateway {
    const val BASE = "http://127.0.0.1:3001"

    data class Provider(val id: String, val name: String, val keyless: Boolean, val keys: Int)
    data class Key(val id: Int, val platform: String, val masked: String)

    private val http = OkHttpClient()
    private val json = "application/json".toMediaType()

    private fun prefs(context: Context) = context.getSharedPreferences("arenita_gateway", Context.MODE_PRIVATE)

    private suspend fun call(path: String, token: String? = null, body: JSONObject? = null, delete: Boolean = false): String =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(BASE + path).apply {
                if (token != null) header("Authorization", "Bearer $token")
                if (body != null) post(body.toString().toRequestBody(json))
                if (delete) delete()
            }.build()
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val message = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrNull()
                    error(message ?: "Error ${response.code}")
                }
                text
            }
        }

    suspend fun isRunning(): Boolean = runCatching { call("/api/ping") }.isSuccess

    /**
     * Entra a la cuenta local. La primera vez la crea sola; si ya habías creado una en la
     * página de FreeLLMAPI, pasa tu correo y contraseña.
     */
    suspend fun signIn(context: Context, email: String? = null, password: String? = null): String {
        val saved = prefs(context)
        val mail = email ?: saved.getString("email", null) ?: "telefono@arenita.app"
        val pass = password ?: saved.getString("password", null) ?: UUID.randomUUID().toString()
        val isNew = JSONObject(call("/api/auth/status")).getBoolean("needsSetup")
        val body = JSONObject().put("email", mail).put("password", pass)
        val token = JSONObject(call(if (isNew) "/api/auth/setup" else "/api/auth/login", body = body)).getString("token")
        saved.edit().putString("email", mail).putString("password", pass).apply()
        return token
    }

    suspend fun providers(token: String): List<Provider> {
        val list = JSONObject(call("/api/keys/providers", token)).getJSONArray("providers")
        return (0 until list.length()).map(list::getJSONObject)
            .filter { it.optString("kind") == "chat" }
            .map { Provider(it.getString("platform"), it.getString("name"), it.optBoolean("keyless"), it.optInt("keyCount")) }
    }

    suspend fun keys(token: String): List<Key> {
        val list = JSONArray(call("/api/keys", token))
        return (0 until list.length()).map(list::getJSONObject)
            .map { Key(it.getInt("id"), it.getString("platform"), it.optString("maskedKey")) }
    }

    suspend fun addKey(token: String, platform: String, key: String) {
        call("/api/keys", token, JSONObject().put("platform", platform).put("key", key))
    }

    suspend fun deleteKey(token: String, id: Int) {
        call("/api/keys/$id", token, delete = true)
    }

    suspend fun unifiedKey(token: String): String =
        JSONObject(call("/api/settings/api-key", token)).getString("apiKey")
}
