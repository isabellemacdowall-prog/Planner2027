package com.isabellemacdowall.habot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/** Moon phases (Meeus, ch. 49), the night sky from a place, and the yearly meteor showers. */
object Sky {
    const val MELBOURNE_LAT = -37.81
    const val MELBOURNE_LON = 144.96
    const val SYNODIC = 29.530588853

    private fun rad(d: Double) = d * PI / 180
    private fun deg(r: Double) = r * 180 / PI
    fun jdOf(ms: Long) = ms / 86400000.0 + 2440587.5
    fun msOf(jd: Double) = ((jd - 2440587.5) * 86400000.0).toLong()

    // ---------- the moon now ----------
    /** Days since the last new moon. */
    fun age(ms: Long = System.currentTimeMillis()): Double {
        val prev = phases(ms - 32L * 86400000, ms).lastOrNull { it.kind == 0 }
        return if (prev != null) (ms - prev.ms) / 86400000.0 else ((jdOf(ms) - 2451550.09766) % SYNODIC + SYNODIC) % SYNODIC
    }

    fun illumination(ms: Long = System.currentTimeMillis()) = (1 - cos(2 * PI * age(ms) / SYNODIC)) / 2

    fun phaseName(ms: Long = System.currentTimeMillis()): String {
        val a = age(ms)
        return when {
            a < 1.0 || a > SYNODIC - 1.0 -> "New moon"
            a < 6.4 -> "Waxing crescent"
            a < 8.4 -> "First quarter"
            a < 13.8 -> "Waxing gibbous"
            a < 15.8 -> "Full moon"
            a < 21.1 -> "Waning gibbous"
            a < 23.1 -> "Last quarter"
            else -> "Waning crescent"
        }
    }

    // ---------- principal phases ----------
    /** kind: 0 new, 1 first quarter, 2 full, 3 last quarter. */
    data class Phase(val kind: Int, val ms: Long) {
        val name get() = PHASE_NAMES[kind]
    }

    val PHASE_NAMES = listOf("New moon", "First quarter moon", "Full moon", "Last quarter moon")

    private fun phaseJde(k: Double, kind: Int): Double {
        val t = k / 1236.85
        val t2 = t * t; val t3 = t2 * t; val t4 = t3 * t
        var jde = 2451550.09766 + 29.530588861 * k + 0.00015437 * t2 - 0.000000150 * t3 + 0.00000000073 * t4
        val e = 1 - 0.002516 * t - 0.0000074 * t2
        val m = rad(2.5534 + 29.10535670 * k - 0.0000014 * t2 - 0.00000011 * t3)
        val mp = rad(201.5643 + 385.81693528 * k + 0.0107582 * t2 + 0.00001238 * t3 - 0.000000058 * t4)
        val f = rad(160.7108 + 390.67050284 * k - 0.0016118 * t2 - 0.00000227 * t3 + 0.000000011 * t4)
        val o = rad(124.7746 - 1.56375588 * k + 0.0020672 * t2 + 0.00000215 * t3)
        jde += if (kind == 0 || kind == 2) {
            val a = if (kind == 0) doubleArrayOf(-0.40720, 0.17241, 0.01608, 0.01039, 0.00739, -0.00514, 0.00208)
            else doubleArrayOf(-0.40614, 0.17302, 0.01614, 0.01043, 0.00734, -0.00515, 0.00209)
            a[0] * sin(mp) + a[1] * e * sin(m) + a[2] * sin(2 * mp) + a[3] * sin(2 * f) + a[4] * e * sin(mp - m) +
                a[5] * e * sin(mp + m) + a[6] * e * e * sin(2 * m) - 0.00111 * sin(mp - 2 * f) - 0.00057 * sin(mp + 2 * f) +
                0.00056 * e * sin(2 * mp + m) - 0.00042 * sin(3 * mp) + 0.00042 * e * sin(m + 2 * f) +
                0.00038 * e * sin(m - 2 * f) - 0.00024 * e * sin(2 * mp - m) - 0.00017 * sin(o)
        } else {
            val c = -0.62801 * sin(mp) + 0.17172 * e * sin(m) - 0.01183 * e * sin(mp + m) + 0.00862 * sin(2 * mp) +
                0.00804 * sin(2 * f) + 0.00454 * e * sin(mp - m) + 0.00204 * e * e * sin(2 * m) - 0.00180 * sin(mp - 2 * f) -
                0.00070 * sin(mp + 2 * f) - 0.00040 * sin(3 * mp) - 0.00034 * e * sin(2 * mp - m) + 0.00032 * e * sin(m + 2 * f) +
                0.00032 * e * sin(m - 2 * f) - 0.00028 * e * e * sin(mp + 2 * m) + 0.00027 * e * sin(2 * mp + m) - 0.00017 * sin(o)
            val w = 0.00306 - 0.00038 * e * cos(m) + 0.00026 * cos(mp) - 0.00002 * cos(mp - m) + 0.00002 * cos(mp + m) + 0.00002 * cos(2 * f)
            c + if (kind == 1) w else -w
        }
        return jde
    }

    /** Every principal phase between two moments, in order. */
    fun phases(fromMs: Long, toMs: Long): List<Phase> {
        val year = 2000 + (jdOf(fromMs) - 2451545.0) / 365.25
        val k0 = floor((year - 2000) * 12.3685) - 1
        val out = mutableListOf<Phase>()
        var k = k0
        while (k < k0 + 200) {
            for (kind in 0..3) {
                val ms = msOf(phaseJde(k + kind * 0.25, kind))
                if (ms in fromMs until toMs) out += Phase(kind, ms)
                if (ms >= toMs) return out.sortedBy { it.ms }
            }
            k += 1.0
        }
        return out.sortedBy { it.ms }
    }

    fun nextPhases(n: Int = 4, from: Long = System.currentTimeMillis()) = phases(from, from + 40L * 86400000).take(n)

    // ---------- moon distance and supermoons ----------
    /** Earth–moon distance in km (main terms of Meeus, ch. 47; good to a few hundred km). */
    fun moonDistanceKm(ms: Long): Double {
        val t = (jdOf(ms) - 2451545.0) / 36525
        val d = rad(297.8501921 + 445267.1114034 * t)
        val m = rad(357.5291092 + 35999.0502909 * t)
        val mp = rad(134.9633964 + 477198.8675055 * t)
        val f = rad(93.2720950 + 483202.0175233 * t)
        val e = 1 - 0.002516 * t
        val terms = arrayOf(
            intArrayOf(0, 0, 1, 0, -20905355), intArrayOf(2, 0, -1, 0, -3699111), intArrayOf(2, 0, 0, 0, -2955968),
            intArrayOf(0, 0, 2, 0, -569925), intArrayOf(0, 1, 0, 0, 48888), intArrayOf(0, 0, 0, 2, -3149),
            intArrayOf(2, 0, -2, 0, 246158), intArrayOf(2, -1, -1, 0, -152138), intArrayOf(2, 0, 1, 0, -170733),
            intArrayOf(2, -1, 0, 0, -204586), intArrayOf(0, 1, -1, 0, -129620), intArrayOf(1, 0, 0, 0, 108743),
            intArrayOf(0, 1, 1, 0, 104755),
        )
        var sum = 0.0
        for (x in terms) sum += x[4] * Math.pow(e, abs(x[1]).toDouble()) * cos(x[0] * d + x[1] * m + x[2] * mp + x[3] * f)
        return 385000.56 + sum / 1000
    }

    /** A full moon closer than about 362,000 km is commonly called a supermoon. */
    fun isSupermoon(p: Phase) = p.kind == 2 && moonDistanceKm(p.ms) < 362000

    // ---------- Mercury retrograde ----------
    private fun helio(el: DoubleArray, jd: Double): Pair<Double, Double> {
        val t = (jd - 2451545.0) / 36525
        val a = el[0] + el[1] * t; val e = el[2] + el[3] * t; val i = rad(el[4] + el[5] * t)
        val l = el[6] + el[7] * t; val w = el[8] + el[9] * t; val o = el[10] + el[11] * t
        val m = rad((((l - w) % 360) + 540) % 360 - 180); val om = rad(w - o); val on = rad(o)
        var ea = m + e * sin(m)
        repeat(10) { ea -= (ea - e * sin(ea) - m) / (1 - e * cos(ea)) }
        val xp = a * (cos(ea) - e); val yp = a * Math.sqrt(1 - e * e) * sin(ea)
        val x = (cos(om) * cos(on) - sin(om) * sin(on) * cos(i)) * xp + (-sin(om) * cos(on) - cos(om) * sin(on) * cos(i)) * yp
        val y = (cos(om) * sin(on) + sin(om) * cos(on) * cos(i)) * xp + (-sin(om) * sin(on) + cos(om) * cos(on) * cos(i)) * yp
        return x to y
    }

    // JPL approximate orbital elements (J2000, per century): a, e, I, L, long. perihelion, node
    private val MERCURY = doubleArrayOf(0.38709927, 0.00000037, 0.20563593, 0.00001906, 7.00497902, -0.00594749, 252.25032350, 149472.67411175, 77.45779628, 0.16047689, 48.33076593, -0.12534081)
    private val EARTH = doubleArrayOf(1.00000261, 0.00000562, 0.01671123, -0.00004392, -0.00001531, -0.01294668, 100.46457166, 35999.37244981, 102.93768193, 0.32327364, 0.0, 0.0)

    private fun mercuryLon(jd: Double): Double {
        val (mx, my) = helio(MERCURY, jd); val (ex, ey) = helio(EARTH, jd)
        return (deg(atan2(my - ey, mx - ex)) + 360) % 360
    }

    fun mercuryRetro(date: LocalDate): Boolean {
        val jd = jdOf(date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
        val dl = ((mercuryLon(jd + 0.5) - mercuryLon(jd - 0.5)) + 540) % 360 - 180
        return dl < 0
    }

    /** The day Mercury's retrograde starts or ends after [from], looking up to [days] ahead. */
    fun nextRetroChange(from: LocalDate, days: Int = 130): LocalDate? {
        val now = mercuryRetro(from)
        for (i in 1..days) { val d = from.plusDays(i.toLong()); if (mercuryRetro(d) != now) return d }
        return null
    }

    // ---------- highlights ----------
    /** Major sky events happening now or in the next [days] days, in plain words. Empty when nothing's on. */
    fun highlights(today: LocalDate = LocalDate.now(), days: Int = 21): List<String> {
        val fmt = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM")
        val out = mutableListOf<String>()
        val zone = ZoneId.systemDefault()
        val from = today.atStartOfDay(zone).toInstant().toEpochMilli()
        phases(from, from + days * 86400000L).filter { isSupermoon(it) }.forEach { p ->
            val d = Instant.ofEpochMilli(p.ms).atZone(zone).toLocalDate()
            out += (if (d == today) "Supermoon tonight" else "Supermoon " + d.format(fmt)) + " · %,d km away".format(moonDistanceKm(p.ms).toInt())
        }
        SHOWERS.forEach { (n, m, dd) ->
            for (y in listOf(today.year, today.year + 1)) {
                val peak = LocalDate.of(y, m, dd)
                val diff = java.time.temporal.ChronoUnit.DAYS.between(today, peak)
                if (diff in -2..days.toLong()) out += n.removeSuffix(" meteor shower") + " meteors " +
                    (if (diff == 0L) "peak tonight" else if (diff < 0) "still active (peaked " + peak.format(fmt) + ")" else "peak " + peak.format(fmt))
            }
        }
        val change = nextRetroChange(today)
        if (mercuryRetro(today)) out += "Mercury retrograde" + (change?.let { " until " + it.minusDays(1).format(fmt) } ?: "")
        else if (change != null && java.time.temporal.ChronoUnit.DAYS.between(today, change) <= days) out += "Mercury retrograde from " + change.format(fmt)
        return out
    }

    // ---------- meteor showers ----------
    /** Showers worth a look from the southern hemisphere; peak nights vary by a day or so each year. */
    private val SHOWERS = listOf(
        Triple("Eta Aquariids meteor shower", 5, 6),
        Triple("Southern Delta Aquariids meteor shower", 7, 30),
        Triple("Orionids meteor shower", 10, 21),
        Triple("Geminids meteor shower", 12, 14),
    )

    fun showersOn(date: LocalDate): List<String> = SHOWERS.filter { it.second == date.monthValue && it.third == date.dayOfMonth }.map { it.first }

    fun nextShower(from: LocalDate = LocalDate.now()): Pair<String, LocalDate> =
        SHOWERS.flatMap { (n, m, d) -> listOf(n to LocalDate.of(from.year, m, d), n to LocalDate.of(from.year + 1, m, d)) }
            .filter { !it.second.isBefore(from) }.minBy { it.second }

    // ---------- constellations ----------
    /** Rough centres (RA in hours, Dec in degrees) of the well-known constellations. */
    private val CONSTELLATIONS = listOf(
        "Southern Cross (Crux)" to (12.4 to -60.0), "Centaurus" to (13.1 to -47.0), "Carina" to (8.7 to -63.0),
        "Vela" to (9.6 to -47.0), "Puppis" to (7.3 to -31.0), "Canis Major" to (6.8 to -22.0), "Orion" to (5.5 to 5.0),
        "Taurus" to (4.7 to 15.0), "Gemini" to (7.0 to 22.0), "Canis Minor" to (7.6 to 6.0), "Lepus" to (5.6 to -19.0),
        "Eridanus" to (3.3 to -29.0), "Leo" to (10.7 to 13.0), "Virgo" to (13.4 to -4.0), "Corvus" to (12.4 to -18.0),
        "Hydra" to (11.6 to -14.0), "Scorpius" to (16.9 to -27.0), "Sagittarius" to (19.1 to -28.0), "Lupus" to (15.2 to -43.0),
        "Ara" to (17.4 to -56.0), "Triangulum Australe" to (16.1 to -65.0), "Pavo" to (19.6 to -65.0), "Grus" to (22.5 to -46.0),
        "Phoenix" to (0.9 to -49.0), "Tucana" to (23.8 to -65.0), "Piscis Austrinus" to (22.3 to -31.0), "Capricornus" to (21.0 to -18.0),
        "Aquarius" to (22.3 to -11.0), "Pegasus" to (22.7 to 20.0), "Cetus" to (1.7 to -7.0), "Aries" to (2.6 to 21.0),
        "Aquila" to (19.7 to 3.0), "Ophiuchus" to (17.4 to -8.0), "Boötes" to (14.7 to 31.0), "Musca" to (12.5 to -70.0),
    )

    data class Visible(val name: String, val altitude: Double, val direction: String)

    private val DIRS = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

    /** Constellations at least [minAlt] degrees up at [ms], highest first. */
    fun visible(ms: Long, lat: Double, lon: Double, minAlt: Double = 20.0): List<Visible> {
        val d = jdOf(ms) - 2451545.0
        val lst = ((18.697374558 + 24.06570982441908 * d + lon / 15) % 24 + 24) % 24
        val p = rad(lat)
        return CONSTELLATIONS.mapNotNull { (name, rd) ->
            val h = rad((lst - rd.first) * 15)
            val dec = rad(rd.second)
            val alt = deg(asin(sin(dec) * sin(p) + cos(dec) * cos(p) * cos(h)))
            if (alt < minAlt) return@mapNotNull null
            val az = (deg(atan2(-sin(h), tan(dec) * cos(p) - sin(p) * cos(h))) + 360) % 360
            Visible(name, alt, DIRS[((az + 22.5) / 45).toInt() % 8])
        }.sortedByDescending { it.altitude }
    }

    /** Tonight at [hour] local time (or now, if that has passed and it is still dark). */
    fun tonightMs(hour: Int): Long {
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val today = LocalDate.now(zone)
        val at = today.atTime(hour.coerceIn(0, 23), 0).atZone(zone).toInstant().toEpochMilli()
        val localHour = Instant.ofEpochMilli(now).atZone(zone).hour
        return if (now > at && (localHour >= hour || localHour < 4)) now else at
    }

    fun describe(v: Visible) = v.name + " · " + (if (v.altitude > 60) "high overhead" else if (v.altitude > 35) "well up" else "low") + " " + v.direction

    // ---------- drawing ----------
    /**
     * The moon as it looks tonight, on a small starry sky. In the southern hemisphere the lit side is
     * mirrored, so a waxing moon is lit on the left.
     */
    fun moonBitmap(sizePx: Int, ms: Long, lat: Double, label: String? = null, dark: Boolean = true): Bitmap {
        val w = sizePx; val h = sizePx
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bgTop = if (dark) Color.parseColor("#0A0E24") else Color.parseColor("#2B2F63")
        val bgBottom = if (dark) Color.parseColor("#232A63") else Color.parseColor("#5B4BC4")
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, 0f, h.toFloat(), bgTop, bgBottom, Shader.TileMode.CLAMP) })
        // stars, the same each day
        val rnd = java.util.Random(LocalDate.now().toEpochDay())
        val star = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        repeat(38) {
            star.alpha = 90 + rnd.nextInt(160)
            c.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, 0.6f + rnd.nextFloat() * (w / 160f), star)
        }
        val cx = w / 2f
        val cy = if (label != null) h * 0.42f else h / 2f
        val r = w * (if (label != null) 0.27f else 0.32f)
        // soft halo
        c.drawCircle(cx, cy, r * 1.35f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#33F3E9C6") })
        // dark disc
        c.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#3A4076") })
        // lit part
        val theta = 2 * PI * age(ms) / SYNODIC
        val waning = theta > PI
        val k = cos(theta).toFloat()
        val a = abs(r * k)
        val lit = Path().apply {
            arcTo(RectF(cx - r, cy - r, cx + r, cy + r), 270f, 180f)          // right half, top to bottom
            arcTo(RectF(cx - a, cy - r, cx + a, cy + r), 90f, if (k > 0) -180f else 180f) // terminator back to top
            close()
        }
        val litPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F3E9C6") }
        c.save()
        if (waning xor (lat < 0)) c.scale(-1f, 1f, cx, cy)
        if (illumination(ms) > 0.985) c.drawCircle(cx, cy, r, litPaint) else if (illumination(ms) > 0.015) c.drawPath(lit, litPaint)
        c.restore()
        if (label != null) {
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#F1EEFF"); textSize = w * 0.085f; textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            }
            c.drawText(label, cx, h * 0.83f, tp)
            val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C9C3EA"); textSize = w * 0.068f; textAlign = Paint.Align.CENTER }
            c.drawText("${Math.round(illumination(ms) * 100)}% lit", cx, h * 0.93f, sp)
        }
        return bmp
    }
}
