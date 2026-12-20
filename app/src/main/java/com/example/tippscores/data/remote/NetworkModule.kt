package com.example.tippscores.data.remote

import com.example.tippscores.data.local.AppLog
import com.google.gson.GsonBuilder
import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import retrofit2.http.Url
import java.lang.reflect.Type

// ============================================================
// STATPAL V2 DTO
// ============================================================

data class StatpalTeamInfo(
    @SerializedName("id")
    val id: String?,

    @SerializedName("name")
    val name: String?,

    @SerializedName("goals")
    val goals: String?,

    @SerializedName(
        value = "logo",
        alternate = ["logo_url", "image", "crest", "badge", "team_logo"]
    )
    val logoUrl: String? = null
)

data class StatpalMatchItem(
    @SerializedName("main_id")
    val mainId: String?,

    @SerializedName("status")
    val status: String?,

    @SerializedName("date")
    val date: String?,

    @SerializedName("time")
    val time: String?,

    @SerializedName("home")
    val home: StatpalTeamInfo?,

    @SerializedName("away")
    val away: StatpalTeamInfo?,

    // A feed eseményei (gól, lap, csere): { "event": [ { type, team, minute, player ... } ] }
    @SerializedName("events")
    val events: JsonElement? = null
)

data class StatpalLeagueItem(
    @SerializedName("id")
    val id: String?,

    @SerializedName("name")
    val name: String?,

    @SerializedName("country")
    val country: String?,

    @SerializedName("match")
    val matches: List<StatpalMatchItem>?
)

data class StatpalDailyData(
    @SerializedName("updated")
    val updated: String?,

    @SerializedName("league")
    val leagues: List<StatpalLeagueItem>?
)

data class StatpalDailyResponseDto(
    val data: StatpalDailyData?
)

// ============================================================
// "OBJEKTUM VAGY TÖMB" FELDOLGOZÁS
// ============================================================

private fun <T> parseObjectOrArrayList(
    element: JsonElement?,
    context: JsonDeserializationContext,
    classOfT: Class<T>
): List<T> {

    return when {

        element == null || element.isJsonNull -> {
            emptyList()
        }

        element.isJsonArray -> {

            element.asJsonArray.mapNotNull { item ->

                try {
                    if (!item.isJsonObject) {
                        null
                    } else {
                        context.deserialize<T>(item, classOfT)
                    }
                } catch (e: Exception) {
                    AppLog.warn("NetworkModule", e)
                    null
                }
            }
        }

        element.isJsonObject -> {

            try {
                listOf(
                    context.deserialize<T>(element, classOfT)
                )
            } catch (e: Exception) {
                AppLog.warn("NetworkModule", e)
                emptyList()
            }
        }

        else -> {
            emptyList()
        }
    }
}

// ============================================================
// STATPAL LEAGUE DESERIALIZER
// ============================================================

class StatpalLeagueItemDeserializer :
    JsonDeserializer<StatpalLeagueItem> {

    override fun deserialize(
        json: JsonElement,
        typeOfT: Type,
        context: JsonDeserializationContext
    ): StatpalLeagueItem {

        if (!json.isJsonObject) {
            return StatpalLeagueItem(
                id = null,
                name = null,
                country = null,
                matches = emptyList()
            )
        }

        val obj = json.asJsonObject

        val id = obj.get("id")
            ?.takeIf { !it.isJsonNull }
            ?.let {
                try {
                    it.asString
                } catch (e: Exception) {
                    AppLog.warn("NetworkModule", e)
                    null
                }
            }

        val name = obj.get("name")
            ?.takeIf { !it.isJsonNull }
            ?.let {
                try {
                    it.asString
                } catch (e: Exception) {
                    AppLog.warn("NetworkModule", e)
                    null
                }
            }

        val country = obj.get("country")
            ?.takeIf { !it.isJsonNull }
            ?.let {
                try {
                    it.asString
                } catch (e: Exception) {
                    AppLog.warn("NetworkModule", e)
                    null
                }
            }

        val matches = parseObjectOrArrayList(
            obj.get("match"),
            context,
            StatpalMatchItem::class.java
        )

        return StatpalLeagueItem(
            id = id,
            name = name,
            country = country,
            matches = matches
        )
    }
}

// ============================================================
// STATPAL DAILY DESERIALIZER
// ============================================================

class StatpalDailyDeserializer :
    JsonDeserializer<StatpalDailyResponseDto> {

    override fun deserialize(
        json: JsonElement,
        typeOfT: Type,
        context: JsonDeserializationContext
    ): StatpalDailyResponseDto {

        if (!json.isJsonObject) {
            return StatpalDailyResponseDto(null)
        }

        val jsonObject = json.asJsonObject

        val matchingKeys = jsonObject.keySet().filter {
            it.startsWith("matches_") || it == "live_matches"
        }

        if (matchingKeys.isEmpty()) {
            return StatpalDailyResponseDto(null)
        }

        val mergedLeagues = mutableListOf<StatpalLeagueItem>()
        var latestUpdated: String? = null

        for (key in matchingKeys) {

            val element = jsonObject.get(key)
                ?.takeIf { it.isJsonObject }
                ?.asJsonObject
                ?: continue

            val leaguesForKey = parseObjectOrArrayList(
                element.get("league"),
                context,
                StatpalLeagueItem::class.java
            )

            mergedLeagues.addAll(leaguesForKey)

            element.get("updated")
                ?.takeIf { !it.isJsonNull }
                ?.let {
                    try {
                        latestUpdated = it.asString
                    } catch (e: Exception) {
                        AppLog.warn("NetworkModule", e)
                        // előző érték marad
                    }
                }
        }

        if (mergedLeagues.isEmpty()) {
            return StatpalDailyResponseDto(null)
        }

        return StatpalDailyResponseDto(
            StatpalDailyData(
                updated = latestUpdated,
                leagues = mergedLeagues
            )
        )
    }
}

// ============================================================
// STATPAL API
// ============================================================

interface StatpalApiService {

    @GET("api/v2/soccer/matches/live")
    suspend fun getLiveMatches(
        @Query("access_key")
        accessKey: String
    ): StatpalDailyResponseDto

    @GET("api/v2/soccer/matches/daily")
    suspend fun getDailyMatches(
        @Query("offset")
        offset: Int,

        @Query("access_key")
        accessKey: String
    ): StatpalDailyResponseDto
}

// ============================================================
// STATPAL MÉRKŐZÉS RÉSZLETEK
// ============================================================

interface StatpalMatchDetailsApiService {

    @GET
    suspend fun getDetails(
        @Url url: String,
        @Query("access_key") accessKey: String
    ): JsonObject
}

// ============================================================
// NETWORK MODULE
// ============================================================

object NetworkModule {

    private const val STATPAL_BASE_URL =
        "https://statpal.io/"

    private val customGson =
        GsonBuilder()
            .registerTypeAdapter(
                StatpalDailyResponseDto::class.java,
                StatpalDailyDeserializer()
            )
            .registerTypeAdapter(
                StatpalLeagueItem::class.java,
                StatpalLeagueItemDeserializer()
            )
            .create()

    /** A kulcsok nem kerülhetnek a rendszernaplóba. */
    private val SECRET = Regex("((?:access_|api_?)key|token)=[^&\\s]+", RegexOption.IGNORE_CASE)

    private val loggingInterceptor =
        HttpLoggingInterceptor { line -> android.util.Log.i("OkHttp", line.replace(SECRET, "$1=***")) }.apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }

    /**
     * Az alkalmazás-kontextus (az offline gyorsítótárhoz és a hívásszámlálóhoz).
     * Az Activity és a háttérfeladatok indulásukkor beállítják: init(context).
     */
    @Volatile
    var appContext: android.content.Context? = null
        private set

    fun init(context: android.content.Context) {
        appContext = context.applicationContext
    }

    private val okHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(OfflineCacheInterceptor())
            .addInterceptor(ProxyInterceptor())
            .addInterceptor(loggingInterceptor)
            .build()

    // ========================================================
    // STATPAL
    // ========================================================

    val statpalApi: StatpalApiService by lazy {

        Retrofit.Builder()
            .baseUrl(STATPAL_BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(
                GsonConverterFactory.create(customGson)
            )
            .build()
            .create(StatpalApiService::class.java)
    }

    // ========================================================
    // STATPAL MATCH DETAILS
    // ========================================================

    val statpalMatchDetailsApi: StatpalMatchDetailsApiService by lazy {

        Retrofit.Builder()
            .baseUrl(STATPAL_BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(
                GsonConverterFactory.create()
            )
            .build()
            .create(StatpalMatchDetailsApiService::class.java)
    }

}
