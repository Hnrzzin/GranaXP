package com.hnrzzin.granaxp.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hnrzzin.granaxp.model.UserModel
import com.hnrzzin.granaxp.repositories.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import android.util.Patterns

sealed class AuthUiState {
    object Idle : AuthUiState()
    object Loading : AuthUiState()
    data class Authenticated(val userId: String, val userProfile: UserModel? = null) : AuthUiState()
    object Unauthenticated : AuthUiState()  // ← deve ser object, não class
    object PasswordResetRequested : AuthUiState()
    data class Error(val message: String) : AuthUiState()
}

class AuthViewModel : ViewModel() {

    private val repository = AuthRepository()
    private val _uiState = MutableStateFlow<AuthUiState>(AuthUiState.Idle)
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private val _signupNotice = MutableStateFlow<String?>(null)
    val signupNotice: StateFlow<String?> = _signupNotice.asStateFlow()

    init {
        checkCurrentUser()
    }

    fun checkCurrentUser() {
        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading
            try {
                val userId = repository.getCurrentUserId()
                _uiState.value = if (userId != null) {
                    AuthUiState.Authenticated(userId, repository.getOrCreateUserProfile(userId))
                } else {
                    AuthUiState.Unauthenticated
                }
            } catch (e: Exception) {
                _uiState.value = AuthUiState.Error(authErrorMessage(e))
            }
        }
    }

    fun login(email: String, pass: String) {
        if (email.isBlank() || pass.isEmpty()) {
            _uiState.value = AuthUiState.Error("Informe seu e-mail e sua senha.")
            return
        }
        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading
            try {
                val userId = repository.loginWithEmail(email.trim(), pass)
                _uiState.value = AuthUiState.Authenticated(userId, repository.getOrCreateUserProfile(userId))
            } catch (e: Exception) {
                _uiState.value = AuthUiState.Error(authErrorMessage(e))
            }
        }
    }

    fun requestPasswordReset(email: String) {
        if (!Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) {
            _uiState.value = AuthUiState.Error("Digite um e-mail válido acima para receber o link.")
            return
        }
        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading
            _uiState.value = try {
                repository.sendPasswordReset(email.trim())
                AuthUiState.PasswordResetRequested
            } catch (e: FirebaseAuthInvalidUserException) {
                // Mesma resposta de quando a conta existe: a tela não revela quem é cadastrado.
                AuthUiState.PasswordResetRequested
            } catch (e: Exception) {
                AuthUiState.Error(authErrorMessage(e))
            }
        }
    }

    fun register(name: String, email: String, pass: String) {
        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading
            try {
                val userId = repository.registerWithEmail(email.trim(), pass)
                val newUser = UserModel(
                    id = userId,
                    name = name,
                    email = email.trim(),
                    level = 1,
                    xp = 0,
                    nextLevelXp = 100
                )
                repository.createUserProfile(newUser)
                _uiState.value = AuthUiState.Authenticated(userId, newUser)
                _signupNotice.value = sendVerification(newUser.email)
            } catch (e: Exception) {
                _uiState.value = AuthUiState.Error(authErrorMessage(e))
            }
        }
    }

    /** A conta já existe neste ponto: uma falha no envio vira aviso e não desfaz o cadastro. */
    private suspend fun sendVerification(email: String): String {
        val result = try {
            repository.sendEmailVerification()
            "Enviamos um link de confirmação para $email. Confira também o spam."
        } catch (e: Exception) {
            Log.w("AuthViewModel", "Falha ao enviar confirmação: ${e.javaClass.simpleName}")
            "Não conseguimos enviar o link de confirmação para $email."
        }
        return "$result\n\nSe o endereço estiver errado, exclua a conta no Perfil e cadastre-se de novo. Sem o e-mail certo, não dá para recuperar a senha."
    }

    fun clearMessage() {
        _uiState.update { it.withoutMessage() }
    }

    fun dismissSignupNotice() {
        _signupNotice.value = null
    }

    fun logout() {
        // Mantido sem alterações
        viewModelScope.launch {
            try {
                repository.logout()
                _uiState.value = AuthUiState.Unauthenticated
            } catch (e: Exception) {
                _uiState.value = AuthUiState.Error("Erro ao sair: ${e.message}")
            }
        }
    }
}

internal fun AuthUiState.withoutMessage(): AuthUiState =
    if (this is AuthUiState.Error || this is AuthUiState.PasswordResetRequested) AuthUiState.Unauthenticated else this

internal fun authErrorMessage(error: Exception): String = when (error) {
    // WeakPassword herda de InvalidCredentials, por isso vem antes.
    is FirebaseAuthWeakPasswordException -> "Use uma senha mais forte, com pelo menos 6 caracteres."
    is FirebaseAuthInvalidCredentialsException,
    is FirebaseAuthInvalidUserException -> "E-mail ou senha inválidos."
    is FirebaseAuthUserCollisionException -> "Já existe uma conta com este e-mail."
    is FirebaseTooManyRequestsException -> "Muitas tentativas. Aguarde alguns minutos e tente de novo."
    is FirebaseNetworkException -> "Sem conexão com a internet. Tente novamente."
    else -> {
        // Só o tipo: a mensagem do Firebase pode trazer e-mail ou UID.
        Log.w("AuthViewModel", "Falha de autenticação: ${error.javaClass.simpleName}")
        "Não foi possível concluir. Verifique sua conexão e tente novamente."
    }
}
