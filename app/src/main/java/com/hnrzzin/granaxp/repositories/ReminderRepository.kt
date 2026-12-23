package com.hnrzzin.granaxp.repositories

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.hnrzzin.granaxp.model.ReminderModel
import kotlinx.coroutines.tasks.await
import com.hnrzzin.granaxp.model.TransactionModel
import com.hnrzzin.granaxp.model.TransactionType

class ReminderRepository(private val userId: String) {
    private val db = FirebaseFirestore.getInstance()
    private val collection = db.collection("users").document(userId).collection("reminders")
    private val transactionsCollection = db.collection("users").document(userId).collection("transactions")

    suspend fun getReminders(): List<ReminderModel> = collection.get().await()
        .mapNotNull { it.toObject(ReminderModel::class.java) }

    suspend fun createReminder(
        title: String,
        description: String,
        amount: Double,
        date: Timestamp,
        time: String
    ) {
        val reminder = ReminderModel(
            title = title,
            description = description,
            amount = amount,
            date = date,
            time = time
        )
        requireTextLimits(title)
        collection.add(reminder).awaitOrQueue()
    }

    suspend fun updateReminder(reminder: ReminderModel) {
        if (reminder.id.isEmpty()) return
        collection.document(reminder.id).update(reminder.toFields()).await()
    }

    /** Lança a despesa e conclui o lembrete na mesma transação; repetir a chamada não duplica. */
    suspend fun completeReminder(reminderId: String) {
        val reminderRef = collection.document(reminderId)
        db.runTransaction { transaction ->
            val reminder = checkNotNull(transaction.get(reminderRef).toObject(ReminderModel::class.java)) {
                "Lembrete não encontrado."
            }
            if (!reminder.isCompleted) {
                transaction.set(
                    transactionsCollection.document(),
                    TransactionModel(
                        title = reminder.title,
                        category = reminder.title,
                        amount = reminder.amount,
                        type = TransactionType.DESPESA,
                        isAutomatic = true,
                    ),
                )
                transaction.update(reminderRef, reminder.copy(isCompleted = true).toFields())
            }
        }.await()
    }

    private fun ReminderModel.toFields(): Map<String, Any> = mapOf(
        "title" to title,
        "description" to description,
        "amount" to amount,
        "date" to date,
        "time" to time,
        "isCompleted" to isCompleted,
    )

    suspend fun deleteReminder(reminder: ReminderModel) {
        if (reminder.id.isEmpty()) return
        collection.document(reminder.id).delete().await()
    }
}