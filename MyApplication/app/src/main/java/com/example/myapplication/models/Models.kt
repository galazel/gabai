package com.example.myapplication.models

import com.google.gson.annotations.SerializedName

// JSON shapes for the GABAI API (see AI/app/schemas.py). Dates arrive as ISO-8601 strings.

data class UserProfile(
    val id: Int,
    val email: String,
    val name: String,
    val phone: String?,
    val provider: String,
    val language: String? = null
)

data class ProfileUpdate(
    val name: String? = null,
    val email: String? = null,
    val phone: String? = null,
    @SerializedName("new_password") val newPassword: String? = null,
    val language: String? = null
)

data class ProfileUpdateResponse(
    val id: Int,
    val email: String,
    val name: String,
    val phone: String?,
    val provider: String,
    val language: String? = null,
    @SerializedName("access_token") val accessToken: String
)

data class DeviceDto(
    @SerializedName("device_code") val deviceCode: String,
    val status: String,
    @SerializedName("battery_level") val batteryLevel: Int?,
    @SerializedName("last_location") val lastLocation: String?,
    @SerializedName("last_seen_at") val lastSeenAt: String?,
    val latitude: Double? = null,
    val longitude: Double? = null,
    @SerializedName("location_updated_at") val locationUpdatedAt: String? = null
) {
    val isOnline get() = status == "online"

    /** Last GPS fix from the glasses, or null if they have never sent one. */
    val position: GeoPoint? get() = GeoPoint.of(latitude, longitude)
}

/** A latitude/longitude pair from the API, kept free of Maps SDK types. */
data class GeoPoint(val latitude: Double, val longitude: Double) : java.io.Serializable {
    companion object {
        fun of(latitude: Double?, longitude: Double?): GeoPoint? =
            if (latitude != null && longitude != null) GeoPoint(latitude, longitude) else null
    }
}

data class TripSummaryDto(val id: Int, val title: String, val status: String, val progress: Int)

data class PersonDto(
    val id: Int,
    @SerializedName("full_name") val fullName: String,
    val relationship: String,
    val address: String,
    @SerializedName("home_latitude") val homeLatitude: Double? = null,
    @SerializedName("home_longitude") val homeLongitude: Double? = null,
    val language: String? = null,
    val device: DeviceDto?,
    @SerializedName("unread_alerts") val unreadAlerts: Int,
    /** Alerts nobody has said they are handling yet, whether or not they were opened. */
    @SerializedName("open_alerts") val openAlerts: Int = 0,
    @SerializedName("active_trip") val activeTrip: TripSummaryDto?
) {
    val firstName get() = fullName.substringBefore(' ')

    /** Where the address is on the map; null for people added before addresses were picked on a map. */
    val home: GeoPoint? get() = GeoPoint.of(homeLatitude, homeLongitude)
}

data class PersonRequest(
    @SerializedName("full_name") val fullName: String,
    val relationship: String,
    val address: String,
    @SerializedName("home_latitude") val homeLatitude: Double?,
    @SerializedName("home_longitude") val homeLongitude: Double?,
    val language: String
)

data class PairDeviceRequest(@SerializedName("device_code") val deviceCode: String)

data class TripDto(
    val id: Int,
    @SerializedName("person_id") val personId: Int,
    @SerializedName("person_name") val personName: String,
    val title: String,
    val location: String,
    val status: String,
    val progress: Int,
    @SerializedName("eta_minutes") val etaMinutes: Int?,
    val description: String?,
    @SerializedName("created_at") val createdAt: String,
    @SerializedName("updated_at") val updatedAt: String,
    /** The glasses of the person on this trip, with their live position. */
    val device: DeviceDto? = null,
    @SerializedName("started_at") val startedAt: String? = null,
    @SerializedName("arrived_at") val arrivedAt: String? = null,
    /** How long the trip took, once completed. */
    @SerializedName("duration_seconds") val durationSeconds: Int? = null,
    /** Average time of this person's earlier trips to the same place. */
    @SerializedName("typical_minutes") val typicalMinutes: Int? = null,
    @SerializedName("start_latitude") val startLatitude: Double? = null,
    @SerializedName("start_longitude") val startLongitude: Double? = null,
    @SerializedName("destination_latitude") val destinationLatitude: Double? = null,
    @SerializedName("destination_longitude") val destinationLongitude: Double? = null,
    /** The path walked so far (only on the single-trip endpoint). */
    val path: List<TripPointDto>? = null
) {
    val destination: GeoPoint? get() = GeoPoint.of(destinationLatitude, destinationLongitude)
    val start: GeoPoint? get() = GeoPoint.of(startLatitude, startLongitude)
}

data class TripPointDto(
    val latitude: Double,
    val longitude: Double,
    @SerializedName("recorded_at") val recordedAt: String
)

data class TripRequest(
    val title: String,
    val location: String,
    val description: String? = null,
    @SerializedName("destination_latitude") val destinationLatitude: Double? = null,
    @SerializedName("destination_longitude") val destinationLongitude: Double? = null
)

data class TripUpdate(
    val status: String? = null,
    val progress: Int? = null,
    @SerializedName("eta_minutes") val etaMinutes: Int? = null,
    @SerializedName("destination_latitude") val destinationLatitude: Double? = null,
    @SerializedName("destination_longitude") val destinationLongitude: Double? = null
)

data class AlertDto(
    val id: Int,
    @SerializedName("person_id") val personId: Int,
    @SerializedName("person_name") val personName: String,
    val status: String,
    val severity: String,
    val title: String,
    val description: String?,
    @SerializedName("image_url") val imageUrl: String?,
    @SerializedName("location_detected") val locationDetected: String?,
    @SerializedName("is_read") val isRead: Boolean,
    @SerializedName("created_at") val createdAt: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    /** The moments around the photo, in order, played like a live photo. */
    @SerializedName("live_frames") val liveFrames: List<String>? = null,
    @SerializedName("live_frame_ms") val liveFrameMs: Int = 200,
    /** What the AI made of the pictures; arrives a few seconds after them. */
    @SerializedName("ai_explanation") val aiExplanation: String? = null
) {
    val hasPictures get() = imageUrl != null || !liveFrames.isNullOrEmpty()
    val isCritical get() = severity == "critical"
    val isOpen get() = status == "active"
    val firstName get() = personName.substringBefore(' ')
    val position: GeoPoint? get() = GeoPoint.of(latitude, longitude)
}

data class AlertUpdate(val status: String)

data class ConversationDto(
    val id: Int,
    val type: String,
    @SerializedName("person_id") val personId: Int,
    val title: String
)

data class MessageDto(
    val id: Int,
    val content: String,
    @SerializedName("media_url") val mediaUrl: String?,
    @SerializedName("sender_name") val senderName: String,
    @SerializedName("is_mine") val isMine: Boolean,
    @SerializedName("from_device") val fromDevice: Boolean,
    /** When the glasses read this message aloud; null while it waits. */
    @SerializedName("heard_at") val heardAt: String? = null,
    @SerializedName("created_at") val createdAt: String
)

data class MessageRequest(val content: String)

/** New alerts and messages from the glasses, for phone notifications. */
data class NotificationsDto(
    @SerializedName("last_alert_id") val lastAlertId: Int,
    @SerializedName("last_message_id") val lastMessageId: Int,
    /** Alerts nobody is handling yet; null from an older server. */
    @SerializedName("open_alert_ids") val openAlertIds: List<Int>? = null,
    val alerts: List<AlertDto>,
    val messages: List<NewMessageDto>
)

data class NewMessageDto(
    val id: Int,
    @SerializedName("person_name") val personName: String,
    val content: String,
    @SerializedName("chat_kind") val chatKind: String,
    @SerializedName("chat_target_id") val chatTargetId: Int
)
