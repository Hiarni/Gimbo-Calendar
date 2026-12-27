package de.luma.calendar.integrations

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts

object NoteLock {
    private val quiet = setOf(BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED, BiometricPrompt.BIOMETRIC_ERROR_CANCELED)
    private val missing = setOf(BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT, BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS, BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE)
    internal var prompt: (Context, String, String, () -> Unit) -> Unit = ::ask
    fun ready(context: Context): Boolean = context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    fun open(context: Context, title: String, subtitle: String, onSuccess: () -> Unit) { if (ready(context)) prompt(context, title, subtitle, onSuccess) else onSuccess() }

    private fun ask(context: Context, title: String, subtitle: String, onSuccess: () -> Unit) {
        val builder = BiometricPrompt.Builder(context).setTitle(title.ifBlank { subtitle })
        if (title.isNotBlank()) builder.setSubtitle(subtitle)
        if (Build.VERSION.SDK_INT >= 30) builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        else @Suppress("DEPRECATION") builder.setDeviceCredentialAllowed(true)
        builder.build().authenticate(CancellationSignal(), context.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
            override fun onAuthenticationError(code: Int, message: CharSequence?) {
                if (Build.VERSION.SDK_INT < 30 && code in missing && credential(context, title, subtitle, onSuccess)) return
                if (code !in quiet && !message.isNullOrBlank()) Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        })
    }

    internal fun credential(context: Context, title: String, subtitle: String, onSuccess: () -> Unit): Boolean {
        val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<ComponentActivity>().firstOrNull() ?: return false
        @Suppress("DEPRECATION") val intent = context.getSystemService(KeyguardManager::class.java)?.createConfirmDeviceCredentialIntent(title.ifBlank { subtitle }, subtitle) ?: return false
        var launcher: ActivityResultLauncher<Intent>? = null; var asked = false
        launcher = activity.activityResultRegistry.register("note-credential", ActivityResultContracts.StartActivityForResult()) { result -> launcher?.unregister(); if (asked && result.resultCode == Activity.RESULT_OK) onSuccess() }
        asked = true; launcher.launch(intent)
        return true
    }
}
