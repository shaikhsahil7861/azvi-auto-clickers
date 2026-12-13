package com.example.data

import android.content.Context
import com.example.R
import com.example.domain.CustomArea
import com.example.domain.LocationFilterConfig
import com.example.domain.ParsedRideOffer
import com.example.domain.PlanTier
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AzviRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before accessing Firestore.")

    fun deriveShortId(uid: String): String {
        val clean = uid.filter { it.isLetterOrDigit() }.uppercase(Locale.US)
        val suffix = clean.take(6).padEnd(6, '0')
        return "AZVI$suffix"
    }

    private fun todayDateKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun observeUserAccount(userId: String): Flow<UserAccountDoc?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val docRef = db.collection("users").document(userId)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(UserAccountDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(firestoreError ?: error, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeAcceptedRides(userId: String): Flow<List<AcceptedRideDoc>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val colRef = db.collection("users").document(userId).collection("rides")
        emitAll(
            colRef.orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(AcceptedRideDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(firestoreError ?: error, OperationType.LIST, colRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeReferrals(userId: String): Flow<List<ReferralRecordDoc>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val colRef = db.collection("users").document(userId).collection("referrals")
        emitAll(
            colRef.orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ReferralRecordDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(firestoreError ?: error, OperationType.LIST, colRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeLocationFilter(userId: String): Flow<LocationFilterConfig> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val docRef = db.collection("users").document(userId).collection("settings").document("location_filter")
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    val doc = snapshot.toObject(
                        SavedLocationFilterDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                    if (doc == null) {
                        LocationFilterConfig()
                    } else {
                        LocationFilterConfig(
                            enabled = doc.enabled,
                            city = doc.city,
                            preferredAreas = doc.preferredAreas,
                            blockedAreas = doc.blockedAreas,
                            customAreas = doc.customAreas.map {
                                CustomArea(it.name, it.pointLabel, it.radiusKm)
                            },
                            towardsDirection = doc.towardsDirection,
                            towardsMaxKm = doc.towardsMaxKm
                        )
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(firestoreError ?: error, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureUserAccount(
        userId: String,
        email: String,
        mobile: String?,
        referredByCode: String?,
        name: String = "",
        city: String = ""
    ): Result<UserAccountDoc> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val shortId = deriveShortId(uid)
                val cleanRef = referredByCode?.trim()?.uppercase(Locale.US)?.takeIf { it.length >= 4 && it != shortId }
                val payload = mapOf(
                    "userId" to uid,
                    "shortId" to shortId,
                    "email" to email.take(160),
                    "mobile" to mobile?.trim()?.takeIf { it.isNotBlank() }?.take(20),
                    "name" to name.trim().takeIf { it.isNotBlank() }?.take(160),
                    "city" to city.trim().takeIf { it.isNotBlank() }?.take(100),
                    "planTier" to PlanTier.FREE.id,
                    "planActive" to false,
                    "freeRidesUsed" to 0L,
                    "bonusRidesAvailable" to 0L,
                    "bonusRidesUsed" to 0L,
                    "dailyAcceptedCount" to 0L,
                    "dailyAcceptedDate" to todayDateKey(),
                    "referralCode" to shortId,
                    "referredByCode" to cleanRef,
                    "monitoringEnabled" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()

                if (cleanRef != null) {
                    recordReferralEntry(uid, cleanRef, "Joined with friend code")
                }
            } else {
                val updates = mutableMapOf<String, Any>(
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (email.isNotBlank()) updates["email"] = email.take(160)
                if (!mobile.isNullOrBlank()) updates["mobile"] = mobile.trim().take(20)
                if (name.isNotBlank()) updates["name"] = name.trim().take(160)
                if (city.isNotBlank()) updates["city"] = city.trim().take(100)
                val existingRef = snap.getString("referredByCode")
                val cleanRef = referredByCode?.trim()?.uppercase(Locale.US)?.takeIf { it.length >= 4 }
                if (existingRef.isNullOrBlank() && cleanRef != null && cleanRef != snap.getString("referralCode")) {
                    updates["referredByCode"] = cleanRef
                }
                docRef.update(updates).await()
            }

            val updatedSnap = docRef.get().await()
            val account = updatedSnap.toObject(
                UserAccountDoc::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: UserAccountDoc(userId = uid, shortId = deriveShortId(uid), email = email)
            Result.success(account)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun setMonitoringEnabled(userId: String, enabled: Boolean): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed" }
            db.collection("users").document(uid)
                .update(
                    mapOf(
                        "monitoringEnabled" to enabled,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveLocationFilter(userId: String, config: LocationFilterConfig): Result<Unit> {
        val docPath = "users/$userId/settings/location_filter"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed" }
            val payload = mapOf(
                "enabled" to config.enabled,
                "city" to config.city.take(80),
                "preferredAreas" to config.preferredAreas.take(50),
                "blockedAreas" to config.blockedAreas.take(50),
                "customAreas" to config.customAreas.take(20).map { area ->
                    mapOf(
                        "name" to area.name,
                        "pointLabel" to area.pointLabel,
                        "radiusKm" to area.radiusKm
                    )
                },
                "towardsDirection" to config.towardsDirection.take(80),
                "towardsMaxKm" to config.towardsMaxKm.coerceIn(0.0, 500.0),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid)
                .collection("settings").document("location_filter")
                .set(payload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordConfirmedAcceptedRide(
        userId: String,
        account: UserAccountDoc,
        offer: ParsedRideOffer
    ): Result<Unit> {
        val docPath = "users/$userId/rides"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed" }
            val safeRideId = offer.offerId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100)
                .ifBlank { "ride_${System.currentTimeMillis()}" }

            val rideRef = db.collection("users").document(uid).collection("rides").document(safeRideId)
            val existingRide = rideRef.get().await()
            if (existingRide.exists()) {
                // Each offer id counts once
                return Result.success(Unit)
            }

            val today = todayDateKey()
            val newDailyCount = if (account.dailyAcceptedDate == today) {
                account.dailyAcceptedCount + 1L
            } else {
                1L
            }

            val ridePayload = mapOf(
                "userId" to uid,
                "offerId" to offer.offerId.take(128),
                "platform" to offer.platform.id,
                "rideType" to offer.rideType.take(40),
                "baseFareRupees" to offer.baseFareRupees,
                "addOnFareRupees" to offer.addOnFareRupees,
                "effectiveFareRupees" to offer.effectiveFareRupees,
                "pickupKm" to offer.pickupKm,
                "tripKm" to offer.tripKm,
                "rsPerKm" to offer.rsPerKm,
                "rsPerHour" to offer.rsPerHour,
                "pickupArea" to offer.pickupArea.take(120),
                "dropArea" to offer.dropArea.take(120),
                "confirmedAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp()
            )

            val userUpdates = mutableMapOf<String, Any>(
                "dailyAcceptedCount" to newDailyCount,
                "dailyAcceptedDate" to today,
                "updatedAt" to FieldValue.serverTimestamp()
            )

            if (!account.planActive) {
                if (account.freeRidesUsed < 7L) {
                    val nextFreeUsed = account.freeRidesUsed + 1L
                    userUpdates["freeRidesUsed"] = nextFreeUsed
                    if (nextFreeUsed >= 7L && account.bonusRidesRemaining <= 0) {
                        userUpdates["monitoringEnabled"] = false
                    }
                } else if (account.bonusRidesUsed < account.bonusRidesAvailable) {
                    val nextBonusUsed = account.bonusRidesUsed + 1L
                    userUpdates["bonusRidesUsed"] = nextBonusUsed
                    if (nextBonusUsed >= account.bonusRidesAvailable) {
                        userUpdates["monitoringEnabled"] = false
                    }
                }
            }

            val batch = db.batch()
            batch.set(rideRef, ridePayload)
            batch.update(db.collection("users").document(uid), userUpdates)
            batch.commit().await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun applyFriendReferralCode(
        userId: String,
        currentCode: String,
        friendCode: String
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed" }
            val normalized = friendCode.trim().uppercase(Locale.US)
            require(normalized.length in 4..24) { "Referral code must be 4-24 characters" }
            require(!normalized.equals(currentCode, ignoreCase = true)) { "You cannot apply your own referral code" }

            db.collection("users").document(uid)
                .update(
                    mapOf(
                        "referredByCode" to normalized,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()

            recordReferralEntry(uid, normalized, "Applied friend code")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    private suspend fun recordReferralEntry(uid: String, friendCode: String, label: String) {
        val refId = "ref_${friendCode.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")}".take(100)
        val payload = mapOf(
            "userId" to uid,
            "friendCode" to friendCode,
            "friendLabel" to label.take(60),
            "bonusRides" to 3L,
            "status" to "PENDING",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        db.collection("users").document(uid).collection("referrals").document(refId)
            .set(payload)
            .await()
    }
}
