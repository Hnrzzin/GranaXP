package com.hnrzzin.granaxp.repositories

import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.hnrzzin.granaxp.model.UserModel
import kotlinx.coroutines.tasks.await

class AuthRepository {

    private val auth = FirebaseAuth.getInstance()
    private val firestore = FirebaseFirestore.getInstance()
    private val usersCollection = firestore.collection("users")

    suspend fun getCurrentUserId(): String? {
        return auth.currentUser?.uid
    }

    suspend fun getUserProfile(userId: String): UserModel? {
        val snapshot = usersCollection.document(userId).get().await()
        return snapshot.toObject(UserModel::class.java)
    }

    suspend fun loginWithEmail(email: String, pass: String): String =
        checkNotNull(auth.signInWithEmailAndPassword(email, pass).await().user).uid

    suspend fun registerWithEmail(email: String, pass: String): String =
        checkNotNull(auth.createUserWithEmailAndPassword(email, pass).await().user).uid

    suspend fun sendPasswordReset(email: String) {
        auth.setLanguageCode("pt-BR") // idioma do e-mail enviado pelo Firebase
        auth.sendPasswordResetEmail(email).await()
    }

    suspend fun sendEmailVerification() {
        auth.setLanguageCode("pt-BR")
        checkNotNull(auth.currentUser).sendEmailVerification().await()
    }

    /**
     * As Rules exigem o mesmo e-mail do token, que o Auth grava em minúsculas. Usar o
     * texto digitado deixaria a conta criada sem perfil quando há letra maiúscula.
     */
    suspend fun createUserProfile(user: UserModel) {
        usersCollection.document(user.id)
            .set(user.copy(email = auth.currentUser?.email ?: user.email)).await()
    }

    /**
     * Recupera contas cujo cadastro parou entre o Auth e o perfil. A transação confere no
     * servidor, então um perfil existente nunca é sobrescrito. O nome digitado no cadastro
     * não foi gravado em lugar nenhum; o início do e-mail pode ser trocado no Perfil.
     */
    suspend fun getOrCreateUserProfile(userId: String): UserModel {
        getUserProfile(userId)?.let { return it }
        val email = checkNotNull(auth.currentUser?.email) { "Conta sem e-mail." }
        val ref = usersCollection.document(userId)
        return firestore.runTransaction { transaction ->
            transaction.get(ref).toObject(UserModel::class.java)
                ?: UserModel(id = userId, name = email.substringBefore('@'), email = email)
                    .also { transaction.set(ref, it) }
        }.await()
    }

    fun logout() {
        auth.signOut()
    }

    /**
     * Apaga os dados e só depois o login: se algo falhar no meio, a pessoa ainda entra e
     * repete. O perfil vai no primeiro grupo porque as Rules antigas recusam apagá-lo, e a
     * recusa desfaz o grupo inteiro. A transação usa o token novo da senha confirmada e
     * nunca fica na fila sem internet.
     */
    suspend fun deleteAccount(password: String) {
        val user = checkNotNull(auth.currentUser)
        val email = checkNotNull(user.email) { "Conta sem e-mail." }
        user.reauthenticate(EmailAuthProvider.getCredential(email, password)).await()

        val profile = usersCollection.document(user.uid)
        val owned = privateCollections.map { profile.collection(it) } +
            firestore.collection("achievementProgress").whereEqualTo("userId", user.uid)
        val documents = listOf(profile, profile.collection("learningStats").document("streak")) +
            owned.flatMap { query -> query.get(Source.SERVER).await().documents.map { it.reference } }
        documents.chunked(MAX_WRITES_PER_TRANSACTION).forEach { group ->
            firestore.runTransaction { transaction ->
                group.forEach { transaction.delete(it) }
                null
            }.await()
        }
        user.delete().await()
    }

    private companion object {
        const val MAX_WRITES_PER_TRANSACTION = 500

        // Uma coleção nova em users/{uid} precisa entrar aqui para sair com a conta.
        val privateCollections = listOf(
            "transactions", "goals", "budgets", "reminders",
            "lessonProgress", "achievementProgress", "dailyMissionProgress"
        )
    }
}
