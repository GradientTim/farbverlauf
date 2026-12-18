package dev.gradienttim.farbverlauf.features.roles

import dev.gradienttim.farbverlauf.Farbverlauf
import dev.gradienttim.farbverlauf.constants.ChannelConstants
import dev.gradienttim.farbverlauf.features.projects.Project
import dev.gradienttim.farbverlauf.features.projects.ProjectException
import dev.minn.jda.ktx.coroutines.await
import kotlinx.coroutines.delay
import kotlinx.coroutines.future.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.components.ActionComponent
import net.dv8tion.jda.api.components.selections.SelectMenu
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.Role
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.seconds

data class FollowableProject(
  val project: Project,
  val role: Role,
  val logo: File?,
)

class RoleManager(
  private val farbverlauf: Farbverlauf,
) {
  private val mutex = Mutex()
  private val refreshPending = AtomicBoolean()

  /** Hidden projects are left out because their role doesn't give access to anything. */
  fun findFollowable(guild: Guild): List<FollowableProject> = farbverlauf.projects.all()
    .filter { it.visible }
    .sortedBy { it.name.lowercase() }
    .mapNotNull { project ->
      guild.getRoleById(project.projectRoleId)?.let { role ->
        FollowableProject(project, role, farbverlauf.projects.findLogo(project))
      }
    }
    .take(SelectMenu.OPTIONS_MAX_AMOUNT)

  fun requireFollowable(guild: Guild, key: String): Project = findFollowable(guild).find { it.project.key == key }?.project
    ?: throw ProjectException("This project can't be followed anymore.")

  /** Gives [member] the roles of the [chosen] projects and removes the other [offered] ones. */
  suspend fun follow(guild: Guild, member: Member, offered: Set<String>, chosen: Set<String>) {
    val [added, removed] = findFollowable(guild)
      .filter { it.project.key in offered }
      .partition { it.project.key in chosen }

    guild.modifyMemberRoles(member, added.map { it.role }, removed.map { it.role })
      .reason("Changed their followed projects")
      .await()
  }

  /**
   * Updates the card in the roles channel, or posts it if it doesn't exist yet. Changes in quick succession share one
   * update, because Discord limits how often a message can be edited.
   */
  fun refreshCard() {
    if (!refreshPending.compareAndSet(false, true)) return

    farbverlauf.scope.launch {
      delay(REFRESH_DELAY)
      mutex.withLock {
        // Reset before the update, so a change during it triggers another one.
        refreshPending.set(false)
        updateCard()
      }
    }
  }

  private suspend fun updateCard() {
    val channel = farbverlauf.guild.getTextChannelById(ChannelConstants.ROLES_ID)
    if (channel == null) {
      farbverlauf.logger.warn("The roles channel was not found.")
      return
    }

    val projects = findFollowable(farbverlauf.guild)
    val needed = CARD_PERMISSIONS + listOfNotNull(Permission.MESSAGE_ATTACH_FILES.takeIf { projects.any { it.logo != null } })
    val missing = needed.filterNot { farbverlauf.guild.selfMember.hasPermission(channel, it) }
    if (missing.isNotEmpty()) {
      farbverlauf.logger.warn(
        "Can't update the role card, the bot is missing permissions in #{}: {}",
        channel.name,
        missing.joinToString { it.getName() },
      )
      return
    }

    val card = renderRoleCard(projects)
    val existing = channel.iterableHistory.takeAsync(HISTORY_LIMIT).await().find(::isRoleCard)

    if (existing == null) {
      channel.sendMessageComponents(card).useComponentsV2().await()
    } else {
      existing.editMessageComponents(card).useComponentsV2().setReplace(true).await()
    }
  }

  private fun isRoleCard(message: Message) = message.author.idLong == farbverlauf.jda.selfUser.idLong &&
    message.componentTree.findAll(ActionComponent::class.java).any { it.customId in CARD_IDS }

  private companion object {
    const val HISTORY_LIMIT = 50
    val REFRESH_DELAY = 3.seconds

    // Discord also requires the send permission for editing.
    val CARD_PERMISSIONS = listOf(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY)

    // The second one belongs to the menu of the old TypeScript bot, which gets replaced.
    val CARD_IDS = setOf(ROLES_CHOOSE_ID, "roles-select")
  }
}
