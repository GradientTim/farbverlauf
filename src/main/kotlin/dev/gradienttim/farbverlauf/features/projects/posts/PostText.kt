package dev.gradienttim.farbverlauf.features.projects.posts

/** The declaration order is also the order in the message. */
enum class ChangeGroup(
  val heading: String,
  vararg val tags: String,
) {
  BREAKING("Breaking", "BREAKING"),
  NEW("New", "NEW", "ADDED"),
  UPDATED("Updated", "UPDATED", "CHANGED"),
  FIXED("Fixed", "FIXED"),
  REMOVED("Removed", "REMOVED"),
}

data class PostText(
  val intro: String,
  val changes: Map<ChangeGroup, List<String>>,
  val outro: String,
) {
  companion object {
    private val groupsByTag = ChangeGroup.entries.flatMap { group -> group.tags.map { it to group } }.toMap()

    // Matches "- **NEW**: text", "- **BREAKING** (developers only): text" and "NEW: text".
    private val changePattern = Regex(
      """^\s*(?:[-*]\s+)?(?:\*\*)?(${groupsByTag.keys.joinToString("|")})(?:\*\*)?\s*(\([^)]*\))?\s*:(?:\*\*)?\s*(.+)$""",
    )

    /** Sorts tagged lines into groups. Everything else stays above or below them. */
    fun parse(text: String): PostText {
      val intro = mutableListOf<String>()
      val outro = mutableListOf<String>()
      val changes = sortedMapOf<ChangeGroup, MutableList<String>>()
      var current: MutableList<String>? = null

      for (line in text.lines()) {
        val match = changePattern.find(line)
        val items = current

        if (match != null) {
          val [_, tag, note, content] = match.groupValues
          current = changes.getOrPut(groupsByTag.getValue(tag)) { mutableListOf() }
          current += if (note.isEmpty()) content else "*$note* $content"
        } else if (items != null && outro.isEmpty() && line.isNotBlank() && line.first().isWhitespace()) {
          items[items.lastIndex] += "\n$line"
        } else if (changes.isEmpty()) {
          intro += line
        } else if (line.isNotBlank() || outro.isNotEmpty()) {
          outro += line
        }
      }

      return PostText(intro.joinToString("\n").trim(), changes, outro.joinToString("\n").trim())
    }
  }
}
