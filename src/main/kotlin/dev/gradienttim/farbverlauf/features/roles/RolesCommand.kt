package dev.gradienttim.farbverlauf.features.roles

import dev.gradienttim.farbverlauf.Farbverlauf
import dev.gradienttim.farbverlauf.commands.CommandSpec
import dev.gradienttim.farbverlauf.extensions.launchInteraction
import dev.minn.jda.ktx.coroutines.await
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent
import net.dv8tion.jda.api.interactions.InteractionContextType
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback
import net.dv8tion.jda.api.interactions.commands.build.Commands

val rolesCommand = CommandSpec<SlashCommandInteractionEvent>(
  data = Commands.slash("roles", "Choose the projects you want to follow")
    .setContexts(InteractionContextType.GUILD),
  onButton = ::handleRolesButton,
  onSelect = ::handleRoleSelection,
  handler = { (event, farbverlauf) -> openRolePicker(event, farbverlauf) },
)

private fun handleRolesButton(event: ButtonInteractionEvent, farbverlauf: Farbverlauf) {
  if (event.componentId.startsWith(ROLES_PICKER_PREFIX)) changeFollow(event, farbverlauf) else openRolePicker(event, farbverlauf)
}

private fun openRolePicker(event: IReplyCallback, farbverlauf: Farbverlauf) {
  val guild = event.guild ?: return
  val member = event.member ?: return

  event.deferReply(true).queue()

  farbverlauf.launchInteraction(showError = { event.hook.editOriginalComponents(TextDisplay.of(it)).useComponentsV2().await() }) {
    event.showPicker(farbverlauf, guild, findFollowed(farbverlauf, guild, member))
  }
}

private fun changeFollow(event: ButtonInteractionEvent, farbverlauf: Farbverlauf) {
  val guild = event.guild ?: return
  val member = event.member ?: return
  val [action, key] = event.componentId.removePrefix(ROLES_PICKER_PREFIX).split(":", limit = 2)
  val chosen = if (action == "follow") setOf(key) else emptySet()

  event.deferEdit().queue()

  farbverlauf.launchInteraction(showError = { event.hook.sendMessage(it).setEphemeral(true).await() }) {
    farbverlauf.roles.requireFollowable(guild, key)
    farbverlauf.roles.follow(guild, member, offered = setOf(key), chosen)
    event.showPicker(farbverlauf, guild, findFollowed(farbverlauf, guild, member) - key + chosen)
  }
}

private fun handleRoleSelection(event: StringSelectInteractionEvent, farbverlauf: Farbverlauf) {
  val guild = event.guild ?: return
  val member = event.member ?: return
  val offered = event.component.options.map { it.value }.toSet()
  val chosen = event.values.toSet()

  event.deferEdit().queue()

  farbverlauf.launchInteraction(showError = { event.hook.sendMessage(it).setEphemeral(true).await() }) {
    farbverlauf.roles.follow(guild, member, offered, chosen)
    event.showPicker(farbverlauf, guild, chosen)
  }
}

private fun findFollowed(farbverlauf: Farbverlauf, guild: Guild, member: Member) = farbverlauf.roles.findFollowable(guild)
  .filter { it.role in member.roles }
  .map { it.project.key }
  .toSet()

private suspend fun IReplyCallback.showPicker(farbverlauf: Farbverlauf, guild: Guild, followed: Set<String>) {
  // The command works in every channel, including those where the bot can't attach files.
  val showLogos = guild.selfMember.hasPermission(guildChannel, Permission.MESSAGE_ATTACH_FILES)
  val picker = renderRolePicker(farbverlauf.roles.findFollowable(guild), followed, showLogos)

  // Replacing removes the previously uploaded logos, which would otherwise pile up.
  hook.editOriginalComponents(picker).useComponentsV2().setReplace(showLogos).await()
}
