package org.umn.ngantriin.ui.staff

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.umn.ngantriin.core.AppError
import org.umn.ngantriin.core.Outcome
import org.umn.ngantriin.domain.model.Restaurant
import org.umn.ngantriin.domain.model.RestaurantSettings
import org.umn.ngantriin.domain.repository.AuthRepository
import org.umn.ngantriin.domain.repository.RestaurantRepository
import java.time.LocalTime

/** Isi form sebagai teks, supaya angka setengah diketik tidak dipaksa jadi nilai. */
data class SettingsForm(
    val description: String = "",
    val houseRules: String = "",
    val open24Hours: Boolean = false,
    val openingTime: String = "",
    val closingTime: String = "",
    val serviceMinutes: String = "",
    val capacity: String = "",
    val checkInWindow: String = "",
    val maxParty: String = ""
) {
    /** Null kalau ada yang kosong atau di luar batas. */
    fun parse(): RestaurantSettings? {
        val opening = if (open24Hours) LocalTime.MIDNIGHT else clock(openingTime)
        val closing = if (open24Hours) LocalTime.MIDNIGHT else clock(closingTime)
        return RestaurantSettings(
            description = description,
            houseRules = houseRules,
            openingTime = opening ?: return null,
            closingTime = closing ?: return null,
            averageServiceMinutes = serviceMinutes.toIntOrNull() ?: return null,
            queueCapacity = capacity.toIntOrNull() ?: return null,
            checkInWindowMinutes = checkInWindow.toIntOrNull() ?: return null,
            maxPartySize = maxParty.toIntOrNull() ?: return null
        ).takeIf { it.isValid }
    }

    /** Menerima "9:00", "09.00", atau "0900". */
    private fun clock(text: String): LocalTime? {
        val digits = text.filter(Char::isDigit)
        if (digits.length !in 3..4) return null
        val hour = digits.dropLast(2).toInt()
        val minute = digits.takeLast(2).toInt()
        return if (hour in 0..23 && minute in 0..59) LocalTime.of(hour, minute) else null
    }

    companion object {
        fun of(r: Restaurant) = SettingsForm(
            description = r.description,
            houseRules = r.houseRules,
            open24Hours = r.isOpen24Hours,
            openingTime = if (r.isOpen24Hours) "10:00" else r.openingTime.toString(),
            closingTime = if (r.isOpen24Hours) "22:00" else r.closingTime.toString(),
            serviceMinutes = r.averageServiceMinutes.toString(),
            capacity = r.queueCapacity.toString(),
            checkInWindow = r.checkInWindowMinutes.toString(),
            maxParty = r.maxPartySize.toString()
        )
    }
}

data class RestaurantSettingsUiState(
    val isLoading: Boolean = true,
    /** Hanya untuk staf dengan lebih dari satu restoran. */
    val managed: List<Restaurant> = emptyList(),
    val restaurant: Restaurant? = null,
    val form: SettingsForm = SettingsForm(),
    val photoUri: String? = null,
    val isSaving: Boolean = false,
    val saved: Boolean = false,
    val invalid: Boolean = false,
    val error: AppError? = null
)

class RestaurantSettingsViewModel(
    private val authRepository: AuthRepository,
    private val restaurantRepository: RestaurantRepository,
    private val restaurantId: String?
) : ViewModel() {

    private val _state = MutableStateFlow(RestaurantSettingsUiState())
    val state: StateFlow<RestaurantSettingsUiState> = _state.asStateFlow()
    private var photo: ByteArray? = null

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            val outcome = if (restaurantId != null) {
                when (val one = restaurantRepository.refreshRestaurant(restaurantId)) {
                    is Outcome.Success -> Outcome.Success(listOf(one.data))
                    is Outcome.Failure -> Outcome.Failure(one.error)
                }
            } else {
                restaurantRepository.managedRestaurants(authRepository.currentUserOrNull()?.id.orEmpty())
            }
            when (outcome) {
                is Outcome.Success -> {
                    val approved = outcome.data.filter { it.isApproved }
                    _state.value = RestaurantSettingsUiState(isLoading = false, managed = approved)
                    approved.firstOrNull()?.let(::select)
                }
                is Outcome.Failure -> _state.update { it.copy(isLoading = false, error = outcome.error) }
            }
        }
    }

    fun select(restaurant: Restaurant) {
        photo = null
        _state.update {
            it.copy(
                restaurant = restaurant, form = SettingsForm.of(restaurant), photoUri = null,
                saved = false, invalid = false, error = null
            )
        }
    }

    fun edit(form: SettingsForm) = _state.update { it.copy(form = form, saved = false, invalid = false, error = null) }

    fun onPhoto(uri: String, bytes: ByteArray) {
        photo = bytes
        _state.update { it.copy(photoUri = uri, saved = false) }
    }

    fun save() {
        val current = _state.value
        val id = current.restaurant?.id ?: return
        if (current.isSaving) return
        val settings = current.form.parse()
        if (settings == null) {
            _state.update { it.copy(invalid = true) }
            return
        }
        _state.update { it.copy(isSaving = true, saved = false, error = null) }
        viewModelScope.launch {
            when (val outcome = restaurantRepository.updateSettings(id, settings, photo)) {
                is Outcome.Success -> {
                    select(outcome.data)
                    _state.update { state ->
                        state.copy(
                            isSaving = false,
                            saved = true,
                            managed = state.managed.map { if (it.id == id) outcome.data else it }
                        )
                    }
                }
                is Outcome.Failure -> _state.update { it.copy(isSaving = false, error = outcome.error) }
            }
        }
    }
}
