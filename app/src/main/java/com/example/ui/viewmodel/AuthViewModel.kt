package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.SessionConfig
import com.example.data.repository.ApiResult
import com.example.data.repository.TimbreRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AuthMode {
    LOGIN,
    REGISTER,
    VERIFY_EMAIL,
    FORGOT_PASSWORD,
    RESET_PASSWORD
}

data class AuthUiState(
    val mode: AuthMode = AuthMode.LOGIN,
    val isLoading: Boolean = false,
    val pendingEmail: String = "",
    val errorMessage: String? = null,
    val infoMessage: String? = null
)

class AuthViewModel(
    private val repository: TimbreRepository
) : ViewModel() {

    val session: StateFlow<SessionConfig> = repository.sessionFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SessionConfig()
    )

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun switchMode(mode: AuthMode) {
        _uiState.update { it.copy(mode = mode, errorMessage = null, infoMessage = null) }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    fun login(email: String, password: String) {
        if (email.isBlank() || !email.contains("@")) {
            _uiState.update { it.copy(errorMessage = "Ingresa un correo electrónico válido.") }
            return
        }
        if (password.length < 6) {
            _uiState.update { it.copy(errorMessage = "La contraseña debe tener al menos 6 caracteres.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            val fcmToken = session.value.fcmToken.ifBlank { "pending_fcm_token" }
            when (val res = repository.login(email, password, fcmToken)) {
                is ApiResult.Success -> {
                    _uiState.update { it.copy(isLoading = false) }
                }
                is ApiResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = res.message,
                            pendingEmail = email.trim()
                        )
                    }
                }
            }
        }
    }

    fun register(name: String, email: String, password: String) {
        if (name.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Ingresa tu nombre completo.") }
            return
        }
        if (email.isBlank() || !email.contains("@")) {
            _uiState.update { it.copy(errorMessage = "Ingresa un correo electrónico válido.") }
            return
        }
        if (password.length < 8) {
            _uiState.update { it.copy(errorMessage = "La contraseña debe tener al menos 8 caracteres.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            when (val res = repository.register(name, email, password)) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            mode = AuthMode.VERIFY_EMAIL,
                            pendingEmail = email.trim(),
                            infoMessage = res.data
                        )
                    }
                }
                is ApiResult.Error -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
                }
            }
        }
    }

    fun verifyEmail(email: String, code: String) {
        if (email.isBlank() || code.trim().length < 4) {
            _uiState.update { it.copy(errorMessage = "Ingresa tu correo y el código recibido por email.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            val fcmToken = session.value.fcmToken.ifBlank { "pending_fcm_token" }
            when (val res = repository.verifyEmail(email, code, fcmToken)) {
                is ApiResult.Success -> {
                    _uiState.update { it.copy(isLoading = false) }
                }
                is ApiResult.Error -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
                }
            }
        }
    }

    fun resendVerification(email: String) {
        if (email.isBlank() || !email.contains("@")) {
            _uiState.update { it.copy(errorMessage = "Ingresa el correo para reenviar el código.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            when (val res = repository.resendVerification(email)) {
                is ApiResult.Success -> _uiState.update { it.copy(isLoading = false, infoMessage = res.data) }
                is ApiResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun forgotPassword(email: String) {
        if (email.isBlank() || !email.contains("@")) {
            _uiState.update { it.copy(errorMessage = "Ingresa el correo de tu cuenta.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            when (val res = repository.forgotPassword(email)) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            mode = AuthMode.RESET_PASSWORD,
                            pendingEmail = email.trim(),
                            infoMessage = res.data
                        )
                    }
                }
                is ApiResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun resetPassword(email: String, code: String, newPassword: String) {
        if (code.isBlank() || newPassword.length < 8) {
            _uiState.update { it.copy(errorMessage = "Ingresa el código y una nueva contraseña de al menos 8 caracteres.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
            when (val res = repository.resetPassword(email, code, newPassword)) {
                is ApiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            mode = AuthMode.LOGIN,
                            infoMessage = res.data
                        )
                    }
                }
                is ApiResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun saveServerConfig(apiBaseUrl: String, reverbWsUrl: String) {
        viewModelScope.launch {
            val result = repository.sessionStore.saveServerConfig(apiBaseUrl, reverbWsUrl)
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(infoMessage = "Servidor API y Reverb actualizados.", errorMessage = null) }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: "URL inválida.") }
                }
            )
        }
    }

    fun logout(onDone: () -> Unit) {
        viewModelScope.launch {
            repository.logout()
            onDone()
        }
    }

    companion object {
        fun factory(repository: TimbreRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = AuthViewModel(repository) as T
            }
    }
}
