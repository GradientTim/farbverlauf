package dev.gradienttim.farbverlauf.events

import dev.gradienttim.farbverlauf.Farbverlauf
import dev.gradienttim.farbverlauf.commands.CommandSpec
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.MessageContextInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.UserContextInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter

class InteractionEvents(
  val farbverlauf: Farbverlauf,
) : ListenerAdapter() {
  override fun onUserContextInteraction(event: UserContextInteractionEvent) {
    val command = farbverlauf.commands.findUser(event.name) ?: return
    command.handler(CommandSpec.Handler(event, farbverlauf))
  }

  override fun onSlashCommandInteraction(event: SlashCommandInteractionEvent) {
    val command = farbverlauf.commands.findSlash(event.name) ?: return
    command.handler(CommandSpec.Handler(event, farbverlauf))
  }

  override fun onMessageContextInteraction(event: MessageContextInteractionEvent) {
    val command = farbverlauf.commands.findMessage(event.name) ?: return
    command.handler(CommandSpec.Handler(event, farbverlauf))
  }

  override fun onCommandAutoCompleteInteraction(event: CommandAutoCompleteInteractionEvent) {
    farbverlauf.commands.findSlash(event.name)?.autocomplete?.invoke(event, farbverlauf)
  }

  override fun onButtonInteraction(event: ButtonInteractionEvent) {
    farbverlauf.commands.findSlash(event.componentId.substringBefore(":"))?.onButton?.invoke(event, farbverlauf)
  }

  override fun onStringSelectInteraction(event: StringSelectInteractionEvent) {
    farbverlauf.commands.findSlash(event.componentId.substringBefore(":"))?.onSelect?.invoke(event, farbverlauf)
  }

  override fun onModalInteraction(event: ModalInteractionEvent) {
    farbverlauf.commands.findSlash(event.modalId.substringBefore(":"))?.onModal?.invoke(event, farbverlauf)
  }
}
