package dev.gradienttim.farbverlauf.features.forums

import dev.gradienttim.farbverlauf.Farbverlauf
import dev.gradienttim.farbverlauf.commands.CommandSpec
import dev.gradienttim.farbverlauf.extensions.launchInteraction
import dev.gradienttim.farbverlauf.features.projects.ProjectPermissions
import dev.minn.jda.ktx.coroutines.await
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.interactions.InteractionContextType
import net.dv8tion.jda.api.interactions.commands.Command
import net.dv8tion.jda.api.interactions.commands.OptionType
import net.dv8tion.jda.api.interactions.commands.build.Commands
import net.dv8tion.jda.api.interactions.commands.build.OptionData

/** One command per forum, because Discord shows the same choices in every channel. */
val forumCommands = ForumKind.entries.map { kind ->
  CommandSpec<SlashCommandInteractionEvent>(
    data = Commands.slash(kind.commandName, "Change the status of the ${kind.postName} you are in")
      .setContexts(InteractionContextType.GUILD)
      .addOptions(
        OptionData(OptionType.STRING, "status", "The new status", true)
          .addChoices(kind.statuses.map { Command.Choice(it.label, it.label) }),
      ),
    handler = { (event, farbverlauf) -> changeStatus(event, farbverlauf, kind) },
  )
}

private fun changeStatus(event: SlashCommandInteractionEvent, farbverlauf: Farbverlauf, kind: ForumKind) {
  val member = event.member ?: return
  val status = event.getOption("status")?.asString?.let(kind::findStatus) ?: return
  val thread = event.channel.takeIf { it.type.isThread }?.asThreadChannel()
  val project = thread?.let { farbverlauf.forums.findProject(it, kind) }

  if (thread == null || project == null) {
    event.reply("Run this inside a post of a ${kind.channels.keys.joinToString(" or ") { "`${it.channelName}`" }} channel.").setEphemeral(true).queue()
    return
  }
  val isAuthor = kind.authorCanChange && thread.ownerIdLong == member.idLong
  if (!isAuthor && !ProjectPermissions.isMaintainer(member, project)) {
    val allowed = if (kind.authorCanChange) "the author, admins and maintainers" else "admins and maintainers of this project"
    event.reply("Only $allowed can do this.").setEphemeral(true).queue()
    return
  }

  event.deferReply().queue()

  farbverlauf.launchInteraction(showError = { event.hook.editOriginal(it).await() }) {
    farbverlauf.forums.applyStatus(thread, kind, status)
    event.hook.editOriginal("${status.emoji} ${member.asMention} marked this ${kind.postName} as **${status.label}**.")
      .setAllowedMentions(emptyList())
      .await()

    // This has to come last because every new message reopens the thread.
    if (status.closed) thread.manager.setArchived(true).await()
  }
}
