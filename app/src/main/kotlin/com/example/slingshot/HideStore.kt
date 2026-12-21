package com.example.slingshot

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Calendar

/** Apps hidden on a schedule, plus the vault password (stored as a salted hash, never in plain text). */
object HideStore {
    const val ALWAYS = 0
    const val NIGHT = 1
    const val DAY = 2
    val WINDOW_NAMES = listOf("Always hidden", "Night (22:00–07:00)", "Daytime (09:00–18:00)")

    private const val KEY_LIST = "hide_list"
    private const val KEY_HASH = "vault_hash"
    private const val KEY_SALT = "vault_salt"

    @Volatile
    private var unlockedUntil = 0L

    data class Entry(val pkg: String, val window: Int)

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences("astral", Context.MODE_PRIVATE)

    fun entries(ctx: Context): MutableList<Entry> {
        val out = mutableListOf<Entry>()
        try {
            val a = JSONArray(prefs(ctx).getString(KEY_LIST, "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(Entry(o.getString("pkg"), o.optInt("win", ALWAYS)))
            }
        } catch (e: Exception) {
            // corrupt list: treat as empty
        }
        return out
    }

    private fun save(ctx: Context, list: List<Entry>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("pkg", it.pkg).put("win", it.window)) }
        prefs(ctx).edit().putString(KEY_LIST, a.toString()).apply()
    }

    fun setEntry(ctx: Context, pkg: String, window: Int) {
        val list = entries(ctx).filter { it.pkg != pkg }.toMutableList()
        list.add(Entry(pkg, window))
        save(ctx, list)
    }

    fun remove(ctx: Context, pkg: String) {
        save(ctx, entries(ctx).filter { it.pkg != pkg })
    }

    fun inWindow(window: Int, now: Calendar): Boolean {
        val m = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        return when (window) {
            NIGHT -> m >= 22 * 60 || m < 7 * 60
            DAY -> m >= 9 * 60 && m < 18 * 60
            else -> true
        }
    }

    /** Hidden right now: on the list, inside its window, and the vault isn't temporarily unlocked. */
    fun isHidden(ctx: Context, pkg: String): Boolean {
        if (System.currentTimeMillis() < unlockedUntil) return false
        val e = entries(ctx).firstOrNull { it.pkg == pkg } ?: return false
        return inWindow(e.window, Calendar.getInstance())
    }

    fun unlockFor(minutes: Int) {
        unlockedUntil = System.currentTimeMillis() + minutes * 60_000L
    }

    fun hasPassword(ctx: Context): Boolean = prefs(ctx).getString(KEY_HASH, null) != null

    fun setPassword(ctx: Context, pw: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
        prefs(ctx).edit().putString(KEY_SALT, salt).putString(KEY_HASH, digest(salt, pw)).apply()
    }

    fun checkPassword(ctx: Context, pw: String): Boolean {
        val salt = prefs(ctx).getString(KEY_SALT, null) ?: return false
        return digest(salt, pw) == prefs(ctx).getString(KEY_HASH, null)
    }

    private fun digest(salt: String, pw: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest((salt + pw).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
