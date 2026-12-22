package com.omarzarifa.homelens.data.remote

import com.omarzarifa.homelens.data.local.PreferencesManager
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClientFactory {
    fun create(serverUrl: String, token: String = ""): HomeLensApi {
        val baseUrl = PreferencesManager.normalizeBaseUrl(serverUrl)
        require(baseUrl.isNotBlank()) { "Server URL must not be blank" }

        val clientBuilder = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(180, TimeUnit.SECONDS)

        if (token.isNotBlank()) {
            clientBuilder.addInterceptor { chain ->
                val authed = chain.request().newBuilder()
                    .header("Authorization", "Bearer $token")
                    .build()
                chain.proceed(authed)
            }
        }

        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(clientBuilder.build())
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(HomeLensApi::class.java)
    }
}
