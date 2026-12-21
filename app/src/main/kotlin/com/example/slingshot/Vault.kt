package com.example.slingshot

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.DialogInterface
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast

/** The vault: password gate, hidden-app manager and password change. */
object Vault {
    private val THEME = android.R.style.Theme_DeviceDefault_Dialog_Alert

    /** Asks for the vault password (or asks you to set one the first time), then runs onOk. */
    fun gate(act: Activity, onOk: () -> Unit) {
        if (!HideStore.hasPassword(act)) {
            setPasswordDialog(act, onOk)
            return
        }
        val field = passwordField(act, "Vault password")
        AlertDialog.Builder(act, THEME)
            .setTitle("Vault")
            .setView(padded(act, field))
            .setPositiveButton("Unlock") { _, _ ->
                if (HideStore.checkPassword(act, field.text.toString())) {
                    HideStore.unlockFor(5)
                    onOk()
                } else {
                    Toast.makeText(act, "Wrong password", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** The hidden-app screen. */
    fun manage(act: Activity, onChanged: () -> Unit) {
        VaultScreen.show(act, onChanged)
    }

    fun entryMenu(act: Activity, e: HideStore.Entry, onChanged: () -> Unit) {
        AlertDialog.Builder(act, THEME)
            .setTitle(appLabel(act, e.pkg))
            .setItems(arrayOf("Open", "Change schedule", "Unhide")) { _, which ->
                when (which) {
                    0 -> act.packageManager.getLaunchIntentForPackage(e.pkg)?.let { act.startActivity(it) }
                    1 -> chooseWindow(act) { w ->
                        HideStore.setEntry(act, e.pkg, w)
                        onChanged()
                    }
                    2 -> {
                        HideStore.remove(act, e.pkg)
                        onChanged()
                    }
                }
            }
            .setNegativeButton("Back", null)
            .show()
    }

    fun pickAppToHide(act: Activity, onChanged: () -> Unit) {
        val apps = FolderStore.launchableApps(act)
        val labels = apps.map { it.second }.toTypedArray()
        AlertDialog.Builder(act, THEME)
            .setTitle("Hide which app?")
            .setItems(labels) { _, which ->
                val pkg = ComponentName.unflattenFromString(apps[which].first)?.packageName ?: return@setItems
                chooseWindow(act) { w ->
                    HideStore.setEntry(act, pkg, w)
                    onChanged()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun chooseWindow(act: Activity, onPick: (Int) -> Unit) {
        AlertDialog.Builder(act, THEME)
            .setTitle("When to hide it")
            .setItems(HideStore.WINDOW_NAMES.toTypedArray()) { _, w -> onPick(w) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Sets (or changes) the vault password. Needs at least 4 characters. */
    fun setPasswordDialog(act: Activity, onDone: () -> Unit) {
        val p1 = passwordField(act, "New password (4+ characters)")
        val p2 = passwordField(act, "Repeat password")
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            addView(p1)
            addView(p2, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (8 * act.resources.displayMetrics.density).toInt() })
        }
        val dlg = AlertDialog.Builder(act, THEME)
            .setTitle("Vault password")
            .setView(padded(act, box))
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
            .create()
        dlg.setOnShowListener {
            dlg.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val a = p1.text.toString()
                val b = p2.text.toString()
                when {
                    a.length < 4 -> Toast.makeText(act, "At least 4 characters", Toast.LENGTH_SHORT).show()
                    a != b -> Toast.makeText(act, "Passwords don't match", Toast.LENGTH_SHORT).show()
                    else -> {
                        HideStore.setPassword(act, a)
                        HideStore.unlockFor(5)
                        Toast.makeText(act, "Password saved", Toast.LENGTH_SHORT).show()
                        dlg.dismiss()
                        onDone()
                    }
                }
            }
        }
        dlg.show()
    }

    private fun passwordField(ctx: Context, hint: String): EditText = EditText(ctx).apply {
        this.hint = hint
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    }

    private fun padded(ctx: Context, v: View): View {
        val d = ctx.resources.displayMetrics.density
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((18 * d).toInt(), (10 * d).toInt(), (18 * d).toInt(), 0)
            addView(v)
        }
    }

    fun appLabel(ctx: Context, pkg: String): String = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg
    }
}
