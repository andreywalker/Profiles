package com.example.profiles.data.remote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Result of a network call, so callers handle every case without try/catch. */
sealed interface ApiResult<out T> {
    data class Success<T>(val data: T) : ApiResult<T>
    data object Unauthorized : ApiResult<Nothing>                         // 401: wrong password or ended session
    data object Unreachable : ApiResult<Nothing>                          // no internet / server down
    data class HttpError(val code: Int, val message: String?) : ApiResult<Nothing>
    data class Failure(val error: Throwable) : ApiResult<Nothing>
}

inline fun <T, R> ApiResult<T>.map(transform: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Success -> ApiResult.Success(transform(data))
    is ApiResult.Unauthorized -> this
    is ApiResult.Unreachable -> this
    is ApiResult.HttpError -> this
    is ApiResult.Failure -> this
}

/** Remote data source: builds Retrofit for the current server address and turns responses into ApiResult. */
class RemoteDataSource(private val baseUrl: () -> String) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private var cached: Pair<String, ProfilesApi>? = null

    @Synchronized
    private fun api(): ProfilesApi {
        val url = baseUrl()
        cached?.let { (u, api) -> if (u == url) return api }
        val api = Retrofit.Builder()
            .baseUrl(url)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create(apiGson))
            .build()
            .create(ProfilesApi::class.java)
        cached = url to api
        return api
    }

    suspend fun <T> call(request: suspend ProfilesApi.() -> Response<T>): ApiResult<T> = withContext(Dispatchers.IO) {
        try {
            val response = api().request()
            val body = response.body()
            when {
                response.isSuccessful && body != null -> ApiResult.Success(body)
                response.isSuccessful -> ApiResult.Failure(IllegalStateException("Empty response"))
                response.code() == 401 -> ApiResult.Unauthorized
                response.code() == 502 || response.code() == 503 || response.code() == 504 -> ApiResult.Unreachable
                else -> ApiResult.HttpError(response.code(), errorMessage(response))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            ApiResult.Unreachable
        } catch (e: IllegalArgumentException) {
            ApiResult.Failure(e)           // bad server address
        } catch (e: Exception) {
            ApiResult.Failure(e)
        }
    }

    private fun errorMessage(response: Response<*>): String? =
        runCatching { apiGson.fromJson(response.errorBody()?.string(), ErrorDto::class.java)?.error }.getOrNull()

    companion object {
        fun bearer(token: String) = "Bearer $token"
    }
}
