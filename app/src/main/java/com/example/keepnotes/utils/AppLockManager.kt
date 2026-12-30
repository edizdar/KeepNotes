package com.example.keepnotes.utils

import android.app.Activity
import android.content.Context
import android.text.InputType
import android.util.Base64
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.example.keepnotes.R
import java.security.MessageDigest
import java.security.SecureRandom

object AppLockManager {

    private const val PREF = "app_lock_prefs"
    private const val KEY_PASSWORD = "app_password"
    private const val KEY_PASSWORD_HASH = "app_password_hash"
    private const val KEY_SALT = "app_password_salt"
    private const val KEY_ENABLED = "app_lock_enabled"
    private const val KEY_FAIL_COUNT = "app_lock_fail_count"
    private const val KEY_LOCKOUT_UNTIL = "app_lock_lockout_until"
    private const val MAX_ATTEMPTS = 5
    private const val LOCKOUT_MS = 30_000L

    fun isEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false) && hasPassword(context)
    }

    fun hasPassword(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        return prefs.getString(KEY_PASSWORD_HASH, null) != null ||
            prefs.getString(KEY_PASSWORD, null) != null
    }

    private fun hash(input: String, salt: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        val hashed = digest.digest(input.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(hashed, Base64.NO_WRAP)
    }

    fun setPassword(context: Context, password: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hashValue = hash(password, salt)
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(KEY_PASSWORD_HASH, hashValue)
            .putString(KEY_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .remove(KEY_PASSWORD)
            .putInt(KEY_FAIL_COUNT, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .putBoolean(KEY_ENABLED, true)
            .apply()
    }

    fun clearPassword(context: Context) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .remove(KEY_PASSWORD)
            .remove(KEY_PASSWORD_HASH)
            .remove(KEY_SALT)
            .remove(KEY_FAIL_COUNT)
            .remove(KEY_LOCKOUT_UNTIL)
            .putBoolean(KEY_ENABLED, false)
            .apply()
    }

    fun checkPassword(context: Context, input: String): Boolean {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val savedHash = prefs.getString(KEY_PASSWORD_HASH, null)
        val savedSalt = prefs.getString(KEY_SALT, null)
        if (savedHash != null && savedSalt != null) {
            val saltBytes = try {
                Base64.decode(savedSalt, Base64.NO_WRAP)
            } catch (_: Exception) {
                return false
            }
            val computed = hash(input, saltBytes)
            return MessageDigest.isEqual(
                savedHash.toByteArray(Charsets.UTF_8),
                computed.toByteArray(Charsets.UTF_8)
            )
        }
        // Geriye uyumluluk: eski düz metin şifre varsa doğrula ve hash'e taşı
        val legacy = prefs.getString(KEY_PASSWORD, null) ?: return false
        val matches = MessageDigest.isEqual(
            legacy.toByteArray(Charsets.UTF_8),
            input.toByteArray(Charsets.UTF_8)
        )
        if (matches) {
            setPassword(context, input)
        }
        return matches
    }

    private fun isContextAlive(context: Context): Boolean {
        return context !is Activity || (!context.isFinishing && !context.isDestroyed)
    }

    fun showSetPasswordDialog(context: Context, onSet: () -> Unit, onCancel: () -> Unit = {}) {
        if (!isContextAlive(context)) return
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(60, 24, 60, 0)
        }
        val tvInfo = TextView(context).apply {
            text = context.getString(R.string.app_lock_set_info)
            textSize = 13f
            setPadding(0, 0, 0, 16)
        }
        val etPass = EditText(context).apply {
            hint = context.getString(R.string.app_lock_pass_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val etConfirm = EditText(context).apply {
            hint = context.getString(R.string.app_lock_confirm_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        layout.addView(tvInfo)
        layout.addView(etPass)
        layout.addView(etConfirm)

        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.app_lock_set_title)
            .setView(layout)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel) { _, _ -> onCancel() }
            .setCancelable(false)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val pass = etPass.text.toString()
                val confirm = etConfirm.text.toString()
                when {
                    pass.length < 4 -> Toast.makeText(context, R.string.app_lock_min_len, Toast.LENGTH_SHORT).show()
                    pass != confirm -> Toast.makeText(context, R.string.app_lock_mismatch, Toast.LENGTH_SHORT).show()
                    else -> {
                        setPassword(context, pass)
                        dialog.dismiss()
                        onSet()
                    }
                }
            }
        }
        dialog.show()
    }

    fun showUnlockDialog(
        context: Context,
        onSuccess: () -> Unit,
        onGoogleRecovery: () -> Unit
    ) {
        if (!isContextAlive(context)) return
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(60, 24, 60, 0)
        }
        val etPass = EditText(context).apply {
            hint = context.getString(R.string.app_lock_enter_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        layout.addView(etPass)

        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.app_name)
            .setMessage(R.string.app_lock_unlock_msg)
            .setView(layout)
            .setPositiveButton(R.string.app_lock_login, null)
            .setNeutralButton(R.string.app_lock_forgot, null)
            .setCancelable(false)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val now = System.currentTimeMillis()
                val lockoutUntil = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
                if (now < lockoutUntil) {
                    val waitSec = ((lockoutUntil - now) / 1000L) + 1L
                    Toast.makeText(context, context.getString(R.string.app_lock_lockout_wait, waitSec), Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (checkPassword(context, etPass.text.toString())) {
                    prefs.edit().putInt(KEY_FAIL_COUNT, 0).putLong(KEY_LOCKOUT_UNTIL, 0L).apply()
                    dialog.dismiss()
                    onSuccess()
                } else {
                    val fails = prefs.getInt(KEY_FAIL_COUNT, 0) + 1
                    val editor = prefs.edit().putInt(KEY_FAIL_COUNT, fails)
                    if (fails >= MAX_ATTEMPTS) {
                        editor.putLong(KEY_LOCKOUT_UNTIL, now + LOCKOUT_MS).putInt(KEY_FAIL_COUNT, 0)
                        Toast.makeText(context, R.string.app_lock_lockout_triggered, Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, R.string.app_lock_wrong, Toast.LENGTH_SHORT).show()
                    }
                    editor.apply()
                    etPass.setText("")
                }
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                dialog.dismiss()
                onGoogleRecovery()
            }
        }
        dialog.show()
    }

    fun showDisableDialog(context: Context, onDisabled: () -> Unit) {
        if (!isContextAlive(context)) return
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(60, 24, 60, 0)
        }
        val etPass = EditText(context).apply {
            hint = context.getString(R.string.app_lock_current_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        layout.addView(etPass)

        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.app_lock_disable_title)
            .setView(layout)
            .setPositiveButton(R.string.app_lock_remove_btn, null)
            .setNegativeButton(R.string.cancel, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (checkPassword(context, etPass.text.toString())) {
                    clearPassword(context)
                    dialog.dismiss()
                    onDisabled()
                } else {
                    Toast.makeText(context, R.string.app_lock_wrong, Toast.LENGTH_SHORT).show()
                    etPass.setText("")
                }
            }
        }
        dialog.show()
    }
}
