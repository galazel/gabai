package com.example.myapplication.api_service

import com.google.gson.annotations.SerializedName

// JSON shapes for the GABAI API (see AI/app/schemas.py). Dates arrive as ISO-8601 strings.

data class UserProfile(
    val id: Int,
    val email: String,
    val name: String,
    val phone: String?,
    val provider: String
)

data class ProfileUpdate(
    val name: String? = null,
    val email: String? = null,
    val phone: String? = null,
    @SerializedName("new_password") val newPassword: String? = null
)

data class ProfileUpdateResponse(
    val id: Int,
    val email: String,
    val name: String,
    val phone: String?,
    val provider: String,
    @SerializedName("access_token") val accessToken: String
)

data class DeviceDto(
    @SerializedName("device_code") val deviceCode: String,
    val status: String,
    @SerializedName("battery_level") val batteryLevel: Int?,
    @SerializedName("last_location") val lastLocation: String?,
    @SerializedName("last_seen_at") val lastSeenAt: String?
) {
    val isOnline get() = status == "online"
}

data class TripSummaryDto(val id: Int, val title: String, val status: String, val progress: Int)

data class PersonDto(
    val id: Int,
    @SerializedName("full_name") val fullName: String,
    val relationship: String,
    val address: String,
    val device: DeviceDto?,
    @SerializedName("unread_alerts") val unreadAlerts: Int,
    @SerializedName("active_trip") val activeTrip: TripSummaryDto?
)

data class PersonRequest(
    @SerializedName("full_name") val fullName: String,
    val relationship: String,
    val address: String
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
    @SerializedName("updated_at") val updatedAt: String
)

data class TripRequest(val title: String, val location: String, val description: String? = null)

data class TripUpdate(
    val status: String? = null,
    val progress: Int? = null,
    @SerializedName("eta_minutes") val etaMinutes: Int? = null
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
    @SerializedName("created_at") val createdAt: String
) {
    val isCritical get() = severity == "critical"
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
    @SerializedName("created_at") val createdAt: String
)

data class MessageRequest(val content: String)
