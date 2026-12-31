package app.boostz.audio

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Lit chaque élément séparément : un profil abîmé est ignoré, les autres sont gardés. */
fun <T : Any> readEach(arr: JSONArray, read: (JSONObject) -> T): List<T> =
    (0 until arr.length()).mapNotNull { i -> runCatching { read(arr.getJSONObject(i)) }.getOrNull() }

/** Sauvegarde locale (SharedPreferences) de l'état, des réglages et des profils. */
class Store(context: Context) {
    private val sp = context.getSharedPreferences("boostz", Context.MODE_PRIVATE)

    fun loadState(): EqState {
        val raw = sp.getString("state", null) ?: return EqState()
        return runCatching { eqStateFromJson(JSONObject(raw)) }.getOrDefault(EqState())
    }

    fun saveState(s: EqState) {
        sp.edit().putString("state", s.toJson().toString()).apply()
    }

    fun loadSettings(): Settings {
        val raw = sp.getString("settings", null) ?: return Settings()
        return runCatching { settingsFromJson(JSONObject(raw)) }.getOrDefault(Settings())
    }

    fun saveSettings(s: Settings) {
        sp.edit().putString("settings", s.toJson().toString()).apply()
    }

    fun loadProfiles(): List<Profile> {
        val raw = sp.getString("profiles", null) ?: return emptyList()
        return runCatching {
            readEach(JSONArray(raw)) { o -> Profile(o.getString("name"), eqStateFromJson(o.getJSONObject("state"))) }
        }.getOrDefault(emptyList())
    }

    fun saveProfiles(list: List<Profile>) {
        val arr = JSONArray()
        list.forEach { p ->
            val o = JSONObject()
            o.put("name", p.name)
            o.put("state", p.state.toJson())
            arr.put(o)
        }
        sp.edit().putString("profiles", arr.toString()).apply()
    }

    fun loadDeviceProfiles(): List<DeviceProfile> {
        val raw = sp.getString("devices", null) ?: return emptyList()
        return runCatching {
            readEach(JSONArray(raw)) { o ->
                DeviceProfile(o.getString("key"), o.getString("label"), eqStateFromJson(o.getJSONObject("state")))
            }
        }.getOrDefault(emptyList())
    }

    fun saveDeviceProfiles(list: List<DeviceProfile>) {
        val arr = JSONArray()
        list.forEach { p ->
            val o = JSONObject()
            o.put("key", p.key)
            o.put("label", p.label)
            o.put("state", p.state.toJson())
            arr.put(o)
        }
        sp.edit().putString("devices", arr.toString()).apply()
    }
}
