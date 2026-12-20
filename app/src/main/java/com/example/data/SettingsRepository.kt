package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.stugem.workspace.CommandPermissionPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.stuGemDataStore by preferencesDataStore(name = "stugem_settings")

data class StuGemSettings(
    val commandPreset: CommandPermissionPreset = CommandPermissionPreset.ASK_BEFORE_EVERY_COMMAND,
    val gitAuthorName: String = "StuGem Developer",
    val gitAuthorEmail: String = "developer@example.local",
    val bridgePort: Int = 8765,
    val setupCheckDismissed: Boolean = false
)

class SettingsRepository(private val context: Context) {
    private val presetKey = stringPreferencesKey("command_preset")
    private val authorNameKey = stringPreferencesKey("git_author_name")
    private val authorEmailKey = stringPreferencesKey("git_author_email")
    private val bridgePortKey = intPreferencesKey("bridge_port")
    private val setupDismissedKey = booleanPreferencesKey("setup_check_dismissed")

    val settingsFlow: Flow<StuGemSettings> = context.stuGemDataStore.data.map { prefs ->
        val presetName = prefs[presetKey]
        val preset = CommandPermissionPreset.entries.firstOrNull { it.name == presetName }
            ?: CommandPermissionPreset.ASK_BEFORE_EVERY_COMMAND
        StuGemSettings(
            commandPreset = preset,
            gitAuthorName = prefs[authorNameKey] ?: "StuGem Developer",
            gitAuthorEmail = prefs[authorEmailKey] ?: "developer@example.local",
            bridgePort = prefs[bridgePortKey] ?: 8765,
            setupCheckDismissed = prefs[setupDismissedKey] ?: false
        )
    }

    suspend fun setCommandPreset(preset: CommandPermissionPreset) {
        context.stuGemDataStore.edit { it[presetKey] = preset.name }
    }

    suspend fun setGitIdentity(name: String, email: String) {
        context.stuGemDataStore.edit {
            it[authorNameKey] = name.trim().ifEmpty { "StuGem Developer" }
            it[authorEmailKey] = email.trim().ifEmpty { "developer@example.local" }
        }
    }

    suspend fun setBridgePort(port: Int) {
        val safePort = port.coerceIn(1024, 65535)
        context.stuGemDataStore.edit { it[bridgePortKey] = safePort }
    }

    suspend fun dismissSetupCheck() {
        context.stuGemDataStore.edit { it[setupDismissedKey] = true }
    }
}
