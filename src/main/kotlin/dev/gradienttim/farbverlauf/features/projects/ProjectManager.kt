package dev.gradienttim.farbverlauf.features.projects

import dev.gradienttim.farbverlauf.features.forums.ForumKind
import dev.gradienttim.farbverlauf.features.forums.forumReaction
import dev.gradienttim.farbverlauf.features.projects.posts.PostLink
import dev.gradienttim.farbverlauf.utilities.withRollback
import dev.minn.jda.ktx.coroutines.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.future.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.Role
import net.dv8tion.jda.api.entities.channel.Channel
import net.dv8tion.jda.api.entities.channel.ChannelType
import net.dv8tion.jda.api.entities.channel.concrete.Category
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

class ProjectManager(
  private val storage: ProjectStorage = ProjectStorage(),
  private val logos: LogoStorage = LogoStorage(),
  private val onChange: () -> Unit = {},
) {
  private val logger = LoggerFactory.getLogger(this::class.java)
  private val mutex = Mutex()

  /** Category names that Discord hasn't applied yet, so the cached name is still the old one. */
  private val pendingNames = ConcurrentHashMap<Long, String>()

  fun all() = storage.all()
  fun find(key: String) = storage.find(key)

  fun require(key: String) = storage.find(key) ?: throw ProjectException("No project with the key `$key` was found.")

  /** Adds the emoji to channels that still have their plain name. Names that were changed by hand are kept. */
  fun addChannelEmojis(guild: Guild) {
    for (project in all()) {
      for ([channel, id] in project.channels) {
        val guildChannel = guild.getGuildChannelById(id) ?: continue
        if (channel.displayName == channel.channelName || guildChannel.name != channel.channelName) continue

        guildChannel.manager.setName(channel.displayName).queue(null) {
          logger.warn("Could not rename {} of {}", channel.channelName, project.key, it)
        }
      }
    }
  }

  /** Sorts the channels of every project like [ProjectChannel]. */
  fun sortChannels(guild: Guild) = all().forEach { sortChannels(guild, it) }

  /** Adopts an already existing category and its roles if both match the project name. */
  suspend fun create(
    guild: Guild,
    key: String,
    name: String,
    optionalChannels: Set<ProjectChannel>,
  ): Project = mutex.withLock {
    checkAvailable(key, name)

    val existingCategory = guild.categories.find { it.name.removePrefix(ARCHIVED_PREFIX).equals(name, ignoreCase = true) }
    val existingProjectRole = findRole(guild, PROJECT_ROLE_PREFIX, name)
    if (existingCategory != null && existingProjectRole == null) {
      throw ProjectException(
        "A category named **${existingCategory.name}** already exists, but the role " +
          "`${PROJECT_ROLE_PREFIX} $name` does not, so it was left untouched.",
      )
    }

    withRollback {
      val projectRole = existingProjectRole
        ?: createRole(guild, PROJECT_ROLE_PREFIX, name).also { undo { it.delete() } }
      val maintainerRole = findRole(guild, MAINTAINER_ROLE_PREFIX, name)
        ?: createRole(guild, MAINTAINER_ROLE_PREFIX, name).also { undo { it.delete() } }

      val draft = Project(
        key = key,
        name = name,
        categoryId = 0,
        projectRoleId = projectRole.idLong,
        maintainerRoleId = maintainerRole.idLong,
        visible = existingCategory == null || projectRole.hasPermission(existingCategory, Permission.VIEW_CHANNEL),
        archived = existingCategory?.getPermissionOverride(projectRole)
          ?.denied?.contains(Permission.MESSAGE_SEND) ?: false,
      )

      val category = existingCategory
        ?: guild.createCategory(name)
          .also { ProjectPermissions.applyTo(it, guild, draft, channel = null) }
          .await()
          .also { undo { it.delete() } }

      val channels = buildMap {
        for (channel in ProjectChannel.entries) {
          val existing = findChannel(category, channel)
          if (existing != null) {
            put(channel, existing.idLong)
          } else if (channel.required || channel in optionalChannels) {
            val created = createChannel(guild, category, draft, channel)
            undo { created.delete() }
            put(channel, created.idLong)
          }
        }
      }

      draft.copy(categoryId = category.idLong, channels = channels).also {
        save(it)
        sortChannels(guild, it)
      }
    }
  }

  suspend fun delete(guild: Guild, key: String): Project = mutex.withLock {
    val project = require(key)

    guild.getCategoryById(project.categoryId)?.let { category ->
      category.channels.forEach { it.delete().await() }
      category.delete().await()
    }
    guild.getRoleById(project.projectRoleId)?.delete()?.await()
    guild.getRoleById(project.maintainerRoleId)?.delete()?.await()

    storage.delete(key)
    logos.delete(project)
    onChange()
    project
  }

  suspend fun setVisible(guild: Guild, key: String, visible: Boolean): Project = mutex.withLock {
    val project = require(key).copy(visible = visible)
    ProjectPermissions.updateVisible(requireCategory(guild, project), requireProjectRole(guild, project), project)
    project.also(::save)
  }

  suspend fun setArchived(guild: Guild, key: String, archived: Boolean): Project = mutex.withLock {
    val project = require(key).copy(archived = archived)
    val category = requireCategory(guild, project)
    ProjectPermissions.updateArchived(category, requireProjectRole(guild, project), project)
    save(project)
    updateCategoryName(category, project)
    project
  }

  suspend fun addChannel(guild: Guild, key: String, channel: ProjectChannel): GuildChannel = mutex.withLock {
    val project = require(key)
    if (findRegistered(guild, project, channel) != null) {
      throw ProjectException("**${project.name}** already has a `${channel.channelName}` channel.")
    }

    val category = requireCategory(guild, project)
    requireProjectRole(guild, project)

    val guildChannel = findChannel(category, channel) ?: createChannel(guild, category, project, channel)
    val updated = project.copy(channels = project.channels + (channel to guildChannel.idLong))
    save(updated)
    sortChannels(guild, updated)
    guildChannel
  }

  suspend fun removeChannel(guild: Guild, key: String, channel: ProjectChannel): Project = mutex.withLock {
    val project = requireRemovable(key, channel)
    findRegistered(guild, project, channel)?.delete()?.await()
    project.copy(channels = project.channels - channel).also(::save)
  }

  private fun requireRemovable(key: String, channel: ProjectChannel): Project {
    val project = require(key)
    if (channel.required) throw ProjectException("`${channel.channelName}` is required and can't be removed.")
    if (channel !in project.channels) {
      throw ProjectException("**${project.name}** has no `${channel.channelName}` channel.")
    }
    return project
  }

  /** The key stays the same because buttons and stored posts refer to it. */
  suspend fun rename(guild: Guild, key: String, name: String): Project = mutex.withLock {
    val project = require(key)
    if (name.isEmpty()) throw ProjectException("The name can't be empty.")
    checkNameAvailable(name, except = key)

    val category = requireCategory(guild, project)
    val roles = listOfNotNull(
      requireProjectRole(guild, project) to PROJECT_ROLE_PREFIX,
      guild.getRoleById(project.maintainerRoleId)?.let { it to MAINTAINER_ROLE_PREFIX },
    )

    val renamed = project.copy(name = name)
    withRollback {
      for ([role, prefix] in roles) {
        val previous = role.name
        role.manager.setName("$prefix $name").await()
        undo { role.manager.setName(previous) }
      }
      save(renamed)
    }
    updateCategoryName(category, renamed, baseName = name)
    renamed
  }

  suspend fun setLinks(key: String, links: List<PostLink>): Project = mutex.withLock {
    links.firstNotNullOfOrNull { it.problem }?.let { throw ProjectException(it) }
    if (links.size > PostLink.MAX_LINKS) throw ProjectException("Only ${PostLink.MAX_LINKS} links are allowed.")
    require(key).copy(links = links).also(::save)
  }

  suspend fun setDescription(key: String, description: String): Project = mutex.withLock {
    require(key).copy(description = description).also(::save)
  }

  fun findLogo(project: Project) = logos.find(project)

  suspend fun setLogo(guild: Guild, key: String, image: Message.Attachment): Project = mutex.withLock {
    val project = require(key)
    val extension = image.fileExtension?.lowercase()
    if (extension == null || extension !in LogoStorage.EXTENSIONS) {
      throw ProjectException("The logo must be one of: ${LogoStorage.EXTENSIONS.joinToString()}.")
    }
    if (image.size > guild.maxFileSize) {
      throw ProjectException("The logo must not be larger than ${guild.maxFileSize / 1024 / 1024} MB.")
    }

    val stream = image.proxy.download().await()
    withContext(Dispatchers.IO) {
      val data = stream.use { it.readBytes() }
      val fileName = logos.save(project, extension, data)
      if (project.logo != fileName) logos.delete(project)
      project.copy(logo = fileName).also(::save)
    }
  }

  suspend fun removeLogo(key: String): Project = mutex.withLock {
    val project = require(key)
    if (project.logo == null) throw ProjectException("**${project.name}** has no logo.")
    logos.delete(project)
    project.copy(logo = null).also(::save)
  }

  /** Runs in the background because Discord only allows about two renames per channel every ten minutes. */
  private fun updateCategoryName(
    category: Category,
    project: Project,
    baseName: String = (pendingNames[category.idLong] ?: category.name).removePrefix(ARCHIVED_PREFIX),
  ) {
    val name = (if (project.archived) ARCHIVED_PREFIX + baseName else baseName).take(Channel.MAX_NAME_LENGTH)
    pendingNames[category.idLong] = name

    category.manager.setName(name).queue(
      { pendingNames.remove(category.idLong, name) },
      {
        pendingNames.remove(category.idLong, name)
        logger.warn("Could not rename the category of {}", project.key, it)
      },
    )
  }

  /** Other channels in the category stay below the ones of the project. */
  private fun sortChannels(guild: Guild, project: Project) {
    val category = guild.getCategoryById(project.categoryId) ?: return
    if (!guild.selfMember.hasPermission(Permission.MANAGE_CHANNEL)) {
      logger.warn("Could not sort the channels of {}, the bot needs the server-wide Manage Channels permission", project.key)
      return
    }

    val order = project.channels.entries.associate { it.value to it.key.ordinal }
    val comparator = compareBy<GuildChannel> { order[it.idLong] ?: Int.MAX_VALUE }
    val action = guild.modifyTextChannelPositions(category)
    if (action.currentOrder == action.currentOrder.sortedWith(comparator)) return

    action.sortOrder(comparator).queue(null) {
      logger.warn("Could not sort the channels of {}", project.key, it)
    }
  }

  private fun save(project: Project) {
    storage.save(project)
    onChange()
  }

  private fun checkAvailable(key: String, name: String) {
    if (!KEY_PATTERN.matches(key)) {
      throw ProjectException("The key may only contain lowercase letters, numbers and dashes.")
    }
    if (storage.find(key) != null) throw ProjectException("A project with the key `$key` already exists.")
    checkNameAvailable(name)
  }

  private fun checkNameAvailable(name: String, except: String? = null) {
    if (storage.all().any { it.key != except && it.name.equals(name, ignoreCase = true) }) {
      throw ProjectException("A project named **$name** already exists.")
    }
  }

  private fun requireCategory(guild: Guild, project: Project) = guild.getCategoryById(project.categoryId)
    ?: throw ProjectException("The category of **${project.name}** no longer exists.")

  private fun findRole(guild: Guild, prefix: String, name: String) =
    guild.getRolesByName("$prefix $name", true).firstOrNull()

  private suspend fun createRole(guild: Guild, prefix: String, name: String): Role =
    guild.createRole().setName("$prefix $name").setPermissions(0L).await()

  private fun requireProjectRole(guild: Guild, project: Project) = guild.getRoleById(project.projectRoleId)
    ?: throw ProjectException("The project role of **${project.name}** no longer exists.")

  private fun findChannel(category: Category, channel: ProjectChannel): GuildChannel? =
    category.channels.find { it.name == channel.displayName || it.name == channel.channelName }

  private fun findRegistered(guild: Guild, project: Project, channel: ProjectChannel) =
    project.channels[channel]?.let(guild::getGuildChannelById)

  private suspend fun createChannel(
    guild: Guild,
    category: Category,
    project: Project,
    channel: ProjectChannel,
  ): GuildChannel {
    val action = when (channel.type) {
      ChannelType.NEWS -> guild.createNewsChannel(channel.displayName, category)
      ChannelType.FORUM -> guild.createForumChannel(channel.displayName, category).also { action ->
        ForumKind.find(channel)?.let { kind ->
          action.setAvailableTags(kind.statuses.map { it.createTag() })
            .setTopic(kind.channels.getValue(channel))
            .setDefaultReaction(forumReaction)
        }
      }
      else -> guild.createTextChannel(channel.displayName, category)
    }

    // Discord sorts by the raw position across all channel types, so it has to be set explicitly.
    action.setPosition(channel.ordinal)
    ProjectPermissions.applyTo(action, guild, project, channel)
    return action.await()
  }

  private companion object {
    // Only for naming and adopting roles. Existing projects find their roles by ID.
    const val PROJECT_ROLE_PREFIX = "Project:"
    const val MAINTAINER_ROLE_PREFIX = "Maintainer:"

    const val ARCHIVED_PREFIX = "⚠️ "
    val KEY_PATTERN = Regex("[a-z0-9][a-z0-9-]*")
  }
}
