package dev.gradienttim.farbverlauf.features.projects

import dev.gradienttim.farbverlauf.constants.RoleConstants
import dev.minn.jda.ktx.coroutines.await
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Role
import net.dv8tion.jda.api.entities.channel.attribute.ICategorizableChannel
import net.dv8tion.jda.api.entities.channel.attribute.IPermissionContainer
import net.dv8tion.jda.api.entities.channel.concrete.Category
import net.dv8tion.jda.api.requests.restaction.ChannelAction

/** Decides who can see and write in the category and channels of a project. */
object ProjectPermissions {
  private val WRITE_PERMISSIONS = setOf(Permission.MESSAGE_SEND, Permission.MESSAGE_SEND_IN_THREADS)

  fun isMaintainer(member: Member, project: Project) =
    member.hasPermission(Permission.ADMINISTRATOR) || member.roles.any { it.idLong == project.maintainerRoleId }

  /** Sets the permissions of a new channel, or of the category if [channel] is null. */
  fun applyTo(action: ChannelAction<*>, guild: Guild, project: Project, channel: ProjectChannel?) {
    val acceptedRole = findAcceptedRole(guild, channel)
    val gated = if (acceptedRole == null) emptySet() else WRITE_PERMISSIONS

    action.addRolePermissionOverride(guild.publicRole.idLong, emptySet(), gated + Permission.VIEW_CHANNEL)
    action.addRolePermissionOverride(
      project.maintainerRoleId,
      WRITE_PERMISSIONS + Permission.VIEW_CHANNEL,
      emptyList(),
    )
    // Without this the bot loses access to the channel as soon as @everyone can't see it.
    action.addMemberPermissionOverride(guild.selfMember.idLong, gated + Permission.VIEW_CHANNEL, emptySet())
    if (acceptedRole != null && !project.archived) {
      action.addRolePermissionOverride(acceptedRole.idLong, WRITE_PERMISSIONS, emptySet())
    }

    if (channel != ProjectChannel.MAINTAINER_CHAT) {
      action.addRolePermissionOverride(
        project.projectRoleId,
        if (project.visible) listOf(Permission.VIEW_CHANNEL) else emptyList(),
        deniedPermissions(project, channel),
      )
    }
  }

  suspend fun updateVisible(category: Category, projectRole: Role, project: Project) {
    for ([container, _] in memberContainers(category, project)) {
      val action = container.upsertPermissionOverride(projectRole)
      if (project.visible) {
        action.grant(Permission.VIEW_CHANNEL).await()
      } else {
        action.clear(Permission.VIEW_CHANNEL).await()
      }
    }
  }

  suspend fun updateArchived(category: Category, projectRole: Role, project: Project) {
    for ([container, channel] in memberContainers(category, project)) {
      findAcceptedRole(category.guild, channel)?.let { updateAcceptedRole(container, it, project) }

      val denied = deniedPermissions(project, channel)
      container.upsertPermissionOverride(projectRole)
        .clear(WRITE_PERMISSIONS - denied)
        .deny(denied)
        .await()
    }
  }

  /**
   * Writing in the general chat requires the accepted rules on top of the project role. The role only gets the write
   * permissions, so it doesn't reveal the channel to members who don't follow the project.
   */
  private fun findAcceptedRole(guild: Guild, channel: ProjectChannel?): Role? =
    if (channel == ProjectChannel.GENERAL_CHAT) guild.getRoleById(RoleConstants.ACCEPTED_RULES_ID) else null

  private suspend fun updateAcceptedRole(container: IPermissionContainer, acceptedRole: Role, project: Project) {
    // The bot comes first because it can only change permissions that it has in the channel itself.
    container.upsertPermissionOverride(container.guild.selfMember).grant(WRITE_PERMISSIONS).await()
    container.upsertPermissionOverride(container.guild.publicRole).deny(WRITE_PERMISSIONS).await()

    // An allowed role wins over a denied one, so archiving has to take the permissions away again.
    val action = container.upsertPermissionOverride(acceptedRole)
    if (project.archived) action.clear(WRITE_PERMISSIONS).await() else action.grant(WRITE_PERMISSIONS).await()
  }

  private fun deniedPermissions(project: Project, channel: ProjectChannel?): Set<Permission> = when {
    project.archived -> WRITE_PERMISSIONS
    channel?.readOnly == true -> setOf(Permission.MESSAGE_SEND)
    else -> emptySet()
  }

  /** The category and every channel the project role may see. Custom channels only count while synced. */
  private fun memberContainers(
    category: Category,
    project: Project,
  ): List<Pair<IPermissionContainer, ProjectChannel?>> {
    val registered = project.channels.entries.associate { [channel, id] -> id to channel }

    val channels = category.channels.mapNotNull { guildChannel ->
      val channel = registered[guildChannel.idLong]
      val included = when (channel) {
        null -> (guildChannel as? ICategorizableChannel)?.isSynced == true
        else -> channel != ProjectChannel.MAINTAINER_CHAT
      }
      if (included) guildChannel.permissionContainer to channel else null
    }

    return channels + (category to null)
  }
}
