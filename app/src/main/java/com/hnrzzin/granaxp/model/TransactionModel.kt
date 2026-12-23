package com.hnrzzin.granaxp.model
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.PropertyName
enum class TransactionType {
    RECEITA,
    DESPESA
}
data class TransactionModel(
    @DocumentId
    var id: String = "",
    val title: String = "",
    val category: String = "",
    val amount: Double = 0.0,
    val type: TransactionType = TransactionType.DESPESA,
    val date: Timestamp = Timestamp.now(),
    // Nome já usado nos documentos gravados: não trocar por "isAutomatic".
    @get:PropertyName("automatic") @set:PropertyName("automatic")
    var isAutomatic: Boolean = false
)
