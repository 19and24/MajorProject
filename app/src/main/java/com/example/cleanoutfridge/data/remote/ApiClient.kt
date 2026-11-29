package com.example.cleanoutfridge.data.remote

import com.example.cleanoutfridge.BuildConfig
import com.example.cleanoutfridge.data.remote.api.DashboardApi
import com.example.cleanoutfridge.data.remote.api.FridgeItemApi
import com.example.cleanoutfridge.data.remote.api.IngredientApi
import com.example.cleanoutfridge.data.remote.api.NotificationApi
import com.example.cleanoutfridge.data.remote.api.RecipeApi
import com.example.cleanoutfridge.data.remote.api.RecommendationApi
import com.example.cleanoutfridge.data.remote.api.VisionApi
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import okhttp3.MediaType.Companion.toMediaType

/**
 * Single Retrofit setup shared by every `*Api` interface, matching the spec's
 * "Base URL: /api/v1" (§3) contract. Repositories should go through [ApiClient.<name>Api]
 * rather than building their own Retrofit instance.
 *
 * The base URL is injected via [BuildConfig.API_BASE_URL] (configured through `API_BASE_URL`
 * in `local.properties` or `-PAPI_BASE_URL`, defaulting to `http://10.0.2.2:8080/api/v1/`).
 */
object ApiClient {

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = if (BuildConfig.DEBUG) {
            HttpLoggingInterceptor.Level.BODY
        } else {
            HttpLoggingInterceptor.Level.NONE
        }
    }

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .addInterceptor(loggingInterceptor)
        .build()

    /** AI photo analysis can take longer than a normal CRUD call, so it gets its own timeouts. */
    private val visionOkHttpClient: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build()

    private val retrofit: Retrofit = Retrofit.Builder()
        .baseUrl(BuildConfig.API_BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    private val visionRetrofit: Retrofit = retrofit.newBuilder()
        .client(visionOkHttpClient)
        .build()

    val ingredientApi: IngredientApi by lazy { retrofit.create(IngredientApi::class.java) }
    val fridgeItemApi: FridgeItemApi by lazy { retrofit.create(FridgeItemApi::class.java) }
    val notificationApi: NotificationApi by lazy { retrofit.create(NotificationApi::class.java) }
    val recipeApi: RecipeApi by lazy { retrofit.create(RecipeApi::class.java) }
    val recommendationApi: RecommendationApi by lazy { retrofit.create(RecommendationApi::class.java) }
    val dashboardApi: DashboardApi by lazy { retrofit.create(DashboardApi::class.java) }
    val visionApi: VisionApi by lazy { visionRetrofit.create(VisionApi::class.java) }
}
