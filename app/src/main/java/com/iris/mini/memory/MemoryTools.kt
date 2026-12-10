package com.iris.mini.memory

import android.content.Context
import com.iris.mini.tools.ToolResult
import java.util.Locale

/**
 * Feature C4 — Four structured memory tools (`capture_memory`, `memory_search`,
 * `memory_about`, `memory_forget`).
 */
class MemoryTools(private val context: Context) {

    fun captureMemory(
        subject: String,
        predicate: String,
        value: String,
        confidence: Double = 0.8,
    ): ToolResult {
        val cleanSubject = subject.trim().ifBlank { "user" }
        val cleanPredicate = predicate.trim()
        val cleanValue = value.trim()
        if (cleanPredicate.isEmpty() || cleanValue.isEmpty()) {
            return ToolResult(false, "Error: Provide both predicate and object to save a memory.")
        }

        val outcome = MemoryStore.capture(
            context = context,
            subject = cleanSubject,
            predicate = cleanPredicate,
            value = cleanValue,
            confidence = confidence,
            source = "said",
        ) ?: return ToolResult(false, "Error: Could not store that memory right now.")

        return when (outcome) {
            is MemoryStore.Capture.Stored -> {
                val verb = if (outcome.reinforced) "Updated confidence for" else "Saved"
                ToolResult(true, "$verb ${outcome.fact.subject}.${outcome.fact.predicate} = ${outcome.fact.value}.")
            }
            is MemoryStore.Capture.Contradiction -> {
                val c = outcome.conflict
                ToolResult(
                    ok = true,
                    text = "Conflict: I had ${c.predicate} = ${c.oldValue}, you said ${c.newValue}. " +
                        "I kept the old one and flagged it.",
                )
            }
        }
    }

    fun memorySearch(query: String): ToolResult {
        val matches = MemoryStore.search(context, query, limit = 12)
        if (matches.isEmpty()) {
            val label = query.trim()
            return if (label.isEmpty()) {
                ToolResult(true, "I do not have any structured memories saved yet.")
            } else {
                ToolResult(true, "No saved memories matched \"$label\".")
            }
        }
        val lines = matches.joinToString("\n") { f ->
            val pin = if (f.pinned) " [pinned]" else ""
            val conf = String.format(Locale.ENGLISH, "%.0f%%", f.confidence * 100.0)
            "- ${f.subject}.${f.predicate}: ${f.value} ($conf$pin)"
        }
        return ToolResult(true, "Matching memories:\n$lines")
    }

    fun memoryAbout(person: String): ToolResult {
        val cleaned = person.trim()
        if (cleaned.isEmpty()) return ToolResult(false, "Error: Who should I look up in memory?")

        val relation = MemoryStore.relationAbout(context, cleaned)
        val facts = MemoryStore.factsAbout(context, cleaned)
        if (relation == null && facts.isEmpty()) {
            return ToolResult(true, "I do not have any saved memories about \"$cleaned\" yet.")
        }

        val sb = StringBuilder()
        if (relation != null) {
            sb.append("Person: ${relation.person}")
            if (relation.role.isNotBlank()) sb.append(" (${relation.role})")
            if (relation.notes.isNotBlank()) sb.append(" — ${relation.notes}")
            sb.append("\n")
        }
        if (facts.isNotEmpty()) {
            sb.append(
                facts.joinToString("\n") { f ->
                    "- ${f.subject}.${f.predicate}: ${f.value}"
                },
            )
        }
        return ToolResult(true, sb.toString().trim())
    }

    fun memoryForget(subject: String, predicate: String): ToolResult {
        val cleanedSubject = subject.trim()
        if (cleanedSubject.isEmpty()) return ToolResult(false, "Error: Specify which subject to forget.")
        val removed = MemoryStore.forgetKey(context, cleanedSubject, predicate.ifBlank { null })
        return if (removed > 0) {
            val target = if (predicate.isBlank()) cleanedSubject else "$cleanedSubject.$predicate"
            ToolResult(true, "Forgot $removed ${if (removed == 1) "memory" else "memories"} for $target.")
        } else {
            ToolResult(true, "No saved memory matched \"$cleanedSubject\".")
        }
    }
}
