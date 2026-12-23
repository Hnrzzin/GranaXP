package com.hnrzzin.granaxp.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.hnrzzin.granaxp.ui.theme.GranaXPColors
import com.hnrzzin.granaxp.ui.theme.screens.HomeScreen
import com.hnrzzin.granaxp.ui.theme.screens.ProfileScreen
import com.hnrzzin.granaxp.ui.theme.screens.TransactionsScreen
import com.hnrzzin.granaxp.ui.theme.screens.auth.LoginScreen
import com.hnrzzin.granaxp.ui.theme.screens.auth.RegisterScreen
import com.hnrzzin.granaxp.viewmodel.AppViewModelFactory
import com.hnrzzin.granaxp.viewmodel.AuthUiState
import com.hnrzzin.granaxp.viewmodel.AuthViewModel
import com.hnrzzin.granaxp.ui.theme.screens.LearnScreen
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

sealed class Screen(val route: String) {
    object Login : Screen("login")
    object Register : Screen("register")
    object Home : Screen("home")

    object Profile : Screen("profile")
    object TransactionList : Screen("transaction_list")

    object Learn : Screen("learn")
}

private val authRoutes = setOf(Screen.Login.route, Screen.Register.route)

@Composable
fun AppNavigation() {
    val navController = rememberNavController()
    val authViewModel: AuthViewModel = viewModel()
    val authUiState by authViewModel.uiState.collectAsStateWithLifecycle()
    val signupNotice by authViewModel.signupNotice.collectAsStateWithLifecycle()


    // Espera só a primeira verificação de sessão, o que evita piscar o Login para quem já
    // entrou. Depois disso as telas ficam montadas, e um erro não apaga o que foi digitado.
    var startDestination by remember { mutableStateOf<String?>(null) }
    if (startDestination == null) {
        startDestination = when (authUiState) {
            is AuthUiState.Idle, is AuthUiState.Loading -> null
            is AuthUiState.Authenticated -> Screen.Home.route
            else -> Screen.Login.route
        }
    }
    val start = startDestination ?: run {
        SplashLoading()
        return
    }

    // As abas não se empilham: Voltar sempre retorna ao Início.
    val navigateToTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(Screen.Home.route)
            launchSingleTop = true
        }
    }

    LaunchedEffect(authUiState) {
        when (authUiState) {
            is AuthUiState.Authenticated -> {
                if (navController.currentDestination?.route in authRoutes) {
                    navController.navigate(Screen.Home.route) {
                        popUpTo(navController.graph.id) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
            is AuthUiState.Unauthenticated, is AuthUiState.Error -> {
                if (navController.currentDestination?.route !in authRoutes) {
                    navController.navigate(Screen.Login.route) {
                        popUpTo(navController.graph.id) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
            else -> Unit
        }

    }


    signupNotice?.let { notice ->
        AlertDialog(
            onDismissRequest = authViewModel::dismissSignupNotice,
            title = { Text("Confirme seu e-mail") },
            text = { Text(notice) },
            confirmButton = {
                TextButton(onClick = authViewModel::dismissSignupNotice) { Text("Entendi") }
            }
        )
    }

    NavHost(
        navController = navController,
        startDestination = start
    ){

        // --- Rotas de Autenticação ---

        composable(Screen.Login.route) {
            LoginScreen(
                // Passamos A MESMA instância de AuthViewModel criada acima.
                // Isto evita o bug de instâncias duplicadas com estados diferentes.
                viewModel = authViewModel,
                onLoginSuccess = {
                    // A navegação é controlada pelo LaunchedEffect(authUiState).
                    // Este callback pode ser deixado vazio ou usado para logs.
                },
                onNavigateToRegister = {
                    navController.navigate(Screen.Register.route)
                }
            )
        }

        composable(Screen.Register.route) {
            RegisterScreen(
                viewModel = authViewModel,
                onRegisterSuccess = {
                    // A navegação é controlada pelo LaunchedEffect(authUiState).
                },
                onNavigateToLogin = {
                    navController.popBackStack()
                }
            )
        }

        // --- Rotas Principais (requerem userId) ---

        composable(Screen.Home.route) {
            val userId = (authUiState as? AuthUiState.Authenticated)?.userId
                ?: return@composable
            val factory = AppViewModelFactory(userId)

            HomeScreen(
                viewModel = viewModel(factory = factory),
                dailyMissionViewModel = viewModel(factory = factory),

                onNavigateToTransactions = {
                    navigateToTab(Screen.TransactionList.route)
                },
                onNavigateToLearn = {
                    navigateToTab(Screen.Learn.route)
                },
                onNavigateToProfile = {
                    navigateToTab(Screen.Profile.route)
                }
            )
        }


        composable(Screen.TransactionList.route) {
            // Recupera o ID do usuário logado para a factory
            val userId = (authUiState as? AuthUiState.Authenticated)?.userId
                ?: return@composable
            val factory = AppViewModelFactory(userId)

            TransactionsScreen(
                // Injeta os 4 ViewModels exigidos pela nova TransactionsScreen
                transactionViewModel = viewModel(factory = factory),
                budgetViewModel = viewModel(factory = factory),
                goalViewModel = viewModel(factory = factory),
                reminderViewModel = viewModel(factory = factory),
                userViewModel = viewModel(factory = factory),   // ← novo
                dailyMissionViewModel = viewModel(factory = factory),

                // Mapeia as novas ações de navegação da tela
                onNavigateToHome = {
                    navigateToTab(Screen.Home.route)
                },
                onNavigateToLearn = {
                    navigateToTab(Screen.Learn.route)
                },
                onNavigateToProfile = {
                    navigateToTab(Screen.Profile.route)
                },

            )
        }
        composable(Screen.Profile.route) {
            val userId = (authUiState as? AuthUiState.Authenticated)?.userId
                ?: return@composable
            val factory = AppViewModelFactory(userId)

            ProfileScreen(
                userViewModel = viewModel(factory = factory),
                achievementViewModel = viewModel(factory = factory),
                onNavigateToHome = {
                    navigateToTab(Screen.Home.route)
                },
                onNavigateToTransactions = {
                    navigateToTab(Screen.TransactionList.route)
                },
                onNavigateToLearn = {
                    navigateToTab(Screen.Learn.route)
                },
                onLogout = { authViewModel.logout() },
                onAccountDeleted = { authViewModel.logout() }
            )
        }


        composable(Screen.Learn.route) {
            val userId = (authUiState as? AuthUiState.Authenticated)?.userId
                ?: return@composable
            val factory = AppViewModelFactory(userId)

            LearnScreen(
                viewModel = viewModel(factory = factory),
                dailyMissionViewModel = viewModel(factory = factory),
                userViewModel = viewModel(factory = factory),
                onNavigateToHome = {
                    navigateToTab(Screen.Home.route)
                },
                onNavigateToTransactions = {
                    navigateToTab(Screen.TransactionList.route)
                },
                onNavigateToProfile = {
                    navigateToTab(Screen.Profile.route)
                }

            )

        }

    }


}
@Composable
private fun SplashLoading() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(GranaXPColors.Primary),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(color = GranaXPColors.White)
    }
}
