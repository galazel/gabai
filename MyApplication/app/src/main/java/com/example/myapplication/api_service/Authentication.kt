package com.example.myapplication.api_service

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import coil.Coil
import coil.ImageLoader
import com.example.myapplication.BuildConfig
import com.example.myapplication.models.AlertDto
import com.example.myapplication.models.AlertUpdate
import com.example.myapplication.models.ConversationDto
import com.example.myapplication.models.MessageDto
import com.example.myapplication.models.MessageRequest
import com.example.myapplication.models.NotificationsDto
import com.example.myapplication.models.PairDeviceRequest
import com.example.myapplication.models.PersonDto
import com.example.myapplication.models.PersonRequest
import com.example.myapplication.models.ProfileUpdate
import com.example.myapplication.models.ProfileUpdateResponse
import com.example.myapplication.models.TripDto
import com.example.myapplication.models.TripRequest
import com.example.myapplication.models.TripUpdate
import com.example.myapplication.models.UserProfile
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*
import java.util.concurrent.TimeUnit
import com.example.myapplication.ui.tr

// ------------------------------------------------------------------ auth shapes

data class RegisterRequest(val name: String, val email: String, val password: String, val phone: String? = null)
data class LoginRequest(val email: String, val password: String)
data class GoogleAuthRequest(val idToken: String, val phone: String? = null)
data class AuthResponse(
    val access_token: String,
    val email: String,
    val name: String,
    /** This first Google sign-in ended the account's password and its other sign-ins. */
    val password_removed: Boolean = false
)

interface ApiService {
    // ---- auth
    @POST("api/auth/register")
    suspend fun register(@Body request: RegisterRequest): AuthResponse

    @POST("api/auth/login")
    suspend fun login(@Body request: LoginRequest): AuthResponse

    @POST("api/auth/google")
    suspend fun googleLogin(@Body request: GoogleAuthRequest): AuthResponse

    // ---- my account
    @GET("api/user/profile")
    suspend fun getProfile(): UserProfile

    @PATCH("api/user/profile")
    suspend fun updateProfile(@Body body: ProfileUpdate): ProfileUpdateResponse

    // ---- people & glasses
    @GET("api/persons")
    suspend fun getPersons(): List<PersonDto>

    @POST("api/persons")
    suspend fun createPerson(@Body body: PersonRequest): PersonDto

    @GET("api/persons/{id}")
    suspend fun getPerson(@Path("id") id: Int): PersonDto

    @PATCH("api/persons/{id}")
    suspend fun updatePerson(@Path("id") id: Int, @Body body: PersonRequest): PersonDto

    @DELETE("api/persons/{id}")
    suspend fun deletePerson(@Path("id") id: Int): Response<Unit>

    @POST("api/persons/{id}/device")
    suspend fun pairDevice(@Path("id") personId: Int, @Body body: PairDeviceRequest): PersonDto

    // ---- trips
    @GET("api/persons/{id}/trips")
    suspend fun getTrips(@Path("id") personId: Int): List<TripDto>

    @POST("api/persons/{id}/trips")
    suspend fun createTrip(@Path("id") personId: Int, @Body body: TripRequest): TripDto

    @GET("api/trips/{id}")
    suspend fun getTrip(@Path("id") id: Int): TripDto

    @PATCH("api/trips/{id}")
    suspend fun updateTrip(@Path("id") id: Int, @Body body: TripUpdate): TripDto

    // ---- alerts
    @GET("api/alerts")
    suspend fun getAlerts(@Query("person_id") personId: Int? = null): List<AlertDto>

    @GET("api/alerts/{id}")
    suspend fun getAlert(@Path("id") id: Int): AlertDto

    @PATCH("api/alerts/{id}")
    suspend fun updateAlert(@Path("id") id: Int, @Body body: AlertUpdate): AlertDto

    // ---- chat
    @GET("api/persons/{id}/conversation")
    suspend fun personConversation(@Path("id") personId: Int): ConversationDto

    @GET("api/trips/{id}/conversation")
    suspend fun tripConversation(@Path("id") tripId: Int): ConversationDto

    @GET("api/alerts/{id}/conversation")
    suspend fun alertConversation(@Path("id") alertId: Int): ConversationDto

    @GET("api/conversations/{id}/messages")
    suspend fun getMessages(@Path("id") conversationId: Int, @Query("after_id") afterId: Int? = null): List<MessageDto>

    @POST("api/conversations/{id}/messages")
    suspend fun sendMessage(@Path("id") conversationId: Int, @Body body: MessageRequest): MessageDto

    // ---- phone notifications
    @GET("api/notifications")
    suspend fun getNotifications(
        @Query("after_alert") afterAlert: Int?,
        @Query("after_message") afterMessage: Int?
    ): NotificationsDto
}

/** Fired when the server rejects our token, so the app can send the user back to sign in. */
object AuthEvents {
    private val _sessionExpired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val sessionExpired: SharedFlow<Unit> = _sessionExpired
    internal fun expire() { _sessionExpired.tryEmit(Unit) }
}

object RetrofitClient {
    private const val BASE_URL = BuildConfig.BASE_URL
    private lateinit var appContext: Context

    /** Call once from MainActivity so requests can read the saved token. */
    fun init(context: Context) {
        appContext = context.applicationContext
        // Emergency photos are private, so pictures are asked for with the token too. They get their
        // own queue: many pictures must never hold up the check for new emergencies.
        Coil.setImageLoader {
            ImageLoader.Builder(appContext).okHttpClient { client.newBuilder().dispatcher(Dispatcher()).build() }.build()
        }
    }

    /** Turns a server path like "/uploads/alerts/x.jpg" into a full URL. */
    fun absoluteUrl(path: String?): String? = when {
        path.isNullOrBlank() -> null
        path.startsWith("http") -> path
        else -> BASE_URL.trimEnd('/') + "/" + path.trimStart('/')
    }

    private val server = BASE_URL.toHttpUrl()

    private val authInterceptor = Interceptor { chain ->
        // A picture may be on another website: never show it our token.
        val url = chain.request().url
        if (url.scheme != server.scheme || url.host != server.host || url.port != server.port) {
            return@Interceptor chain.proceed(chain.request())
        }
        val token = if (::appContext.isInitialized) SessionManager.getToken(appContext) else null
        val request = chain.request().newBuilder().apply {
            if (token != null) header("Authorization", "Bearer $token")
        }.build()
        val response = chain.proceed(request)
        // Another account may have signed in while this request was on its way.
        if (token != null && token == SessionManager.getToken(appContext)) {
            if (response.code == 401) {
                SessionManager.clearSession(appContext)
                AuthEvents.expire()
            } else {
                response.header("X-New-Token")?.let { SessionManager.renewToken(appContext, it) }
            }
        }
        response
    }

    private val client by lazy {
        OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    val api: ApiService by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
    }
}

object SessionManager {
    private const val PREF_NAME = "gabai_user_session"
    private const val KEY_IS_LOGGED_IN = "is_logged_in"
    private const val KEY_ACCESS_TOKEN = "access_token"
    private const val KEY_USER_EMAIL = "user_email"
    private const val KEY_USER_NAME = "user_name"
    private const val KEY_LAST_ALERT = "last_notified_alert"
    private const val KEY_LAST_MESSAGE = "last_notified_message"

    private fun getPrefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    /** Signed in means we hold a token; old installs that only stored the flag are treated as signed out. */
    fun isLoggedIn(context: Context): Boolean =
        getPrefs(context).getBoolean(KEY_IS_LOGGED_IN, false) && getToken(context) != null

    fun saveSession(context: Context, token: String, email: String, name: String) {
        getPrefs(context).edit()
            .putBoolean(KEY_IS_LOGGED_IN, true)
            .putString(KEY_ACCESS_TOKEN, token)
            .putString(KEY_USER_EMAIL, email)
            .putString(KEY_USER_NAME, name)
            .apply()
    }

    /** The server sends a new token now and then, so a phone that watches for alerts stays signed in. */
    fun renewToken(context: Context, token: String) {
        getPrefs(context).edit().putString(KEY_ACCESS_TOKEN, token).apply()
    }

    fun clearSession(context: Context) {
        getPrefs(context).edit().clear().apply()
    }

    fun getToken(context: Context): String? = getPrefs(context).getString(KEY_ACCESS_TOKEN, null)

    /** The last alert and message already notified about, or null right after signing in. */
    fun getNotificationCursor(context: Context): Pair<Int, Int>? = getPrefs(context).run {
        if (contains(KEY_LAST_ALERT)) getInt(KEY_LAST_ALERT, 0) to getInt(KEY_LAST_MESSAGE, 0) else null
    }

    fun setNotificationCursor(context: Context, alertId: Int, messageId: Int) {
        getPrefs(context).edit().putInt(KEY_LAST_ALERT, alertId).putInt(KEY_LAST_MESSAGE, messageId).apply()
    }

    fun getName(context: Context): String? = getPrefs(context).getString(KEY_USER_NAME, null)
}

/** A Google sign-in problem with a message that can be shown to the user as-is. */
class GoogleSignInException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Signs in with the Google account picker. Returns null if the user closed the picker,
 * throws [GoogleSignInException] when Google can't sign in, and lets server errors through.
 */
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

        SessionManager.saveSession(context, authResponse.access_token, authResponse.email, authResponse.name)

        Log.d("AUTH_SUCCESS", "Logged in as ${authResponse.email}")
        authResponse
    } catch (e: GetCredentialCancellationException) {
        null
    } catch (e: NoCredentialException) {
        throw GoogleSignInException(tr("No Google account found on this phone. Add one in Settings, then try again."), e)
    } catch (e: GetCredentialException) {
        Log.e("AUTH_ERROR", "Google sign-in failed: ${e.type}", e)
        throw GoogleSignInException(tr("Google sign-in isn't available right now. Please try again."), e)
    }
}
