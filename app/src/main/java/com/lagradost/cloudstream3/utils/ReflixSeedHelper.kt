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

    private const val REPOS_SEEDED_KEY = "reflix_repos_seeded_v1"
    private const val PROFILES_SEEDED_KEY = "reflix_profiles_seeded_v1"

    private data class SeedRepository(val fallbackName: String, val url: String)

    private val SEEDED_REPOSITORIES = listOf(
        SeedRepository(
            "AnimeX",
            "https://raw.githubusercontent.com/Asm0d3usX/AnimeX/builds/repo.json"
        ),
        SeedRepository(
            "Nonton-Indo",
            "https://raw.githubusercontent.com/ExtremeBoyGG/nonton-indo/builds/repo.json"
        )
    )

    private val isSeeding = AtomicBoolean(false)

    /** Set Cloudflare DoH as the default without overwriting a user choice. */
    fun ensureCloudflareDns(context: Context) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        val dnsKey = context.getString(R.string.dns_pref)
        if (preferences.contains(dnsKey)) return

        preferences.edit { putInt(dnsKey, CLOUDFLARE_DNS_INDEX) }
        Log.i(TAG, "Default DNS set to Cloudflare (1.1.1.1)")
    }

    /** Apply Reflix default player settings without overwriting user choices. */
    fun ensureDefaultPlayerSettings(context: Context) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        val editor = preferences.edit()

        // Long-press speed toggle (2x hold) = true
        val speedHoldKey = context.getString(R.string.speedup_key)
        if (!preferences.contains(speedHoldKey)) editor.putBoolean(speedHoldKey, true)

        // Playback speed control = true
        val speedEnabledKey = context.getString(R.string.playback_speed_enabled_key)
        if (!preferences.contains(speedEnabledKey)) editor.putBoolean(speedEnabledKey, true)

        // Rotate video button = true
        val rotateKey = context.getString(R.string.rotate_video_key)
        if (!preferences.contains(rotateKey)) editor.putBoolean(rotateKey, true)

        // Preferred subtitle language = Indonesian (id)
        val subLangKey = context.getString(R.string.filter_sub_lang_key)
        if (!preferences.contains(subLangKey)) editor.putBoolean(subLangKey, true)

        // Double tap to pause = true (Netflix behavior)
        val doubleTapPauseKey = context.getString(R.string.double_tap_pause_enabled_key)
        if (!preferences.contains(doubleTapPauseKey)) editor.putBoolean(doubleTapPauseKey, true)

        editor.apply()
        Log.i(TAG, "Default player settings applied")
    }

    /**
     * Seed the local CloudX profiles once. Existing accounts are never replaced.
     * Esteban is kept as keyIndex 0 so it remains the built-in default account.
     */
    fun ensureDefaultProfiles(context: Context) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        if (preferences.getBoolean(PROFILES_SEEDED_KEY, false)) return

        if (DataStoreHelper.accounts.isEmpty()) {
            DataStoreHelper.accounts = arrayOf(
                DataStoreHelper.Account(
                    keyIndex = 0,
                    name = "Esteban",
                    defaultImageIndex = 0
                ),
                DataStoreHelper.Account(
                    keyIndex = 1,
                    name = "Maria",
                    defaultImageIndex = 2
                ),
                DataStoreHelper.Account(
                    keyIndex = 2,
                    name = "Enid",
                    defaultImageIndex = 4
                ),
                DataStoreHelper.Account(
                    keyIndex = 3,
                    name = "José Lopez",
                    defaultImageIndex = 5
                ),
                DataStoreHelper.Account(
                    keyIndex = 4,
                    name = "Niños",
                    defaultImageIndex = 1
                )
            )
            DataStoreHelper.selectedKeyIndex = 0
            Log.i(TAG, "Seeded 5 default profiles")
        }

        preferences.edit { putBoolean(PROFILES_SEEDED_KEY, true) }
    }

    /**
     * Register AnimeX and Nonton-Indo once, then download/load their .cs3 plugins.
     * The seed key is only written after both repositories were parsed, so a
     * failed first attempt is retried on the next launch.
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
                val registered = mutableListOf<RepositoryData>()

                SEEDED_REPOSITORIES.forEach { seed ->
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

                if (registered.size != SEEDED_REPOSITORIES.size) {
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
