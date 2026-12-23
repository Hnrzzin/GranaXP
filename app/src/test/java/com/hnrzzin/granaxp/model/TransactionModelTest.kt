package com.hnrzzin.granaxp.model

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.model.DocumentKey
import com.google.firebase.firestore.util.CustomClassMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransactionModelTest {
    /** O mesmo conversor que o SDK usa em toObject(); a referência é montada sem conexão, só para o id. */
    private fun read(data: Map<String, Any?>): TransactionModel {
        val unsafe = sun.misc.Unsafe::class.java.getDeclaredField("theUnsafe")
            .apply { isAccessible = true }.get(null) as sun.misc.Unsafe
        val firestore = unsafe.allocateInstance(FirebaseFirestore::class.java)
        val reference = DocumentReference::class.java
            .getDeclaredConstructor(DocumentKey::class.java, FirebaseFirestore::class.java)
            .apply { isAccessible = true }
            .newInstance(DocumentKey.fromPathString("transactions/x"), firestore)
        return CustomClassMapper.convertToCustomClass(data, TransactionModel::class.java, reference)
    }

    @Test fun automaticFlagKeepsItsStoredNameAndIsReadBack() {
        @Suppress("UNCHECKED_CAST")
        val stored = CustomClassMapper.convertToPlainJavaTypes(
            TransactionModel(title = "Aluguel", amount = 900.0, isAutomatic = true),
        ) as Map<String, Any?>
        assertEquals(setOf("title", "category", "amount", "type", "date", "automatic"), stored.keys)
        assertEquals(true, stored["automatic"])
        assertTrue(read(stored).isAutomatic)
        assertFalse(read(stored + ("automatic" to false)).isAutomatic)
        assertFalse(read(stored - "automatic").isAutomatic)
    }
}
