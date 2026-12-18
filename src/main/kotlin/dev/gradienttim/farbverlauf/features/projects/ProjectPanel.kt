package dev.gradienttim.farbverlauf.features.projects

import dev.gradienttim.farbverlauf.Farbverlauf
import dev.gradienttim.farbverlauf.extensions.launchInteraction
import dev.gradienttim.farbverlauf.features.projects.posts.PostLink
import dev.gradienttim.farbverlauf.features.projects.posts.toFormText
import dev.minn.jda.ktx.coroutines.await
import dev.minn.jda.ktx.interactions.components.Modal
import dev.minn.jda.ktx.interactions.components.TextInput
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.components.MessageTopLevelComponent
import net.dv8tion.jda.api.components.attachmentupload.AttachmentUpload
import net.dv8tion.jda.api.components.selections.StringSelectMenu
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.components.textinput.TextInputStyle
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent
import net.dv8tion.jda.api.exceptions.ErrorResponseException
import net.dv8tion.jda.api.interactions.InteractionHook
import net.dv8tion.jda.api.interactions.callbacks.IMessageEditCallback
import net.dv8tion.jda.api.modals.Modal

const val PROJECT_PANEL_PREFIX = "project:manage:"

// Also shown in the role menu, where Discord allows 100 characters.
private const val MAX_DESCRIPTION_LENGTH = 100
private const val MAX_LINKS_LENGTH = 2000

fun openProjectPanel(event: SlashCommandInteractionEvent, farbverlauf: Farbverlauf) {
  val key = event.getOption("key")?.asString ?: return

  if (event.member?.hasPermission(Permission.ADMINISTRATOR) != true) {
    event.reply("Only admins can do this.").setEphemeral(true).queue()
    return
  }

  event.deferReply(true).queue()

  farbverlauf.launchInteraction(showError = { event.hook.show(TextDisplay.of(it)) }) {
    farbverlauf.projects.require(key)
    event.hook.show(createPanel(farbverlauf, key))
  }
}

/** Buttons that change a state contain the new one, so an outdated panel can't undo a change by accident. */
fun handleProjectPanelButton(event: ButtonInteractionEvent, farbverlauf: Farbverlauf) {
  val guild = event.guild ?: return
  if (event.member?.hasPermission(Permission.ADMINISTRATOR) != true) return
  val [action, key] = event.componentId.removePrefix(PROJECT_PANEL_PREFIX).split(":", limit = 2)
  val projects = farbverlauf.projects

  val project = projects.find(key)
  if (project == null) {
    event.editComponents(TextDisplay.of(PROJECT_GONE)).useComponentsV2().setReplace(true).queue()
    return
  }

  fun update(change: suspend () -> Unit) = event.updatePanel(farbverlauf, key) {
    change()
    null
  }

  when (action) {
    "show" -> update { projects.setVisible(guild, key, true) }
    "hide" -> update { projects.setVisible(guild, key, false) }
    "archive" -> update { projects.setArchived(guild, key, true) }
    "unarchive" -> update { projects.setArchived(guild, key, false) }
    "logo-remove" -> update { projects.removeLogo(key) }
    "back" -> update {}

    "description" -> event.replyModal(createDescriptionForm(project)).queue()
    "rename" -> event.replyModal(createRenameForm(project)).queue()
    "links" -> event.replyModal(createLinksForm(project)).queue()
    "logo" -> event.replyModal(createLogoForm(project)).queue()

    "github" -> {
      event.deferReply(true).queue()
      farbverlauf.launchInteraction(showError = { event.hook.show(TextDisplay.of(it)) }) {
        event.hook.show(renderGithubSetup(project, findOrCreateGithubWebhook(guild, project)))
      }
    }

    "delete" -> {
      val count = guild.getCategoryById(project.categoryId)?.channels?.size ?: 0
      event.editComponents(renderDeleteConfirmation(project, count)).useComponentsV2().setReplace(true).queue()
    }

    "delete-confirm" -> event.updatePanel(farbverlauf, key) {
      TextDisplay.of("Project **${projects.delete(guild, key).name}** has been deleted.")
    }

    "channels-confirm" -> {
      val channels = event.message.componentTree.findAll(StringSelectMenu::class.java)
        .flatMap { it.options }
        .mapNotNull { ProjectChannel.find(it.value) }

      update { for (channel in channels) projects.removeChannel(guild, key, channel) }
    }
  }
}

/** Adds newly selected channels right away and asks before it deletes the deselected ones. */
fun handleProjectPanelSelection(event: StringSelectInteractionEvent, farbverlauf: Farbverlauf) {
  val guild = event.guild ?: return
  if (event.member?.hasPermission(Permission.ADMINISTRATOR) != true) return
  val key = event.componentId.removePrefix(PROJECT_PANEL_PREFIX).substringAfter(":")

  // Comparing with what the panel showed keeps an outdated panel from removing channels added since.
  val shown = event.component.options.filter { it.isDefault }.map { it.value }.toSet()
  val chosen = event.values.toSet()

  event.updatePanel(farbverlauf, key) {
    val existing = farbverlauf.projects.require(key).channels.keys
    val added = (chosen - shown).mapNotNull(ProjectChannel::find).filter { it !in existing }
    val removed = (shown - chosen).mapNotNull(ProjectChannel::find).filter { it in existing }

    for (channel in added) farbverlauf.projects.addChannel(guild, key, channel)
    if (ProjectChannel.GITHUB in added) {
      val project = farbverlauf.projects.require(key)
      val setup = renderGithubSetup(project, findOrCreateGithubWebhook(guild, project))
      event.hook.sendMessageComponents(setup).useComponentsV2().setEphemeral(true).await()
    }
    if (removed.isEmpty()) null else renderChannelConfirmation(farbverlauf.projects.require(key), removed)
  }
}

fun handleProjectPanelForm(event: ModalInteractionEvent, farbverlauf: Farbverlauf) {
  val guild = event.guild ?: return
  if (event.member?.hasPermission(Permission.ADMINISTRATOR) != true) return
  val [form, key] = event.modalId.removePrefix(PROJECT_PANEL_PREFIX).split(":", limit = 2)

  event.updatePanel(farbverlauf, key) {
    when (form) {
      "description" -> {
        val text = event.getValue("text")?.asOptionalString.orEmpty().trim()
        farbverlauf.projects.setDescription(key, text)
      }

      "rename" -> farbverlauf.projects.rename(guild, key, event.getValue("name")?.asString.orEmpty().trim())

      "links" -> {
        val links = PostLink.parse(event.getValue("links")?.asOptionalString.orEmpty())
        farbverlauf.projects.setLinks(key, links)
      }

      "logo" -> {
        val image = event.getValue("image")?.asAttachmentList?.firstOrNull()
          ?: throw ProjectException("The image is missing.")
        farbverlauf.projects.setLogo(guild, key, image)
      }
    }
    null
  }
}

/** Locks the panel while [change] runs, then shows the component it returns, or the updated panel. */
private fun IMessageEditCallback.updatePanel(
  farbverlauf: Farbverlauf,
  key: String,
  change: suspend () -> MessageTopLevelComponent?,
) {
  deferEdit().queue()

  farbverlauf.launchInteraction(showError = { hook.show(createPanel(farbverlauf, key, notice = it)) }) {
    hook.show(createPanel(farbverlauf, key, notice = "-# Updating…", busy = true))
    val result = change() ?: createPanel(farbverlauf, key)

    try {
      hook.show(result)
    } catch (exception: ErrorResponseException) {
      // The change itself worked. This happens when it deleted the channel the panel was opened in.
      farbverlauf.logger.info("Could not refresh the panel of {}: {}", key, exception.message)
    }
  }
}

private fun createPanel(
  farbverlauf: Farbverlauf,
  key: String,
  notice: String? = null,
  busy: Boolean = false,
): MessageTopLevelComponent {
  val project = farbverlauf.projects.find(key) ?: return TextDisplay.of(PROJECT_GONE)
  return renderProjectPanel(project, farbverlauf.projects.findLogo(project), notice, busy)
}

private suspend fun InteractionHook.show(component: MessageTopLevelComponent) {
  editOriginalComponents(component).useComponentsV2().setReplace(true).await()
}

private fun createRenameForm(project: Project): Modal =
  Modal(id = "${PROJECT_PANEL_PREFIX}rename:${project.key}", title = "Rename project") {
    label(
      label = "Name",
      description = "Also renames the category and both roles, the key stays the same",
      child = TextInput(
        customId = "name",
        style = TextInputStyle.SHORT,
        value = project.name,
        requiredLength = 1..MAX_PROJECT_NAME_LENGTH,
      ),
    )
  }

private fun createLinksForm(project: Project): Modal =
  Modal(id = "${PROJECT_PANEL_PREFIX}links:${project.key}", title = "Project links") {
    label(
      label = "Links",
      description = "Up to ${PostLink.MAX_LINKS}, one per line. Shown in the roles channel and filled into new posts",
      child = TextInput(
        customId = "links",
        style = TextInputStyle.PARAGRAPH,
        required = false,
        value = project.links.toFormText().ifEmpty { null },
        placeholder = "https://github.com/...\nWebsite | https://...",
        requiredLength = 0..MAX_LINKS_LENGTH,
      ),
    )
  }

private fun createDescriptionForm(project: Project): Modal =
  Modal(id = "${PROJECT_PANEL_PREFIX}description:${project.key}", title = "Edit description") {
    label(
      label = "Description",
      description = "One short sentence for the roles channel, leave it empty to remove it",
      child = TextInput(
        customId = "text",
        style = TextInputStyle.SHORT,
        required = false,
        value = project.description.ifEmpty { null },
        requiredLength = 0..MAX_DESCRIPTION_LENGTH,
      ),
    )
  }

private fun createLogoForm(project: Project): Modal =
  Modal(id = "${PROJECT_PANEL_PREFIX}logo:${project.key}", title = "Upload logo") {
    label(
      label = "Image",
      description = "A square image works best (${LogoStorage.EXTENSIONS.joinToString()})",
      child = AttachmentUpload.of("image"),
    )
  }

private const val PROJECT_GONE = "This project no longer exists."
