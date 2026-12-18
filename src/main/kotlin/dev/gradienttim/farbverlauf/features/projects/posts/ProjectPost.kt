package dev.gradienttim.farbverlauf.features.projects.posts

import dev.gradienttim.farbverlauf.Farbverlauf
import dev.gradienttim.farbverlauf.commands.CommandSpec
import dev.gradienttim.farbverlauf.extensions.launchInteraction
import dev.gradienttim.farbverlauf.features.projects.ProjectChannel
import dev.gradienttim.farbverlauf.features.projects.ProjectException
import dev.gradienttim.farbverlauf.features.projects.ProjectPermissions
import dev.minn.jda.ktx.coroutines.await
import dev.minn.jda.ktx.interactions.components.Modal
import dev.minn.jda.ktx.interactions.components.TextInput
import dev.minn.jda.ktx.interactions.components.secondary
import dev.minn.jda.ktx.interactions.components.success
import kotlinx.coroutines.CancellationException
import net.dv8tion.jda.api.components.MessageTopLevelComponent
import net.dv8tion.jda.api.components.actionrow.ActionRow
import net.dv8tion.jda.api.components.checkbox.Checkbox
import net.dv8tion.jda.api.components.textdisplay.TextDisplay
import net.dv8tion.jda.api.components.textinput.TextInputStyle
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.MessageContextInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent
import net.dv8tion.jda.api.interactions.InteractionContextType
import net.dv8tion.jda.api.interactions.InteractionHook
import net.dv8tion.jda.api.interactions.commands.build.Commands
import net.dv8tion.jda.api.modals.Modal

const val PROJECT_POST_PREFIX = "project:post:"

private const val MAX_TITLE_LENGTH = 100
private const val MAX_SUMMARY_LENGTH = 300
private const val MAX_LINKS_LENGTH = 2000

// A message may hold 4000 characters, the rest is reserved for the other fields, headings and preview hints.
private const val MAX_DESCRIPTION_LENGTH = 3000

val postChannels = listOf(ProjectChannel.ANNOUNCEMENTS, ProjectChannel.TEASERS)

/** The form has to be the first response, so this must not defer the reply. */
fun openProjectPost(event: SlashCommandInteractionEvent, farbverlauf: Farbverlauf) {
  val key = event.getOption("key")?.asString ?: return
  val type = event.getOption("type")?.asString?.let(PostType::find) ?: return
  val channel = event.getOption("channel")?.asString?.let(ProjectChannel::find) ?: ProjectChannel.ANNOUNCEMENTS
  val member = event.member ?: return

  try {
    val project = farbverlauf.projects.require(key)
    if (!ProjectPermissions.isMaintainer(member, project)) throw ProjectException(NOT_ALLOWED)
    if (channel !in project.channels) {
      throw ProjectException("**${project.name}** has no `${channel.channelName}` channel.")
    }

    // The labels keep the project links apart from the main link of the post, which gets its label from the type.
    val links = project.links.map { it.copy(label = it.displayLabel) }
    val draft = PostDraft(key, type, channel, links = links)
    farbverlauf.posts.save(event.id, draft)
    event.replyModal(createForm(event.id, draft)).queue()
  } catch (exception: ProjectException) {
    event.reply(exception.message.orEmpty()).setEphemeral(true).queue()
  }
}

val editPostCommand = CommandSpec<MessageContextInteractionEvent>(
  data = Commands.message("Edit post").setContexts(InteractionContextType.GUILD),
  handler = { (event, farbverlauf) -> openPublishedPost(event, farbverlauf) },
)

private fun openPublishedPost(event: MessageContextInteractionEvent, farbverlauf: Farbverlauf) {
  val member = event.member ?: return
  val post = farbverlauf.posts.findPublished(event.target.idLong)
  val project = post?.let { farbverlauf.projects.find(it.projectKey) }

  val problem = when {
    post == null || project == null -> "This isn't a project post, or it was published before posts could be edited."
    !ProjectPermissions.isMaintainer(member, project) -> NOT_ALLOWED
    else -> null
  }
  if (post == null || problem != null) {
    event.reply(problem.orEmpty()).setEphemeral(true).queue()
    return
  }

  farbverlauf.posts.save(event.id, post)
  event.replyModal(createForm(event.id, post)).queue()
}

/** Returns null if the draft has expired or [member] may not post for its project. */
private fun Farbverlauf.findDraft(id: String, member: Member): PostDraft? = posts.find(id)?.takeIf { draft ->
  projects.find(draft.projectKey)?.let { ProjectPermissions.isMaintainer(member, it) } == true
}

fun handleProjectPostForm(event: ModalInteractionEvent, farbverlauf: Farbverlauf) {
  val guild = event.guild ?: return
  val member = event.member ?: return
  val id = event.modalId.removePrefix(PROJECT_POST_PREFIX)

  // Submitting after "Edit" updates the existing preview instead of creating a second one.
  if (event.message != null) event.deferEdit().queue() else event.deferReply(true).queue()

  farbverlauf.launchInteraction(event.hook::showNotice) {
    val previous = farbverlauf.findDraft(id, member) ?: throw ProjectException(EXPIRED)

    val draft = previous.copy(
      title = event.getValue("title")?.asString.orEmpty().trim(),
      summary = event.getValue("summary")?.asString.orEmpty().trim(),
      description = event.getValue("description")?.asOptionalString.orEmpty().trim(),
      links = PostLink.parse(event.getValue("links")?.asOptionalString.orEmpty()),
      ping = if (previous.messageId == null) event.getValue("ping")?.asBoolean ?: false else previous.ping,
    )

    farbverlauf.posts.save(id, draft)
    event.hook.showPreview(guild, farbverlauf, id, draft)
  }
}

fun handleProjectPostButton(event: ButtonInteractionEvent, farbverlauf: Farbverlauf) {
  val guild = event.guild ?: return
  val member = event.member ?: return
  val [action, id] = event.componentId.removePrefix(PROJECT_POST_PREFIX).split(":", limit = 2)
  val draft = farbverlauf.findDraft(id, member) ?: return event.showNotice(EXPIRED)

  when (action) {
    "edit" -> event.replyModal(createForm(id, draft)).queue()

    "cancel" -> {
      farbverlauf.posts.take(id)
      event.showNotice("Cancelled, nothing was changed.")
    }

    "publish" -> {
      farbverlauf.posts.take(id) ?: return event.showNotice(EXPIRED)
      event.showNotice("Publishing…")

      farbverlauf.launchInteraction(event.hook::showNotice) {
        val message = try {
          farbverlauf.posts.publish(guild, farbverlauf.projects.require(draft.projectKey), draft)
        } catch (exception: CancellationException) {
          throw exception
        } catch (exception: Exception) {
          farbverlauf.logger.error("Could not publish a post for {}", draft.projectKey, exception)
          farbverlauf.posts.save(id, draft)
          event.hook.showPreview(guild, farbverlauf, id, draft, "Publishing failed: ${exception.message}")
          return@launchInteraction
        }

        event.hook.showNotice("${if (draft.messageId == null) "Published" else "Updated"}: ${message.jumpUrl}")
      }
    }
  }
}

private fun createForm(id: String, draft: PostDraft): Modal =
  Modal(id = PROJECT_POST_PREFIX + id, title = "${draft.type.label} for ${draft.projectKey}".take(Modal.MAX_TITLE_LENGTH)) {
    label(
      label = "Title",
      child = TextInput(
        customId = "title",
        style = TextInputStyle.SHORT,
        value = draft.title.ifEmpty { null },
        placeholder = draft.type.titleExample,
        requiredLength = 1..MAX_TITLE_LENGTH,
      ),
    )
    label(
      label = "Summary",
      description = "One or two sentences, shown directly below the title",
      child = TextInput(
        customId = "summary",
        style = TextInputStyle.PARAGRAPH,
        value = draft.summary.ifEmpty { null },
        requiredLength = 1..MAX_SUMMARY_LENGTH,
      ),
    )
    label(
      label = "Description",
      description = "Lines like \"- NEW: ...\" are grouped (BREAKING, NEW, UPDATED, FIXED, REMOVED)",
      child = TextInput(
        customId = "description",
        style = TextInputStyle.PARAGRAPH,
        required = false,
        value = draft.description.ifEmpty { null },
        requiredLength = 0..MAX_DESCRIPTION_LENGTH,
      ),
    )
    label(
      label = "Links",
      description = "Up to ${PostLink.MAX_LINKS}, one per line, with an optional button label in front",
      child = TextInput(
        customId = "links",
        style = TextInputStyle.PARAGRAPH,
        required = false,
        value = draft.links.toFormText().ifEmpty { null },
        placeholder = "https://github.com/...\nModrinth | https://modrinth.com/...",
        requiredLength = 0..MAX_LINKS_LENGTH,
      ),
    )
    if (draft.messageId == null) label(label = "Ping the project role", child = Checkbox.of("ping", draft.ping))
  }

private suspend fun InteractionHook.showPreview(
  guild: Guild,
  farbverlauf: Farbverlauf,
  id: String,
  draft: PostDraft,
  error: String? = null,
) {
  val project = farbverlauf.projects.require(draft.projectKey)
  val problems = listOfNotNull(error) + farbverlauf.posts.findProblems(guild, project, draft)
  val canPublish = problems.size == listOfNotNull(error).size

  val status = "-# Preview for <#${project.channels[draft.channel]}>, only you can see this." +
    problems.take(3).joinToString("") { "\n- ${it.take(100)}" }

  showComponents(
    TextDisplay.of(status),
    farbverlauf.posts.render(guild, project, draft),
    ActionRow.of(
      success("${PROJECT_POST_PREFIX}publish:$id", if (draft.messageId == null) "Publish" else "Save changes", disabled = !canPublish),
      secondary("${PROJECT_POST_PREFIX}edit:$id", "Edit"),
      secondary("${PROJECT_POST_PREFIX}cancel:$id", "Cancel"),
    ),
  )
}

private suspend fun InteractionHook.showNotice(text: String) = showComponents(TextDisplay.of(text))

private suspend fun InteractionHook.showComponents(vararg components: MessageTopLevelComponent) {
  editOriginalComponents(*components)
    .useComponentsV2()
    .setReplace(true)
    .setAllowedMentions(emptyList())
    .await()
}

private fun ButtonInteractionEvent.showNotice(text: String) {
  editComponents(TextDisplay.of(text)).useComponentsV2().setReplace(true).queue()
}

private const val EXPIRED = "This draft has expired. Please start again."
private const val NOT_ALLOWED = "Only admins and maintainers of this project can do this."
