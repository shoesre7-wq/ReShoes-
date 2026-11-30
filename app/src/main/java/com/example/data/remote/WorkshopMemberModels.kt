package com.example.data.remote

import androidx.annotation.Keep
import com.example.data.AppRole
import com.example.data.PinAccount
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.util.Locale

object WorkshopCloudConstants {
    const val WORKSHOP_ID = "reshoes_main"
    const val OWNER_BOOTSTRAP_EMAIL = "shoesre7@gmail.com"
    const val MAX_ACTIVE_ACCOUNTS = 6
    const val MAX_ADMIN_ACCOUNTS = 1
    const val MAX_TECHNICIAN_ACCOUNTS = 4

    fun sanitizeInviteKey(email: String): String {
        val cleaned = email.trim().lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]"), "_")
            .take(120)
        return cleaned.ifBlank { "invite_unknown" }
    }
}

@Keep
@IgnoreExtraProperties
data class WorkshopMember(
    @DocumentId val id: String = "",
    val workshopId: String = WorkshopCloudConstants.WORKSHOP_ID,
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val role: String = AppRole.TECHNICIAN.name,
    val slotCode: String = "TEK-01",
    val linkedTechnicianId: String? = null,
    val inviteKey: String? = null,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val appRole: AppRole get() = AppRole.safeFrom(role)

    fun toCompatAccount(): PinAccount = PinAccount(
        id = uid.ifBlank { id },
        displayName = displayName.ifBlank { email.substringBefore("@").ifBlank { "ReShoes User" } },
        accountCode = slotCode.ifBlank { appRole.name },
        role = appRole.name,
        linkedTechnicianId = linkedTechnicianId,
        active = active,
        isDefaultPin = false,
        createdAt = createdAt?.toDate()?.time ?: System.currentTimeMillis(),
        updatedAt = updatedAt?.toDate()?.time ?: System.currentTimeMillis()
    )
}

@Keep
@IgnoreExtraProperties
data class WorkshopInvite(
    @DocumentId val id: String = "",
    val workshopId: String = WorkshopCloudConstants.WORKSHOP_ID,
    val email: String = "",
    val displayName: String = "",
    val role: String = AppRole.TECHNICIAN.name,
    val slotCode: String = "TEK-01",
    val linkedTechnicianId: String? = null,
    val active: Boolean = true,
    val claimedByUid: String? = null,
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val appRole: AppRole get() = AppRole.safeFrom(role)
}

enum class SyncStage(val labelId: String) {
    IDLE("Siap"),
    SYNCING("Menyinkronkan..."),
    SYNCED("Tersinkron Real-Time"),
    PENDING_WRITES("Menunggu Kirim"),
    OFFLINE_CACHE("Offline (Cache Lokal)"),
    SESSION_EXPIRED("Sesi Berakhir"),
    ERROR("Gangguan Sinkronisasi")
}

data class CloudSyncState(
    val isOnline: Boolean = true,
    val stage: SyncStage = SyncStage.IDLE,
    val activeListenersCount: Int = 0,
    val lastSyncedAtMillis: Long? = null,
    val lastError: String? = null
)

sealed interface CloudMembershipState {
    data object Loading : CloudMembershipState
    data class Active(val member: WorkshopMember) : CloudMembershipState
    data class Deactivated(val member: WorkshopMember) : CloudMembershipState
    data class Uninvited(val uid: String, val email: String, val displayName: String) : CloudMembershipState
    data class Error(val message: String) : CloudMembershipState
}
