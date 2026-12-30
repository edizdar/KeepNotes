package com.example.keepnotes.utils

import android.app.Activity
import android.content.Context
import android.util.Base64
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.keepnotes.R
import java.security.MessageDigest
import java.security.SecureRandom

object LockManager {
    private const val PREF = "lock_prefs"
    private const val KEY_PIN = "pin_code"
    private const val KEY_PIN_HASH = "pin_code_hash"
    private const val KEY_PIN_SALT = "pin_code_salt"

    private fun hash(input: String, salt: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        val hashed = digest.digest(input.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(hashed, Base64.NO_WRAP)
    }

    fun hasPin(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        return prefs.getString(KEY_PIN_HASH, null) != null ||
            prefs.getString(KEY_PIN, null) != null
    }

    fun setPin(context: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(KEY_PIN_HASH, hash(pin, salt))
            .putString(KEY_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .remove(KEY_PIN)
            .apply()
    }

    fun checkPin(context: Context, pin: String): Boolean {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val savedHash = prefs.getString(KEY_PIN_HASH, null)
        val savedSalt = prefs.getString(KEY_PIN_SALT, null)
        if (savedHash != null && savedSalt != null) {
            val saltBytes = try {
                Base64.decode(savedSalt, Base64.NO_WRAP)
            } catch (_: Exception) {
                return false
            }
            val computed = hash(pin, saltBytes)
            return MessageDigest.isEqual(
                savedHash.toByteArray(Charsets.UTF_8),
                computed.toByteArray(Charsets.UTF_8)
            )
        }
        // Geriye uyumluluk: eski düz metin PIN varsa doğrula ve hash'e taşı
        val legacy = prefs.getString(KEY_PIN, null) ?: return false
        val matches = MessageDigest.isEqual(
            legacy.toByteArray(Charsets.UTF_8),
            pin.toByteArray(Charsets.UTF_8)
        )
        if (matches) {
            setPin(context, pin)
        }
        return matches
    }

    fun canUseBiometric(context: Context): Boolean {
        val bm = BiometricManager.from(context)
        return bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
                BiometricManager.BIOMETRIC_SUCCESS
    }

    private fun isContextAlive(context: Context): Boolean {
        return context !is Activity || (!context.isFinishing && !context.isDestroyed)
    }

    fun showSetupPinDialog(context: Context, onSet: () -> Unit) {
        if (!isContextAlive(context)) return
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(60, 20, 60, 0)
        }
        val etPin = EditText(context).apply {
            hint = context.getString(R.string.pin_hint)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                    android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        val etConfirm = EditText(context).apply {
            hint = context.getString(R.string.pin_confirm_hint)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                    android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        layout.addView(etPin)
        layout.addView(etConfirm)

        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.pin_setup_title)
            .setView(layout)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val pin = etPin.text.toString()
                val confirm = etConfirm.text.toString()
                when {
                    pin.length < 4 -> Toast.makeText(context, R.string.pin_min_len, Toast.LENGTH_SHORT).show()
                    pin != confirm -> Toast.makeText(context, R.string.pin_mismatch, Toast.LENGTH_SHORT).show()
                    else -> {
                        setPin(context, pin)
                        dialog.dismiss()
                        onSet()
                    }
                }
            }
        }
        dialog.show()
    }

    fun showUnlockDialog(
        activity: FragmentActivity,
        onSuccess: () -> Unit,
        onFail: () -> Unit = {}
    ) {
        if (!isContextAlive(activity)) return
        if (canUseBiometric(activity)) {
            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(activity, executor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_CANCELED
                    ) {
                        onFail()
                    } else {
                        showPinDialog(activity, onSuccess, onFail)
                    }
                }
                override fun onAuthenticationFailed() {}
            })
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(activity.getString(R.string.status_locked))
                .setSubtitle(activity.getString(R.string.biometric_subtitle))
                .setNegativeButtonText(activity.getString(R.string.biometric_use_pin))
                .build()
            prompt.authenticate(info)
        } else {
            showPinDialog(activity, onSuccess, onFail)
        }
    }

    private fun showPinDialog(context: Context, onSuccess: () -> Unit, onFail: () -> Unit) {
        if (!isContextAlive(context)) return
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(60, 20, 60, 0)
        }
        val etPin = EditText(context).apply {
            hint = context.getString(R.string.pin_enter_hint)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                    android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        layout.addView(etPin)

        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.status_locked)
            .setView(layout)
            .setPositiveButton(R.string.app_lock_login, null)
            .setNegativeButton(R.string.cancel, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (checkPin(context, etPin.text.toString())) {
                    dialog.dismiss()
                    onSuccess()
                } else {
                    Toast.makeText(context, R.string.pin_wrong, Toast.LENGTH_SHORT).show()
                    etPin.setText("")
                    onFail()
                }
            }
        }
        dialog.show()
    }
}
