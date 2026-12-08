package com.example.myapplication.api_service

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*
import android.content.Context
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.example.myapplication.BuildConfig
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

// JSON shapes matching your FastAPI models
data class RegisterRequest(val name: String, val email: String, val password: String, val phone: String)
data class LoginRequest(val email: String, val password: String)
data class GoogleAuthRequest(val idToken: String, val phone: String? = null)
data class AuthResponse(val access_token: String, val email: String, val name: String)
data class UserProfile(val id: Int, val email: String, val name: String, val provider: String)

interface ApiService {
    @POST("api/auth/register")
    suspend fun register(@Body request: RegisterRequest): AuthResponse

    @POST("api/auth/login")
    suspend fun login(@Body request: LoginRequest): AuthResponse

    @POST("api/auth/google")
    suspend fun googleLogin(@Body request: GoogleAuthRequest): AuthResponse

    @GET("api/user/profile")
    suspend fun getProfile(@Header("Authorization") bearerToken: String): UserProfile
}

object RetrofitClient {
    private const val BASE_URL = BuildConfig.BASE_URL

    val api: ApiService by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
    }
}


suspend fun loginWithGoogle(context: Context): AuthResponse? {
    val credentialManager = CredentialManager.create(context)

    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(false)
        .setServerClientId(BuildConfig.CLIENT_ID)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    return try {
        // 1. Opens the Google account picker on the phone
        val result = credentialManager.getCredential(context, request)
        val googleCred = GoogleIdTokenCredential.createFrom(result.credential.data)

        // 2. Sends the Google idToken to your FastAPI backend
        val authResponse = RetrofitClient.api.googleLogin(
            GoogleAuthRequest(idToken = googleCred.idToken)
        )

        Log.d("AUTH_SUCCESS", "Logged in as ${authResponse.email}")
        authResponse
    } catch (e: Exception) {
        Log.e("AUTH_ERROR", "Login failed: ${e.message}", e)
        null
    }
}
