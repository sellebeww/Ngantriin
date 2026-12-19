package org.umn.ngantriin.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.umn.ngantriin.core.AppError
import org.umn.ngantriin.core.ErrorMapper
import java.io.IOException
import java.net.UnknownHostException

/**
 * Fungsi SQL melempar token polos, ini terjemahan yang benar-benar dilihat
 * pengguna, jadi perubahan nama di salah satu sisi harus membuat tes di sini gagal.
 */
class ErrorMapperTest {

    @Test
    fun `network failures map to the offline error`() {
        assertEquals(AppError.Network, ErrorMapper.map(UnknownHostException("no dns")))
        assertEquals(AppError.Network, ErrorMapper.map(IOException("socket closed")))
    }

    @Test
    fun `queue rules from the database reach the user as copy`() {
        assertEquals(AppError.AlreadyInQueue, ErrorMapper.map(Exception("ALREADY_IN_QUEUE")))
        assertEquals(AppError.QueueFull, ErrorMapper.map(Exception("QUEUE_FULL")))
        assertEquals(AppError.RestaurantClosed, ErrorMapper.map(Exception("RESTAURANT_CLOSED")))
        assertEquals(AppError.QueueNotCalled, ErrorMapper.map(Exception("QUEUE_NOT_CALLED")))
        assertEquals(AppError.QueueEmpty, ErrorMapper.map(Exception("QUEUE_EMPTY")))
        assertEquals(AppError.NotRestaurantStaff, ErrorMapper.map(Exception("NOT_RESTAURANT_STAFF")))
    }

    @Test
    fun `restaurant registration rules from 0016 reach the user as copy`() {
        assertEquals(AppError.InvalidRestaurant, ErrorMapper.map(Exception("INVALID_RESTAURANT")))
        assertEquals(AppError.TooManyRestaurants, ErrorMapper.map(Exception("TOO_MANY_RESTAURANTS")))
    }

    @Test
    fun `restaurant verification rules from 0019 reach the user as copy`() {
        assertEquals(AppError.ProofRequired, ErrorMapper.map(Exception("PROOF_REQUIRED")))
        assertEquals(AppError.ApplicationPending, ErrorMapper.map(Exception("APPLICATION_PENDING")))
        assertEquals(AppError.NotResubmittable, ErrorMapper.map(Exception("NOT_RESUBMITTABLE")))
    }

    @Test
    fun `admin review rules from 0021 reach the user as copy`() {
        assertEquals(AppError.NotAdmin, ErrorMapper.map(Exception("NOT_ADMIN")))
        assertEquals(AppError.NotPending, ErrorMapper.map(Exception("NOT_PENDING")))
        assertEquals(AppError.RejectionNoteRequired, ErrorMapper.map(Exception("REJECTION_NOTE_REQUIRED")))
    }

    @Test
    fun `the unique index violation is read as an existing queue`() {
        val error = ErrorMapper.map(
            Exception("duplicate key value violates unique constraint " +
                "\"queues_one_active_per_user_idx\"")
        )
        assertEquals(AppError.AlreadyInQueue, error)
    }

    @Test
    fun `a missing check-in photo reaches the user as copy`() {
        assertEquals(AppError.PhotoRequired, ErrorMapper.map(Exception("PHOTO_REQUIRED")))
    }

    @Test
    fun `check-in window rules from 0012 reach the user as copy`() {
        assertEquals(AppError.CheckInExpired, ErrorMapper.map(Exception("CHECK_IN_EXPIRED")))
        assertEquals(AppError.CheckInNotAllowed, ErrorMapper.map(Exception("CHECK_IN_NOT_ALLOWED")))
        assertEquals(AppError.PhotoNotUploaded, ErrorMapper.map(Exception("PHOTO_NOT_UPLOADED")))
        assertEquals(AppError.InvalidPartySize, ErrorMapper.map(Exception("INVALID_PARTY_SIZE")))
    }

    @Test
    fun `the post-cancel cooldown reaches the user as copy`() {
        assertEquals(AppError.JoinCooldown, ErrorMapper.map(Exception("JOIN_COOLDOWN")))
    }

    @Test
    fun `an expired token asks the user to sign in again`() {
        assertEquals(AppError.SessionExpired, ErrorMapper.map(Exception("JWT expired")))
        assertEquals(
            AppError.SessionExpired,
            ErrorMapper.map(Exception("\"exp\" claim timestamp check failed"))
        )
        assertEquals(
            AppError.InvalidCredentials,
            ErrorMapper.map(Exception("Invalid login credentials"))
        )
    }

    @Test
    fun `auth failures from a live backend get their own message`() {
        assertEquals(
            AppError.EmailNotConfirmed,
            ErrorMapper.map(Exception("invalid_grant Email not confirmed"))
        )
        assertEquals(AppError.EmailTaken, ErrorMapper.map(Exception("User already registered")))
        assertEquals(AppError.TooManyAttempts, ErrorMapper.map(Exception("email rate limit exceeded")))
    }

    @Test
    fun `an unrecognised failure still produces something showable`() {
        val error = ErrorMapper.map(Exception("teapot"))
        assertTrue(error is AppError.Server)
    }
}
