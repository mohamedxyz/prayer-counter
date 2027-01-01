package io.github.mohamedxyz.prayercounter.data

import android.content.Context
import io.github.mohamedxyz.prayercounter.domain.Place
import java.text.Normalizer
import java.util.Locale
import kotlin.math.cos

/** Offline city list, built from GeoNames (geonames.org, CC BY 4.0). Biggest cities first. */
class City(
    val name: String,
    val arabicName: String,
    val country: String,
    val latitude: Double,
    val longitude: Double,
    val timeZone: String,
) {
    private val names = listOf(simplify(name), simplify(arabicName))
    private val searchKey = names.joinToString(" ")

    fun label(arabic: Boolean): String = arabicName.takeIf { arabic && it.isNotEmpty() } ?: name
    fun countryName(locale: Locale): String = Locale.Builder().setRegion(country).build().getDisplayCountry(locale)
    fun toPlace(arabic: Boolean) = Place(latitude, longitude, label(arabic))

    fun isExactly(simplifiedQuery: String): Boolean = simplifiedQuery in names

    fun matches(simplifiedQuery: String): Boolean =
        searchKey.startsWith(simplifiedQuery) || searchKey.contains(" $simplifiedQuery")
}

private val MARKS = Regex("\\p{M}+")

/** Ignores accents and the Arabic spelling variants people mix up when typing. */
fun simplify(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
    .replace(MARKS, "")
    .lowercase(Locale.ROOT)
    .replace('ى', 'ي').replace('ة', 'ه').replace('ک', 'ك').replace('ی', 'ي')
    .replace(" ال", " ").removePrefix("ال")
    .replace(Regex("[‘’ʼ'`]"), "")
    .trim()

class Cities(private val context: Context) {
    val all: List<City> by lazy {
        context.assets.open("cities.txt").bufferedReader().useLines { lines ->
            lines.map { it.split('|') }.filter { it.size == 6 }
                .map { City(it[0], it[1], it[2], it[3].toDouble(), it[4].toDouble(), it[5]) }
                .toList()
        }
    }

    fun search(query: String): List<City> {
        val q = simplify(query)
        if (q.isEmpty()) return emptyList()
        // Whole-name matches first, so "Najaf" comes before the larger "Najafgarh".
        return all.filter { it.matches(q) }.sortedByDescending { it.isExactly(q) }.take(30)
    }

    fun nearest(latitude: Double, longitude: Double): City = all.minBy {
        val dLat = it.latitude - latitude
        val dLon = ((it.longitude - longitude + 540) % 360 - 180) * cos(Math.toRadians(latitude))
        dLat * dLat + dLon * dLon
    }
}
