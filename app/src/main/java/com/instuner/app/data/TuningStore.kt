package com.instuner.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

private val Context.tuningDataStore by preferencesDataStore("tunings")

class TuningStore(private val context: Context) {
    private val customKey = stringPreferencesKey("custom")
    private val lastKey = stringPreferencesKey("last")
    suspend fun load(): List<Tuning> = runCatching { JSONArray(context.tuningDataStore.data.first()[customKey] ?: "[]") }.getOrDefault(JSONArray()).let { array ->
        (0 until array.length()).mapNotNull { i -> runCatching { val o = array.getJSONObject(i); Tuning(o.getString("id"), o.getString("name"), o.getString("instrument"), o.getJSONArray("midi").let { a -> (0 until a.length()).map { a.getInt(it) } }, true) }.getOrNull() }
    }
    suspend fun save(items: List<Tuning>, lastId: String) { val a = JSONArray(); items.forEach { t -> a.put(JSONObject().put("id", t.id).put("name", t.name).put("instrument", t.instrument).put("midi", JSONArray(t.midi))) }; context.tuningDataStore.edit { it[customKey] = a.toString(); it[lastKey] = lastId } }
    suspend fun lastId(): String? = context.tuningDataStore.data.first()[lastKey]
}
