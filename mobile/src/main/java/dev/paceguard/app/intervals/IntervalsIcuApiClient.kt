package dev.paceguard.app.intervals

import dev.paceguard.shared.intervals.IntervalsAthleteDto
import dev.paceguard.shared.intervals.IntervalsEventDto
import dev.paceguard.shared.intervals.IntervalsFolderDto
import dev.paceguard.shared.intervals.IntervalsLibraryWorkoutDto
import dev.paceguard.shared.intervals.IntervalsWellnessDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

interface IntervalsIcuApiClient {
    suspend fun getAthlete(athleteId: String, apiKey: String): IntervalsAthleteDto
    suspend fun getWellness(athleteId: String, apiKey: String, dateIso: String): IntervalsWellnessDto?
    suspend fun getPlannedWorkouts(
        athleteId: String,
        apiKey: String,
        oldestIso: String,
        newestIso: String
    ): List<IntervalsEventDto>
    suspend fun getLibraryWorkouts(athleteId: String, apiKey: String): List<IntervalsLibraryWorkoutDto>
    suspend fun getLibraryFolders(athleteId: String, apiKey: String): List<IntervalsFolderDto>
}

@Singleton
class HttpIntervalsIcuApiClient @Inject constructor(
    private val json: Json
) : IntervalsIcuApiClient {

    override suspend fun getAthlete(athleteId: String, apiKey: String): IntervalsAthleteDto {
        val id = normalizeAthleteId(athleteId)
        val body = requestGet("$BASE_URL/athlete/$id", apiKey)
        return json.decodeFromString(body)
    }

    override suspend fun getWellness(
        athleteId: String,
        apiKey: String,
        dateIso: String
    ): IntervalsWellnessDto? {
        val id = normalizeAthleteId(athleteId)
        val encodedDate = URLEncoder.encode(dateIso, "UTF-8")
        return runCatching {
            val body = requestGet("$BASE_URL/athlete/$id/wellness/$encodedDate", apiKey)
            json.decodeFromString<IntervalsWellnessDto>(body)
        }.getOrNull()
    }

    override suspend fun getPlannedWorkouts(
        athleteId: String,
        apiKey: String,
        oldestIso: String,
        newestIso: String
    ): List<IntervalsEventDto> {
        val id = normalizeAthleteId(athleteId)
        val oldestEnc = URLEncoder.encode(oldestIso, "UTF-8")
        val newestEnc = URLEncoder.encode(newestIso, "UTF-8")
        val url = "$BASE_URL/athlete/$id/events?oldest=$oldestEnc&newest=$newestEnc&category=WORKOUT&resolve=true"
        val body = requestGet(url, apiKey)
        return json.decodeFromString(body)
    }

    override suspend fun getLibraryWorkouts(
        athleteId: String,
        apiKey: String
    ): List<IntervalsLibraryWorkoutDto> {
        val id = normalizeAthleteId(athleteId)
        val body = requestGet("$BASE_URL/athlete/$id/workouts", apiKey)
        return json.decodeFromString(body)
    }

    override suspend fun getLibraryFolders(
        athleteId: String,
        apiKey: String
    ): List<IntervalsFolderDto> {
        val id = normalizeAthleteId(athleteId)
        return runCatching {
            val body = requestGet("$BASE_URL/athlete/$id/folders", apiKey)
            json.decodeFromString<List<IntervalsFolderDto>>(body)
        }.getOrDefault(emptyList())
    }

    private suspend fun requestGet(urlString: String, apiKey: String): String =
        withContext(Dispatchers.IO) {
            val cleanedKey = apiKey.trim()
            if (cleanedKey.isEmpty()) {
                throw IllegalStateException("Intervals.icu API key is empty")
            }
            val authToken = Base64.getEncoder()
                .encodeToString("API_KEY:$cleanedKey".toByteArray(Charsets.UTF_8))

            val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Authorization", "Basic $authToken")
                setRequestProperty("Accept", "application/json")
            }

            try {
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val payload = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

                when (code) {
                    in 200..299 -> payload
                    401 -> throw IOException("401 Unauthorized — check your Intervals.icu API key")
                    403 -> throw IOException("403 Forbidden — check your Athlete ID")
                    404 -> throw IOException("404 Not Found — verify Athlete ID")
                    else -> throw IOException("HTTP $code: ${payload.take(160).ifBlank { "Request failed" }}")
                }
            } finally {
                connection.disconnect()
            }
        }

    private fun normalizeAthleteId(athleteId: String): String {
        val trimmed = athleteId.trim()
        return if (trimmed.isEmpty()) "0" else URLEncoder.encode(trimmed, "UTF-8")
    }

    private companion object {
        const val BASE_URL = "https://intervals.icu/api/v1"
    }
}
