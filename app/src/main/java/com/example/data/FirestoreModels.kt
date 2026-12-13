package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserAccountDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val shortId: String = "",
    val email: String = "",
    val mobile: String? = null,
    val name: String = "",
    val city: String = "",
    val planTier: String = "FREE",
    val planActive: Boolean = false,
    val planExpiresAt: Timestamp? = null,
    val freeRidesUsed: Long = 0L,
    val bonusRidesAvailable: Long = 0L,
    val bonusRidesUsed: Long = 0L,
    val dailyAcceptedCount: Long = 0L,
    val dailyAcceptedDate: String = "",
    val referralCode: String = "",
    val referredByCode: String? = null,
    val monitoringEnabled: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val freeRidesRemaining: Int
        get() = (7L - freeRidesUsed).coerceAtLeast(0L).toInt()

    val bonusRidesRemaining: Int
        get() = (bonusRidesAvailable - bonusRidesUsed).coerceAtLeast(0L).toInt()

    val hasUsableAccess: Boolean
        get() = planActive || freeRidesRemaining > 0 || bonusRidesRemaining > 0
}

@Keep
@IgnoreExtraProperties
data class ReferralRecordDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val friendCode: String = "",
    val friendLabel: String = "",
    val bonusRides: Long = 3L,
    val status: String = "PENDING",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AcceptedRideDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val offerId: String = "",
    val platform: String = "RAPIDO",
    val rideType: String = "Auto",
    val baseFareRupees: Double = 0.0,
    val addOnFareRupees: Double = 0.0,
    val effectiveFareRupees: Double = 0.0,
    val pickupKm: Double = 0.0,
    val tripKm: Double = 0.0,
    val rsPerKm: Double = 0.0,
    val rsPerHour: Double = 0.0,
    val pickupArea: String = "",
    val dropArea: String = "",
    @ServerTimestamp val confirmedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CustomAreaDoc(
    val name: String = "",
    val pointLabel: String = "",
    val radiusKm: Double = 2.0
)

@Keep
@IgnoreExtraProperties
data class SavedLocationFilterDoc(
    val enabled: Boolean = false,
    val city: String = "",
    val preferredAreas: List<String> = emptyList(),
    val blockedAreas: List<String> = emptyList(),
    val customAreas: List<CustomAreaDoc> = emptyList(),
    val towardsDirection: String = "",
    val towardsMaxKm: Double = 0.0,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
