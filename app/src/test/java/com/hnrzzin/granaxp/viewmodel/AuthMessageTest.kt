package com.hnrzzin.granaxp.viewmodel

import org.junit.Assert.assertSame
import org.junit.Test

class AuthMessageTest {
    @Test
    fun `trocar de tela limpa so o aviso`() {
        assertSame(AuthUiState.Unauthenticated, AuthUiState.Error("E-mail ou senha inválidos.").withoutMessage())
        assertSame(AuthUiState.Unauthenticated, AuthUiState.PasswordResetRequested.withoutMessage())

        val session = AuthUiState.Authenticated("uid")
        listOf(session, AuthUiState.Loading, AuthUiState.Idle).forEach { assertSame(it, it.withoutMessage()) }
    }
}
