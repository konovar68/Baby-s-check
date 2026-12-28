package ru.babycheck

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.Locale

private val whitespace = Regex("\\s+")

private fun String.searchText() = lowercase(Locale.ROOT).replace('ё', 'е')

internal suspend fun searchDiaryEvents(events: List<Event>, query: String): List<Event> {
    if (query.isBlank()) return emptyList()

    val terms = query.trim().searchText().split(whitespace)
    val context = currentCoroutineContext()
    return events.filter { event ->
        context.ensureActive()
        val detail = if (event.kind == DIAPER && event.detail == DIAPER_STOOL) "$DIAPER_STOOL\n$STOOL_LABEL" else event.detail
        val food = event.foodObservation
        val ingredients = food?.ingredients.orEmpty().joinToString(" ")
        val reaction = if (food?.reaction == true) "реакция" else ""
        val kind = if (event.kind == MEDICINE_GIVEN) "${event.kind}\n${eventKindLabel(event.kind)}" else event.kind
        val searchable = "$kind\n$detail\n${event.note}\n${event.dose}\n$ingredients\n${food?.mealSummary.orEmpty()}\n${food?.portion.orEmpty()}\n$reaction".searchText()
        terms.all { term -> term in searchable }
    }.sortedWith(compareByDescending(Event::start).thenByDescending(Event::updated).thenBy(Event::id))
}
