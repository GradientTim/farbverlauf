package dev.gradienttim.farbverlauf.features.projects.posts

import dev.gradienttim.farbverlauf.features.projects.Project
import dev.gradienttim.farbverlauf.features.projects.ProjectException
import dev.gradienttim.farbverlauf.features.projects.ProjectManager
import dev.minn.jda.ktx.coroutines.await
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel
import net.dv8tion.jda.api.entities.emoji.Emoji
import net.dv8tion.jda.api.exceptions.ErrorResponseException
import org.slf4j.LoggerFactory
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/** Drafts only live in memory, so a restart discards unpublished ones. */
class PostManager(
  private val projects: ProjectManager,
  private val storage: PostStorage = PostStorage(),
) {
  private val logger = LoggerFactory.getLogger(this::class.java)
  private val drafts = ConcurrentHashMap<String, PostDraft>()

  fun find(id: String) = drafts[id]

  /** Finds a published post. Posts from before this was recorded are unknown. */
  fun findPublished(messageId: Long) = storage.find(messageId)

  fun save(id: String, draft: PostDraft) {
    val oldest = Instant.now() - DRAFT_LIFETIME
    drafts.values.removeIf { it.createdAt < oldest }
    drafts[id] = draft
  }

  /** Removes the draft, so a double click can't publish it twice. */
  fun take(id: String) = drafts.remove(id)

  fun findProblems(guild: Guild, project: Project, draft: PostDraft): List<String> = buildList {
    if (draft.title.isEmpty() || draft.summary.isEmpty()) add("The title and summary can't be empty.")
    if (draft.links.size > PostLink.MAX_LINKS) add("Only ${PostLink.MAX_LINKS} links are allowed.")
    draft.links.mapNotNullTo(this) { it.problem }

    val channel = findChannel(guild, project, draft)
    if (channel == null) {
      add("**${project.name}** has no `${draft.channel.channelName}` channel.")
      return@buildList
    }

    val needed = listOfNotNull(
      Permission.VIEW_CHANNEL,
      Permission.MESSAGE_SEND,
      Permission.MESSAGE_ATTACH_FILES.takeIf { projects.findLogo(project) != null },
    )
    val missing = needed.filterNot { guild.selfMember.hasPermission(channel, it) }
    if (missing.isNotEmpty()) {
      add("The bot is missing permissions in ${channel.asMention}: ${missing.joinToString { it.getName() }}.")
    }

    // Editing a message never pings again.
    if (draft.ping && draft.messageId == null) {
      val role = guild.getRoleById(project.projectRoleId)
      if (role == null) {
        add("The project role no longer exists, so it can't be pinged.")
      } else if (!role.isMentionable && !guild.selfMember.hasPermission(channel, Permission.MESSAGE_MENTION_EVERYONE)) {
        add("The bot can't ping ${role.asMention}. Give it \"Mention All Roles\" or turn the ping off.")
      }
    }
  }

  suspend fun render(guild: Guild, project: Project, draft: PostDraft) =
    renderPost(project, draft, projects.findLogo(project), findEmojis(guild, draft))

  /** Asks Discord directly because JDA's light mode doesn't cache emojis. */
  private suspend fun findEmojis(guild: Guild, draft: PostDraft): Map<LinkPlatform, Emoji> {
    val platforms = draft.links.mapNotNull { it.platform }.toSet()
    if (platforms.isEmpty()) return emptyMap()

    val available = try {
      guild.retrieveEmojis().await().filter { it.isAvailable }
    } catch (exception: ErrorResponseException) {
      logger.warn("Could not load the server emojis, posting without them", exception)
      return emptyMap()
    }

    return buildMap {
      for (platform in platforms) {
        available.find { it.name.equals(platform.emojiName, ignoreCase = true) }?.let { put(platform, it) }
      }
    }
  }

  /** Sends the post, or updates its message if it is already published. */
  suspend fun publish(guild: Guild, project: Project, draft: PostDraft): Message {
    findProblems(guild, project, draft).firstOrNull()?.let { throw ProjectException(it) }
    val channel = findChannel(guild, project, draft) ?: throw ProjectException("The channel no longer exists.")

    val content = render(guild, project, draft)
    val message = if (draft.messageId == null) {
      val action = channel.sendMessageComponents(content)
        .useComponentsV2()
        .setAllowedMentions(emptyList())
      if (draft.ping) action.mentionRoles(project.projectRoleId)
      action.await()
    } else {
      channel.editMessageComponentsById(draft.messageId, content)
        .useComponentsV2()
        .setReplace(true)
        .setAllowedMentions(emptyList())
        .await()
    }

    storage.save(message.idLong, draft.copy(messageId = message.idLong))
    return message
  }

  private fun findChannel(guild: Guild, project: Project, draft: PostDraft) =
    project.channels[draft.channel]?.let { guild.getChannelById(GuildMessageChannel::class.java, it) }

  private companion object {
    val DRAFT_LIFETIME: Duration = Duration.ofHours(1)
  }
}
