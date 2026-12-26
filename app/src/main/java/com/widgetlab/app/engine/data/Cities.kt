package com.widgetlab.app.engine.data

import com.widgetlab.app.engine.trAbout
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin

/** A city the world clock can show. The position is only for working out its sunrise and sunset. */
data class City(val name: String, val zone: String, val lat: Double, val lon: Double) {
    /** The name to show. [name] is the English one it is saved and found by. */
    val shown: String get() = trAbout("city", name)
}

object Cities {
    val all: List<City> = """
        Accra;Africa/Accra;5.6;-0.2
        Amsterdam;Europe/Amsterdam;52.4;4.9
        Athens;Europe/Athens;38.0;23.7
        Auckland;Pacific/Auckland;-36.8;174.8
        Baghdad;Asia/Baghdad;33.3;44.4
        Bangkok;Asia/Bangkok;13.8;100.5
        Beijing;Asia/Shanghai;39.9;116.4
        Berlin;Europe/Berlin;52.5;13.4
        Bogotá;America/Bogota;4.7;-74.1
        Brussels;Europe/Brussels;50.8;4.4
        Buenos Aires;America/Argentina/Buenos_Aires;-34.6;-58.4
        Cairo;Africa/Cairo;30.0;31.2
        Cape Town;Africa/Johannesburg;-33.9;18.4
        Casablanca;Africa/Casablanca;33.6;-7.6
        Chicago;America/Chicago;41.9;-87.6
        Colombo;Asia/Colombo;6.9;79.9
        Copenhagen;Europe/Copenhagen;55.7;12.6
        Denver;America/Denver;39.7;-105.0
        Dhaka;Asia/Dhaka;23.8;90.4
        Doha;Asia/Qatar;25.3;51.5
        Dubai;Asia/Dubai;25.2;55.3
        Dublin;Europe/Dublin;53.3;-6.3
        Helsinki;Europe/Helsinki;60.2;24.9
        Hong Kong;Asia/Hong_Kong;22.3;114.2
        Honolulu;Pacific/Honolulu;21.3;-157.9
        Istanbul;Europe/Istanbul;41.0;29.0
        Jakarta;Asia/Jakarta;-6.2;106.8
        Kabul;Asia/Kabul;34.6;69.2
        Karachi;Asia/Karachi;24.9;67.0
        Kathmandu;Asia/Kathmandu;27.7;85.3
        Kuala Lumpur;Asia/Kuala_Lumpur;3.1;101.7
        Kuwait City;Asia/Kuwait;29.4;48.0
        Lagos;Africa/Lagos;6.5;3.4
        Lima;America/Lima;-12.0;-77.0
        Lisbon;Europe/Lisbon;38.7;-9.1
        London;Europe/London;51.5;-0.1
        Los Angeles;America/Los_Angeles;34.1;-118.2
        Madrid;Europe/Madrid;40.4;-3.7
        Manila;Asia/Manila;14.6;121.0
        Melbourne;Australia/Melbourne;-37.8;145.0
        Mexico City;America/Mexico_City;19.4;-99.1
        Moscow;Europe/Moscow;55.8;37.6
        Mumbai;Asia/Kolkata;19.1;72.9
        Nairobi;Africa/Nairobi;-1.3;36.8
        New Delhi;Asia/Kolkata;28.6;77.2
        New York;America/New_York;40.7;-74.0
        Oslo;Europe/Oslo;59.9;10.8
        Paris;Europe/Paris;48.9;2.4
        Perth;Australia/Perth;-32.0;115.9
        Prague;Europe/Prague;50.1;14.4
        Riyadh;Asia/Riyadh;24.7;46.7
        Rome;Europe/Rome;41.9;12.5
        San Francisco;America/Los_Angeles;37.8;-122.4
        Santiago;America/Santiago;-33.4;-70.7
        São Paulo;America/Sao_Paulo;-23.6;-46.6
        Seoul;Asia/Seoul;37.6;127.0
        Shanghai;Asia/Shanghai;31.2;121.5
        Singapore;Asia/Singapore;1.3;103.8
        Stockholm;Europe/Stockholm;59.3;18.1
        Sydney;Australia/Sydney;-33.9;151.2
        Taipei;Asia/Taipei;25.0;121.6
        Tashkent;Asia/Tashkent;41.3;69.2
        Tehran;Asia/Tehran;35.7;51.4
        Tokyo;Asia/Tokyo;35.7;139.7
        Toronto;America/Toronto;43.7;-79.4
        Vancouver;America/Vancouver;49.3;-123.1
        Vienna;Europe/Vienna;48.2;16.4
        Warsaw;Europe/Warsaw;52.2;21.0
        Zurich;Europe/Zurich;47.4;8.5
    """.trimIndent().lines().map { l ->
        val p = l.split(';')
        City(p[0], p[1], p[2].toDouble(), p[3].toDouble())
    }

    /** The city standing for the phone's own time zone, named after the zone if it isn't listed. */
    fun home(): City {
        val zone = ZoneId.systemDefault().id
        return all.firstOrNull { it.zone == zone }
            ?: City(zone.substringAfterLast('/').replace('_', ' '), zone, 0.0, 0.0)
    }

    fun find(id: String): City? = if (id == "home") home() else all.firstOrNull { it.name == id }

    /**
     * Sunrise and sunset on [date], to within a few minutes: declination and the equation of
     * time from the day of the year, no network. Null where the sun does not rise or set that
     * day; the flag then says which it is.
     */
    fun sun(city: City, date: LocalDate): Sun {
        val zone = ZoneId.of(city.zone)
        val n = date.dayOfYear
        val rad = Math.PI / 180
        val decl = 23.44 * rad * sin(2 * Math.PI * (284 + n) / 365)
        val b = 2 * Math.PI * (n - 81) / 364
        val eot = 9.87 * sin(2 * b) - 7.53 * cos(b) - 1.5 * sin(b)
        val lat = city.lat * rad
        val c = (sin(-0.833 * rad) - sin(lat) * sin(decl)) / (cos(lat) * cos(decl))
        if (c > 1) return Sun(null, null, alwaysUp = false)
        if (c < -1) return Sun(null, null, alwaysUp = true)
        val half = acos(c) / rad * 4
        val noon = 720 - 4 * city.lon - eot
        val midnightUtc = date.atStartOfDay(ZoneId.of("UTC"))
        fun at(min: Double): ZonedDateTime = midnightUtc.plusSeconds((min * 60).toLong()).withZoneSameInstant(zone)
        return Sun(at(noon - half), at(noon + half), alwaysUp = false)
    }

    class Sun(val rise: ZonedDateTime?, val set: ZonedDateTime?, val alwaysUp: Boolean)
}
