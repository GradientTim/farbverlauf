package dev.gradienttim.farbverlauf.features.projects.posts

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import net.dv8tion.jda.api.components.buttons.Button
import java.net.URI

@Serializable
data class PostLink(
  val label: String?,
  val url: String,
) {
  @Transient
  private val uri = runCatching { URI(url) }.getOrNull()

  @Transient
  val host = uri?.host?.removePrefix("www.").orEmpty()

  @Transient
  val platform = LinkPlatform.find(host)

  @Transient
  val problem = when {
    uri?.scheme?.lowercase() !in setOf("http", "https") || host.isEmpty() ->
      "`${url.take(60)}` is not a full `https://` address."
    url.length > Button.URL_MAX_LENGTH -> "The link to $host is too long."
    label != null && label.length > Button.LABEL_MAX_LENGTH ->
      "The label for $host is longer than ${Button.LABEL_MAX_LENGTH} characters."
    else -> null
  }

  val displayLabel get() = label ?: platform?.label ?: host

  companion object {
    const val MAX_LINKS = 5

    // Matches "https://...", "Modrinth https://...", "Modrinth: https://..." and "Modrinth | https://...".
    private val linePattern = Regex("""^(?:(.*?)\s*[|:]?\s+)?(\S+)$""")

    /** Reads one link per line. */
    fun parse(text: String): List<PostLink> = text.lines()
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .mapNotNull { linePattern.find(it) }
      .map { PostLink(it.groupValues[1].ifEmpty { null }, it.groupValues[2]) }
  }
}

fun List<PostLink>.toMarkdown() = joinToString(" · ") { "[${it.displayLabel}](<${it.url}>)" }

/** One link per line, in the format that [PostLink.parse] reads. */
fun List<PostLink>.toFormText() = joinToString("\n") { listOfNotNull(it.label, it.url).joinToString(" | ") }
