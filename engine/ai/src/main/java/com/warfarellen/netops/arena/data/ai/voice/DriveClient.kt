package com.warfarellen.netops.arena.data.ai.voice

import com.warfarellen.netops.arena.data.ai.LlmHttp
import com.warfarellen.netops.arena.engine.ai.R
import com.warfarellen.netops.arena.model.AppText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

enum class DriveErrorKind {
    /** The sign-in was withdrawn or has run out. */
    SIGNED_OUT,
    /** The ID or the secret of the client is wrong. */
    BAD_CLIENT,
    DENIED,
    /** The person did not enter the code in time. */
    EXPIRED,
    /** The Drive API is not switched on in the project of the client. */
    API_OFF,
    FULL, NO_NETWORK, OTHER
}

class DriveException(val kind: DriveErrorKind, message: String = "", cause: Throwable? = null) : Exception(message, cause)

/** What the person has to do: open [url] in any browser and enter [code]. */
data class DriveCode(val deviceCode: String, val code: String, val url: String, val intervalSec: Int, val expiresInSec: Int)

/** A recording in the app's folder on Drive. [note] is what the app wrote about it. */
data class DriveFile(val id: String, val key: String, val note: String, val size: Long)

data class DriveSpace(val used: Long, /** null: unlimited. */ val limit: Long?)

/**
 * Keeps recordings in one folder of the player's Google Drive. The sign-in is the one for devices without a browser: it
 * needs neither the services of Google on the phone nor the signature of the app. The app sees only the files it has made.
 */
class DriveClient internal constructor(private val http: LlmHttp, private val now: () -> Long = System::currentTimeMillis) {
    constructor() : this(LlmHttp())

    /** For tests: [http] answers instead of Google. */
    constructor(http: OkHttpClient) : this(LlmHttp(http, 1))

    private class Token(val refresh: String, val value: String, val untilMillis: Long)

    private val lock = Mutex()
    private var token: Token? = null
    private var folder: Pair<String, String>? = null

    suspend fun startSignIn(clientId: String): DriveCode = drive {
        val reply = http.execute(form("https://oauth2.googleapis.com/device/code", "client_id" to clientId.trim(), "scope" to SCOPE))
        if (!reply.isSuccessful) throw oauthError(reply)
        val o = JSONObject(reply.body)
        DriveCode(
            o.getString("device_code"), o.getString("user_code"), o.optString("verification_url").ifBlank { o.optString("verification_uri") },
            o.optInt("interval", 5), o.optInt("expires_in", 1800)
        )
    }

    /** The access once the person has confirmed the code, or null while they have not. Ask no sooner than every [DriveCode.intervalSec]. */
    suspend fun checkSignIn(clientId: String, clientSecret: String, code: DriveCode): DriveAccess? = drive {
        val reply = http.execute(
            form(
                TOKEN_URL, "client_id" to clientId.trim(), "client_secret" to clientSecret.trim(), "device_code" to code.deviceCode,
                "grant_type" to "urn:ietf:params:oauth:grant-type:device_code"
            )
        )
        if (reply.isSuccessful) {
            val o = JSONObject(reply.body)
            // The person can leave the access to Drive unticked on the page of Google.
            if (SCOPE !in o.optString("scope")) throw DriveException(DriveErrorKind.DENIED)
            return@drive DriveAccess(clientId.trim(), clientSecret.trim(), o.getString("refresh_token"))
        }
        when (runCatching { JSONObject(reply.body).optString("error") }.getOrNull()) {
            "authorization_pending", "slow_down" -> null
            else -> throw oauthError(reply)
        }
    }

    suspend fun files(access: DriveAccess): List<DriveFile> = drive {
        val home = folderId(access)
        val out = mutableListOf<DriveFile>()
        var page: String? = null
        do {
            val url = API.toHttpUrl().newBuilder().addQueryParameter("q", "'$home' in parents and trashed = false").addQueryParameter("pageSize", "1000")
                .addQueryParameter("fields", "nextPageToken,files(id,size,description,appProperties)")
                .apply { page?.let { addQueryParameter("pageToken", it) } }.build()
            val o = JSONObject(send(access) { it.url(url).get() }.body)
            val list = o.optJSONArray("files") ?: JSONArray()
            for (i in 0 until list.length()) {
                val f = list.getJSONObject(i)
                val key = f.optJSONObject("appProperties")?.optString("key").orEmpty()
                if (key.isNotEmpty()) out += DriveFile(f.getString("id"), key, f.optString("description"), f.optLong("size"))
            }
            page = o.optString("nextPageToken").takeIf { it.isNotBlank() }
        } while (page != null)
        out
    }

    /** Returns the id of the new file. */
    suspend fun upload(access: DriveAccess, file: File, name: String, key: String, note: String): String = drive {
        val about = JSONObject().put("name", name).put("parents", JSONArray().put(folderId(access))).put("description", note)
            .put("appProperties", JSONObject().put("key", key))
        val body = MultipartBody.Builder().setType("multipart/related".toMediaType())
            .addPart(about.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .addPart(file.asRequestBody((if (file.extension == "m4a") "audio/mp4" else "audio/mpeg").toMediaType())).build()
        JSONObject(send(access) { it.url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id").post(body) }.body).getString("id")
    }

    suspend fun download(access: DriveAccess, id: String): ByteArray = drive { send(access, binary = true) { it.url("$API/$id?alt=media").get() }.bytes }

    /** A file that is gone already is as good as deleted. */
    suspend fun delete(access: DriveAccess, id: String) = drive {
        send(access, missingIsFine = true) { it.url("$API/$id").delete() }
        Unit
    }

    suspend fun space(access: DriveAccess): DriveSpace = drive {
        val o = JSONObject(send(access) { it.url("https://www.googleapis.com/drive/v3/about?fields=storageQuota").get() }.body).getJSONObject("storageQuota")
        DriveSpace(o.optString("usage").toLongOrNull() ?: 0, o.optString("limit").toLongOrNull())
    }

    private suspend fun folderId(access: DriveAccess): String {
        folder?.takeIf { it.first == access.refreshToken }?.let { return it.second }
        val url = API.toHttpUrl().newBuilder().addQueryParameter("fields", "files(id)")
            .addQueryParameter("q", "name = '$FOLDER' and mimeType = '$FOLDER_TYPE' and trashed = false").build()
        val found = JSONObject(send(access) { it.url(url).get() }.body).optJSONArray("files")?.optJSONObject(0)?.optString("id")
        val id = found ?: JSONObject(send(access) {
            it.url("$API?fields=id").post(JSONObject().put("name", FOLDER).put("mimeType", FOLDER_TYPE).toString().toRequestBody("application/json".toMediaType()))
        }.body).getString("id")
        folder = access.refreshToken to id
        return id
    }

    private suspend fun send(access: DriveAccess, binary: Boolean = false, missingIsFine: Boolean = false, build: (Request.Builder) -> Request.Builder): LlmHttp.Reply {
        repeat(2) { attempt ->
            val reply = http.execute(build(Request.Builder()).header("Authorization", "Bearer ${tokenFor(access)}").build(), binary = binary)
            if (reply.isSuccessful || (missingIsFine && reply.code == 404)) return reply
            if (reply.code == 404) folder = null
            if (reply.code != 401) throw apiError(reply)
            token = null
            if (attempt == 1) throw DriveException(DriveErrorKind.SIGNED_OUT)
        }
        error("unreachable")
    }

    private suspend fun tokenFor(access: DriveAccess): String = lock.withLock {
        token?.takeIf { it.refresh == access.refreshToken && it.untilMillis > now() }?.let { return it.value }
        val reply = http.execute(
            form(
                TOKEN_URL, "client_id" to access.clientId, "client_secret" to access.clientSecret, "refresh_token" to access.refreshToken,
                "grant_type" to "refresh_token"
            )
        )
        if (!reply.isSuccessful) throw oauthError(reply)
        val o = JSONObject(reply.body)
        Token(access.refreshToken, o.getString("access_token"), now() + (o.optLong("expires_in", 3600) - 60) * 1000).also { token = it }.value
    }

    private fun form(url: String, vararg fields: Pair<String, String>): Request =
        Request.Builder().url(url).post(FormBody.Builder().apply { fields.forEach { (name, value) -> add(name, value) } }.build()).build()

    private fun oauthError(reply: LlmHttp.Reply): DriveException {
        val o = runCatching { JSONObject(reply.body) }.getOrNull()
        val kind = when (o?.optString("error")) {
            "invalid_grant" -> DriveErrorKind.SIGNED_OUT
            "invalid_client", "unauthorized_client", "deleted_client" -> DriveErrorKind.BAD_CLIENT
            "access_denied" -> DriveErrorKind.DENIED
            "expired_token" -> DriveErrorKind.EXPIRED
            else -> DriveErrorKind.OTHER
        }
        return DriveException(kind, "HTTP ${reply.code}: ${o?.optString("error_description").orEmpty().ifBlank { o?.optString("error").orEmpty() }}")
    }

    private fun apiError(reply: LlmHttp.Reply): DriveException {
        val kind = when {
            "storageQuotaExceeded" in reply.body -> DriveErrorKind.FULL
            "accessNotConfigured" in reply.body || "SERVICE_DISABLED" in reply.body -> DriveErrorKind.API_OFF
            else -> DriveErrorKind.OTHER
        }
        val message = runCatching { JSONObject(reply.body).getJSONObject("error").getString("message") }.getOrNull()
        return DriveException(kind, "HTTP ${reply.code}: ${message.orEmpty().take(180)}")
    }

    private suspend fun <T> drive(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: DriveException) {
            throw e
        } catch (e: IOException) {
            throw DriveException(DriveErrorKind.NO_NETWORK, e.message.orEmpty(), e)
        } catch (e: Exception) {
            throw DriveException(DriveErrorKind.OTHER, e.message.orEmpty(), e)
        }
    }

    companion object {
        /** The app looks its folder up by this name, so recordings in another language get a folder of their own. */
        val FOLDER: String get() = AppText.get(R.string.voices_drive_folder)
        private const val FOLDER_TYPE = "application/vnd.google-apps.folder"
        /** Only the files made by the app itself. */
        private const val SCOPE = "https://www.googleapis.com/auth/drive.file"
        private const val TOKEN_URL = "https://oauth2.googleapis.com/token"
        private const val API = "https://www.googleapis.com/drive/v3/files"
    }
}
