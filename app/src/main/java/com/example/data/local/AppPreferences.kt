package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.MessageDigest

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "mr_scanner_prefs")

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val isGridView: Boolean = true,
    val defaultPageSize: PdfPageSize = PdfPageSize.A4,
    val hasFolderPin: Boolean = false,
    val folderPinHash: String? = null,
    val autoBackupDrive: Boolean = false,
    val connectedGoogleEmail: String? = null,
    val connectedGoogleName: String? = null,
    val driveBackupFolderId: String? = null,
    val lastDriveBackupAt: Long? = null
)

class AppPreferences(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val IS_GRID_VIEW = booleanPreferencesKey("is_grid_view")
        val DEFAULT_PAGE_SIZE = stringPreferencesKey("default_page_size")
        val FOLDER_PIN_HASH = stringPreferencesKey("folder_pin_hash")
        val AUTO_BACKUP_DRIVE = booleanPreferencesKey("auto_backup_drive")
        val GOOGLE_EMAIL = stringPreferencesKey("google_email")
        val GOOGLE_NAME = stringPreferencesKey("google_name")
        val DRIVE_FOLDER_ID = stringPreferencesKey("drive_folder_id")
        val LAST_DRIVE_BACKUP_AT = longPreferencesKey("last_drive_backup_at")
        val OAUTH_CLIENT_ID = stringPreferencesKey("oauth_client_id")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val theme = runCatching {
            ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM)
        val pageSize = runCatching {
            PdfPageSize.valueOf(prefs[Keys.DEFAULT_PAGE_SIZE] ?: PdfPageSize.A4.name)
        }.getOrDefault(PdfPageSize.A4)
        val pinHash = prefs[Keys.FOLDER_PIN_HASH]
        UserSettings(
            themeMode = theme,
            isGridView = prefs[Keys.IS_GRID_VIEW] ?: true,
            defaultPageSize = pageSize,
            hasFolderPin = !pinHash.isNullOrBlank(),
            folderPinHash = pinHash,
            autoBackupDrive = prefs[Keys.AUTO_BACKUP_DRIVE] ?: false,
            connectedGoogleEmail = prefs[Keys.GOOGLE_EMAIL],
            connectedGoogleName = prefs[Keys.GOOGLE_NAME],
            driveBackupFolderId = prefs[Keys.DRIVE_FOLDER_ID],
            lastDriveBackupAt = prefs[Keys.LAST_DRIVE_BACKUP_AT]
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setGridView(isGrid: Boolean) {
        context.dataStore.edit { it[Keys.IS_GRID_VIEW] = isGrid }
    }

    suspend fun setDefaultPageSize(size: PdfPageSize) {
        context.dataStore.edit { it[Keys.DEFAULT_PAGE_SIZE] = size.name }
    }

    suspend fun setFolderPin(pin: String?) {
        context.dataStore.edit { prefs ->
            if (pin.isNullOrBlank()) {
                prefs.remove(Keys.FOLDER_PIN_HASH)
            } else {
                prefs[Keys.FOLDER_PIN_HASH] = hashPin(pin)
            }
        }
    }

    fun verifyPin(pin: String, storedHash: String?): Boolean {
        if (storedHash.isNullOrBlank()) return true
        return hashPin(pin) == storedHash
    }

    suspend fun setAutoBackupDrive(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_BACKUP_DRIVE] = enabled }
    }

    suspend fun setGoogleAccount(email: String?, name: String?) {
        context.dataStore.edit { prefs ->
            if (email.isNullOrBlank()) {
                prefs.remove(Keys.GOOGLE_EMAIL)
                prefs.remove(Keys.GOOGLE_NAME)
                prefs.remove(Keys.DRIVE_FOLDER_ID)
            } else {
                prefs[Keys.GOOGLE_EMAIL] = email
                if (!name.isNullOrBlank()) prefs[Keys.GOOGLE_NAME] = name
            }
        }
    }

    suspend fun setDriveBackupFolderId(folderId: String?) {
        context.dataStore.edit { prefs ->
            if (folderId.isNullOrBlank()) prefs.remove(Keys.DRIVE_FOLDER_ID)
            else prefs[Keys.DRIVE_FOLDER_ID] = folderId
        }
    }

    suspend fun setLastDriveBackupAt(timestamp: Long) {
        context.dataStore.edit { it[Keys.LAST_DRIVE_BACKUP_AT] = timestamp }
    }

    suspend fun syncOAuthClientId(currentClientId: String): Boolean {
        var reset = false
        context.dataStore.edit { prefs ->
            val previous = prefs[Keys.OAUTH_CLIENT_ID]
            if (previous != currentClientId) {
                prefs[Keys.OAUTH_CLIENT_ID] = currentClientId
                if (!previous.isNullOrBlank()) {
                    prefs.remove(Keys.GOOGLE_EMAIL)
                    prefs.remove(Keys.GOOGLE_NAME)
                    prefs.remove(Keys.DRIVE_FOLDER_ID)
                    reset = true
                }
            }
        }
        return reset
    }

    private fun hashPin(pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(("mr_all_scanner_salt_v1:$pin").toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
