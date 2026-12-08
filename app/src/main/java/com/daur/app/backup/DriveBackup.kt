package com.daur.app.backup

import android.accounts.Account
import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.daur.app.Graph
import com.daur.app.util.Fmt
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}

/**
 * Backups to the person's own Google Drive, in a folder called "Daur backups".
 *
 * Access uses the drive.file permission: Daur can only see the files it made itself, nothing
 * else in the Drive. A backup is the same zip as the backup file (every run plus settings).
 * It runs once a day and shortly after every run. The newest 10 backups are kept, plus
 * whichever has the most runs in it (so a fresh phone can never push out the full history).
 */
object DriveBackup {
    const val SCOPE = "https://www.googleapis.com/auth/drive.file"
    private const val FOLDER_NAME = "Daur backups"
    private const val FOLDER_MIME = "application/vnd.google-apps.folder"
    private const val KEEP = 10
    private const val DAILY = "daur-drive-daily"
    private const val SOON = "daur-drive-soon"
    private const val API = "https://www.googleapis.com/drive/v3"
    private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
    private val lock = Mutex()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    class NeedsSignIn : Exception("Sign in to Google again")
    private class Unauthorized : Exception("Not authorised")

    enum class Outcome { OK, NOTHING, SIGN_IN, RETRY }

    fun request(email: String?): AuthorizationRequest {
        val b = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE)))
        if (!email.isNullOrEmpty()) b.setAccount(Account(email, "com.google"))
        return b.build()
    }

    /** Plain words for anything that went wrong with Google. */
    fun describe(e: Throwable): String = when {
        e is ApiException && (e.statusCode == 16 || e.statusCode == 12501) -> "Sign-in cancelled"
        e is ApiException && e.statusCode == 7 -> "No internet connection"
        e is ApiException && e.statusCode == 10 ->
            "Google sign-in isn't set up for Daur yet. Finish the Google Cloud step (code 10)."
        e is ApiException -> "Google sign-in failed (code ${e.statusCode})"
        e is NeedsSignIn -> "Sign in to Google again"
        e is IOException -> e.message?.takeIf { it.startsWith("Drive") } ?: "No internet connection"
        else -> e.message ?: "Something went wrong"
    }

    // ------------------------------------------------------------------ tokens

    /** Gets an access token without showing anything, or throws [NeedsSignIn]. */
    private suspend fun silentToken(ctx: Context, email: String): String {
        val r = Identity.getAuthorizationClient(ctx).authorize(request(email)).awaitTask()
        if (r.hasResolution()) throw NeedsSignIn()
        return r.accessToken ?: throw NeedsSignIn()
    }

    /** Runs [block] with a token; on "401 not authorised" clears the token and tries once more. */
    private suspend fun <T> withToken(ctx: Context, email: String, first: String?, block: suspend (String) -> T): T {
        val token = first ?: silentToken(ctx, email)
        return try {
            block(token)
        } catch (e: Unauthorized) {
            withContext(Dispatchers.IO) {
                try {
                    GoogleAuthUtil.clearToken(ctx, token)
                } catch (_: Exception) {
                }
            }
            block(silentToken(ctx, email))
        }
    }

    // ------------------------------------------------------------------ connect, schedule

    /**
     * Called after the Google sign-in screen. Remembers the account, starts the daily backup,
     * and (unless restoring on a new phone) backs up straight away.
     */
    suspend fun connect(ctx: Context, token: String, backupNow: Boolean): String {
        val email = withContext(Dispatchers.IO) {
            val body = call(get("$API/about?fields=user(emailAddress)", token))
            JSONObject(body).getJSONObject("user").optString("emailAddress")
        }
        Graph.prefs.update { it.copy(driveEmail = email, driveStatus = "") }
        if (backupNow) {
            schedule(ctx)
            backup(ctx, token)
        }
        return email
    }

    fun signOut(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        wm.cancelUniqueWork(DAILY)
        wm.cancelUniqueWork(SOON)
        Graph.prefs.update { it.copy(driveEmail = "", driveStatus = "", driveLastMs = 0) }
    }

    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Once a day, whenever there is internet. */
    fun schedule(ctx: Context) {
        if (Graph.prefs.now.driveEmail.isEmpty()) return
        val req = PeriodicWorkRequestBuilder<BackupWorker>(24, TimeUnit.HOURS)
            .setConstraints(network)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** Shortly after a run (or when the internet comes back). */
    fun backupSoon(ctx: Context) {
        if (Graph.prefs.now.driveEmail.isEmpty()) return
        val req = OneTimeWorkRequestBuilder<BackupWorker>()
            .setConstraints(network)
            .setInitialDelay(20, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(SOON, ExistingWorkPolicy.REPLACE, req)
    }

    // ------------------------------------------------------------------ backup

    /** Backs up now, using a token from the sign-in screen or a silent one. */
    suspend fun backup(ctx: Context, token: String? = null): Outcome {
        val email = Graph.prefs.now.driveEmail
        if (email.isEmpty()) return Outcome.NOTHING
        if (Graph.store.runs.value.isEmpty()) return Outcome.NOTHING // never upload an empty backup
        return lock.withLock {
            _busy.value = true
            try {
                withToken(ctx, email, token) { t -> upload(t) }
                Graph.prefs.update { it.copy(driveLastMs = System.currentTimeMillis(), driveStatus = "") }
                Outcome.OK
            } catch (e: NeedsSignIn) {
                Graph.prefs.update { it.copy(driveStatus = "Sign in to Google again to keep backing up") }
                Outcome.SIGN_IN
            } catch (e: ApiException) {
                Graph.prefs.update { it.copy(driveStatus = describe(e)) }
                if (e.statusCode == 7) Outcome.RETRY else Outcome.SIGN_IN
            } catch (e: Exception) {
                Graph.prefs.update { it.copy(driveStatus = "Not backed up: " + describe(e)) }
                Outcome.RETRY
            } finally {
                _busy.value = false
            }
        }
    }

    private suspend fun upload(token: String) {
        val out = ByteArrayOutputStream()
        val runs = Graph.store.writeBackup(out, Graph.prefs.toJson())
        val bytes = out.toByteArray()
        withContext(Dispatchers.IO) {
            val folder = findFolder(token) ?: createFolder(token)
            val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date())
            val meta = JSONObject()
                .put("name", "daur-backup-$stamp.zip")
                .put("mimeType", "application/zip")
                .put("parents", JSONArray().put(folder))
                .put("appProperties", JSONObject().put("runs", runs.toString()))
            val body = MultipartBody.Builder()
                .setType("multipart/related".toMediaType())
                .addPart(meta.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .addPart(bytes.toRequestBody("application/zip".toMediaType()))
                .build()
            call(
                Request.Builder()
                    .url("$UPLOAD/files?uploadType=multipart&fields=id")
                    .header("Authorization", "Bearer $token")
                    .post(body)
                    .build()
            )
            prune(token, folder)
        }
    }

    private data class Remote(val id: String, val name: String, val createdMs: Long, val runs: Int)

    private fun prune(token: String, folder: String) {
        val all = list(token, folder)
        if (all.size <= KEEP) return
        val keep = all.take(KEEP).map { it.id }.toMutableSet()
        all.maxByOrNull { it.runs }?.let { keep.add(it.id) }
        for (f in all) {
            if (f.id in keep || !f.name.startsWith("daur-backup")) continue
            try {
                call(
                    Request.Builder().url("$API/files/${f.id}")
                        .header("Authorization", "Bearer $token").delete().build()
                )
            } catch (_: IOException) {
            }
        }
    }

    // ------------------------------------------------------------------ restore

    /** Adds the runs from the newest Drive backup. Returns a line to show the person. */
    suspend fun restoreLatest(ctx: Context, token: String? = null): String {
        val email = Graph.prefs.now.driveEmail
        if (email.isEmpty()) return "Sign in to Google first"
        return try {
            _busy.value = true
            withToken(ctx, email, token) { t ->
                val latest = withContext(Dispatchers.IO) {
                    val folder = findFolder(t)
                    if (folder == null) null else list(t, folder).firstOrNull()
                }
                if (latest == null) {
                    "No Daur backups in $email's Drive yet"
                } else {
                    val bytes = withContext(Dispatchers.IO) {
                        http.newCall(get("$API/files/${latest.id}?alt=media", t)).execute().use { resp ->
                            if (resp.code == 401) throw Unauthorized()
                            if (!resp.isSuccessful) throw IOException("Drive error ${resp.code}")
                            resp.body?.bytes() ?: ByteArray(0)
                        }
                    }
                    val r = Graph.store.readBackup(ByteArrayInputStream(bytes))
                    r.settingsJson?.let { Graph.prefs.restoreFrom(it) }
                    val day = Fmt.dateTime(latest.createdMs)
                    if (r.added == 0) "Already up to date with the backup from $day"
                    else "Restored ${r.added} ${if (r.added == 1) "run" else "runs"} from the backup of $day"
                }
            }
        } catch (e: Exception) {
            describe(e)
        } finally {
            _busy.value = false
        }
    }

    // ------------------------------------------------------------------ Drive REST

    private fun get(url: String, token: String): Request =
        Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()

    private fun call(req: Request): String {
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string() ?: ""
            if (resp.code == 401) throw Unauthorized()
            if (!resp.isSuccessful) throw IOException("Drive error ${resp.code}: " + body.take(160))
            return body
        }
    }

    private fun findFolder(token: String): String? {
        val url = "$API/files".toHttpUrl().newBuilder()
            .addQueryParameter("q", "name = '$FOLDER_NAME' and mimeType = '$FOLDER_MIME' and trashed = false")
            .addQueryParameter("spaces", "drive")
            .addQueryParameter("fields", "files(id)")
            .build()
        val files = JSONObject(call(Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()))
            .optJSONArray("files") ?: return null
        return if (files.length() > 0) files.getJSONObject(0).getString("id") else null
    }

    private fun createFolder(token: String): String {
        val meta = JSONObject().put("name", FOLDER_NAME).put("mimeType", FOLDER_MIME).toString()
        val body = call(
            Request.Builder().url("$API/files?fields=id")
                .header("Authorization", "Bearer $token")
                .post(meta.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
        )
        return JSONObject(body).getString("id")
    }

    /** Backups in the folder, newest first. */
    private fun list(token: String, folder: String): List<Remote> {
        val url = "$API/files".toHttpUrl().newBuilder()
            .addQueryParameter("q", "'$folder' in parents and trashed = false")
            .addQueryParameter("orderBy", "createdTime desc")
            .addQueryParameter("pageSize", "100")
            .addQueryParameter("fields", "files(id,name,createdTime,appProperties)")
            .build()
        val arr = JSONObject(call(Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()))
            .optJSONArray("files") ?: return emptyList()
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val out = ArrayList<Remote>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val created = try {
                iso.parse(o.optString("createdTime").take(19))?.time ?: 0L
            } catch (e: Exception) {
                0L
            }
            val runs = o.optJSONObject("appProperties")?.optString("runs")?.toIntOrNull() ?: 0
            out.add(Remote(o.getString("id"), o.optString("name"), created, runs))
        }
        return out.sortedByDescending { it.createdMs }
    }
}

/** The background job behind the daily and after-run backups. */
class BackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = when (DriveBackup.backup(applicationContext)) {
        DriveBackup.Outcome.RETRY -> if (runAttemptCount < 4) Result.retry() else Result.success()
        else -> Result.success()
    }
}
