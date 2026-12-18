package dev.gradienttim.farbverlauf.commands

import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.interactions.InteractionContextType
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions
import net.dv8tion.jda.api.interactions.commands.build.Commands

val exitCommand = CommandSpec<SlashCommandInteractionEvent>(
  data = Commands.slash("exit", "Stops the bot")
    .setContexts(InteractionContextType.GUILD)
    .setDefaultPermissions(DefaultMemberPermissions.enabledFor(Permission.ADMINISTRATOR)),
  handler = { (event, farbverlauf) ->
    event.reply("Shutting down…").setEphemeral(true).queue({ farbverlauf.stop() }, { farbverlauf.stop() })
  },
)
