package com.hnrzzin.granaxp.viewmodel

import com.hnrzzin.granaxp.model.LessonBlock
import com.hnrzzin.granaxp.model.LessonModel
import com.hnrzzin.granaxp.model.LessonProgressModel
import com.hnrzzin.granaxp.model.ModuleModel

data class LessonWithProgress(
    val lesson: LessonModel,
    val progress: LessonProgressModel?,
) {
    val isStarted: Boolean
        get() = progress != null

    val isCompleted: Boolean
        get() = progress?.isCompleted == true
}

data class ModuleWithLessons(
    val module: ModuleModel,
    val lessons: List<LessonWithProgress>,
) {
    val completedLessons: Int
        get() = lessons.count { it.isCompleted }

    val totalLessons: Int
        get() = lessons.size

    val progress: Float
        get() = if (totalLessons == 0) 0f else completedLessons.toFloat() / totalLessons

    val isCompleted: Boolean
        get() = totalLessons > 0 && completedLessons == totalLessons

    fun isLessonUnlocked(index: Int): Boolean = lessonIsUnlocked(index, lessons)
}

sealed class LessonUiState {
    object Loading : LessonUiState()

    data class Success(
        val modules: List<ModuleWithLessons>,
        val legacyLessons: List<LessonWithProgress>,
    ) : LessonUiState() {
        val lessons: List<LessonWithProgress>
            get() = modules.flatMap { it.lessons } + legacyLessons

        fun isLegacyLessonUnlocked(index: Int): Boolean = lessonIsUnlocked(index, legacyLessons)
    }

    data class Error(val message: String) : LessonUiState()
}

sealed class LessonContentUiState {
    object Idle : LessonContentUiState()
    data class Loading(val lessonId: String) : LessonContentUiState()
    data class Success(
        val lessonId: String,
        val blocks: List<LessonBlock>,
        val completedActivityIds: Set<String> = emptySet(),
        val activityAnswers: Map<String, ActivityAnswerState> = emptyMap(),
    ) : LessonContentUiState() {
        val requiredActivityIds: Set<String>
            get() = blocks
                .filter { it.type.equals("ACTIVITY", ignoreCase = true) }
                .map { it.id }
                .toSet()

        val canComplete: Boolean
            get() = completedActivityIds.containsAll(requiredActivityIds)
    }

    data class Error(
        val lessonId: String,
        val message: String,
    ) : LessonContentUiState()
}

sealed class LessonCompletionEvent {
    object Idle : LessonCompletionEvent()
    data class Completed(val xpEarned: Int, val leveledUp: Boolean) : LessonCompletionEvent()
    data class Error(val message: String) : LessonCompletionEvent()
}

private fun lessonIsUnlocked(index: Int, lessons: List<LessonWithProgress>): Boolean {
    if (index == 0) return true
    val previous = lessons.getOrNull(index - 1) ?: return false
    return previous.isCompleted
}

/** Troca só o progresso, mantendo o catálogo já carregado. */
internal fun LessonUiState.Success.withProgress(
    progressList: List<LessonProgressModel>,
): LessonUiState.Success {
    fun updated(lessons: List<LessonWithProgress>) = lessons.map { item ->
        item.copy(progress = progressList.find { it.lessonId == item.lesson.id })
    }
    return copy(
        modules = modules.map { it.copy(lessons = updated(it.lessons)) },
        legacyLessons = updated(legacyLessons),
    )
}

internal fun buildLearningContent(
    modules: List<ModuleModel>,
    allLessons: List<LessonModel>,
    progressList: List<LessonProgressModel>,
): LessonUiState.Success {
    // Lição com módulo inexistente fica de fora: um erro no catálogo não pode esconder a trilha toda.
    val lessonsByModule = allLessons.filter { it.moduleId.isNotBlank() }.groupBy { it.moduleId }

    fun withProgress(lessons: List<LessonModel>): List<LessonWithProgress> = lessons.map { lesson ->
        LessonWithProgress(
            lesson = lesson,
            progress = progressList.find { it.lessonId == lesson.id },
        )
    }

    return LessonUiState.Success(
        modules = modules.map { module ->
            ModuleWithLessons(
                module = module,
                lessons = withProgress(lessonsByModule[module.idModule].orEmpty()
                    .sortedWith(compareBy<LessonModel> { it.order }.thenBy { it.id })),
            )
        },
        legacyLessons = withProgress(allLessons.filter { it.moduleId.isBlank() }),
    )
}
