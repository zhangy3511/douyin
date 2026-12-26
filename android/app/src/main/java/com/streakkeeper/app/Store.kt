package com.streakkeeper.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 本机持久化：SharedPreferences（无任何联网上传）。 */
class PrefsStore(context: Context) {
    private val sp = context.getSharedPreferences("streak_keeper", Context.MODE_PRIVATE)

    fun load(): AppUi {
        val friends = mutableListOf<Friend>()
        runCatching {
            val arr = JSONArray(sp.getString(KEY_FRIENDS, "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val f = Friend.fromJson(o)
                if (f.name.isNotBlank()) friends.add(f)
            }
        }
        val settings = runCatching {
            val raw = sp.getString(KEY_SETTINGS, null)
            if (raw.isNullOrBlank()) AppSettings() else AppSettings.fromJson(JSONObject(raw))
        }.getOrDefault(AppSettings())
        val logs = mutableListOf<RunLog>()
        runCatching {
            val arr = JSONArray(sp.getString(KEY_LOGS, "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                logs.add(RunLog.fromJson(o))
            }
        }
        val lastRun = runCatching {
            sp.getString(KEY_LAST_RUN, null)?.takeIf { it.isNotBlank() }?.let { RunSummary.fromJson(JSONObject(it)) }
        }.getOrNull()
        return AppUi(
            friends = friends.distinctBy { it.name },
            settings = settings,
            logs = logs,
            lastRun = lastRun,
        )
    }

    fun saveFriends(friends: List<Friend>) {
        val arr = JSONArray()
        friends.forEach { arr.put(it.toJson()) }
        sp.edit().putString(KEY_FRIENDS, arr.toString()).apply()
    }

    fun saveSettings(settings: AppSettings) {
        sp.edit().putString(KEY_SETTINGS, settings.toJson().toString()).apply()
    }

    fun saveLogs(logs: List<RunLog>) {
        val arr = JSONArray()
        logs.take(MAX_LOGS).forEach { arr.put(it.toJson()) }
        sp.edit().putString(KEY_LOGS, arr.toString()).apply()
    }

    fun saveLastRun(run: RunSummary?) {
        sp.edit().putString(KEY_LAST_RUN, run?.toJson()?.toString() ?: "").apply()
    }

    companion object {
        private const val KEY_FRIENDS = "friends"
        private const val KEY_SETTINGS = "settings"
        private const val KEY_LOGS = "logs"
        private const val KEY_LAST_RUN = "last_run"
        const val MAX_LOGS = 200
    }
}
