package com.sequrin.cunner

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate

/** A day's log. flow: 0 none, 1 light, 2 medium, 3 heavy. */
data class DayLog(val date: LocalDate, val flow: Int = 0, val symptoms: Set<String> = emptySet(), val mood: String = "", val note: String = "") {
    val isPeriod get() = flow > 0
    val isEmpty get() = flow == 0 && symptoms.isEmpty() && mood.isEmpty() && note.isEmpty()
}

data class Contact(val name: String, val phone: String)

/** Everything the app keeps, on this phone only.
 *  - Cycle data: a JSON file in the app's private storage, excluded from backups (allowBackup=false). Never sent.
 *  - Settings: plain preferences (name as contacts hear it, the contacts, reminders, PIN hash).
 *  - The install credential for the API: encrypted preferences.
 *  The whole thing is small (a few years of daily logs is tens of kilobytes), so it is read once and written whole. */
class Store(context: Context) {
    private val file = File(context.filesDir, "cycles.json")
    private val prefs = context.getSharedPreferences("cunner", Context.MODE_PRIVATE)
    private val appContext = context.applicationContext

    /** Encrypted preferences for the install credential. Created lazily and guarded: if the keystore has lost or
     *  corrupted the master key (it happens after some lock-screen resets), the old file is dropped and a fresh one
     *  made. The credential is cheap to lose: the server simply issues another on the next 401. */
    private val secure: android.content.SharedPreferences by lazy {
        fun make() = EncryptedSharedPreferences.create(
            appContext, "cunner.secure", MasterKey.Builder(appContext).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
        try { make() } catch (e: Exception) {
            appContext.deleteSharedPreferences("cunner.secure")
            try { make() } catch (e2: Exception) { appContext.getSharedPreferences("cunner.secure.plain", Context.MODE_PRIVATE) }
        }
    }

    /** The logs by date, observable by Compose. */
    val logs = mutableStateOf<Map<LocalDate, DayLog>>(load())
    val version = mutableStateOf(0)  // bumped when settings change, so screens re-read them

    private fun load(): Map<LocalDate, DayLog> {
        if (!file.exists()) return emptyMap()
        return try {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { arr.getJSONObject(it) }.associate { o ->
                val d = LocalDate.parse(o.getString("date"))
                val sy = o.optJSONArray("symptoms")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
                d to DayLog(d, o.optInt("flow"), sy, o.optString("mood"), o.optString("note"))
            }
        } catch (e: Exception) { emptyMap() }
    }

    private fun save(map: Map<LocalDate, DayLog>) {
        val arr = JSONArray()
        map.values.sortedBy { it.date }.filter { !it.isEmpty }.forEach { l ->
            arr.put(JSONObject().put("date", l.date.toString()).put("flow", l.flow)
                .put("symptoms", JSONArray(l.symptoms.sorted())).put("mood", l.mood).put("note", l.note))
        }
        val tmp = File(file.parentFile, "cycles.json.tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(file)
    }

    fun log(date: LocalDate): DayLog = logs.value[date] ?: DayLog(date)

    fun put(log: DayLog) {
        val m = logs.value.toMutableMap()
        if (log.isEmpty) m.remove(log.date) else m[log.date] = log
        logs.value = m
        save(m)
    }

    fun togglePeriod(date: LocalDate) {
        val l = log(date)
        put(if (l.isPeriod) l.copy(flow = 0) else l.copy(flow = 2))
    }

    fun cycles(today: LocalDate = LocalDate.now()) = Cycles.from(logs.value.values.filter { it.isPeriod }.map { it.date }, today)

    /** Everything, as JSON text, for the export in settings. */
    fun export(): String = file.takeIf { it.exists() }?.readText() ?: "[]"

    fun eraseAll() {
        logs.value = emptyMap()
        file.delete()
        prefs.edit().clear().apply()
        secure.edit().clear().apply()
        version.value++
    }

    // ---- settings ----

    /** Kept as typed (the settings field writes on every keystroke); trimmed where it is used. */
    var holderName: String
        get() = prefs.getString("name", "") ?: ""
        set(v) { prefs.edit().putString("name", v).apply() }

    var contacts: List<Contact>
        get() = try {
            val a = JSONArray(prefs.getString("contacts", "[]"))
            (0 until a.length()).map { a.getJSONObject(it) }.map { Contact(it.getString("name"), it.getString("phone")) }
        } catch (e: Exception) { emptyList() }
        set(v) {
            val a = JSONArray(); v.take(MAX_CONTACTS).forEach { a.put(JSONObject().put("name", it.name).put("phone", it.phone)) }
            prefs.edit().putString("contacts", a.toString()).apply(); version.value++
        }

    var remindersOn: Boolean
        get() = prefs.getBoolean("reminders", false)
        set(v) { prefs.edit().putBoolean("reminders", v).apply(); version.value++ }

    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(v) { prefs.edit().putBoolean("onboarded", v).apply(); version.value++ }

    /** The app lock: a PIN, kept as a salted hash. */
    val lockOn: Boolean get() = prefs.contains("pin")
    fun setPin(pin: String?) {
        if (pin == null) prefs.edit().remove("pin").remove("salt").remove("biometric").apply() else {  // no PIN, nothing for biometrics to stand in for
            val salt = java.util.UUID.randomUUID().toString()
            prefs.edit().putString("salt", salt).putString("pin", hash(salt + pin)).apply()
        }
        version.value++
    }
    fun checkPin(pin: String): Boolean {
        val ok = prefs.getString("pin", null) == hash((prefs.getString("salt", "") ?: "") + pin)
        if (ok) prefs.edit().remove("pin_failures").remove("pin_locked_until").apply()
        return ok
    }

    /** Wrong PINs: after five, a wait that doubles each time (30 s, 60 s, ...). A hand-tried 4-digit PIN gets slow. */
    fun pinFailed() {
        val n = prefs.getInt("pin_failures", 0) + 1
        val e = prefs.edit().putInt("pin_failures", n)
        if (n >= 5) e.putLong("pin_locked_until", System.currentTimeMillis() + 30_000L * (1 shl (n - 5).coerceAtMost(6)))
        e.apply()
    }
    /** Milliseconds until a PIN may be tried again, or 0. */
    fun pinWait(): Long = (prefs.getLong("pin_locked_until", 0) - System.currentTimeMillis()).coerceAtLeast(0)

    /** Fingerprint or face as a way past the lock. Only meaningful while lockOn; the PIN stays as the fallback. */
    var biometricOn: Boolean
        get() = prefs.getBoolean("biometric", false)
        set(v) { prefs.edit().putBoolean("biometric", v).apply(); version.value++ }

    private fun hash(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    /** The per-install credential the API issued (Trigger.kt). */
    var installToken: String?
        get() = secure.getString("install_token", null)
        set(v) = secure.edit().apply { if (v == null) remove("install_token") else putString("install_token", v) }.apply()

    companion object {
        const val MAX_CONTACTS = 5
        val SYMPTOMS = listOf("Cramps", "Headache", "Bloating", "Backache", "Tender breasts", "Acne", "Fatigue", "Nausea", "Cravings", "Spotting")
        val MOODS = listOf("Calm", "Happy", "Irritable", "Anxious", "Sad", "Energetic", "Tired")
    }
}
