package dev.glissend.sms

import android.content.Context
import androidx.core.content.edit
import dev.glissend.ui.ComposerFields
import org.json.JSONArray
import org.json.JSONException

internal class Drafts(context: Context) {
    private val preferences = context.getSharedPreferences("drafts", Context.MODE_PRIVATE)

    fun open(key: String, address: String = ""): ComposerFields {
        val saved = preferences.getString(key, null) ?: return ComposerFields(address)
        return try {
            val fields = JSONArray(saved)
            ComposerFields(address.ifEmpty { fields.getString(0) }, fields.getString(1))
        } catch (_: JSONException) {
            ComposerFields(address)
        }
    }

    fun save(key: String, address: String, body: String) {
        if (body.isEmpty() && (key != "new" || address.isEmpty())) {
            clear(key)
        } else {
            val value = JSONArray().put(address).put(body).toString()
            if (preferences.getString(key, null) != value) preferences.edit { putString(key, value) }
        }
    }

    fun clear(key: String) {
        if (preferences.contains(key)) preferences.edit { remove(key) }
    }
}
