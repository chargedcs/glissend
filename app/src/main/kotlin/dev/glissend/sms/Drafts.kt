package dev.glissend.sms

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.edit
import dev.glissend.ui.ComposerFields
import org.json.JSONArray
import org.json.JSONException

internal class Drafts(context: Context) {
    private val provider = context.contentResolver
    private val preferences = context.getSharedPreferences("drafts", Context.MODE_PRIVATE)

    fun open(key: String, address: String = ""): ComposerFields {
        val saved = preferences.getString(key, null) ?: return ComposerFields(address)
        return try {
            val fields = JSONArray(saved)
            ComposerFields(address.ifEmpty { fields.getString(0) }, fields.getString(1), photo = photoUri(fields))
        } catch (_: JSONException) {
            ComposerFields(address)
        }
    }

    fun retainPhoto(uri: Uri): Boolean = try {
        provider.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        true
    } catch (_: SecurityException) {
        false
    }

    fun save(key: String, address: String, body: String, photo: Uri?): Boolean {
        if (photo == null && body.isEmpty() && (key != "new" || address.isEmpty())) return clear(key)
        val value = JSONArray().put(address).put(body).put(photo?.toString()).toString()
        return update(key, value, photo)
    }

    fun clear(key: String): Boolean = update(key, null, null)

    fun delete(key: String): Boolean {
        val previous = photoUri(preferences.getString(key, null))
        if (!preferences.edit().remove(key).commit()) return false
        releaseUnreferencedPhoto(previous)
        return true
    }

    private fun update(key: String, value: String?, replacement: Uri?): Boolean {
        val old = preferences.getString(key, null)
        if (old == value) return true
        val previous = photoUri(old)
        if (previous == replacement) {
            preferences.edit { putString(key, value) }
            return true
        }
        // Keep the previous photo readable until its draft reference is durable.
        if (!preferences.edit().putString(key, value).commit()) {
            preferences.edit { putString(key, old) }
            releaseUnreferencedPhoto(replacement)
            return false
        }
        releaseUnreferencedPhoto(previous)
        return true
    }

    private fun releaseUnreferencedPhoto(photo: Uri?) {
        if (photo != null && preferences.all.values.none { photoUri(it as? String) == photo }) {
            try {
                provider.releasePersistableUriPermission(photo, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // The picker grant was already revoked.
            }
        }
    }

    private fun photoUri(saved: String?): Uri? =
        saved?.let { runCatching { photoUri(JSONArray(it)) }.getOrNull() }

    private fun photoUri(fields: JSONArray): Uri? =
        fields.optString(2).takeIf { it.startsWith("content://") }?.let(Uri::parse)
}
