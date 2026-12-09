package com.example.tippscores.push

import android.content.Context
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.LeagueAlertStore
import com.example.tippscores.data.local.PinnedMatchStore
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Elküldi a szervernek, mit követ ez a telefon (kedvenc és szelvényes meccsek, kedvenc csapatok, ligák),
 * és hogy milyen értesítéseket kér. A szerver ez alapján küld push-t.
 */
object PushSync {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = AtomicBoolean(false)

    @Volatile
    private var lastRun = 0L

    /** Háttérben, egymás után legfeljebb 8 mp-enként (hacsak nem force). */
    fun syncAsync(context: Context, force: Boolean = false) {
        val app = context.applicationContext
        if (!PushPrefs(app).ready) return
        val now = System.currentTimeMillis()
        if (!force && now - lastRun < 8_000L) return
        if (!running.compareAndSet(false, true)) return
        lastRun = now
        scope.launch {
            try {
                sync(app)
            } catch (e: Exception) {
                AppLog.warn("PushSync", e)
            } finally {
                running.set(false)
            }
        }
    }

    suspend fun sync(context: Context): PushResult {
        val app = context.applicationContext
        val prefs = PushPrefs(app)
        if (!prefs.ready) {
            return PushResult(false, "Kapcsold be a szervert, és add meg a címet és a családi kódot")
        }
        val token = prefs.token.ifBlank { fetchToken() ?: "" }
        if (token.isBlank()) {
            return record(prefs, PushResult(false, "Nem sikerült push-tokent kérni a Google-től (van internet?)"))
        }
        prefs.token = token
        val body = buildBody(app, token)
        val result = withContext(Dispatchers.IO) {
            PushServerClient.post(prefs.baseUrl(), "/v1/follow", prefs.familyCode, body)
        }
        return record(prefs, result)
    }

    /** Próba-értesítést kér a szervertől erre a telefonra. */
    suspend fun testPush(context: Context): PushResult {
        val app = context.applicationContext
        val prefs = PushPrefs(app)
        if (!prefs.ready) {
            return PushResult(false, "Kapcsold be a szervert, és add meg a címet és a családi kódot")
        }
        val token = prefs.token.ifBlank { fetchToken() ?: "" }
        if (token.isBlank()) return PushResult(false, "Nincs push-token (van internet?)")
        prefs.token = token
        val result = withContext(Dispatchers.IO) {
            // Előbb regisztrálunk, hogy a szerver ismerje az eszközt
            val reg = PushServerClient.post(prefs.baseUrl(), "/v1/register", prefs.familyCode, JSONObject().put("token", token))
            if (!reg.ok) reg
            else PushServerClient.post(prefs.baseUrl(), "/v1/test-push", prefs.familyCode, JSONObject().put("token", token))
        }
        if (!result.ok) return result
        return if (result.body.contains("\"ok\"")) {
            PushResult(true, "A szerver elküldte a próba-értesítést. Pár másodperc múlva meg kell érkeznie.", result.body)
        } else {
            PushResult(false, "A szerver nem tudta kézbesíteni (Firebase beállítás?): " + result.body.take(80), result.body)
        }
    }

    private fun record(prefs: PushPrefs, result: PushResult): PushResult {
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        prefs.lastStatus = (if (result.ok) "✅ Szinkron rendben " else "⚠️ ") + (if (result.ok) time else result.message)
        if (result.ok) prefs.lastSyncAt = System.currentTimeMillis()
        return result
    }

    private fun buildBody(context: Context, token: String): JSONObject {
        val api = ApiPreferences(context)
        val matches = LinkedHashSet<String>()
        matches.addAll(api.favoriteMatchIds)
        try {
            SlipStore(context).slips().filter { it.status == SlipStatus.OPEN }.forEach { slip ->
                slip.legs.forEach { leg -> if (leg.matchId.isNotBlank()) matches.add(leg.matchId) }
            }
        } catch (e: Exception) {
            AppLog.warn("PushSync", e)
        }
        try {
            PinnedMatchStore(context).all().forEach { if (it.id.isNotBlank()) matches.add(it.id) }
        } catch (e: Exception) {
            AppLog.warn("PushSync", e)
        }
        val prefsJson = JSONObject()
            .put("goal", api.notifyGoal)
            .put("cancel", api.notifyGoalCancelled)
            .put("red", api.notifyRedCard)
            .put("ht", api.notifyHalfTime)
            .put("ft", api.notifyFullTime)
            .put("kickoff", api.notifyKickoff)
        return JSONObject()
            .put("token", token)
            .put("matches", JSONArray(matches.toList()))
            .put("teams", JSONArray(api.favoriteTeamNames.filter { it.isNotBlank() }))
            .put("leagues", JSONArray(LeagueAlertStore(context).all().toList()))
            .put("prefs", prefsJson)
    }

    private suspend fun fetchToken(): String? = suspendCancellableCoroutine { cont ->
        try {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (cont.isActive) cont.resume(if (task.isSuccessful) task.result else null)
            }
        } catch (e: Exception) {
            AppLog.warn("PushSync", e)
            if (cont.isActive) cont.resume(null)
        }
    }
}
