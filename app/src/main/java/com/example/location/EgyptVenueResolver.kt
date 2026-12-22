package com.example.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.os.Build
import android.os.SystemClock
import com.example.data.StudioArabicSearch
import com.example.data.StudioDigits
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class ResolvedVenueLocation(
    val lat: Double,
    val lng: Double,
    val radiusMeters: Int,
    val matchedName: String = "",
    val source: String = "landmark"
)

data class DeviceLocationFix(
    val lat: Double,
    val lng: Double,
    val accuracyMeters: Float = 0f,
    /** When the phone was at this place. The last known position can be hours old. */
    val atMillis: Long = System.currentTimeMillis()
) {
    fun isFresh(nowMillis: Long = System.currentTimeMillis()): Boolean =
        nowMillis - atMillis <= MAX_FRESH_AGE_MILLIS

    private companion object {
        const val MAX_FRESH_AGE_MILLIS = 2L * 60L * 1000L
    }
}

/** When this position was taken, by the phone's clock (the satellites' own time can differ from it). */
internal fun Location.takenAtMillis(): Long =
    System.currentTimeMillis() -
        ((SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos) / 1_000_000L).coerceAtLeast(0L)

object EgyptVenueResolver {
    const val LARGE_LANDMARK_RADIUS_METERS = 400
    const val STANDARD_VENUE_RADIUS_METERS = 250

    private data class LandmarkEntry(
        val canonicalName: String,
        val lat: Double,
        val lng: Double,
        val radiusMeters: Int,
        val aliases: List<String>
    )

    private val EGYPT_LANDMARKS: List<LandmarkEntry> = listOf(
        // Major outdoor landmarks (400m–450m)
        LandmarkEntry(
            canonicalName = "قلعة صلاح الدين",
            lat = 30.0290,
            lng = 31.2599,
            radiusMeters = LARGE_LANDMARK_RADIUS_METERS,
            aliases = listOf("قلعة صلاح الدين", "القلعة", "قلعه صلاح الدين", "القلعه", "saladin citadel", "cairo citadel", "citadel")
        ),
        LandmarkEntry(
            canonicalName = "حديقة الأزهر",
            lat = 30.0407,
            lng = 31.2647,
            radiusMeters = LARGE_LANDMARK_RADIUS_METERS,
            aliases = listOf("حديقة الأزهر", "حديقه الازهر", "الأزهر بارك", "الازهر بارك", "al azhar park", "azhar park")
        ),
        LandmarkEntry(
            canonicalName = "أهرامات الجيزة",
            lat = 29.9792,
            lng = 31.1342,
            radiusMeters = 450,
            aliases = listOf("أهرامات الجيزة", "اهرامات الجيزه", "الأهرامات", "الاهرامات", "الهرم", "pyramids", "giza pyramids")
        ),
        LandmarkEntry(
            canonicalName = "حديقة الميريلاند",
            lat = 30.0956,
            lng = 31.3208,
            radiusMeters = LARGE_LANDMARK_RADIUS_METERS,
            aliases = listOf("حديقة الميريلاند", "الميريلاند", "ميريلاند", "merryland park", "merryland")
        ),
        LandmarkEntry(
            canonicalName = "فاميلي بارك",
            lat = 30.0757,
            lng = 31.5030,
            radiusMeters = LARGE_LANDMARK_RADIUS_METERS,
            aliases = listOf("فاميلي بارك", "حديقة الأسرة", "حديقه الاسره", "family park", "rehab family park")
        ),
        LandmarkEntry(
            canonicalName = "شارع المعز",
            lat = 30.0505,
            lng = 31.2615,
            radiusMeters = LARGE_LANDMARK_RADIUS_METERS,
            aliases = listOf("شارع المعز", "المعز لدين الله", "المعز", "al muizz", "muizz street", "el moez")
        ),
        LandmarkEntry(
            canonicalName = "الحديقة الدولية",
            lat = 30.0493,
            lng = 31.3372,
            radiusMeters = LARGE_LANDMARK_RADIUS_METERS,
            aliases = listOf("الحديقة الدولية", "الحديقه الدوليه", "international park")
        ),
        LandmarkEntry(
            canonicalName = "القناطر الخيرية",
            lat = 30.1931,
            lng = 31.1342,
            radiusMeters = LARGE_LANDMARK_RADIUS_METERS,
            aliases = listOf("القناطر الخيرية", "القناطر", "el qanater", "qanater")
        ),
        LandmarkEntry(
            canonicalName = "المتحف المصري الكبير",
            lat = 29.9949,
            lng = 31.1194,
            radiusMeters = LARGE_LANDMARK_RADIUS_METERS,
            aliases = listOf("المتحف المصري الكبير", "المتحف الكبير", "grand egyptian museum")
        ),
        LandmarkEntry(
            canonicalName = "قصر المنتزه",
            lat = 31.2885,
            lng = 30.0160,
            radiusMeters = 450,
            aliases = listOf("حدائق المنتزه", "قصر المنتزه", "المنتزه", "montaza palace", "montaza")
        ),
        LandmarkEntry(
            canonicalName = "قلعة قايتباي",
            lat = 31.2140,
            lng = 29.8856,
            radiusMeters = LARGE_LANDMARK_RADIUS_METERS,
            aliases = listOf("قلعة قايتباي", "قلعه قايتباي", "قايتباي", "qaitbay citadel", "qaitbay")
        ),
        LandmarkEntry(
            canonicalName = "مكتبة الإسكندرية",
            lat = 31.2089,
            lng = 29.9092,
            radiusMeters = 350,
            aliases = listOf("مكتبة الإسكندرية", "مكتبه الاسكندريه", "bibliotheca alexandrina")
        ),
        LandmarkEntry(
            canonicalName = "كايرو فيستيفال سيتي",
            lat = 30.0294,
            lng = 31.4079,
            radiusMeters = LARGE_LANDMARK_RADIUS_METERS,
            aliases = listOf("كايرو فيستيفال سيتي", "كايرو فيستيفال", "cairo festival city", "cfc")
        ),
        LandmarkEntry(
            canonicalName = "حديقة الأورمان",
            lat = 30.0289,
            lng = 31.2130,
            radiusMeters = LARGE_LANDMARK_RADIUS_METERS,
            aliases = listOf("حديقة الأورمان", "حديقه الاورمان", "الأورمان", "orman garden", "orman park")
        ),
        LandmarkEntry(
            canonicalName = "حديقة الحرية",
            lat = 30.0443,
            lng = 31.2249,
            radiusMeters = 350,
            aliases = listOf("حديقة الحرية", "حديقه الحريه", "al horreya garden")
        ),

        // Palaces, cultural venues, major hotels & wedding halls (250m)
        LandmarkEntry(
            canonicalName = "قصر البارون",
            lat = 30.0867,
            lng = 31.3303,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("قصر البارون", "البارون", "baron empain palace", "baron palace")
        ),
        LandmarkEntry(
            canonicalName = "قصر عابدين",
            lat = 30.0422,
            lng = 31.2485,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("قصر عابدين", "عابدين", "abdeen palace")
        ),
        LandmarkEntry(
            canonicalName = "قصر محمد علي بالمنيل",
            lat = 30.0268,
            lng = 31.2292,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("قصر محمد علي", "قصر المنيل", "manial palace", "mohamed ali palace")
        ),
        LandmarkEntry(
            canonicalName = "قصر الأمير طاز",
            lat = 30.0329,
            lng = 31.2554,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("قصر الأمير طاز", "قصر الامير طاز", "الامير طاز", "prince taz palace")
        ),
        LandmarkEntry(
            canonicalName = "بيت السحيمي",
            lat = 30.0528,
            lng = 31.2625,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("بيت السحيمي", "السحيمي", "bayt al suhaymi", "suhaymi")
        ),
        LandmarkEntry(
            canonicalName = "قصر عائشة فهمي",
            lat = 30.0643,
            lng = 31.2189,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("قصر عائشة فهمي", "قصر عائشه فهمي", "aisha fahmy palace")
        ),
        LandmarkEntry(
            canonicalName = "دار الأوبرا المصرية",
            lat = 30.0426,
            lng = 31.2241,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("دار الأوبرا المصرية", "دار الاوبرا", "الأوبرا", "cairo opera house", "opera house")
        ),
        LandmarkEntry(
            canonicalName = "فندق الماسة",
            lat = 30.0622,
            lng = 31.3204,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("قاعة الماسة", "قاعه الماسه", "فندق الماسة", "فندق الماسه", "الماسة", "al masa hotel", "al masa")
        ),
        LandmarkEntry(
            canonicalName = "فندق نايل ريتز كارلتون",
            lat = 30.0459,
            lng = 31.2323,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("نايل ريتز كارلتون", "ريتز كارلتون", "nile ritz carlton", "ritz carlton")
        ),
        LandmarkEntry(
            canonicalName = "فورسيزونز نايل بلازا",
            lat = 30.0363,
            lng = 31.2295,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("فورسيزونز نايل بلازا", "فور سيزونز نايل بلازا", "نايل بلازا", "four seasons nile plaza")
        ),
        LandmarkEntry(
            canonicalName = "فورسيزونز فرست ريزيدنس",
            lat = 30.0238,
            lng = 31.2170,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("فورسيزونز الجيزة", "فرست ريزيدنس", "four seasons first residence")
        ),
        LandmarkEntry(
            canonicalName = "فندق ماريوت الزمالك",
            lat = 30.0569,
            lng = 31.2245,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("ماريوت الزمالك", "فندق ماريوت الزمالك", "cairo marriott", "marriott zamalek")
        ),
        LandmarkEntry(
            canonicalName = "جي دبليو ماريوت",
            lat = 30.0748,
            lng = 31.4342,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("جي دبليو ماريوت", "jw marriott")
        ),
        LandmarkEntry(
            canonicalName = "فيرمونت نايل سيتي",
            lat = 30.0715,
            lng = 31.2278,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("فيرمونت نايل سيتي", "فيرمونت", "fairmont nile city", "fairmont")
        ),
        LandmarkEntry(
            canonicalName = "كمبينسكي النيل",
            lat = 30.0385,
            lng = 31.2305,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("كمبينسكي النيل", "كمبينسكي", "kempinski nile", "kempinski")
        ),
        LandmarkEntry(
            canonicalName = "دوسيت ثاني ليك فيو",
            lat = 30.0258,
            lng = 31.4631,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("دوسيت ثاني", "دوسيت", "dusit thani")
        ),
        LandmarkEntry(
            canonicalName = "رويال مكسيم بالاس كمبينسكي",
            lat = 30.0439,
            lng = 31.4694,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("رويال مكسيم", "royal maxim")
        ),
        LandmarkEntry(
            canonicalName = "دار الدفاع الجوي",
            lat = 30.0216,
            lng = 31.3666,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("دار الدفاع الجوي", "الدفاع الجوي", "air defense house")
        ),
        LandmarkEntry(
            canonicalName = "دار القوات الجوية",
            lat = 30.0764,
            lng = 31.3220,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("دار القوات الجوية", "القوات الجوية", "air force house")
        ),
        LandmarkEntry(
            canonicalName = "دار المشاة",
            lat = 30.0789,
            lng = 31.3212,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("دار المشاة", "دار المشاه", "infantry house")
        ),
        LandmarkEntry(
            canonicalName = "دار الحرس الجمهوري",
            lat = 30.0825,
            lng = 31.3237,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("دار الحرس الجمهوري", "الحرس الجمهوري")
        ),
        LandmarkEntry(
            canonicalName = "نادي الشرطة بالجزيرة",
            lat = 30.0562,
            lng = 31.2295,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("دار الشرطة", "نادي الشرطة", "نادي الشرطه")
        ),
        LandmarkEntry(
            canonicalName = "سان ستيفانو جراند بلازا",
            lat = 31.2456,
            lng = 29.9669,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("سان ستيفانو", "فورسيزونز سان ستيفانو", "san stefano")
        ),
        LandmarkEntry(
            canonicalName = "ساقية الصاوي",
            lat = 30.0628,
            lng = 31.2194,
            radiusMeters = STANDARD_VENUE_RADIUS_METERS,
            aliases = listOf("ساقية الصاوي", "ساقيه الصاوي", "el sawy culturewheel")
        )
    )

    private val NORMALIZED_LANDMARK_INDEX: List<Pair<String, LandmarkEntry>> by lazy {
        EGYPT_LANDMARKS
            .flatMap { entry ->
                entry.aliases.map { alias -> StudioArabicSearch.normalize(alias) to entry }
            }
            .filter { it.first.isNotEmpty() }
            // Match longest/most-specific alias first (e.g., "فورسيزونز نايل بلازا" before shorter aliases)
            .sortedByDescending { it.first.length }
    }

    private val LARGE_OUTDOOR_HINTS = listOf(
        "حديق", "بارك", "قلع", "اهرام", "منتزه", "متحف", "مول", "park", "citadel", "pyramid", "garden", "museum"
    )

    private const val MAPS_HTTP_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"

    private val mapsHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6L, TimeUnit.SECONDS)
            .readTimeout(6L, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val MAPS_AT_COORDS_REGEX =
        Regex("""@(-?\d{1,2}\.\d+)(?:,|%2C)(-?\d{1,3}\.\d+)""", RegexOption.IGNORE_CASE)
    private val MAPS_QUERY_COORDS_REGEX =
        Regex("""(?:[?&](?:q|query|ll|destination|center)=)(-?\d{1,2}\.\d+)\s*(?:,|%2C)\s*(-?\d{1,3}\.\d+)""", RegexOption.IGNORE_CASE)
    private val MAPS_3D4D_COORDS_REGEX =
        Regex("""!3d(-?\d{1,2}\.\d+)!4d(-?\d{1,3}\.\d+)""")
    private val MAPS_EMBEDDED_ARRAY_COORDS_REGEX =
        Regex("""\[null,null,(-?\d{1,2}\.\d{3,}),(-?\d{1,3}\.\d{3,})\]""")
    private val PLAIN_COORDS_REGEX =
        Regex("""^\s*(-?\d{1,2}\.\d+)\s*[,،\s]\s*(-?\d{1,3}\.\d+)\s*$""")
    private val EMBEDDED_COMMA_COORDS_REGEX =
        Regex("""(-?\d{1,2}\.\d{3,})\s*[,،]\s*(-?\d{1,3}\.\d{3,})""")
    private val GOOGLE_MAPS_URL_REGEX =
        Regex(
            """https?://(?:maps\.app\.goo\.gl|goo\.gl/maps|g\.co/kgs|(?:www\.|maps\.)?google\.com(?:\.[a-z]{2})?/maps)\S*""",
            RegexOption.IGNORE_CASE
        )
    private val MAPS_PLACE_PATH_REGEX =
        Regex("""/maps/place/([^/?#]+)""", RegexOption.IGNORE_CASE)
    private val MAPS_QUERY_TEXT_REGEX =
        Regex("""[?&](?:q|query)=([^&#]+)""", RegexOption.IGNORE_CASE)

    fun isValidCoordinates(lat: Double, lng: Double): Boolean =
        !lat.isNaN() && !lng.isNaN() &&
            lat in -90.0..90.0 && lng in -180.0..180.0 &&
            !(lat == 0.0 && lng == 0.0)

    fun isInsideEgyptBounds(lat: Double, lng: Double): Boolean =
        lat in 21.5..32.0 && lng in 24.5..37.2

    fun inferRadiusMeters(rawLocation: String): Int {
        val norm = StudioArabicSearch.normalize(rawLocation)
        return if (LARGE_OUTDOOR_HINTS.any { norm.contains(it) }) {
            LARGE_LANDMARK_RADIUS_METERS
        } else {
            STANDARD_VENUE_RADIUS_METERS
        }
    }

    fun extractGoogleMapsUrl(rawInput: String): String? {
        val clean = rawInput.trim()
        if (clean.isEmpty()) return null
        return GOOGLE_MAPS_URL_REGEX.find(clean)?.value
            ?.trimEnd('.', ',', ')', ']', '،', '؛')
            ?.takeIf { it.isNotBlank() }
    }

    fun extractPlaceNameFromMapsUrl(url: String): String? {
        val clean = url.trim()
        if (clean.isEmpty()) return null
        val rawSegment = MAPS_PLACE_PATH_REGEX.find(clean)?.groupValues?.getOrNull(1)
            ?: MAPS_QUERY_TEXT_REGEX.find(clean)?.groupValues?.getOrNull(1)
            ?: return null
        val decoded = runCatching {
            URLDecoder.decode(rawSegment.replace("+", " "), "UTF-8")
        }.getOrDefault(rawSegment.replace("+", " ")).trim()
        if (decoded.isEmpty()) return null
        val normDigits = StudioDigits.normalizeToLatin(decoded).trim()
        if (PLAIN_COORDS_REGEX.matchEntire(normDigits) != null) return null
        return decoded.take(150)
    }

    /**
     * Parses raw GPS coordinates or any standard Google Maps URL (`@lat,lng`, `q=lat,lng`, `center=lat%2Clng`, `!3d..!4d..`).
     */
    fun parseGoogleMapsUrlOrCoords(
        rawInput: String,
        defaultRadiusMeters: Int? = null
    ): ResolvedVenueLocation? =
        parseMapsCoordinatesInternal(rawInput, defaultRadiusMeters, allowStandalonePlain = true)

    private fun parseMapsCoordinatesInternal(
        rawInput: String,
        defaultRadiusMeters: Int?,
        allowStandalonePlain: Boolean
    ): ResolvedVenueLocation? {
        val clean = StudioDigits.normalizeToLatin(rawInput).trim()
        if (clean.isEmpty()) return null
        val match = MAPS_3D4D_COORDS_REGEX.find(clean)
            ?: MAPS_AT_COORDS_REGEX.find(clean)
            ?: MAPS_QUERY_COORDS_REGEX.find(clean)
            ?: MAPS_EMBEDDED_ARRAY_COORDS_REGEX.find(clean)
            ?: if (allowStandalonePlain) {
                PLAIN_COORDS_REGEX.matchEntire(clean) ?: EMBEDDED_COMMA_COORDS_REGEX.find(clean)
            } else {
                null
            }
            ?: return null
        val lat = match.groupValues[1].toDoubleOrNull() ?: return null
        val lng = match.groupValues[2].toDoubleOrNull() ?: return null
        if (!isValidCoordinates(lat, lng)) return null
        return ResolvedVenueLocation(
            lat = lat,
            lng = lng,
            radiusMeters = defaultRadiusMeters?.coerceIn(50, 5000) ?: inferRadiusMeters(clean),
            matchedName = clean.take(80),
            source = "maps_link"
        )
    }

    private suspend fun expandAndParseMapsUrl(
        url: String,
        defaultRadiusMeters: Int? = null
    ): Pair<ResolvedVenueLocation?, String?> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", MAPS_HTTP_USER_AGENT)
                .get()
                .build()
            mapsHttpClient.newCall(request).execute().use { response ->
                val finalUrl = response.request.url.toString()
                parseMapsCoordinatesInternal(finalUrl, defaultRadiusMeters, allowStandalonePlain = false)?.let { resolved ->
                    return@withContext resolved to null
                }
                val placeHint = extractPlaceNameFromMapsUrl(finalUrl)
                val bodySnippet = response.body?.let { body ->
                    body.charStream().use { reader ->
                        val buffer = CharArray(4096)
                        val sb = StringBuilder()
                        while (sb.length < 65_536) {
                            val read = reader.read(buffer, 0, minOf(buffer.size, 65_536 - sb.length))
                            if (read <= 0) break
                            sb.append(buffer, 0, read)
                        }
                        sb.toString()
                    }
                }.orEmpty()
                if (bodySnippet.isNotEmpty()) {
                    parseMapsCoordinatesInternal(bodySnippet, defaultRadiusMeters, allowStandalonePlain = false)?.let { resolved ->
                        return@withContext resolved to placeHint
                    }
                }
                null to placeHint
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            null to null
        }
    }

    /**
     * Layer 1: Fast offline lookup for popular Egyptian photo-shoot landmarks and major wedding venues.
     */
    fun resolveEgyptianLandmark(rawLocation: String): ResolvedVenueLocation? {
        val normInput = StudioArabicSearch.normalize(rawLocation)
        if (normInput.length < 3) return null
        for ((normAlias, entry) in NORMALIZED_LANDMARK_INDEX) {
            if (normInput == normAlias || containsWholePhrase(normInput, normAlias)) {
                return ResolvedVenueLocation(
                    lat = entry.lat,
                    lng = entry.lng,
                    radiusMeters = entry.radiusMeters,
                    matchedName = entry.canonicalName,
                    source = "landmark"
                )
            }
        }
        return null
    }

    private fun containsWholePhrase(haystack: String, needle: String): Boolean {
        if (needle.length >= 5) {
            return haystack.contains(needle)
        }
        val idx = haystack.indexOf(needle)
        if (idx < 0) return false
        val beforeOk = idx == 0 || !haystack[idx - 1].isLetterOrDigit()
        val afterIdx = idx + needle.length
        val afterOk = afterIdx >= haystack.length || !haystack[afterIdx].isLetterOrDigit()
        return beforeOk && afterOk
    }

    /**
     * 2-Layer Egypt-aware resolver:
     * 1) Direct Google Maps URL / coordinates (expanding short `maps.app.goo.gl` links) OR built-in Egyptian landmarks table.
     * 2) Android [Geocoder] biased to Egypt (`"$location، مصر"` / `"$location, Egypt"`).
     */
    suspend fun resolveLocation(
        context: Context,
        rawLocation: String,
        defaultRadiusMeters: Int? = null
    ): ResolvedVenueLocation? = withContext(Dispatchers.IO) {
        val clean = rawLocation.trim()
        if (clean.length < 2) return@withContext null

        parseGoogleMapsUrlOrCoords(clean, defaultRadiusMeters)?.let { return@withContext it }

        var queryText = clean
        val mapsUrl = extractGoogleMapsUrl(clean)
        if (mapsUrl != null) {
            val (expandedCoords, placeHint) = expandAndParseMapsUrl(mapsUrl, defaultRadiusMeters)
            if (expandedCoords != null) return@withContext expandedCoords
            val fallbackHint = placeHint?.takeIf { it.isNotBlank() }
                ?: clean.replace(mapsUrl, " ").trim().takeIf { it.length >= 2 }
                ?: return@withContext null
            queryText = fallbackHint
        }

        resolveEgyptianLandmark(queryText)?.let { landmark ->
            return@withContext if (defaultRadiusMeters != null) {
                landmark.copy(radiusMeters = defaultRadiusMeters.coerceIn(50, 5000))
            } else {
                landmark
            }
        }

        if (!runCatching { Geocoder.isPresent() }.getOrDefault(false)) {
            return@withContext null
        }

        val hasEgyptHint = queryText.contains("مصر") || queryText.contains("egypt", ignoreCase = true)
        val queries = if (hasEgyptHint) {
            listOf(queryText)
        } else {
            listOf("$queryText، مصر", "$queryText, Egypt")
        }

        val arLocale = Locale.forLanguageTag("ar-EG")
        val resolvedRadius = defaultRadiusMeters?.coerceIn(50, 5000) ?: inferRadiusMeters(queryText)
        var nonEgyptFallback: ResolvedVenueLocation? = null

        for (query in queries) {
            val addresses = geocodeQuery(context, query, arLocale)
            for (addr in addresses) {
                val lat = addr.latitude
                val lng = addr.longitude
                if (!isValidCoordinates(lat, lng)) continue
                val candidate = ResolvedVenueLocation(
                    lat = lat,
                    lng = lng,
                    radiusMeters = resolvedRadius,
                    matchedName = addr.featureName?.takeIf { it.isNotBlank() } ?: queryText,
                    source = "geocoder"
                )
                if (isInsideEgyptBounds(lat, lng) || addr.countryCode.equals("EG", ignoreCase = true)) {
                    return@withContext candidate
                }
                if (nonEgyptFallback == null) {
                    nonEgyptFallback = candidate
                }
            }
        }
        nonEgyptFallback
    }

    fun distanceMetersBetween(
        lat1: Double,
        lng1: Double,
        lat2: Double,
        lng2: Double
    ): Double {
        val earthRadiusMeters = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val radLat1 = Math.toRadians(lat1)
        val radLat2 = Math.toRadians(lat2)
        val sinHalfLat = kotlin.math.sin(dLat / 2.0)
        val sinHalfLng = kotlin.math.sin(dLng / 2.0)
        val a = sinHalfLat * sinHalfLat +
            kotlin.math.cos(radLat1) * kotlin.math.cos(radLat2) * sinHalfLng * sinHalfLng
        val c = 2.0 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt((1.0 - a).coerceAtLeast(0.0)))
        return earthRadiusMeters * c
    }

    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentDeviceLocationFix(context: Context): DeviceLocationFix? =
        withContext(Dispatchers.IO) {
            val appCtx = context.applicationContext ?: context
            if (!LocationTrackingPrefs.hasForegroundLocationPermission(appCtx) ||
                !LocationTrackingPrefs.isDeviceLocationEnabled(appCtx)
            ) {
                return@withContext null
            }
            val client = LocationServices.getFusedLocationProviderClient(appCtx)
            val cts = CancellationTokenSource()
            try {
                val current = withTimeoutOrNull(8_000L) {
                    runCatching {
                        // Not a position from the drive here, which would miss an arrival.
                        val request = CurrentLocationRequest.Builder()
                            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                            .setMaxUpdateAgeMillis(5_000L)
                            .build()
                        client.getCurrentLocation(request, cts.token).await()
                    }.getOrNull()
                }
                val resolvedLocation = current ?: runCatching { client.lastLocation.await() }.getOrNull()
                    ?: return@withContext null
                val lat = resolvedLocation.latitude
                val lng = resolvedLocation.longitude
                if (!isValidCoordinates(lat, lng)) return@withContext null
                val accuracy = if (resolvedLocation.hasAccuracy()) {
                    resolvedLocation.accuracy.coerceAtLeast(0f)
                } else {
                    0f
                }
                DeviceLocationFix(
                    lat = lat,
                    lng = lng,
                    accuracyMeters = accuracy,
                    atMillis = resolvedLocation.takenAtMillis()
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                null
            } finally {
                cts.cancel()
            }
        }

    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentDeviceLocation(context: Context): Pair<Double, Double>? =
        fetchCurrentDeviceLocationFix(context)?.let { it.lat to it.lng }

    private suspend fun geocodeQuery(
        context: Context,
        query: String,
        locale: Locale
    ): List<Address> {
        return try {
            val geocoder = Geocoder(context.applicationContext ?: context, locale)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                withTimeoutOrNull(6_000L) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocationName(
                            query,
                            3,
                            object : Geocoder.GeocodeListener {
                                override fun onGeocode(addresses: MutableList<Address>) {
                                    if (cont.isActive) cont.resume(addresses.toList())
                                }

                                override fun onError(errorMessage: String?) {
                                    if (cont.isActive) cont.resume(emptyList())
                                }
                            }
                        )
                    }
                }.orEmpty()
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocationName(query, 3).orEmpty()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            emptyList()
        }
    }
}
