package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppSettings
import com.example.model.AppThemeOption
import com.example.model.GridStyle
import com.example.model.SaveLocationOption
import com.example.model.VideoResolutionOption
import com.example.model.VideoStabilizationMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "zoomify_pro_settings")

class AppSettingsRepository(private val context: Context) {

    private object Keys {
        val PHOTO_QUALITY = intPreferencesKey("photo_quality_percent")
        val VIDEO_RES = stringPreferencesKey("preferred_video_resolution")
        val GRID_STYLE = stringPreferencesKey("grid_style")
        val DEFAULT_FRONT_CAM = booleanPreferencesKey("default_camera_front")
        val DEFAULT_STAB = stringPreferencesKey("default_stabilization")
        val SAVE_LOCATION = stringPreferencesKey("save_location")
        val SHUTTER_SOUND = booleanPreferencesKey("shutter_sound_enabled")
        val TIMER_SOUND = booleanPreferencesKey("timer_sound_enabled")
        val APP_THEME = stringPreferencesKey("app_theme")
    }

    val settingsFlow: Flow<AppSettings> =
        context.settingsDataStore.data.map { prefs ->
            AppSettings(
                photoQualityPercent = prefs[Keys.PHOTO_QUALITY] ?: 95,
                preferredVideoResolution =
                    enumOrDefault(
                        prefs[Keys.VIDEO_RES],
                        VideoResolutionOption.FHD_30,
                    ),
                gridStyle = enumOrDefault(prefs[Keys.GRID_STYLE], GridStyle.RULE_OF_THIRDS),
                defaultCameraFront = prefs[Keys.DEFAULT_FRONT_CAM] ?: false,
                defaultStabilization =
                    enumOrDefault(
                        prefs[Keys.DEFAULT_STAB],
                        VideoStabilizationMode.OFF,
                    ),
                saveLocation =
                    enumOrDefault(
                        prefs[Keys.SAVE_LOCATION],
                        SaveLocationOption.ZOOMIFY_PRO,
                    ),
                shutterSoundEnabled = prefs[Keys.SHUTTER_SOUND] ?: true,
                timerSoundEnabled = prefs[Keys.TIMER_SOUND] ?: true,
                appTheme = enumOrDefault(prefs[Keys.APP_THEME], AppThemeOption.OBSIDIAN_GOLD),
            )
        }

    suspend fun setPhotoQuality(percent: Int) {
        context.settingsDataStore.edit { it[Keys.PHOTO_QUALITY] = percent.coerceIn(70, 100) }
    }

    suspend fun setPreferredVideoResolution(option: VideoResolutionOption) {
        context.settingsDataStore.edit { it[Keys.VIDEO_RES] = option.name }
    }

    suspend fun setGridStyle(style: GridStyle) {
        context.settingsDataStore.edit { it[Keys.GRID_STYLE] = style.name }
    }

    suspend fun setDefaultCameraFront(front: Boolean) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_FRONT_CAM] = front }
    }

    suspend fun setDefaultStabilization(mode: VideoStabilizationMode) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_STAB] = mode.name }
    }

    suspend fun setSaveLocation(option: SaveLocationOption) {
        context.settingsDataStore.edit { it[Keys.SAVE_LOCATION] = option.name }
    }

    suspend fun setShutterSoundEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.SHUTTER_SOUND] = enabled }
    }

    suspend fun setTimerSoundEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.TIMER_SOUND] = enabled }
    }

    suspend fun setAppTheme(theme: AppThemeOption) {
        context.settingsDataStore.edit { it[Keys.APP_THEME] = theme.name }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T =
        if (name == null) default
        else enumValues<T>().firstOrNull { it.name == name } ?: default
}
