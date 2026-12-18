package dev.gradienttim.farbverlauf.commands

import dev.gradienttim.farbverlauf.features.projects.projectCommand
import dev.gradienttim.farbverlauf.features.projects.posts.editPostCommand
import dev.gradienttim.farbverlauf.features.forums.forumCommands
import dev.gradienttim.farbverlauf.features.roles.rolesCommand
import dev.gradienttim.farbverlauf.features.rules.ruleCommand
import dev.gradienttim.farbverlauf.features.rules.rulesCommand
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.events.interaction.command.MessageContextInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.UserContextInteractionEvent

class CommandManager {
  private val userCommands = listOf<CommandSpec<UserContextInteractionEvent>>(
  ).associateBy { it.data.name }

  private val slashCommands = listOf(
    exitCommand,
    projectCommand,
    rolesCommand,
    ruleCommand,
    rulesCommand,
  ).plus(forumCommands).associateBy { it.data.name }

  private val messageCommands = listOf<CommandSpec<MessageContextInteractionEvent>>(
    editPostCommand,
  ).associateBy { it.data.name }

  fun registerCommands(guild: Guild) {
    val commands = buildList {
      addAll(userCommands.values)
      addAll(slashCommands.values)
      addAll(messageCommands.values)
    }

    guild.updateCommands().addCommands(commands.map { it.data }).queue()
  }

  fun findUser(name: String) = userCommands[name]
  fun findSlash(name: String) = slashCommands[name]
  fun findMessage(name: String) = messageCommands[name]
}
