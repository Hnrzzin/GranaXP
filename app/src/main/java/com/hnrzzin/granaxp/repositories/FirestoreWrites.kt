package com.hnrzzin.granaxp.repositories

import com.google.android.gms.tasks.Task
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Sem internet o Firestore já guardou a gravação no aparelho e a envia uma única vez
 * quando a conexão volta, mas a Task só termina com a resposta do servidor. Esperar sem
 * limite prende a tela em "salvando" e leva o usuário a lançar tudo de novo.
 * shortcut: uma recusa do servidor depois do prazo não é avisada, tratar se as Rules
 * passarem a negar algo que o app não valida antes.
 */
internal suspend fun Task<*>.awaitOrQueue(timeoutMillis: Long = 5_000) {
    withTimeoutOrNull(timeoutMillis) { await() }
}

/** Mesmos limites das Rules: uma recusa tardia faria o registro sumir sem aviso. */
internal fun requireTextLimits(title: String, category: String = "") =
    require(title.length <= 200 && category.length <= 120) { "Texto longo demais." }
