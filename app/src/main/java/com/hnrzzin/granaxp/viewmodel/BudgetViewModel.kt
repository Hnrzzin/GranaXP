package com.hnrzzin.granaxp.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hnrzzin.granaxp.model.BudgetModel
import com.hnrzzin.granaxp.model.BudgetPlanType
import com.hnrzzin.granaxp.repositories.BudgetRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Calendar
import com.hnrzzin.granaxp.repositories.pendingExpenseDates
import kotlinx.coroutines.CancellationException

// 1. CORRIGIDO: Estado isolado para carregar e listar os orçamentos na tela
sealed class BudgetUiState {
    object Loading : BudgetUiState()
    data class Success(val budgets: List<BudgetModel>) : BudgetUiState()
    data class Error(val message: String) : BudgetUiState()
}

// 2. CORRIGIDO: Estado isolado para os fluxos de Criar, Editar e Deletar (Formulários)
sealed class BudgetActionState {
    object Idle : BudgetActionState()
    object Loading : BudgetActionState()
    object Success : BudgetActionState()
    data class Error(val message: String) : BudgetActionState()
}

sealed class BudgetAutomationWarning {
    data class FixedPaymentFailed(val message: String) : BudgetAutomationWarning()
    data class VariableCloseFailed(val message: String) : BudgetAutomationWarning()
}

class BudgetViewModel(private val userId: String) : ViewModel() {
    private val repository = BudgetRepository(userId)

    // CORRIGIDO: Agora usa BudgetUiState para monitorar a lista
    private val _uiState = MutableStateFlow<BudgetUiState>(BudgetUiState.Loading)
    val uiState: StateFlow<BudgetUiState> = _uiState.asStateFlow()

    private val _actionState = MutableStateFlow<BudgetActionState>(BudgetActionState.Idle)
    val actionState: StateFlow<BudgetActionState> = _actionState.asStateFlow()

    private val _automationWarning = MutableStateFlow<BudgetAutomationWarning?>(null)
    val automationWarning: StateFlow<BudgetAutomationWarning?> = _automationWarning.asStateFlow()

    /** Sobe a cada despesa lançada aqui, para o histórico se atualizar. */
    private val _postedExpenses = MutableStateFlow(0)
    val postedExpenses: StateFlow<Int> = _postedExpenses.asStateFlow()

    init {
        postMonthlyExpenses(
            BudgetPlanType.FIXO,
            BudgetAutomationWarning.FixedPaymentFailed(
                "Não foi possível confirmar o pagamento de alguns gastos fixos. Verifique sua conexão."
            ),
        )
        postMonthlyExpenses(
            BudgetPlanType.VARIAVEL,
            BudgetAutomationWarning.VariableCloseFailed(
                "Não foi possível fechar alguns gastos variáveis do mês. Verifique sua conexão."
            ),
        )
        fetchBudgets()
    }

    fun fetchBudgets() {
        viewModelScope.launch {
            _uiState.value = BudgetUiState.Loading
            try {
                val budgets = repository.getBudgets()
                _uiState.value = BudgetUiState.Success(budgets)
            } catch (e: Exception) {
                _uiState.value = BudgetUiState.Error("Falha ao buscar orçamentos: ${e.message}")
            }
        }
    }

    fun resetActionState() {
        // Um envio em andamento não pode ser esquecido: reabrir o formulário permitiria repeti-lo.
        if (_actionState.value !is BudgetActionState.Loading) _actionState.value = BudgetActionState.Idle
    }

    fun dismissAutomationWarning() {
        _automationWarning.value = null
    }

    /**
     * Regra de negócio #4: gastos fixos são lançados a partir do vencimento e os
     * variáveis na virada do mês, com o valor declarado, que segue valendo no mês seguinte.
     * Os fixos dos meses em que o app não foi aberto também são lançados.
     */
    private fun postMonthlyExpenses(type: BudgetPlanType, warning: BudgetAutomationWarning) {
        viewModelScope.launch {
            var failed = false
            try {
                repository.getBudgets(type)
                    .filter { it.pendingExpenseDates(Calendar.getInstance()).isNotEmpty() }
                    .forEach { budget ->
                        // A falha de um gasto não impede os demais; a próxima abertura tenta de novo.
                        try {
                            repository.postPendingExpenses(budget.id)
                            _postedExpenses.value++
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            failed = true
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
            }
            if (failed) _automationWarning.value = warning
        }
    }

    fun createBudget(category: String, limitAmount: Double, type: BudgetPlanType, dueDay: Int? = null) {
        if (_actionState.value is BudgetActionState.Loading) return
        viewModelScope.launch {
            _actionState.value = BudgetActionState.Loading

            if (type == BudgetPlanType.FIXO && (dueDay == null || dueDay !in 1..31)) {
                _actionState.value = BudgetActionState.Error("Informe um dia de vencimento válido entre 1 e 31.")
                return@launch
            }

            try {
                repository.createBudget(category, limitAmount, type, dueDay)
                fetchBudgets()
                _actionState.value = BudgetActionState.Success // CORRIGIDO: Agora chama o objeto sem parâmetros perfeitamente
            } catch (e: Exception) {
                _actionState.value = BudgetActionState.Error("Falha ao criar orçamento: ${e.message}")
            }
        }
    }

    fun updateBudget(budget: BudgetModel) {
        viewModelScope.launch {
            _actionState.value = BudgetActionState.Loading

            if (budget.type == BudgetPlanType.FIXO && (budget.dueDay == null || budget.dueDay !in 1..31)) {
                _actionState.value = BudgetActionState.Error("Informe um dia de vencimento válido entre 1 e 31.")
                return@launch
            }

            try {
                repository.updateBudget(budget)
                fetchBudgets()
                _actionState.value = BudgetActionState.Success // CORRIGIDO: Sucesso simples de ação concluída
            } catch (e: Exception) {
                _actionState.value = BudgetActionState.Error("Falha ao atualizar orçamento: ${e.message}")
            }
        }
    }

    fun deleteBudget(budget: BudgetModel) {
        viewModelScope.launch {
            try {
                repository.deleteBudget(budget)
                fetchBudgets()
            } catch (e: Exception) {
                _uiState.value = BudgetUiState.Error("Falha ao deletar orçamento: ${e.message}")
            }
        }
    }
}