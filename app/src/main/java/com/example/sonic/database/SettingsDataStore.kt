package com.example.sonic.database

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.sonic.core.FloatingWidgetConfig
import com.example.sonic.core.NotificationAlertConfig
import com.example.sonic.core.StudioThemeConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.sonicDataStore: DataStore<Preferences> by preferencesDataStore(name = "sonic_settings")

data class PersistentAppSettings(
  val masterSwitchOn: Boolean = false,
  val activeProfileId: String = "tpl_ola_fare",
  val testModeEnabled: Boolean = false,
  val logRetentionDays: Int = 14,
  val manualOverrideEnabled: Boolean = false,
  val manualOcrScale: Float = 0.75f,
  val lastMatchedConditionSummary: String = "No match yet",
  val themeConfig: StudioThemeConfig = StudioThemeConfig(),
  val floatingWidgetConfig: FloatingWidgetConfig = FloatingWidgetConfig(),
  val notificationConfig: NotificationAlertConfig = NotificationAlertConfig()
)

class SettingsDataStore(private val context: Context) {

  private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
  }

  private object Keys {
    val MASTER_SWITCH = booleanPreferencesKey("master_switch_on")
    val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
    val TEST_MODE = booleanPreferencesKey("test_mode_enabled")
    val LOG_RETENTION_DAYS = intPreferencesKey("log_retention_days")
    val MANUAL_OVERRIDE = booleanPreferencesKey("manual_device_override")
    val MANUAL_OCR_SCALE = floatPreferencesKey("manual_ocr_scale")
    val LAST_CONDITION_SUMMARY = stringPreferencesKey("last_condition_summary")
    val THEME_CONFIG_JSON = stringPreferencesKey("theme_config_json")
    val FLOATING_WIDGET_JSON = stringPreferencesKey("floating_widget_json")
    val NOTIFICATION_CONFIG_JSON = stringPreferencesKey("notification_config_json")
  }

  val settingsFlow: Flow<PersistentAppSettings> = context.sonicDataStore.data.map { prefs ->
    val theme = prefs[Keys.THEME_CONFIG_JSON]?.let {
      runCatching { json.decodeFromString<StudioThemeConfig>(it) }.getOrNull()
    } ?: StudioThemeConfig()
    val floating = prefs[Keys.FLOATING_WIDGET_JSON]?.let {
      runCatching { json.decodeFromString<FloatingWidgetConfig>(it) }.getOrNull()
    } ?: FloatingWidgetConfig()
    val notif = prefs[Keys.NOTIFICATION_CONFIG_JSON]?.let {
      runCatching { json.decodeFromString<NotificationAlertConfig>(it) }.getOrNull()
    } ?: NotificationAlertConfig()

    PersistentAppSettings(
      masterSwitchOn = prefs[Keys.MASTER_SWITCH] ?: false,
      activeProfileId = prefs[Keys.ACTIVE_PROFILE_ID] ?: "tpl_ola_fare",
      testModeEnabled = prefs[Keys.TEST_MODE] ?: false,
      logRetentionDays = prefs[Keys.LOG_RETENTION_DAYS] ?: 14,
      manualOverrideEnabled = prefs[Keys.MANUAL_OVERRIDE] ?: false,
      manualOcrScale = prefs[Keys.MANUAL_OCR_SCALE] ?: 0.75f,
      lastMatchedConditionSummary = prefs[Keys.LAST_CONDITION_SUMMARY] ?: "No match yet",
      themeConfig = theme,
      floatingWidgetConfig = floating,
      notificationConfig = notif
    )
  }

  suspend fun setMasterSwitch(enabled: Boolean) {
    context.sonicDataStore.edit { it[Keys.MASTER_SWITCH] = enabled }
  }

  suspend fun setActiveProfileId(profileId: String) {
    context.sonicDataStore.edit { it[Keys.ACTIVE_PROFILE_ID] = profileId }
  }

  suspend fun setTestMode(enabled: Boolean) {
    context.sonicDataStore.edit { it[Keys.TEST_MODE] = enabled }
  }

  suspend fun setLogRetentionDays(days: Int) {
    context.sonicDataStore.edit { it[Keys.LOG_RETENTION_DAYS] = days.coerceIn(1, 365) }
  }

  suspend fun setDeviceOverride(enabled: Boolean, ocrScale: Float) {
    context.sonicDataStore.edit {
      it[Keys.MANUAL_OVERRIDE] = enabled
      it[Keys.MANUAL_OCR_SCALE] = ocrScale.coerceIn(0.30f, 1.0f)
    }
  }

  suspend fun setLastConditionSummary(summary: String) {
    context.sonicDataStore.edit { it[Keys.LAST_CONDITION_SUMMARY] = summary }
  }

  suspend fun saveThemeConfig(config: StudioThemeConfig) {
    context.sonicDataStore.edit { it[Keys.THEME_CONFIG_JSON] = json.encodeToString(config) }
  }

  suspend fun saveFloatingWidgetConfig(config: FloatingWidgetConfig) {
    context.sonicDataStore.edit { it[Keys.FLOATING_WIDGET_JSON] = json.encodeToString(config) }
  }

  suspend fun saveNotificationConfig(config: NotificationAlertConfig) {
    context.sonicDataStore.edit { it[Keys.NOTIFICATION_CONFIG_JSON] = json.encodeToString(config) }
  }
}
