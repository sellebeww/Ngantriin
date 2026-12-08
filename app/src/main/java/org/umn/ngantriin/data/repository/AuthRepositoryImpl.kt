package org.umn.ngantriin.data.repository

import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.umn.ngantriin.core.AppError
import org.umn.ngantriin.core.Outcome
import org.umn.ngantriin.data.local.prefs.UserPreferencesDataStore
import org.umn.ngantriin.work.Outbox
import org.umn.ngantriin.work.PendingAction
import java.io.IOException
import org.umn.ngantriin.core.runCatchingOutcome
import org.umn.ngantriin.data.local.NgantriinDatabase
import org.umn.ngantriin.data.remote.datasource.AuthRemoteDataSource
import org.umn.ngantriin.data.remote.datasource.RemoteSession
import org.umn.ngantriin.domain.model.User
import org.umn.ngantriin.domain.repository.AuthRepository
import org.umn.ngantriin.domain.repository.SessionState

class AuthRepositoryImpl(
    private val remote: AuthRemoteDataSource,
    private val database: NgantriinDatabase,
    private val preferences: UserPreferencesDataStore,
    private val outbox: () -> Outbox,
    scope: CoroutineScope,
    /** Mode contoh: tiket dan ulasan di Room adalah satu-satunya salinan, bukan cache. */
    private val roomIsBackend: Boolean = false
) : AuthRepository {

    private val cachedUser = MutableStateFlow<User?>(null)
    private val _recoveryPending = MutableStateFlow(false)
    override val recoveryPending: StateFlow<Boolean> = _recoveryPending.asStateFlow()

    private val restoredSession: Flow<SessionState> = remote.session
        .map { session ->
            when (session) {
                RemoteSession.Initializing -> SessionState.Loading

                RemoteSession.SignedOut -> {
                    cachedUser.value = null
                    SessionState.SignedOut
                }

                RemoteSession.Unreachable -> {
                    val user = cachedUser.value ?: preferences.cachedProfile()
                    cachedUser.value = user
                    user?.let { SessionState.SignedIn(it) } ?: SessionState.SignedOut
                }

                is RemoteSession.SignedIn -> {
                    val known = cachedUser.value?.takeIf { it.id == session.userId }
                    val user = known
                        ?: runCatching { remote.fetchProfile(session.userId) }.getOrNull()
                            ?.also { preferences.setCachedProfile(it) }
                        ?: preferences.cachedProfile()?.takeIf { it.id == session.userId }
                        // Offline tapi sesi masih valid: masuk ke aplikasi dengan profil
                        // sementara, jangan biarkan pengguna tertahan di splash menunggu
                        // profil diambil.
                        ?: User(id = session.userId, name = "", email = "")
                    cachedUser.value = user
                    SessionState.SignedIn(user)
                }
            }
        }

    // Profil yang diperbarui harus sampai ke navigasi juga: mendaftarkan restoran
    // mengubah role tanpa menyentuh sesi auth, dan role menentukan kamu ada di
    // bagian aplikasi yang mana.
    override val sessionState: Flow<SessionState> = combine(restoredSession, cachedUser) { state, user ->
        if (state is SessionState.SignedIn && user != null && user.id == state.user.id) {
            SessionState.SignedIn(user)
        } else {
            state
        }
    }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, SessionState.Loading)

    override fun currentUserOrNull(): User? = cachedUser.value

    override suspend fun signIn(email: String, password: String): Outcome<User> =
        runCatchingOutcome { remote.signIn(email, password).also { remember(it) } }

    override suspend fun signUp(name: String, email: String, password: String): Outcome<User> =
        runCatchingOutcome {
            remote.signUp(name, email, password).also { user ->
                if (user.id.isNotBlank()) remember(user)
            }
        }

    private suspend fun remember(user: User) {
        // Sesi lama bisa hangus tanpa logout: antreannya tidak boleh terkirim atas nama akun lain.
        val previous = preferences.cachedProfile()?.id
        if (previous != null && previous != user.id) database.pendingActionDao().clear()
        cachedUser.value = user
        preferences.setCachedProfile(user)
    }

    override suspend fun signOut(): Outcome<Unit> {
        // Logout membuang cache, jadi perubahan yang belum terkirim harus keluar dulu.
        if (!outbox().flush()) {
            outbox().rejected.value = AppError.UnsyncedChanges
            return Outcome.Failure(AppError.UnsyncedChanges)
        }
        return clearSession()
    }

    private suspend fun clearSession(): Outcome<Unit> = runCatchingOutcome {
        // Sebisanya, dan sebelum sesi hilang: kalau tidak, HP ini terus menerima
        // push antrean akun sebelumnya. Trigger 0013 menutup kasus saat
        // panggilan ini tidak sampai.
        remote.currentUserId()?.let { id -> runCatching { remote.clearPushToken(id) } }
        remote.signOut()
        cachedUser.value = null
        preferences.setCachedProfile(null)
        // Keluar secara eksplisit adalah satu-satunya saat yang tepat untuk membuang
        // cache: membiarkan tiket akun lain di perangkat membingungkan dan
        // sedikit membocorkan privasi.
        if (!roomIsBackend) {
            database.queueDao().clear()
            database.reviewDao().clear()
        }
        database.notificationDao().clear()
        database.pendingActionDao().clear()
    }

    override suspend fun sendPasswordReset(email: String): Outcome<Unit> =
        runCatchingOutcome { remote.sendPasswordReset(email) }

    override fun handleRecoveryLink(intent: Intent) {
        remote.handleRecoveryLink(intent) { _recoveryPending.value = true }
    }

    override suspend fun updatePassword(newPassword: String): Outcome<Unit> =
        runCatchingOutcome {
            remote.updatePassword(newPassword)
            _recoveryPending.value = false
        }

    override suspend fun abandonRecovery(): Outcome<Unit> {
        _recoveryPending.value = false
        return signOut()
    }

    override suspend fun refreshProfile(): Outcome<User> = runCatchingOutcome {
        if (!outbox().flush()) throw IOException()
        val id = remote.currentUserId() ?: error("NOT_AUTHENTICATED")
        remote.fetchProfile(id).also { remember(it) }
    }

    override suspend fun updateProfile(name: String, phone: String?): Outcome<User> {
        val current = cachedUser.value ?: return Outcome.Failure(AppError.SessionExpired)
        return outbox().write(
            action = PendingAction.UpdateProfile(current.id, name, phone),
            online = { remote.updateProfile(current.id, name, phone).also { remember(it) } },
            offline = { current.copy(name = name.trim(), phone = phone?.trim()).also { remember(it) } }
        )
    }

    override suspend fun syncPushToken(token: String): Outcome<Unit> = runCatchingOutcome {
        val id = remote.currentUserId() ?: return@runCatchingOutcome
        remote.updatePushToken(id, token)
    }

    override suspend fun syncLocale(locale: String): Outcome<Unit> = runCatchingOutcome {
        val id = remote.currentUserId() ?: return@runCatchingOutcome
        remote.updateLocale(id, locale)
    }
}
