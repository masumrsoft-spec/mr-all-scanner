package com.example.drive

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.MutableContextWrapper
import android.util.Base64
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val TAG = "GoogleDriveManager"
const val GOOGLE_OAUTH_CLIENT_ID =
    "1027824280091-ih58vnaidcltj35peq3ke0q8el4aftiv.apps.googleusercontent.com"
const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
const val BACKUP_FOLDER_NAME = "MR_All_Scanner_Backups"

data class DriveBackupFile(
    val id: String,
    val name: String,
    val modifiedTime: String,
    val sizeBytes: Long
)

sealed interface DriveAuthResult {
    data class Authorized(val accessToken: String) : DriveAuthResult
    data class NeedsConsent(val pendingIntent: PendingIntent) : DriveAuthResult
    data class Error(val message: String) : DriveAuthResult
}

data class SignedInAccountInfo(
    val email: String,
    val displayName: String?
)

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private suspend fun <T> com.google.android.gms.tasks.Task<T>.awaitTask(): T =
    suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { exc ->
            if (cont.isActive) cont.resumeWithException(exc)
        }
    }

class GoogleDriveManager(private val context: Context) {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(90, TimeUnit.SECONDS)
            .build()
    }

    fun resolveClientId(hostContext: Context = context): String {
        return try {
            hostContext.getString(R.string.google_oauth_client_id)
                .trim()
                .ifBlank { GOOGLE_OAUTH_CLIENT_ID }
        } catch (_: Exception) {
            GOOGLE_OAUTH_CLIENT_ID
        }
    }

    private fun generateSecureRandomNonce(byteLength: Int = 32): String {
        val randomBytes = ByteArray(byteLength)
        SecureRandom().nextBytes(randomBytes)
        return Base64.encodeToString(
            randomBytes,
            Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING
        )
    }

    suspend fun attemptSilentSignIn(hostContext: Context = context): SignedInAccountInfo? {
        val activity = hostContext.findActivity() ?: return null
        val clientId = resolveClientId(hostContext)
        val mutableActivity = MutableContextWrapper(activity)
        val option = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setNonce(generateSecureRandomNonce())
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()
        return try {
            val cred = CredentialManager.create(mutableActivity)
                .getCredential(mutableActivity, request)
                .credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                SignedInAccountInfo(
                    email = googleCred.id,
                    displayName = googleCred.displayName
                )
            } else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: NoCredentialException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun signInInteractive(hostContext: Context): Result<SignedInAccountInfo> {
        val activity = hostContext.findActivity()
            ?: return Result.failure(IllegalStateException("Unable to launch Google Sign-In without an Activity context."))
        val clientId = resolveClientId(hostContext)
        val mutableActivity = MutableContextWrapper(activity)
        val credentialManager = CredentialManager.create(mutableActivity)

        return try {
            val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId)
                .setNonce(generateSecureRandomNonce())
                .build()
            val primaryRequest = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()

            val cred = try {
                credentialManager.getCredential(mutableActivity, primaryRequest).credential
            } catch (_: NoCredentialException) {
                val fallbackOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(clientId)
                    .setNonce(generateSecureRandomNonce())
                    .build()
                val fallbackRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(fallbackOption)
                    .build()
                credentialManager.getCredential(mutableActivity, fallbackRequest).credential
            }

            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                Result.success(
                    SignedInAccountInfo(
                        email = googleCred.id,
                        displayName = googleCred.displayName
                    )
                )
            } else {
                Result.failure(IllegalStateException("Unexpected credential type returned."))
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
            Result.failure(e)
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google account available on device: ${e.message}", e)
            Result.failure(IllegalStateException("No Google account found on this device. Add a Google account in Settings first."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In failed for client $clientId", e)
            Result.failure(e)
        }
    }

    suspend fun signOut() {
        withContext(NonCancellable) {
            try {
                CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state: ${e.message}")
            }
        }
    }

    suspend fun authorizeDriveScope(hostContext: Context): DriveAuthResult {
        val activity = hostContext.findActivity()
            ?: return DriveAuthResult.Error("Activity context required for Google Drive authorization.")
        return try {
            val authRequest = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
                .build()
            val result = Identity.getAuthorizationClient(activity)
                .authorize(authRequest)
                .awaitTask()
            val pendingIntent = result.pendingIntent
            if (result.hasResolution() && pendingIntent != null) {
                DriveAuthResult.NeedsConsent(pendingIntent)
            } else {
                val token = result.accessToken
                if (!token.isNullOrBlank()) {
                    DriveAuthResult.Authorized(token)
                } else {
                    DriveAuthResult.Error("Google Drive access token was empty.")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Drive authorization failed", e)
            DriveAuthResult.Error(e.localizedMessage ?: "Google Drive authorization failed.")
        }
    }

    fun extractAccessTokenFromIntent(hostContext: Context, data: Intent?): Result<String> {
        val activity = hostContext.findActivity()
            ?: return Result.failure(IllegalStateException("Missing Activity context"))
        return try {
            val authResult = Identity.getAuthorizationClient(activity)
                .getAuthorizationResultFromIntent(data)
            val token = authResult.accessToken
            if (!token.isNullOrBlank()) {
                Result.success(token)
            } else {
                Result.failure(IllegalStateException("No Drive access token returned after consent."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun findOrCreateBackupFolder(accessToken: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val query = "name = '$BACKUP_FOLDER_NAME' and mimeType = 'application/vnd.google-apps.folder' and trashed = false"
            val encodedQuery = URLEncoder.encode(query, "UTF-8")
            val searchUrl = "https://www.googleapis.com/drive/v3/files?q=$encodedQuery&fields=files(id,name)&spaces=drive"
            val searchReq = Request.Builder()
                .url(searchUrl)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            httpClient.newCall(searchReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Drive search failed (${resp.code}): ${extractDriveError(body)}")
                    )
                }
                val files = JSONObject(body).optJSONArray("files")
                if (files != null && files.length() > 0) {
                    return@withContext Result.success(files.getJSONObject(0).getString("id"))
                }
            }

            // Folder does not exist yet -> create it
            val metadata = JSONObject().apply {
                put("name", BACKUP_FOLDER_NAME)
                put("mimeType", "application/vnd.google-apps.folder")
            }
            val createReq = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files?fields=id")
                .header("Authorization", "Bearer $accessToken")
                .post(metadata.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            httpClient.newCall(createReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Create folder failed (${resp.code}): ${extractDriveError(body)}")
                    )
                }
                Result.success(JSONObject(body).getString("id"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "findOrCreateBackupFolder failed", e)
            Result.failure(e)
        }
    }

    suspend fun verifyFolderExists(accessToken: String, folderId: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files/$folderId?fields=id,trashed")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext false
                val obj = JSONObject(resp.body?.string().orEmpty())
                !obj.optBoolean("trashed", false)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    suspend fun uploadPdfToDrive(
        accessToken: String,
        folderId: String,
        pdfFile: File,
        displayTitle: String,
        existingDriveFileId: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanName = if (displayTitle.endsWith(".pdf", ignoreCase = true)) {
                displayTitle
            } else {
                "$displayTitle.pdf"
            }

            val metadataJson = JSONObject().apply {
                put("name", cleanName)
                put("mimeType", "application/pdf")
                if (existingDriveFileId.isNullOrBlank()) {
                    put("parents", org.json.JSONArray().put(folderId))
                }
            }.toString()

            val multipartBody = MultipartBody.Builder()
                .setType("multipart/related".toMediaType())
                .addPart(metadataJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .addPart(pdfFile.asRequestBody("application/pdf".toMediaType()))
                .build()

            val requestBuilder = Request.Builder()
                .header("Authorization", "Bearer $accessToken")

            val request = if (!existingDriveFileId.isNullOrBlank()) {
                requestBuilder
                    .url("https://www.googleapis.com/upload/drive/v3/files/$existingDriveFileId?uploadType=multipart&fields=id")
                    .patch(multipartBody)
                    .build()
            } else {
                requestBuilder
                    .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id")
                    .post(multipartBody)
                    .build()
            }

            httpClient.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    // If existing file was deleted on Drive, retry as fresh upload
                    if (resp.code == 404 && !existingDriveFileId.isNullOrBlank()) {
                        return@withContext uploadPdfToDrive(accessToken, folderId, pdfFile, displayTitle, null)
                    }
                    return@withContext Result.failure(
                        IllegalStateException("Upload failed (${resp.code}): ${extractDriveError(body)}")
                    )
                }
                Result.success(JSONObject(body).getString("id"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "uploadPdfToDrive failed", e)
            Result.failure(e)
        }
    }

    suspend fun listBackupPdfs(
        accessToken: String,
        folderId: String
    ): Result<List<DriveBackupFile>> = withContext(Dispatchers.IO) {
        try {
            val q = "'$folderId' in parents and mimeType = 'application/pdf' and trashed = false"
            val encodedQ = URLEncoder.encode(q, "UTF-8")
            val url = "https://www.googleapis.com/drive/v3/files?q=$encodedQ&orderBy=modifiedTime%20desc&fields=files(id,name,modifiedTime,size)"
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("List backups failed (${resp.code}): ${extractDriveError(body)}")
                    )
                }
                val arr = JSONObject(body).optJSONArray("files") ?: org.json.JSONArray()
                val list = mutableListOf<DriveBackupFile>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    list.add(
                        DriveBackupFile(
                            id = obj.getString("id"),
                            name = obj.optString("name", "Backup.pdf"),
                            modifiedTime = obj.optString("modifiedTime", ""),
                            sizeBytes = obj.optString("size", "0").toLongOrNull() ?: 0L
                        )
                    )
                }
                Result.success(list)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "listBackupPdfs failed", e)
            Result.failure(e)
        }
    }

    suspend fun downloadBackupPdf(
        accessToken: String,
        driveFileId: String,
        destFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files/$driveFileId?alt=media")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string().orEmpty()
                    return@withContext Result.failure(
                        IllegalStateException("Download failed (${resp.code}): ${extractDriveError(errBody)}")
                    )
                }
                val bodyStream = resp.body?.byteStream()
                    ?: return@withContext Result.failure(IllegalStateException("Empty PDF response"))
                destFile.parentFile?.mkdirs()
                FileOutputStream(destFile).use { out ->
                    bodyStream.copyTo(out)
                }
                Result.success(destFile)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "downloadBackupPdf failed", e)
            Result.failure(e)
        }
    }

    private fun extractDriveError(raw: String): String {
        return try {
            JSONObject(raw).optJSONObject("error")?.optString("message")
                ?.takeIf { it.isNotBlank() } ?: raw.take(140)
        } catch (_: Exception) {
            raw.take(140)
        }
    }
}
