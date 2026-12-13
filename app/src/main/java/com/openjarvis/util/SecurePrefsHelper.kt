package com.openjarvis.util

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Creates hardware-backed EncryptedSharedPreferences on Android devices while
 * safely falling back when AndroidKeyStore is unavailable (e.g. JVM Robolectric tests).
 */
object SecurePrefsHelper {
    private const val TAG = "SecurePrefsHelper"

    fun get(context: Context, name: String): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                name,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            Log.w(TAG, "EncryptedSharedPreferences unavailable for $name; using private fallback", e)
            context.getSharedPreferences("${name}_fallback", Context.MODE_PRIVATE)
        }
    }
}
