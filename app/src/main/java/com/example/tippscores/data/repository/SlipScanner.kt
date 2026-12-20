package com.example.tippscores.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.AppDatabase
import com.example.tippscores.data.local.KickoffClock
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.MatchStatRecord
import com.example.tippscores.domain.OcrLine
import com.example.tippscores.domain.ReadLeg
import com.example.tippscores.domain.SlipReader
import com.example.tippscores.domain.TeamStatPriors
import com.example.tippscores.domain.TodayPlan
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Calendar
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Szelvénykép szövegének felismerése a telefonon, és a meccsek megkeresése a saját meccslistában. */
object SlipScanner {

    private const val TILE = 1600
    private const val OVERLAP = 120

    /** A kép betöltése; a fotót a helyes állásba forgatja, a nagyon nagyot kicsinyíti. */
    suspend fun load(context: Context, uri: Uri): Bitmap = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, size) }
        if (size.outWidth <= 0 || size.outHeight <= 0) throw IllegalArgumentException("Ez a fájl nem kép.")
        var sample = 1
        while (size.outWidth / sample > 2400 || size.outWidth.toLong() / sample * (size.outHeight / sample) > 20_000_000L) sample *= 2
        val raw = cr.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            ?: throw IllegalArgumentException("A képet nem sikerült megnyitni.")
        val turn = try {
            cr.openInputStream(uri)?.use { s ->
                when (ExifInterface(s).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (_: Exception) {
            0f
        }
        if (turn == 0f) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(turn) }, true)
    }

    /**
     * A kép sorai, a kép saját képpontjaiban. A hosszú szelvényt szeletekben olvassa, hogy az apró betű se vesszen el;
     * a szeletek átfednek, és minden sort csak az a szelet ad vissza, amelyikbe a közepe esik.
     */
    suspend fun lines(picture: Bitmap): List<OcrLine> = withContext(Dispatchers.Default) {
        val zoom = if (picture.width < 900) 2 else 1
        val step = TILE / zoom
        val lap = OVERLAP / zoom
        val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val out = ArrayList<OcrLine>()
        try {
            var y = 0
            while (y < picture.height) {
                val end = minOf(y + step, picture.height)
                val from = maxOf(0, y - lap)
                val to = minOf(picture.height, end + lap)
                val cut = Bitmap.createBitmap(picture, 0, from, picture.width, to - from)
                val tile = if (zoom == 1) cut else Bitmap.createScaledBitmap(cut, cut.width * zoom, cut.height * zoom, true)
                out += linesIn(reader.process(InputImage.fromBitmap(tile, 0)).await(), zoom, from).filter { (it.top + it.bottom) / 2 in y until end }
                y = end
            }
        } finally {
            reader.close()
        }
        out
    }

    /** A felismert szöveg sorai; [zoom]: ennyiszeresére volt nagyítva a kép, [from]: ennyivel lejjebb kezdődik a szelet. */
    fun linesIn(text: com.google.mlkit.vision.text.Text, zoom: Int = 1, from: Int = 0): List<OcrLine> = text.textBlocks.flatMap { it.lines }.mapNotNull { l ->
        val r = l.boundingBox ?: return@mapNotNull null
        // A sarokpontokból (bal felső, jobb felső, jobb alsó, bal alsó) a sor dőlése és valódi magassága
        val c = l.cornerPoints
        val wide = if (c != null && c.size == 4) c[1].x - c[0].x else 0
        val slope = if (c != null && wide > 0) (c[1].y - c[0].y) / wide.toFloat() else 0f
        val tall = if (c != null && wide > 0) Math.hypot((c[3].x - c[0].x).toDouble(), (c[3].y - c[0].y).toDouble()).toInt() else r.bottom - r.top
        OcrLine(l.text, r.left / zoom, r.top / zoom + from, r.right / zoom, r.bottom / zoom + from, slope, tall / zoom)
    }

    /** Megosztott szöveg sorai úgy, mintha képről olvastuk volna. */
    fun linesOf(text: String): List<OcrLine> = text.lines().mapIndexed { i, t -> OcrLine(t, 0, i * 30, 1000, i * 30 + 20) }.filter { it.text.isNotBlank() }

    // ================================================================ meccsek

    private var repository: MatchRepository? = null
    private fun repo(context: Context): MatchRepository = repository ?: MatchRepository(
        AppDatabase.getDatabase(context.applicationContext).matchDao(), ApiPreferences(context.applicationContext)
    ).also { repository = it }

    /** A szelvény napja a mai naphoz képest; null, ha nem értelmezhető. */
    fun offsetOf(day: String): Int? {
        val p = day.split("-").mapNotNull { it.toIntOrNull() }
        if (p.size != 3) return null
        fun noon(c: Calendar) = c.apply { set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val there = noon(Calendar.getInstance().apply { clear(); set(p[0], p[1] - 1, p[2]) })
        return Math.round((there - noon(Calendar.getInstance())) / 86_400_000.0).toInt()
    }

    /** A kezdés perce a napon belül, helyi idő szerint (élő és befejezett meccsnél is, ha ismert). */
    fun minuteOf(m: Match): Int? = KickoffClock.get(m.id)?.let { at -> Calendar.getInstance().apply { timeInMillis = at }.let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) } }
        ?: TodayPlan.minuteOf(m.status)

    /**
     * [pool]: a közben letöltött meccsek, a kézi kereséshez. [failed]: valamelyik napot nem sikerült letölteni.
     * [records]: a befejezett meccsek szöglet-, lap- és félidős adatai, ahol a tipphez kell.
     */
    class Result(val found: List<SlipReader.Found<Match>>, val pool: List<Match>, val failed: Boolean, val records: Map<String, MatchStatRecord>)

    fun isOver(m: Match): Boolean = TipStore.isFinishedStatus(m.status) && m.homeScore != null && m.awayScore != null

    /**
     * A meccsek megkeresése. Ha a szelvényen van dátum, csak azt a napot nézi; ha nincs (TippmixPro), a mai naptól
     * előre halad, amíg minden meccs meg nem lesz, legfeljebb egy hétig. Az egy hétnél régebbi meccset a bajnokság
     * szezonjából keresi ki.
     */
    suspend fun match(context: Context, read: List<ReadLeg>): Result = withContext(Dispatchers.IO) {
        val legs = read.map { com.example.tippscores.data.local.ScanLearn.names(context, it) }
        val r = repo(context)
        val days = LinkedHashMap<Int, List<Match>>()
        var failed = false
        suspend fun day(offset: Int): List<Match> = days[offset] ?: try {
            r.fetchMatchesForDay(offset).also { days[offset] = it }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            com.example.tippscores.data.local.AppLog.warn("SlipScanner", e)
            failed = true
            emptyList<Match>().also { days[offset] = it }
        }
        val found = arrayOfNulls<SlipReader.Found<Match>>(legs.size)
        suspend fun look(i: Int, offset: Int) {
            val f = SlipReader.find(legs[i], day(offset).map { m ->
                SlipReader.Candidate(m, listOf(m.homeTeam, TeamNames.display(m.homeTeam)), listOf(m.awayTeam, TeamNames.display(m.awayTeam)), minuteOf(m))
            })
            val old = found[i]
            if (old == null || f.sure || (old.item == null && f.item != null)) found[i] = f
        }
        legs.forEachIndexed { i, leg ->
            val at = leg.day?.let(::offsetOf) ?: return@forEachIndexed
            if (at !in -7..7) return@forEachIndexed
            look(i, at)
            // Az éjfél utáni meccs az adatforrásnál még az előző naphoz tartozhat
            if (found[i]?.sure != true && (leg.minute ?: 999) < 120 && at > -7) look(i, at - 1)
        }
        for (offset in 0..6) {
            val open = legs.indices.filter { legs[it].day == null && found[it]?.sure != true }
            if (open.isEmpty()) break
            open.forEach { look(it, offset) }
        }
        val past = PastMatchService(context) { day(it) }
        legs.forEachIndexed { i, leg ->
            val at = leg.day?.let(::offsetOf) ?: return@forEachIndexed
            if (at < 0 && found[i]?.sure != true) past.find(leg).let { if (it.item != null) found[i] = it }
        }
        val records = HashMap<String, MatchStatRecord>()
        legs.forEachIndexed { i, leg ->
            val m = found[i]?.item ?: return@forEachIndexed
            val (market, outcome) = SlipReader.marketOf(leg.tips.mapNotNull { it.part })
            if (isOver(m) && BetMarkets.needsRecord(market, outcome)) (past.record(m) ?: TeamStatPriors.recordFor(m.id))?.let { records[m.id] = it }
        }
        Result(found.map { it ?: SlipReader.Found(null, false, emptyList()) }, (days.values.flatten() + past.pool).distinctBy { it.id }, failed || past.failed, records)
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
        addOnSuccessListener { c.resume(it) }
        addOnFailureListener { c.resumeWithException(it) }
        addOnCanceledListener { c.cancel() }
    }
}
