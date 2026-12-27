package de.luma.calendar.integrations

import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.widget.Toast

object NoteLock {
    private val quiet = setOf(BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED, BiometricPrompt.BIOMETRIC_ERROR_CANCELED)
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
            override fun onAuthenticationError(code: Int, message: CharSequence?) { if (code !in quiet && !message.isNullOrBlank()) Toast.makeText(context, message, Toast.LENGTH_LONG).show() }
        })
    }
}
