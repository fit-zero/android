package com.example.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "khukit_prefs")

data class LocalAppPreferences(
    val darkTheme: Boolean = true,
    val offlineModeManual: Boolean = false,
    val voiceAutoLoop: Boolean = false,
    val cloudAutoBackup: Boolean = true,
    val notifyTasks: Boolean = true,
    val notifyNews: Boolean = true,
    val notifyComms: Boolean = true,
    val notifyBackup: Boolean = true,
    val quietStartHour: Int = 22,
    val quietEndHour: Int = 7,
    val savedFolderTreeUri: String = "",
    val lineChannelToken: String = "",
    val lineTargetUserId: String = "",
    val fbPageToken: String = "",
    val fbRecipientId: String = "",
    val emailReplyFrom: String = "",
    val emailWebhookUrl: String = ""
)

class PreferencesRepository(context: Context) {
    private val store = context.applicationContext.dataStore

    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val OFFLINE_MANUAL = booleanPreferencesKey("offline_manual")
        val VOICE_AUTO_LOOP = booleanPreferencesKey("voice_auto_loop")
        val CLOUD_AUTO_BACKUP = booleanPreferencesKey("cloud_auto_backup")
        val NOTIFY_TASKS = booleanPreferencesKey("notify_tasks")
        val NOTIFY_NEWS = booleanPreferencesKey("notify_news")
        val NOTIFY_COMMS = booleanPreferencesKey("notify_comms")
        val NOTIFY_BACKUP = booleanPreferencesKey("notify_backup")
        val QUIET_START = intPreferencesKey("quiet_start_hour")
        val QUIET_END = intPreferencesKey("quiet_end_hour")
        val FOLDER_TREE_URI = stringPreferencesKey("folder_tree_uri")
        val LINE_TOKEN = stringPreferencesKey("line_channel_token")
        val LINE_USER_ID = stringPreferencesKey("line_target_user_id")
        val FB_PAGE_TOKEN = stringPreferencesKey("fb_page_token")
        val FB_RECIPIENT_ID = stringPreferencesKey("fb_recipient_id")
        val EMAIL_FROM = stringPreferencesKey("email_reply_from")
        val EMAIL_WEBHOOK = stringPreferencesKey("email_webhook_url")
    }

    val preferencesFlow: Flow<LocalAppPreferences> = store.data.map { prefs ->
        LocalAppPreferences(
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            offlineModeManual = prefs[Keys.OFFLINE_MANUAL] ?: false,
            voiceAutoLoop = prefs[Keys.VOICE_AUTO_LOOP] ?: false,
            cloudAutoBackup = prefs[Keys.CLOUD_AUTO_BACKUP] ?: true,
            notifyTasks = prefs[Keys.NOTIFY_TASKS] ?: true,
            notifyNews = prefs[Keys.NOTIFY_NEWS] ?: true,
            notifyComms = prefs[Keys.NOTIFY_COMMS] ?: true,
            notifyBackup = prefs[Keys.NOTIFY_BACKUP] ?: true,
            quietStartHour = prefs[Keys.QUIET_START] ?: 22,
            quietEndHour = prefs[Keys.QUIET_END] ?: 7,
            savedFolderTreeUri = prefs[Keys.FOLDER_TREE_URI] ?: "",
            lineChannelToken = prefs[Keys.LINE_TOKEN] ?: "",
            lineTargetUserId = prefs[Keys.LINE_USER_ID] ?: "",
            fbPageToken = prefs[Keys.FB_PAGE_TOKEN] ?: "",
            fbRecipientId = prefs[Keys.FB_RECIPIENT_ID] ?: "",
            emailReplyFrom = prefs[Keys.EMAIL_FROM] ?: "",
            emailWebhookUrl = prefs[Keys.EMAIL_WEBHOOK] ?: ""
        )
    }

    suspend fun updateDarkTheme(enabled: Boolean) {
        store.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun updateOfflineManual(enabled: Boolean) {
        store.edit { it[Keys.OFFLINE_MANUAL] = enabled }
    }

    suspend fun updateVoiceAutoLoop(enabled: Boolean) {
        store.edit { it[Keys.VOICE_AUTO_LOOP] = enabled }
    }

    suspend fun updateCloudAutoBackup(enabled: Boolean) {
        store.edit { it[Keys.CLOUD_AUTO_BACKUP] = enabled }
    }

    suspend fun updateNotificationSettings(
        notifyTasks: Boolean,
        notifyNews: Boolean,
        notifyComms: Boolean,
        notifyBackup: Boolean,
        quietStartHour: Int,
        quietEndHour: Int
    ) {
        store.edit {
            it[Keys.NOTIFY_TASKS] = notifyTasks
            it[Keys.NOTIFY_NEWS] = notifyNews
            it[Keys.NOTIFY_COMMS] = notifyComms
            it[Keys.NOTIFY_BACKUP] = notifyBackup
            it[Keys.QUIET_START] = quietStartHour.coerceIn(0, 23)
            it[Keys.QUIET_END] = quietEndHour.coerceIn(0, 23)
        }
    }

    suspend fun saveFolderTreeUri(uriString: String) {
        store.edit { it[Keys.FOLDER_TREE_URI] = uriString }
    }

    suspend fun saveCommsApiConfig(
        lineToken: String,
        lineTargetUserId: String,
        fbPageToken: String,
        fbRecipientId: String,
        emailFrom: String,
        emailWebhookUrl: String
    ) {
        store.edit {
            it[Keys.LINE_TOKEN] = lineToken.trim()
            it[Keys.LINE_USER_ID] = lineTargetUserId.trim()
            it[Keys.FB_PAGE_TOKEN] = fbPageToken.trim()
            it[Keys.FB_RECIPIENT_ID] = fbRecipientId.trim()
            it[Keys.EMAIL_FROM] = emailFrom.trim()
            it[Keys.EMAIL_WEBHOOK] = emailWebhookUrl.trim()
        }
    }
}
