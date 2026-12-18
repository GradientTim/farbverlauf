package dev.gradienttim.farbverlauf.features.rules

import dev.gradienttim.farbverlauf.Farbverlauf
import dev.gradienttim.farbverlauf.constants.ChannelConstants
import dev.gradienttim.farbverlauf.constants.RoleConstants
import dev.minn.jda.ktx.coroutines.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel
import net.dv8tion.jda.api.exceptions.ErrorResponseException
import net.dv8tion.jda.api.requests.ErrorResponse

/** All admins share one draft, which survives restarts. */
class RulesManager(
  private val farbverlauf: Farbverlauf,
) {
  private val storage = RulesStorage()
  private val mutex = Mutex()

  val state get() = storage.state

  fun edit(change: (Rules) -> Rules) = storage.update { it.copy(draft = change(it.draft)) }

  fun discardChanges() = storage.update { it.copy(draft = it.published ?: Rules()) }

  fun findProblems(rules: Rules): List<String> = buildList {
    if (rules.rules.isEmpty()) add("Add at least one rule.")
    if (rules.rules.size > Rules.MAX_RULES) add("Only ${Rules.MAX_RULES} rules are allowed.")
    if (rules.textLength > Rules.MAX_LENGTH) {
      add("The text is too long to preview or publish: ${rules.textLength} of ${Rules.MAX_LENGTH} characters.")
    }

    val role = findAcceptedRole()
    if (role == null) {
      add("The role for accepted rules was not found.")
    } else if (!farbverlauf.guild.selfMember.hasPermission(Permission.MANAGE_ROLES) || !farbverlauf.guild.selfMember.canInteract(role)) {
      add("The bot can't give ${role.asMention}. It needs \"Manage Roles\" and a role above it.")
    }

    val channel = findChannel()
    if (channel == null) {
      add("The rules channel was not found.")
      return@buildList
    }

    val missing = findMissingPermissions(channel)
    if (missing.isNotEmpty()) {
      add("The bot is missing permissions in ${channel.asMention}: ${missing.joinToString { it.getName() }}.")
    }
  }

  /** Updates the message in the rules channel, or posts it if it doesn't exist yet. */
  suspend fun publish(): Message = mutex.withLock {
    val rules = state.draft
    findProblems(rules).firstOrNull()?.let { error(it) }
    val channel = findChannel() ?: error("The rules channel was not found.")

    val message = state.messageId?.let { editMessage(channel, it, rules) }
      ?: channel.sendMessageComponents(renderRules(rules))
        .useComponentsV2()
        .setAllowedMentions(emptyList())
        .await()

    storage.update { it.copy(published = rules, messageId = message.idLong) }
    message
  }

  /** Brings the published message up to date, for example after its layout has changed. */
  fun refreshMessage() {
    farbverlauf.scope.launch {
      mutex.withLock {
        val rules = state.published ?: return@withLock
        val messageId = state.messageId ?: return@withLock
        val channel = findChannel() ?: return@withLock

        val missing = findMissingPermissions(channel)
        if (missing.isNotEmpty()) {
          farbverlauf.logger.warn(
            "Can't update the rules message, the bot is missing permissions in #{}: {}",
            channel.name,
            missing.joinToString { it.getName() },
          )
          return@withLock
        }

        if (editMessage(channel, messageId, rules) == null) {
          farbverlauf.logger.warn("The rules message can't be updated anymore. Publish the rules again to post a new one.")
        }
      }
    }
  }

  fun hasAccepted(member: Member) = member.roles.any { it.idLong == RoleConstants.ACCEPTED_RULES_ID }

  suspend fun accept(member: Member) {
    val role = findAcceptedRole() ?: error("The role for accepted rules was not found.")
    farbverlauf.guild.addRoleToMember(member, role).reason("Accepted the rules").await()
  }

  /** Returns null if the message can't be edited because it was deleted or belongs to another account. */
  private suspend fun editMessage(channel: TextChannel, messageId: Long, rules: Rules): Message? {
    val self = farbverlauf.guild.selfMember

    try {
      val author = channel.retrieveMessageById(messageId).await().author
      if (author.idLong != self.idLong) {
        farbverlauf.logger.warn("The rules message {} belongs to {} ({}), not to this bot ({}).", messageId, author.name, author.id, self.id)
        return null
      }

      // Without setReplace, which also sends empty attachments and embeds that can require extra permissions.
      return channel.editMessageComponentsById(messageId, renderRules(rules))
        .useComponentsV2()
        .setAllowedMentions(emptyList())
        .await()
    } catch (exception: ErrorResponseException) {
      if (exception.errorResponse == ErrorResponse.UNKNOWN_MESSAGE) return null

      farbverlauf.logger.warn(
        "Discord refused to update the rules message {} in #{} ({}). Timed out: {}. Permissions there: {}",
        messageId,
        channel.name,
        exception.meaning,
        self.isTimedOut,
        self.getPermissions(channel).joinToString { it.getName() },
      )
      throw exception
    }
  }

  private fun findAcceptedRole() = farbverlauf.guild.getRoleById(RoleConstants.ACCEPTED_RULES_ID)

  private fun findChannel() = farbverlauf.guild.getTextChannelById(ChannelConstants.RULES_ID)

  private fun findMissingPermissions(channel: TextChannel) =
    PERMISSIONS.filterNot { farbverlauf.guild.selfMember.hasPermission(channel, it) }

  private companion object {
    // Discord also requires the send permission for editing.
    val PERMISSIONS = listOf(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY)
  }
}
