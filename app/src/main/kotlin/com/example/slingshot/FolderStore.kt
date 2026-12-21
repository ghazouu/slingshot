package com.example.slingshot

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import android.widget.EditText
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A sidebar folder: a name, an optional custom icon picture, and the apps inside it (component keys). */
data class DockFolder(
    val id: String,
    var name: String,
    var icon: String?,
    val apps: MutableList<String>
)

object FolderStore {
    private const val KEY = "folders"
    const val PREFIX = "folder:"

    fun all(p: SharedPreferences): MutableList<DockFolder> {
        val out = mutableListOf<DockFolder>()
        try {
            val a = JSONArray(p.getString(KEY, "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val apps = mutableListOf<String>()
                val arr = o.getJSONArray("apps")
                for (j in 0 until arr.length()) apps.add(arr.getString(j))
                out.add(
                    DockFolder(
                        o.getString("id"),
                        o.getString("name"),
                        o.optString("icon", "").ifEmpty { null },
                        apps
                    )
                )
            }
        } catch (e: Exception) {
            // corrupt data: start with no folders
        }
        return out
    }

    private fun save(p: SharedPreferences, list: List<DockFolder>) {
        val a = JSONArray()
        list.forEach { f ->
            val apps = JSONArray()
            f.apps.forEach { apps.put(it) }
            a.put(
                JSONObject()
                    .put("id", f.id)
                    .put("name", f.name)
                    .put("icon", f.icon ?: "")
                    .put("apps", apps)
            )
        }
        p.edit().putString(KEY, a.toString()).apply()
    }

    fun create(p: SharedPreferences, name: String): DockFolder {
        val f = DockFolder("f" + System.currentTimeMillis(), name, null, mutableListOf())
        save(p, all(p) + f)
        return f
    }

    /** Adds or replaces a folder. */
    fun put(p: SharedPreferences, folder: DockFolder) {
        val list = all(p)
        val i = list.indexOfFirst { it.id == folder.id }
        if (i >= 0) list[i] = folder else list.add(folder)
        save(p, list)
    }

    fun delete(p: SharedPreferences, id: String) {
        save(p, all(p).filter { it.id != id })
    }

    /** Every app that has a launcher icon, as (component key, label), sorted by label. */
    fun launchableApps(act: Activity): List<Pair<String, String>> {
        val pm = act.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { ri ->
                ComponentName(ri.activityInfo.packageName, ri.activityInfo.name).flattenToString() to
                    ri.loadLabel(pm).toString()
            }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
    }

    fun icon(act: Activity, key: String): Drawable? {
        val cn = ComponentName.unflattenFromString(key) ?: return null
        return try {
            act.packageManager.getActivityIcon(cn)
        } catch (e: Exception) {
            null
        }
    }

    fun label(act: Activity, key: String): String {
        val cn = ComponentName.unflattenFromString(key) ?: return "?"
        return try {
            act.packageManager.getActivityInfo(cn, 0).loadLabel(act.packageManager).toString()
        } catch (e: Exception) {
            "?"
        }
    }

    /** Default folder icon: the first four apps in a 2x2 grid. */
    fun preview(act: Activity, apps: List<String>, size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFF101820.toInt())
        val cell = size / 2
        val pad = cell / 8
        apps.take(4).forEachIndexed { i, key ->
            val d = icon(act, key) ?: return@forEachIndexed
            val x = (i % 2) * cell
            val y = (i / 2) * cell
            d.setBounds(x + pad, y + pad, x + cell - pad, y + cell - pad)
            d.draw(c)
        }
        return bmp
    }

    /** Copies a picked picture into the app's storage as this folder's icon. Returns its path. */
    fun copyIcon(act: Activity, src: Uri, id: String): String? = try {
        val dir = File(act.filesDir, "folder_icons").apply { mkdirs() }
        val dst = File(dir, "$id.jpg")
        act.contentResolver.openInputStream(src)?.use { input ->
            dst.outputStream().use { out -> input.copyTo(out) }
        } ?: return null
        dst.absolutePath
    } catch (e: Exception) {
        null
    }

    fun loadIcon(path: String): Bitmap? = try {
        BitmapFactory.decodeFile(path)
    } catch (e: Exception) {
        null
    }
}

/** A one-line text prompt, styled like the rest of the launcher dialogs. */
fun promptText(act: Activity, title: String, initial: String, onOk: (String) -> Unit) {
    val d = act.resources.displayMetrics.density
    val field = EditText(act).apply {
        setText(initial)
        isSingleLine = true
        setPadding((18 * d).toInt(), (12 * d).toInt(), (18 * d).toInt(), (12 * d).toInt())
    }
    AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle(title)
        .setView(field)
        .setPositiveButton("Save") { _, _ ->
            val t = field.text.toString().trim()
            if (t.isNotEmpty()) onOk(t)
        }
        .setNegativeButton("Cancel", null)
        .show()
}
