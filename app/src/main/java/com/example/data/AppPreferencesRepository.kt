package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.AppLanguage
import com.example.domain.DebugOfferLogEntry
import com.example.domain.LocationFilterConfig
import com.example.domain.RideFilterConfig
import com.example.domain.RidePlatform
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.azviDataStore: DataStore<Preferences> by preferencesDataStore(name = "azvi_preferences")

data class LocalAppSettings(
    /** False only for the pre-DataStore initial value; true once read. */
    val settingsLoaded: Boolean = false,
    val onboardingCompleted: Boolean = false,
    // Number-based permanent identity (v5): name/mobile/city persisted at
    // login so every app start re-claims the same number and restores the
    // same profile/plan/history — reinstall included (driver re-enters
    // the number once, server restores everything).
    val driverName: String = "",
    val driverMobile: String = "",
    val driverCity: String = "",
    // Location-filter cache (v5): offline/cold-start fallback; the
    // config itself syncs to Supabase. pendingSync means the local copy
    // is newer than the server's and must be kept + retried, never
    // silently reverted by the next poll.
    val locationFilterCache: LocationFilterConfig? = null,
    val locationFilterPendingSync: Boolean = false,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val showFloatingWidget: Boolean = true,
    val widgetIdleAlphaPercent: Int = 50,
    val voiceAssistantEnabled: Boolean = true,
    val voiceReadoutFare: Boolean = true,
    val hideDebuggingFromBankingApps: Boolean = false,
    val azviHelperConfigured: Boolean = false,
    val cachedShortUserId: String = "",
    val rideFilterConfig: RideFilterConfig = RideFilterConfig(),
    // Alert + Driver Confirm mode toggles (Settings): loud alarm sound
    // and strong vibration, both ON by default.
    val alertSoundEnabled: Boolean = true,
    val alertVibrationEnabled: Boolean = true,
    val seenOfferIds: Set<String> = emptySet(),
    val debugOfferLog: List<DebugOfferLogEntry> = emptyList()
)

class AppPreferencesRepository(private val context: Context) {

    private object Keys {
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val LANGUAGE_CODE = stringPreferencesKey("language_code")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SHOW_FLOATING_WIDGET = booleanPreferencesKey("show_floating_widget")
        val WIDGET_IDLE_ALPHA = intPreferencesKey("widget_idle_alpha")
        val VOICE_ASSISTANT = booleanPreferencesKey("voice_assistant")
        val VOICE_READOUT_FARE = booleanPreferencesKey("voice_readout_fare")
        val HIDE_DEBUG_BANKING = booleanPreferencesKey("hide_debug_banking")
        val HELPER_CONFIGURED = booleanPreferencesKey("helper_configured")
        val CACHED_SHORT_UID = stringPreferencesKey("cached_short_uid")

        val MONITORING_ENABLED = booleanPreferencesKey("monitoring_enabled")
        val ENABLED_PLATFORMS = stringSetPreferencesKey("enabled_platforms")
        val MIN_FARE_RUPEES = doublePreferencesKey("min_fare_rupees")
        val MAX_FARE_RUPEES = doublePreferencesKey("max_fare_rupees")
        val MAX_PICKUP_ENABLED = booleanPreferencesKey("max_pickup_enabled")
        val MAX_PICKUP_KM = doublePreferencesKey("max_pickup_km")
        val MIN_RS_PER_KM_ENABLED = booleanPreferencesKey("min_rs_per_km_enabled")
        val MIN_RS_PER_KM = doublePreferencesKey("min_rs_per_km")
        val MIN_RS_PER_HOUR_ENABLED = booleanPreferencesKey("min_rs_per_hour_enabled")
        val MIN_RS_PER_HOUR = doublePreferencesKey("min_rs_per_hour")
        val ZONE_FILTER_ENABLED = booleanPreferencesKey("zone_filter_enabled")
        val ALLOWED_RIDE_TYPES_JSON = stringPreferencesKey("allowed_ride_types_json")
        val ALERT_SOUND_ENABLED = booleanPreferencesKey("alert_sound_enabled")
        val ALERT_VIBRATION_ENABLED = booleanPreferencesKey("alert_vibration_enabled")
        val SEEN_OFFER_IDS = stringSetPreferencesKey("seen_offer_ids")
        val DEBUG_OFFER_LOG_JSON = stringPreferencesKey("debug_offer_log_json")
        val DRIVER_NAME = stringPreferencesKey("driver_name")
        val DRIVER_MOBILE = stringPreferencesKey("driver_mobile")
        val DRIVER_CITY = stringPreferencesKey("driver_city")
        val LOCATION_FILTER_CACHE_JSON = stringPreferencesKey("location_filter_cache_json")
        val LOCATION_FILTER_PENDING_SYNC = booleanPreferencesKey("location_filter_pending_sync")
    }

    val settingsFlow: Flow<LocalAppSettings> = context.azviDataStore.data.map { prefs ->
        val defaultPlatforms = setOf(RidePlatform.RAPIDO.id)
        val platformIds = prefs[Keys.ENABLED_PLATFORMS] ?: defaultPlatforms
        val enabledPlatforms = platformIds.mapNotNull { id ->
            RidePlatform.entries.firstOrNull { it.id == id }
        }.toSet()

        val rideFilter = RideFilterConfig(
            monitoringEnabled = prefs[Keys.MONITORING_ENABLED] ?: false,
            enabledPlatforms = enabledPlatforms,
            minFareRupees = prefs[Keys.MIN_FARE_RUPEES] ?: 40.0,
            maxFareRupees = prefs[Keys.MAX_FARE_RUPEES] ?: 1500.0,
            maxPickupEnabled = prefs[Keys.MAX_PICKUP_ENABLED] ?: true,
            maxPickupKm = prefs[Keys.MAX_PICKUP_KM] ?: 1.5,
            minRsPerKmEnabled = prefs[Keys.MIN_RS_PER_KM_ENABLED] ?: true,
            minRsPerKm = prefs[Keys.MIN_RS_PER_KM] ?: 20.0,
            minRsPerHourEnabled = prefs[Keys.MIN_RS_PER_HOUR_ENABLED] ?: false,
            minRsPerHour = prefs[Keys.MIN_RS_PER_HOUR] ?: 250.0,
            zoneFilterEnabled = prefs[Keys.ZONE_FILTER_ENABLED] ?: false,
            allowedRideTypes = decodeRideTypes(prefs[Keys.ALLOWED_RIDE_TYPES_JSON])
        )

        LocalAppSettings(
            settingsLoaded = true,
            onboardingCompleted = prefs[Keys.ONBOARDING_DONE] ?: false,
            driverName = prefs[Keys.DRIVER_NAME] ?: "",
            driverMobile = prefs[Keys.DRIVER_MOBILE] ?: "",
            driverCity = prefs[Keys.DRIVER_CITY] ?: "",
            locationFilterCache = locationFilterFromCacheJson(prefs[Keys.LOCATION_FILTER_CACHE_JSON]),
            locationFilterPendingSync = prefs[Keys.LOCATION_FILTER_PENDING_SYNC] ?: false,
            language = AppLanguage.fromCode(prefs[Keys.LANGUAGE_CODE] ?: "en"),
            themeMode = runCatching {
                ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name)
            }.getOrDefault(ThemeMode.DARK),
            showFloatingWidget = prefs[Keys.SHOW_FLOATING_WIDGET] ?: true,
            widgetIdleAlphaPercent = (prefs[Keys.WIDGET_IDLE_ALPHA] ?: 50).coerceIn(15, 100),
            voiceAssistantEnabled = prefs[Keys.VOICE_ASSISTANT] ?: true,
            voiceReadoutFare = prefs[Keys.VOICE_READOUT_FARE] ?: true,
            hideDebuggingFromBankingApps = prefs[Keys.HIDE_DEBUG_BANKING] ?: false,
            azviHelperConfigured = prefs[Keys.HELPER_CONFIGURED] ?: false,
            cachedShortUserId = prefs[Keys.CACHED_SHORT_UID] ?: "",
            rideFilterConfig = rideFilter,
            alertSoundEnabled = prefs[Keys.ALERT_SOUND_ENABLED] ?: true,
            alertVibrationEnabled = prefs[Keys.ALERT_VIBRATION_ENABLED] ?: true,
            seenOfferIds = prefs[Keys.SEEN_OFFER_IDS] ?: emptySet(),
            debugOfferLog = decodeDebugLog(prefs[Keys.DEBUG_OFFER_LOG_JSON])
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.azviDataStore.edit { it[Keys.LANGUAGE_CODE] = language.code }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.azviDataStore.edit { it[Keys.ONBOARDING_DONE] = completed }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.azviDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setShowFloatingWidget(show: Boolean) {
        context.azviDataStore.edit { it[Keys.SHOW_FLOATING_WIDGET] = show }
    }

    suspend fun setWidgetIdleAlphaPercent(percent: Int) {
        context.azviDataStore.edit { it[Keys.WIDGET_IDLE_ALPHA] = percent.coerceIn(15, 100) }
    }

    suspend fun setVoiceAssistant(enabled: Boolean, readoutFare: Boolean) {
        context.azviDataStore.edit {
            it[Keys.VOICE_ASSISTANT] = enabled
            it[Keys.VOICE_READOUT_FARE] = readoutFare
        }
    }

    suspend fun setHideDebuggingFromBankingApps(enabled: Boolean) {
        context.azviDataStore.edit { it[Keys.HIDE_DEBUG_BANKING] = enabled }
    }

    suspend fun setAzviHelperConfigured(configured: Boolean) {
        context.azviDataStore.edit { it[Keys.HELPER_CONFIGURED] = configured }
    }

    suspend fun setCachedShortUserId(shortId: String) {
        context.azviDataStore.edit { it[Keys.CACHED_SHORT_UID] = shortId }
    }

    /** Persists the claimed identity at login / profile save (v5). */
    suspend fun setDriverIdentity(name: String, mobile: String, city: String) {
        context.azviDataStore.edit { prefs ->
            prefs[Keys.DRIVER_NAME] = name.trim()
            prefs[Keys.DRIVER_MOBILE] = normalizeIndianMobile(mobile) ?: mobile.trim()
            prefs[Keys.DRIVER_CITY] = city.trim()
        }
    }

    /**
     * Sign-out: forget the stored identity and location cache so the
     * next driver/number starts clean. Ride-filter preferences stay.
     */
    suspend fun clearDriverIdentity() {
        context.azviDataStore.edit { prefs ->
            prefs.remove(Keys.DRIVER_NAME)
            prefs.remove(Keys.DRIVER_MOBILE)
            prefs.remove(Keys.DRIVER_CITY)
            prefs.remove(Keys.CACHED_SHORT_UID)
            prefs.remove(Keys.LOCATION_FILTER_CACHE_JSON)
            prefs.remove(Keys.LOCATION_FILTER_PENDING_SYNC)
        }
    }

    /** Caches the location filter locally; pendingSync until server confirms. */
    suspend fun cacheLocationFilter(config: LocationFilterConfig, pendingSync: Boolean) {
        context.azviDataStore.edit { prefs ->
            prefs[Keys.LOCATION_FILTER_CACHE_JSON] = locationFilterToCacheJson(config)
            prefs[Keys.LOCATION_FILTER_PENDING_SYNC] = pendingSync
            // Legacy mirror only (v5 L1): enforcement reads
            // locationFilter.enabled; keep the old flag in sync so no
            // stale second switch can confuse display or old builds.
            prefs[Keys.ZONE_FILTER_ENABLED] = config.enabled
        }
    }

    suspend fun setLocationFilterPendingSync(pendingSync: Boolean) {
        context.azviDataStore.edit { it[Keys.LOCATION_FILTER_PENDING_SYNC] = pendingSync }
    }

    suspend fun saveRideFilterConfig(config: RideFilterConfig) {
        context.azviDataStore.edit { prefs ->
            prefs[Keys.MONITORING_ENABLED] = config.monitoringEnabled
            prefs[Keys.ENABLED_PLATFORMS] = config.enabledPlatforms.map { it.id }.toSet()
            prefs[Keys.MIN_FARE_RUPEES] = config.minFareRupees
            prefs[Keys.MAX_FARE_RUPEES] = config.maxFareRupees
            prefs[Keys.MAX_PICKUP_ENABLED] = config.maxPickupEnabled
            prefs[Keys.MAX_PICKUP_KM] = config.maxPickupKm
            prefs[Keys.MIN_RS_PER_KM_ENABLED] = config.minRsPerKmEnabled
            prefs[Keys.MIN_RS_PER_KM] = config.minRsPerKm
            prefs[Keys.MIN_RS_PER_HOUR_ENABLED] = config.minRsPerHourEnabled
            prefs[Keys.MIN_RS_PER_HOUR] = config.minRsPerHour
            prefs[Keys.ZONE_FILTER_ENABLED] = config.zoneFilterEnabled
            prefs[Keys.ALLOWED_RIDE_TYPES_JSON] = encodeRideTypes(config.allowedRideTypes)
        }
    }

    suspend fun setAlertSoundEnabled(enabled: Boolean) {
        context.azviDataStore.edit { it[Keys.ALERT_SOUND_ENABLED] = enabled }
    }

    suspend fun setAlertVibrationEnabled(enabled: Boolean) {
        context.azviDataStore.edit { it[Keys.ALERT_VIBRATION_ENABLED] = enabled }
    }

    suspend fun markOfferIdSeen(offerId: String) {
        context.azviDataStore.edit { prefs ->
            val current = (prefs[Keys.SEEN_OFFER_IDS] ?: emptySet()).toMutableSet()
            current.add(offerId)
            if (current.size > 200) {
                prefs[Keys.SEEN_OFFER_IDS] = current.toList().takeLast(150).toSet()
            } else {
                prefs[Keys.SEEN_OFFER_IDS] = current
            }
        }
    }

    suspend fun appendDebugOfferLog(entry: DebugOfferLogEntry) {
        context.azviDataStore.edit { prefs ->
            val current = decodeDebugLog(prefs[Keys.DEBUG_OFFER_LOG_JSON]).toMutableList()
            current.add(0, entry)
            prefs[Keys.DEBUG_OFFER_LOG_JSON] = encodeDebugLog(current.take(60))
        }
    }

    suspend fun clearDebugOfferLog() {
        context.azviDataStore.edit { it.remove(Keys.DEBUG_OFFER_LOG_JSON) }
    }

    private fun encodeRideTypes(map: Map<RidePlatform, Set<String>>): String {
        val json = JSONObject()
        map.forEach { (platform, types) ->
            json.put(platform.id, JSONArray(types.toList()))
        }
        return json.toString()
    }

    private fun decodeRideTypes(raw: String?): Map<RidePlatform, Set<String>> {
        val defaults = RideFilterConfig().allowedRideTypes
        if (raw.isNullOrBlank()) return defaults
        return runCatching {
            val json = JSONObject(raw)
            val result = defaults.toMutableMap()
            RidePlatform.entries.forEach { platform ->
                if (json.has(platform.id)) {
                    val arr = json.getJSONArray(platform.id)
                    val set = mutableSetOf<String>()
                    for (i in 0 until arr.length()) {
                        set.add(arr.getString(i))
                    }
                    result[platform] = set
                }
            }
            result
        }.getOrDefault(defaults)
    }

    private fun encodeDebugLog(entries: List<DebugOfferLogEntry>): String {
        val arr = JSONArray()
        entries.forEach { entry ->
            arr.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("ts", entry.timestampMillis)
                    put("platform", entry.platform.id)
                    put("summary", entry.summary)
                    put("baseFare", entry.baseFareRupees)
                    put("addOn", entry.addOnFareRupees)
                    put("effFare", entry.effectiveFareRupees)
                    put("rsPerKm", entry.rsPerKm)
                    put("matched", entry.matched)
                    put("reason", entry.reason)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeDebugLog(raw: String?): List<DebugOfferLogEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        DebugOfferLogEntry(
                            id = o.optString("id"),
                            timestampMillis = o.optLong("ts"),
                            platform = RidePlatform.fromId(o.optString("platform")),
                            summary = o.optString("summary"),
                            baseFareRupees = o.optDouble("baseFare"),
                            addOnFareRupees = o.optDouble("addOn"),
                            effectiveFareRupees = o.optDouble("effFare"),
                            rsPerKm = o.optDouble("rsPerKm"),
                            matched = o.optBoolean("matched"),
                            reason = o.optString("reason")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
