package dev.gradienttim.farbverlauf.commands

import dev.gradienttim.farbverlauf.Farbverlauf
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.GenericCommandInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent
import net.dv8tion.jda.api.interactions.commands.build.CommandData

/** Buttons, menus and forms reach their command through an ID that starts with "<command name>:". */
data class CommandSpec<TEvent : GenericCommandInteractionEvent>(
  val data: CommandData,
  val autocomplete: ((CommandAutoCompleteInteractionEvent, Farbverlauf) -> Unit)? = null,
  val onButton: ((ButtonInteractionEvent, Farbverlauf) -> Unit)? = null,
  val onModal: ((ModalInteractionEvent, Farbverlauf) -> Unit)? = null,
  val onSelect: ((StringSelectInteractionEvent, Farbverlauf) -> Unit)? = null,
  val handler: (Handler<TEvent>) -> Unit,
) {
  data class Handler<TEvent : GenericCommandInteractionEvent>(
    val event: TEvent,
    val farbverlauf: Farbverlauf,
  )
}
