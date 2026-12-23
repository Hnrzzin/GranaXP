package com.hnrzzin.granaxp.repositories

import com.google.firebase.firestore.FirebaseFirestore
import com.hnrzzin.granaxp.model.TransactionModel
import com.hnrzzin.granaxp.model.TransactionType
import kotlinx.coroutines.tasks.await

class TransactionRepository(private val userId: String) {
    private val db = FirebaseFirestore.getInstance()
    private val collection = db.collection("users").document(userId).collection("transactions")

    suspend fun getTransactions(): List<TransactionModel> = collection.get().await()
        .mapNotNull { it.toObject(TransactionModel::class.java) }

    /**
     * Regra de negócio crítica #1 — verifica direto no Firestore se já existe
     * pelo menos uma RECEITA declarada. Consulta independente do cache da UI,
     * usada como guarda autoritativa antes de permitir uma DESPESA.
     */
    suspend fun hasAnyIncome(): Boolean {
        val result = collection
            .whereEqualTo("type", TransactionType.RECEITA.name)
            .limit(1)
            .get()
            .await()
        // Sem conexão e sem cópia no aparelho, vazio não prova que falta receita.
        check(!result.isEmpty || !result.metadata.isFromCache) { "sem conexão para conferir suas receitas." }
        return !result.isEmpty
    }

    suspend fun createTransaction(
        title: String,
        amount: Double,
        type: TransactionType,
        category: String,
        isAutomatic: Boolean = false
    ) {
        val transaction = TransactionModel(
            title = title,
            amount = amount,
            type = type,
            category = category,
            isAutomatic = isAutomatic
        )
        requireTextLimits(title, category)
        collection.add(transaction).awaitOrQueue()
    }

    suspend fun updateTransaction(transaction: TransactionModel) {
        if (transaction.id.isEmpty()) return
        val updates = mapOf(
            "title" to transaction.title,
            "amount" to transaction.amount,
            "category" to transaction.category,
            "type" to transaction.type.name
        )
        requireTextLimits(transaction.title, transaction.category)
        collection.document(transaction.id).update(updates).awaitOrQueue()
    }

    suspend fun deleteTransaction(transaction: TransactionModel) {
        if (transaction.id.isEmpty()) return
        collection.document(transaction.id).delete().await()
    }
}
