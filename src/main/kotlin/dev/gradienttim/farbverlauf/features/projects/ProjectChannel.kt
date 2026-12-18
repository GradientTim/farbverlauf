package dev.gradienttim.farbverlauf.features.projects

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import net.dv8tion.jda.api.entities.channel.ChannelType

/** The declaration order is also the channel order inside the project category. */
@Serializable
enum class ProjectChannel(
  val channelName: String,
  val type: ChannelType,
  val required: Boolean = false,
  val readOnly: Boolean = false,
  emoji: String? = null,
) {
  @SerialName("announcements")
  ANNOUNCEMENTS("announcements", ChannelType.NEWS, required = true, readOnly = true),

  @SerialName("teasers")
  TEASERS("teasers", ChannelType.TEXT, readOnly = true, emoji = "👀"),

  @SerialName("general-chat")
  GENERAL_CHAT("general-chat", ChannelType.TEXT, required = true, emoji = "💬"),

  @SerialName("maintainer-chat")
  MAINTAINER_CHAT("maintainer-chat", ChannelType.TEXT, required = true, emoji = "🔧"),

  @SerialName("github")
  GITHUB("github", ChannelType.TEXT, readOnly = true, emoji = "🐙"),

  @SerialName("feedback")
  FEEDBACK("feedback", ChannelType.FORUM),

  @SerialName("admin-help")
  ADMIN_HELP("admin-help", ChannelType.FORUM),

  @SerialName("developer-help")
  DEVELOPER_HELP("developer-help", ChannelType.FORUM),

  @SerialName("bug-reports")
  BUG_REPORTS("bug-reports", ChannelType.FORUM),
  ;

  /** The name in Discord, while [channelName] identifies the channel in commands. */
  val displayName = if (emoji == null) channelName else "$emoji-$channelName"

  companion object {
    val optional = entries.filterNot { it.required }

    fun find(channelName: String) = entries.find { it.channelName == channelName }
  }
}
