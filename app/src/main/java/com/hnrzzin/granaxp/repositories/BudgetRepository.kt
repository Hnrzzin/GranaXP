package com.hnrzzin.granaxp.repositories

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.hnrzzin.granaxp.model.BudgetModel
import com.hnrzzin.granaxp.model.BudgetPlanType
import kotlinx.coroutines.tasks.await
import com.hnrzzin.granaxp.model.TransactionModel
import com.hnrzzin.granaxp.model.TransactionType
import java.util.Calendar

class BudgetRepository(private val userId: String) {
    private val db = FirebaseFirestore.getInstance()
    private val collection = db.collection("users").document(userId).collection("budgets")
    private val transactionsCollection = db.collection("users").document(userId).collection("transactions")

    suspend fun getBudgets(): List<BudgetModel> = collection.get().await()
        .mapNotNull { it.toObject(BudgetModel::class.java) }

    suspend fun getBudgets(type: BudgetPlanType): List<BudgetModel> = collection
        .whereEqualTo("type", type.name)
        .get().await()
        .mapNotNull { it.toObject(BudgetModel::class.java) }

    suspend fun createBudget(
        category: String,
        limitAmount: Double,
        type: BudgetPlanType,
        dueDay: Int? = null
    ) {
        val budget = BudgetModel(
            category = category,
            limitAmount = limitAmount,
            type = type,
            dueDay = dueDay,
            isPaid = if (type == BudgetPlanType.FIXO) false else null,
            // Referência inicial — evita fechamento automático imediato na criação
            lastClosedMonth = if (type == BudgetPlanType.VARIAVEL) Timestamp.now() else null
        )
        requireTextLimits(title = "", category = category)
        collection.add(budget).awaitOrQueue()
    }

    /** Grava só os campos do formulário: a cópia da tela pode estar atrás do lançamento mensal. */
    suspend fun updateBudget(budget: BudgetModel) {
        if (budget.id.isEmpty()) return
        val updates = mapOf(
            "category" to budget.category,
            "limitAmount" to budget.limitAmount,
            "dueDay" to budget.dueDay,
        )
        requireTextLimits(title = "", category = budget.category)
        collection.document(budget.id).update(updates).awaitOrQueue()
    }

    /**
     * Lança as despesas pendentes e marca o orçamento na mesma transação. A regra é
     * reavaliada com o dado do servidor, então repetir a chamada não duplica.
     */
    suspend fun postPendingExpenses(budgetId: String) {
        val budgetRef = collection.document(budgetId)
        db.runTransaction { transaction ->
            val budget = transaction.get(budgetRef).toObject(BudgetModel::class.java)
            val dates = budget?.pendingExpenseDates(Calendar.getInstance()).orEmpty()
            if (budget != null && dates.isNotEmpty()) {
                dates.forEach { date ->
                    transaction.set(
                        transactionsCollection.document(),
                        TransactionModel(
                            title = budget.category,
                            category = budget.category,
                            amount = budget.limitAmount,
                            type = TransactionType.DESPESA,
                            date = date,
                            isAutomatic = true,
                        ),
                    )
                }
                // A data do último mês lançado, e não a de hoje: o mês atual pode ainda não ter vencido.
                transaction.update(budgetRef, when (budget.type) {
                    BudgetPlanType.FIXO -> mapOf("isPaid" to true, "lastPaymentDate" to dates.last())
                    BudgetPlanType.VARIAVEL -> mapOf("lastClosedMonth" to dates.last())
                })
            }
        }.await()
    }

    suspend fun deleteBudget(budget: BudgetModel) {
        if (budget.id.isEmpty()) return
        collection.document(budget.id).delete().await()
    }
}

/**
 * FIXO: no dia do vencimento em diante, uma vez por mês. Se o mês não tem esse dia,
 * vale o último: vencimento 31 cai em 30/04 e em 28 ou 29/02.
 * VARIAVEL: na primeira abertura depois da virada do mês de referência.
 */
internal fun BudgetModel.isMonthlyExpenseDue(now: Calendar): Boolean {
    fun Timestamp?.isInCurrentMonth(): Boolean {
        val date = this?.toDate() ?: return false
        val reference = (now.clone() as Calendar).apply { time = date }
        return reference.get(Calendar.MONTH) == now.get(Calendar.MONTH) &&
            reference.get(Calendar.YEAR) == now.get(Calendar.YEAR)
    }
    return when (type) {
        BudgetPlanType.FIXO -> !lastPaymentDate.isInCurrentMonth() &&
            (dueDay == null || now.get(Calendar.DAY_OF_MONTH) >= minOf(dueDay, now.getActualMaximum(Calendar.DAY_OF_MONTH)))
        BudgetPlanType.VARIAVEL -> !lastClosedMonth.isInCurrentMonth() && limitAmount > 0.0
    }
}

/**
 * Datas das despesas a lançar, da mais antiga para a atual. Nos gastos fixos inclui os meses
 * sem lançamento desde o último pagamento, no dia do vencimento de cada um.
 * shortcut: sem nenhum pagamento anterior só o mês atual é lançado, porque o orçamento não
 * guarda a data de criação; rever se esse campo passar a existir.
 */
internal fun BudgetModel.pendingExpenseDates(now: Calendar): List<Timestamp> {
    val current = if (isMonthlyExpenseDue(now)) listOf(Timestamp(now.time)) else emptyList()
    val lastPayment = lastPaymentDate?.toDate()
    if (type != BudgetPlanType.FIXO || lastPayment == null) return current

    fun Calendar.monthIndex() = get(Calendar.YEAR) * 12 + get(Calendar.MONTH)
    val lastPaidMonth = (now.clone() as Calendar).apply { time = lastPayment }.monthIndex()
    val missed = (lastPaidMonth + 1 until now.monthIndex()).map { month ->
        val due = (now.clone() as Calendar).apply {
            clear()
            set(month / 12, month % 12, 1, 12, 0)
            set(Calendar.DAY_OF_MONTH, minOf(dueDay ?: 1, getActualMaximum(Calendar.DAY_OF_MONTH)))
        }
        Timestamp(due.time)
    }
    return missed + current
}
