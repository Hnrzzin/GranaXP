package com.hnrzzin.granaxp.repositories

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.hnrzzin.granaxp.model.UserModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

class UserRepository(private val userId: String) {
    private val db = FirebaseFirestore.getInstance()
    private val collection = db.collection("users")

    suspend fun createUser(user: UserModel) {
        collection.document(userId).set(user).await()
    }

    suspend fun getUser(): UserModel? = collection.document(userId).get().await()
        .toObject(UserModel::class.java)

    suspend fun getDisplayUser(): UserModel? {
        val stored = getUser() ?: return null
        // A falha de catálogo não bloqueia painel financeiro nem edição do perfil.
        val total = try {
            val learning = LessonRepository(userId)
            // Só exibição: sem internet, vale o catálogo já guardado no aparelho.
            educationalXpTotal(learning.getLessons(Source.DEFAULT), learning.getLessonProgress())
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w("UserRepository", "Catálogo indisponível para XP educacional.", error)
            0
        }
        return educationalDisplayUser(stored, total)
    }

    suspend fun updateName(newName: String) {
        collection.document(userId).update("name", newName).await()
    }

}
