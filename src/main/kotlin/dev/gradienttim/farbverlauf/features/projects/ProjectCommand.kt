package dev.gradienttim.farbverlauf.features.projects

import dev.gradienttim.farbverlauf.Farbverlauf
import dev.gradienttim.farbverlauf.commands.CommandSpec
import dev.gradienttim.farbverlauf.extensions.launchInteraction
import dev.gradienttim.farbverlauf.features.projects.posts.PROJECT_POST_PREFIX
import dev.gradienttim.farbverlauf.features.projects.posts.PostType
import dev.gradienttim.farbverlauf.features.projects.posts.handleProjectPostButton
import dev.gradienttim.farbverlauf.features.projects.posts.handleProjectPostForm
import dev.gradienttim.farbverlauf.features.projects.posts.openProjectPost
import dev.gradienttim.farbverlauf.features.projects.posts.postChannels
import dev.minn.jda.ktx.coroutines.await
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.interactions.InteractionContextType
import net.dv8tion.jda.api.interactions.commands.Command
import net.dv8tion.jda.api.interactions.commands.OptionType
import net.dv8tion.jda.api.interactions.commands.build.Commands
import net.dv8tion.jda.api.interactions.commands.build.OptionData
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData

private const val MAX_KEY_LENGTH = 32

private fun keyOption(autocomplete: Boolean = true) =
  OptionData(OptionType.STRING, "key", "The project key, e.g. gradeway", true, autocomplete)
    .setMaxLength(MAX_KEY_LENGTH)

/** Visible to everyone because maintainers may post, so each action checks the permissions itself. */
val projectCommand = CommandSpec<SlashCommandInteractionEvent>(
  data = Commands.slash("project", "Manage projects")
    .setContexts(InteractionContextType.GUILD)
    .addSubcommands(
      SubcommandData("create", "Create a project, or adopt an existing one with the same name")
        .addOptions(
          keyOption(autocomplete = false),
          OptionData(OptionType.STRING, "name", "The display name, e.g. Gradeway", true)
            .setMaxLength(MAX_PROJECT_NAME_LENGTH),
        )
        .addOptions(
          ProjectChannel.optional.map {
            OptionData(OptionType.BOOLEAN, it.channelName, "Create the ${it.channelName} channel")
          },
        ),
      SubcommandData("manage", "Open the control panel of a project")
        .addOptions(keyOption()),
      SubcommandData("post", "Write a message and preview it before it is published")
        .addOptions(
          keyOption(),
          OptionData(OptionType.STRING, "type", "The message type", true)
            .addChoices(PostType.entries.map { Command.Choice(it.label, it.key) }),
          OptionData(OptionType.STRING, "channel", "Where to post it, announcements by default")
            .addChoices(postChannels.map { Command.Choice(it.channelName, it.channelName) }),
        ),
    ),
  autocomplete = ::completeProjectKey,
  onButton = { event, farbverlauf ->
    if (event.componentId.startsWith(PROJECT_POST_PREFIX)) {
      handleProjectPostButton(event, farbverlauf)
    } else if (event.componentId.startsWith(PROJECT_PANEL_PREFIX)) {
      handleProjectPanelButton(event, farbverlauf)
    }
  },
  onModal = { event, farbverlauf ->
    if (event.modalId.startsWith(PROJECT_POST_PREFIX)) {
      handleProjectPostForm(event, farbverlauf)
    } else if (event.modalId.startsWith(PROJECT_PANEL_PREFIX)) {
      handleProjectPanelForm(event, farbverlauf)
    }
  },
  onSelect = ::handleProjectPanelSelection,
  handler = { (event, farbverlauf) ->
    when (event.fullCommandName) {
      "project post" -> openProjectPost(event, farbverlauf)
      "project manage" -> openProjectPanel(event, farbverlauf)
      "project create" -> createProject(event, farbverlauf)
    }
  },
)

private fun completeProjectKey(event: CommandAutoCompleteInteractionEvent, farbverlauf: Farbverlauf) {
  val input = event.focusedOption.value
  val member = event.member ?: return

  val choices = farbverlauf.projects.all()
    .filter { if (event.subcommandName == "post") ProjectPermissions.isMaintainer(member, it) else member.hasPermission(Permission.ADMINISTRATOR) }
    .filter { it.key.contains(input, ignoreCase = true) || it.name.contains(input, ignoreCase = true) }
    .take(OptionData.MAX_CHOICES)
    .map { Command.Choice("${it.name} (${it.key})", it.key) }

  event.replyChoices(choices).queue()
}

private fun createProject(event: SlashCommandInteractionEvent, farbverlauf: Farbverlauf) {
  val guild = event.guild ?: return
  val key = event.getOption("key")?.asString ?: return
  val name = event.getOption("name")?.asString?.trim().orEmpty()
  val channels = ProjectChannel.optional.filter { event.getOption(it.channelName)?.asBoolean == true }.toSet()

  if (event.member?.hasPermission(Permission.ADMINISTRATOR) != true) {
    event.reply("Only admins can do this.").setEphemeral(true).queue()
    return
  }

  event.deferReply(true).queue()

  farbverlauf.launchInteraction(showError = { event.hook.editOriginal(it).await() }) {
    if (name.isEmpty()) throw ProjectException("The name can't be empty.")

    val project = farbverlauf.projects.create(guild, key, name, channels)
    val mentions = project.channels.values.joinToString(" ") { "<#$it>" }
    event.hook.editOriginal("Project **${project.name}** is ready: $mentions").await()
  }
}
