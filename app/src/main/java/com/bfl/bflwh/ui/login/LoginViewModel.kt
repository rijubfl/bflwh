package com.bfl.bflwh.ui.login

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bfl.bflwh.data.AuthRepository
import com.bfl.bflwh.data.DbAuthRepository
import com.bfl.bflwh.data.DeviceInfo
import com.bfl.bflwh.data.SettingsStore
import com.bfl.bflwh.data.User
import com.bfl.bflwh.data.Warehouse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LoginUiState(
    /** Warehouse (country) picked in the spinner; null = none picked yet. */
    val warehouse: Warehouse? = null,
    val username: String = "",
    val password: String = "",
    val isLoading: Boolean = false,
    val error: String? = null,
    val loggedInUser: User? = null
)

class LoginViewModel(application: Application) : AndroidViewModel(application) {

    private val settings = SettingsStore(application)
    private val authRepository: AuthRepository = DbAuthRepository()

    private val _uiState = MutableStateFlow(LoginUiState(warehouse = settings.warehouse))
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    fun onWarehouseChange(value: Warehouse) = _uiState.update { it.copy(warehouse = value, error = null) }

    fun onUsernameChange(value: String) = _uiState.update { it.copy(username = value, error = null) }

    fun onPasswordChange(value: String) = _uiState.update { it.copy(password = value, error = null) }

    fun login() {
        val state = _uiState.value
        val warehouse = state.warehouse
        val error = when {
            warehouse == null -> "Please select a warehouse"
            state.username.isBlank() -> "Please enter username"
            state.password.isBlank() -> "Please enter password"
            else -> null
        }
        if (error != null || warehouse == null) {
            _uiState.update { it.copy(error = error) }
            return
        }
        _uiState.update { it.copy(isLoading = true, error = null) }
        // Old app: the work location is remembered as soon as Sign In is pressed.
        settings.warehouse = warehouse
        viewModelScope.launch {
            val device = DeviceInfo.read(getApplication())
            authRepository.login(warehouse, state.username, state.password, device)
                .onSuccess { user -> _uiState.update { it.copy(isLoading = false, loggedInUser = user) } }
                .onFailure { e -> _uiState.update { it.copy(isLoading = false, error = e.message) } }
        }
    }

    /** Call after navigating away so returning to login starts clean (warehouse is kept). */
    fun onLoginHandled() = _uiState.update { LoginUiState(warehouse = settings.warehouse) }
}
