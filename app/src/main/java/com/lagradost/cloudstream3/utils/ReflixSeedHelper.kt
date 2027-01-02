package com.lagradost.cloudstream3.utils

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.lagradost.cloudstream3.MainActivity
import com.lagradost.cloudstream3.PROVIDER_STATUS_DOWN
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.mvvm.logError
import com.lagradost.cloudstream3.plugins.PluginManager
import com.lagradost.cloudstream3.plugins.RepositoryManager
import com.lagradost.cloudstream3.ui.settings.extensions.RepositoryData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One-time Reflix startup seeding.
 *
 * DNS is applied from CloudStreamApp.onCreate(), before any Requests client is
 * built. Repository/plugin seeding needs an Activity because plugin loading is
 * Activity bound, so it is triggered from the first Activity that is created.
 */
object ReflixSeedHelper {
    private const val TAG = "ReflixSeedHelper"

    /** Cloudflare is index 2 in dns_pref_values (see RequestsHelper). */
    private const val CLOUDFLARE_DNS_INDEX = 2

    private const val REPOS_SEEDED_KEY = "reflix_repos_seeded_v2"
    private const val PROFILES_SEEDED_KEY = "reflix_profiles_seeded_v2"
    private const val WATCH_STATE_MIGRATED_KEY = "reflix_watch_state_migrated_v1"
    private const val REPO_CONFIG_OVERRIDES_KEY = "reflix_seed_repo_overrides_v1"

    const val DEFAULT_HOME_SOURCE = "Netnaija"

    data class SeedRepository(val fallbackName: String, val url: String)

    private val DEFAULT_SEED_REPOSITORIES = listOf(
        SeedRepository(
            "IndoStream Repo",
            "https://raw.githubusercontent.com/TeKuma25/IndoStream/builds/repo.json"
        ),
        SeedRepository(
            "CloudX",
            "https://raw.githubusercontent.com/Asm0d3usX/CloudX/builds/repo.json"
        )
    )

    /**
     * Returns configurable seed repositories from SharedPreferences if overridden
     * (format: "Name|https://...", one per entry), falling back to defaults.
     */
    fun getConfiguredSeedRepositories(context: Context): List<SeedRepository> {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        val overrides = preferences.getStringSet(REPO_CONFIG_OVERRIDES_KEY, null)
            ?.mapNotNull { entry ->
                val parts = entry.split("|", limit = 2)
                if (parts.size == 2 && parts[1].isNotBlank()) {
                    SeedRepository(parts[0].ifBlank { "Repo" }, parts[1].trim())
                } else null
            }
            .orEmpty()
        return overrides.ifEmpty { DEFAULT_SEED_REPOSITORIES }
    }

    private val isSeeding = AtomicBoolean(false)

    /** Set Cloudflare DoH as the default without overwriting a user choice. */
    fun ensureCloudflareDns(context: Context) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        val dnsKey = context.getString(R.string.dns_pref)
        if (preferences.contains(dnsKey)) return

        preferences.edit { putInt(dnsKey, CLOUDFLARE_DNS_INDEX) }
        Log.i(TAG, "Default DNS set to Cloudflare (1.1.1.1)")
    }

    /** Set default home source (Netnaija) and default content filters (Movie & Seri TV). */
    fun ensureDefaultHomeConfig(context: Context) {
        if (DataStoreHelper.currentHomePage.isNullOrBlank()) {
            DataStoreHelper.currentHomePage = DEFAULT_HOME_SOURCE
        }
        if (DataStoreHelper.homePreference.isEmpty()) {
            DataStoreHelper.homePreference = listOf(
                com.lagradost.cloudstream3.TvType.Movie,
                com.lagradost.cloudstream3.TvType.TvSeries
            )
        }
        if (DataStoreHelper.searchPreferenceTags.isEmpty()) {
            DataStoreHelper.searchPreferenceTags = listOf(
                com.lagradost.cloudstream3.TvType.Movie,
                com.lagradost.cloudstream3.TvType.TvSeries
            )
        }
    }

    /** Ensure startup account selection is shown and biometric lock defaults to false. */
    fun ensureDefaultAccountSettings(context: Context) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        val skipKey = context.getString(R.string.skip_startup_account_select_key)
        val biometricKey = context.getString(R.string.biometric_key)
        preferences.edit {
            if (!preferences.contains(skipKey)) putBoolean(skipKey, false)
            if (!preferences.contains(biometricKey)) putBoolean(biometricKey, false)
        }
    }

    /** Normalize legacy My Reflix watch states once on upgrade. */
    fun ensureWatchStateMigration(context: Context) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        if (preferences.getBoolean(WATCH_STATE_MIGRATED_KEY, false)) return
        DataStoreHelper.migrateLegacyWatchStates()
        preferences.edit { putBoolean(WATCH_STATE_MIGRATED_KEY, true) }
    }

    /** Apply Reflix default player settings without overwriting user choices. */
    fun ensureDefaultPlayerSettings(context: Context) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        val editor = preferences.edit()

        val defaults = listOf(
            context.getString(R.string.hide_player_control_names_key) to false,
            context.getString(R.string.show_name_key) to false,
            context.getString(R.string.show_resolution_key) to false,
            context.getString(R.string.show_media_info_key) to false,
            context.getString(R.string.pip_enabled_key) to true,
            context.getString(R.string.player_resize_enabled_key) to true,
            context.getString(R.string.playback_speed_enabled_key) to false,
            context.getString(R.string.speedup_key) to true,
            context.getString(R.string.autoplay_next_key) to true,
            context.getString(R.string.enable_skip_op_from_database) to true
        )

        for ((key, value) in defaults) {
            if (!preferences.contains(key)) {
                editor.putBoolean(key, value)
            }
        }

        editor.apply()
        Log.i(TAG, "Default player settings applied")
    }

    /**
     * Seed the local Reflix profiles once. Existing custom accounts are preserved.
     * Jangkung is kept as keyIndex 0 so it remains the built-in default account.
     */
    fun ensureDefaultProfiles(context: Context) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        if (preferences.getBoolean(PROFILES_SEEDED_KEY, false)) return

        val existingNames = DataStoreHelper.accounts.map { it.name }.toSet()
        val isLegacySeed = existingNames == setOf("Esteban", "Maria", "Enid", "José Lopez", "Niños")

        if (DataStoreHelper.accounts.isEmpty() || isLegacySeed) {
            DataStoreHelper.accounts = arrayOf(
                DataStoreHelper.Account(
                    keyIndex = 0,
                    name = "Jangkung",
                    defaultImageIndex = 0
                ),
                DataStoreHelper.Account(
                    keyIndex = 1,
                    name = "Drakor",
                    defaultImageIndex = 2
                ),
                DataStoreHelper.Account(
                    keyIndex = 2,
                    name = "Nyobain Film",
                    defaultImageIndex = 4
                )
            )
            DataStoreHelper.selectedKeyIndex = 0
            Log.i(TAG, "Seeded 3 default profiles (Jangkung, Drakor, Nyobain Film)")
        }

        preferences.edit { putBoolean(PROFILES_SEEDED_KEY, true) }
    }

    /**
     * Register configured repositories (IndoStream Repo & CloudX) once, then
     * download/load their .cs3 plugins.
     */
    fun seedRepositoriesIfNeeded(activity: Activity) {
        if (!isSeeding.compareAndSet(false, true)) return

        val context = activity.applicationContext
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        if (preferences.getBoolean(REPOS_SEEDED_KEY, false)) {
            isSeeding.set(false)
            return
        }

        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            try {
                // Remove legacy nonton-indo repository if present from older installs
                RepositoryManager.getRepositories()
                    .filter { it.url.contains("nonton-indo", ignoreCase = true) }
                    .forEach { RepositoryManager.removeRepository(context, it) }

                val seedRepos = getConfiguredSeedRepositories(context)
                val registered = mutableListOf<RepositoryData>()

                seedRepos.forEach { seed ->
                    val parsed = RepositoryManager.parseRepository(seed.url)
                    if (parsed == null) {
                        Log.w(TAG, "Could not parse repository ${seed.fallbackName}: ${seed.url}")
                        return@forEach
                    }

                    val repository = RepositoryData(
                        iconUrl = parsed.iconUrl,
                        name = parsed.name.ifBlank { seed.fallbackName },
                        url = seed.url
                    )
                    RepositoryManager.addRepository(repository)
                    registered += repository
                }

                if (registered.size != seedRepos.size) {
                    Log.w(TAG, "Repository seeding incomplete; retrying on next launch")
                    isSeeding.set(false)
                    return@launch
                }

                registered.distinctBy { it.url }.forEach { repository ->
                    val plugins = RepositoryManager.getRepoPlugins(repository)
                        .orEmpty()
                        .distinctBy { it.plugin.url }
                        .filter { it.plugin.status != PROVIDER_STATUS_DOWN }

                    if (plugins.isEmpty()) {
                        Log.w(TAG, "No plugins found in ${repository.name}")
                        return@forEach
                    }

                    plugins.forEach { wrapper ->
                        val loaded = PluginManager.downloadPlugin(
                            activity = activity,
                            pluginUrl = wrapper.plugin.url,
                            pluginHash = wrapper.plugin.fileHash,
                            internalName = wrapper.plugin.internalName,
                            repositoryUrl = repository.url,
                            loadPlugin = true
                        )
                        if (!loaded) {
                            Log.w(TAG, "Failed to install ${wrapper.plugin.name}")
                        }
                    }
                }

                // Make sure every downloaded online plugin is registered as a provider.
                PluginManager.___DO_NOT_CALL_FROM_A_PLUGIN_loadAllOnlinePlugins(activity)
                MainActivity.afterPluginsLoadedEvent.invoke(true)

                preferences.edit { putBoolean(REPOS_SEEDED_KEY, true) }
                Log.i(TAG, "Seeded repositories and plugins on first launch")
            } catch (t: Throwable) {
                isSeeding.set(false)
                logError(t)
            }
        }
    }
}
