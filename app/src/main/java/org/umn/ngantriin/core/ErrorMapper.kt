package org.umn.ngantriin.core

import android.util.Log
import io.github.jan.supabase.exceptions.RestException
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Mengubah apa pun yang dilempar lapisan network menjadi [AppError].
 *
 * Supabase mengirim `raise exception 'QUEUE_FULL'` dari Postgres sebagai
 * error HTTP yang body-nya memuat token itu, jadi mencocokkan token itulah
 * cara aturan di 0002_queue_functions.sql sampai ke pengguna sebagai pesan.
 */
object ErrorMapper {

    private const val TAG = "Ngantriin"

    fun map(throwable: Throwable): AppError {
        if (throwable is CancellationException) throw throwable
        Log.w(TAG, "Mapping failure: ${throwable::class.simpleName}", throwable)

        val message = buildString {
            append(throwable.message.orEmpty())
            append(' ')
            append(throwable.cause?.message.orEmpty())
        }

        return when {
            throwable is UnknownHostException ||
                throwable is SocketTimeoutException ||
                throwable is IOException -> AppError.Network

            // Server sedang bermasalah: coba lagi nanti, jangan buang aksinya.
            throwable is RestException && throwable.statusCode >= 500 -> AppError.Network

            message.contains("JOIN_EXPIRED") -> AppError.JoinExpired

            message.contains("ALREADY_IN_QUEUE") ||
                message.contains("queues_one_active_per_user_idx") -> AppError.AlreadyInQueue

            message.contains("JOIN_COOLDOWN") -> AppError.JoinCooldown

            message.contains("RESTAURANT_CLOSED") -> AppError.RestaurantClosed
            message.contains("SEATS_AVAILABLE") -> AppError.SeatsAvailable
            message.contains("QUEUE_FULL") -> AppError.QueueFull
            message.contains("QUEUE_NOT_FOUND") -> AppError.QueueNotFound
            message.contains("QUEUE_NOT_CALLED") -> AppError.QueueNotCalled
            message.contains("QUEUE_NOT_CANCELLABLE") -> AppError.QueueNotCancellable
            message.contains("DEFER_NOT_ALLOWED") -> AppError.DeferNotAllowed
            message.contains("QUEUE_EMPTY") -> AppError.QueueEmpty
            message.contains("NOT_RESTAURANT_STAFF") -> AppError.NotRestaurantStaff
            message.contains("INVALID_RESTAURANT") -> AppError.InvalidRestaurant
            message.contains("TOO_MANY_RESTAURANTS") -> AppError.TooManyRestaurants
            message.contains("PROOF_REQUIRED") -> AppError.ProofRequired
            message.contains("APPLICATION_PENDING") -> AppError.ApplicationPending
            message.contains("NOT_RESUBMITTABLE") -> AppError.NotResubmittable
            message.contains("NOT_ADMIN") -> AppError.NotAdmin
            message.contains("NOT_PENDING") -> AppError.NotPending
            message.contains("REJECTION_NOTE_REQUIRED") -> AppError.RejectionNoteRequired
            message.contains("RESTAURANT_NOT_FOUND") -> AppError.QueueNotFound
            message.contains("ILLEGAL_TRANSITION") -> AppError.Server("illegal transition")

            message.contains("PHOTO_REQUIRED") -> AppError.PhotoRequired
            message.contains("PHOTO_NOT_UPLOADED") -> AppError.PhotoNotUploaded
            message.contains("CHECK_IN_EXPIRED") -> AppError.CheckInExpired
            message.contains("CHECK_IN_NOT_ALLOWED") -> AppError.CheckInNotAllowed
            message.contains("INVALID_PARTY_SIZE") -> AppError.InvalidPartySize
            message.contains("REVIEW_EXISTS") ||
                message.contains("reviews_queue_id_key") -> AppError.ReviewNotAllowed

            message.contains("NOT_AUTHENTICATED", ignoreCase = true) ||
                message.contains("JWT expired", ignoreCase = true) ||
                // Bentuk yang dikirim Storage untuk token kedaluwarsa.
                message.contains("\"exp\" claim", ignoreCase = true) ||
                message.contains("invalid_token", ignoreCase = true) -> AppError.SessionExpired

            // Sebelum InvalidCredentials: GoTrue bisa membungkusnya sebagai invalid_grant.
            message.contains("email_not_confirmed", ignoreCase = true) ||
                message.contains("Email not confirmed", ignoreCase = true) -> AppError.EmailNotConfirmed

            message.contains("user_already_exists", ignoreCase = true) ||
                message.contains("already registered", ignoreCase = true) -> AppError.EmailTaken

            (throwable is RestException && throwable.statusCode == 429) ||
                message.contains("rate limit", ignoreCase = true) -> AppError.TooManyAttempts

            message.contains("Invalid login credentials", ignoreCase = true) ||
                message.contains("invalid_grant", ignoreCase = true) -> AppError.InvalidCredentials

            message.contains("violates row-level security", ignoreCase = true) ->
                AppError.NotRestaurantStaff

            message.isBlank() -> AppError.Unknown(throwable::class.simpleName.orEmpty())
            else -> AppError.Server(message.trim())
        }
    }
}

/** Menjalankan [block], dan melempar apa pun diubah jadi [Outcome.Failure]. */
inline fun <T> runCatchingOutcome(block: () -> T): Outcome<T> = try {
    Outcome.Success(block())
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (throwable: Throwable) {
    Outcome.Failure(ErrorMapper.map(throwable))
}
