package org.umn.ngantriin.work

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Penulisan yang belum sampai ke backend. Disimpan berurutan di Room dan diputar
 * ulang oleh [Outbox]. Pendaftaran restoran dan review admin tidak ada di sini:
 * keduanya butuh keputusan server saat itu juga.
 */
@Serializable
sealed interface PendingAction {

    @Serializable @SerialName("join_queue")
    data class JoinQueue(
        val localId: String,
        val restaurantId: String,
        val partySize: Int,
        val note: String?
    ) : PendingAction

    @Serializable @SerialName("leave_queue")
    data class LeaveQueue(val queueId: String) : PendingAction

    @Serializable @SerialName("defer_queue")
    data class DeferQueue(val queueId: String) : PendingAction

    @Serializable @SerialName("check_in")
    data class CheckIn(val queueId: String, val restaurantId: String, val photoPath: String) : PendingAction

    @Serializable @SerialName("update_status")
    data class UpdateStatus(val queueId: String, val status: String) : PendingAction

    /** [clientRef] dipakai server untuk menolak tamu yang sama tercatat dua kali. */
    @Serializable @SerialName("add_walk_in")
    data class AddWalkIn(val clientRef: String, val restaurantId: String, val partySize: Int) : PendingAction

    @Serializable @SerialName("submit_review")
    data class SubmitReview(
        val queueId: String,
        val restaurantId: String,
        val userId: String,
        val rating: Int,
        val comment: String
    ) : PendingAction

    @Serializable @SerialName("delete_review")
    data class DeleteReview(val queueId: String) : PendingAction

    @Serializable @SerialName("update_profile")
    data class UpdateProfile(val userId: String, val name: String, val phone: String?) : PendingAction

    @Serializable @SerialName("mark_notification_read")
    data class MarkNotificationRead(val notificationId: String) : PendingAction

    @Serializable @SerialName("mark_all_notifications_read")
    data class MarkAllNotificationsRead(val userId: String) : PendingAction

    @Serializable @SerialName("set_restaurant_active")
    data class SetRestaurantActive(val restaurantId: String, val active: Boolean) : PendingAction
}
