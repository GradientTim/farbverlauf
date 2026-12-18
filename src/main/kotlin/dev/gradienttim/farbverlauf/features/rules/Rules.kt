package dev.gradienttim.farbverlauf.features.rules

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class Rule(
  val title: String,
  val text: String = "",
  val id: String = UUID.randomUUID().toString(),
)

@Serializable
data class Rules(
  val title: String = "Rules",
  val intro: String = "",
  val rules: List<Rule> = emptyList(),
  val footer: String = "",
) {
  fun find(id: String) = rules.find { it.id == id }

  fun without(id: String) = copy(rules = rules.filterNot { it.id == id })

  /** Adds [rule] or replaces the one with the same ID. The [position] starts at 1. */
  fun with(rule: Rule, position: Int): Rules {
    val others = rules.filterNot { it.id == rule.id }
    val index = (position - 1).coerceIn(0, others.size)
    return copy(rules = buildList {
      addAll(others.take(index))
      add(rule)
      addAll(others.drop(index))
    })
  }

  companion object {
    // Each rule is an option in the editor's menu, where Discord allows 25.
    const val MAX_RULES = 25

    // A message may hold 4000 characters, the rest is reserved for the hints in the editor.
    const val MAX_LENGTH = 3500
  }
}

@Serializable
data class RulesState(
  val draft: Rules = Rules(),
  val published: Rules? = null,
  val messageId: Long? = null,
) {
  val hasChanges get() = draft != (published ?: Rules())
}
