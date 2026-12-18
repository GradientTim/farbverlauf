package dev.gradienttim.farbverlauf.features.forums

import dev.gradienttim.farbverlauf.features.projects.ProjectChannel
import net.dv8tion.jda.api.entities.channel.forums.ForumTagData
import net.dv8tion.jda.api.entities.emoji.Emoji

/** The reaction that the guidelines ask for. */
val forumReaction: Emoji = Emoji.fromUnicode("👍")

/** A forum tag that only moderators and the bot can apply. */
data class ForumStatus(
  val label: String,
  val emoji: String,
  val closed: Boolean = false,
) {
  fun createTag(): ForumTagData = ForumTagData(label).setModerated(true).setEmoji(Emoji.fromUnicode(emoji))
}

/** The project forums whose posts have a status. New posts get the first one. */
enum class ForumKind(
  val commandName: String,
  val postName: String,
  val statuses: List<ForumStatus>,
  /** The post guidelines of each channel. */
  val channels: Map<ProjectChannel, String>,
  val authorCanChange: Boolean = false,
) {
  BUG_REPORTS(
    commandName = "report",
    postName = "bug report",
    statuses = listOf(
      ForumStatus("Open", "🟠"),
      ForumStatus("Fixed", "✅", closed = true),
      ForumStatus("Won't fix", "🚫", closed = true),
    ),
    channels = mapOf(
      ProjectChannel.BUG_REPORTS to """
        **Before you post**
        - Search for your bug first. If it's already reported, react with 👍 and add your details there.
        - Make sure it still happens in the latest version.

        **Please include**
        - What happened, and what you expected instead
        - The steps to reproduce it
        - Your version and platform
        - Logs or screenshots, without passwords or tokens

        One bug per post, please.
      """.trimIndent(),
    ),
  ),

  FEEDBACK(
    commandName = "feedback",
    postName = "suggestion",
    statuses = listOf(
      ForumStatus("Open", "🟠"),
      ForumStatus("Planned", "📌"),
      ForumStatus("Done", "✅", closed = true),
      ForumStatus("Declined", "🚫", closed = true),
    ),
    channels = mapOf(
      ProjectChannel.FEEDBACK to """
        **Before you post**
        - Search for your idea first. If it's already there, react with 👍 and add your thoughts.

        **Please include**
        - What you would like to see
        - Which problem it solves for you

        One idea per post, please. Bugs belong in the bug reports, if this project has them.
      """.trimIndent(),
    ),
  ),

  HELP(
    commandName = "question",
    postName = "question",
    statuses = listOf(
      ForumStatus("Open", "🟠"),
      ForumStatus("Solved", "✅", closed = true),
    ),
    channels = mapOf(
      ProjectChannel.ADMIN_HELP to """
        Help with **installing, configuring and running** this project.

        **Please include**
        - What you are trying to do, and what you have tried
        - Your version and platform
        - The relevant config and logs, without passwords or tokens

        Use `/question` to mark your post as solved. React with 👍 if you have the same question.
      """.trimIndent(),
      ProjectChannel.DEVELOPER_HELP to """
        Help with **the API, integrations and contributing** to this project.

        **Please include**
        - What you are trying to build, and what you have tried
        - Your version
        - A small code example and the full error message, in code blocks

        Use `/question` to mark your post as solved. React with 👍 if you have the same question.
      """.trimIndent(),
    ),
    authorCanChange = true,
  ),
  ;

  fun findStatus(label: String) = statuses.find { it.label.equals(label, ignoreCase = true) }

  companion object {
    fun find(channel: ProjectChannel) = entries.find { channel in it.channels }
  }
}
