package org.umn.ngantriin.ui.auth

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.umn.ngantriin.R
import org.umn.ngantriin.core.AppError
import org.umn.ngantriin.core.Outcome
import org.umn.ngantriin.core.Validators
import org.umn.ngantriin.domain.repository.AuthRepository

data class LoginUiState(
    val email: String = "",
    val password: String = "",
    @param:StringRes val emailError: Int? = null,
    @param:StringRes val passwordError: Int? = null,
    val isSubmitting: Boolean = false,
    val error: AppError? = null,
    /** Diisi oleh [LoginViewModel.sendPasswordReset], layar yang mengisi emailnya. */
    val resetEmailSent: String? = null
) {
    val canSubmit: Boolean
        get() = email.isNotBlank() && password.isNotBlank() && !isSubmitting
}

class LoginViewModel(
    private val authRepository: AuthRepository,
    val isDemoMode: Boolean
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    fun onEmailChange(value: String) {
        _uiState.update { it.copy(email = value, emailError = null, error = null) }
    }

    fun onPasswordChange(value: String) {
        _uiState.update { it.copy(password = value, passwordError = null, error = null) }
    }

    /** Hanya untuk mode contoh, yang tidak memverifikasi kata sandi. */
    fun signInDemo(email: String) {
        if (!isDemoMode || _uiState.value.isSubmitting) return
        _uiState.update { it.copy(email = email, password = "demo1234", emailError = null, passwordError = null) }
        signIn()
    }

    /**
     * Navigasi tidak dipicu dari sini: flow sesi adalah sumber tunggal untuk
     * posisi aplikasi, jadi login yang berhasil cukup membiarkan flow itu
     * memindahkan pengguna.
     */
    fun signIn() {
        val state = _uiState.value
        val emailError = Validators.emailError(state.email)
        // Saat login hanya bentuknya yang dicek. Aturan panjang di sini akan menolak
        // password lama yang valid, server yang memutuskan benar atau tidaknya.
        val passwordError = if (state.password.isBlank()) {
            R.string.validation_password_required
        } else {
            null
        }

        if (emailError != null || passwordError != null) {
            _uiState.update { it.copy(emailError = emailError, passwordError = passwordError) }
            return
        }

        _uiState.update { it.copy(isSubmitting = true, error = null, resetEmailSent = null) }
        viewModelScope.launch {
            when (val outcome = authRepository.signIn(state.email, state.password)) {
                is Outcome.Success -> _uiState.update { it.copy(isSubmitting = false) }
                is Outcome.Failure ->
                    _uiState.update { it.copy(isSubmitting = false, error = outcome.error) }
            }
        }
    }

    fun sendPasswordReset() {
        val email = _uiState.value.email
        val emailError = Validators.emailError(email)
        if (emailError != null) {
            _uiState.update { it.copy(emailError = emailError) }
            return
        }

        _uiState.update { it.copy(isSubmitting = true, error = null) }
        viewModelScope.launch {
            when (val outcome = authRepository.sendPasswordReset(email)) {
                is Outcome.Success -> _uiState.update {
                    it.copy(isSubmitting = false, resetEmailSent = email.trim())
                }
                is Outcome.Failure ->
                    _uiState.update { it.copy(isSubmitting = false, error = outcome.error) }
            }
        }
    }
}
