package dev.gradienttim.farbverlauf.features.rules

import dev.gradienttim.farbverlauf.Farbverlauf
import dev.gradienttim.farbverlauf.commands.CommandSpec
import dev.gradienttim.farbverlauf.extensions.launchInteraction
import dev.minn.jda.ktx.coroutines.await
import dev.minn.jda.ktx.interactions.components.Modal
import dev.minn.jda.ktx.interactions.components.TextInput
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.components.checkbox.Checkbox
import net.dv8tion.jda.api.components.textinput.TextInputStyle
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent
import net.dv8tion.jda.api.interactions.InteractionContextType
import net.dv8tion.jda.api.interactions.callbacks.IMessageEditCallback
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions
import net.dv8tion.jda.api.interactions.commands.build.Commands
import net.dv8tion.jda.api.modals.Modal

private const val HEADER_FORM_ID = "${RULES_PREFIX}header"
private const val RULE_FORM_PREFIX = "${RULES_PREFIX}rule:"
private const val NEW_RULE = "new"

private const val MAX_TITLE_LENGTH = 90
private const val MAX_TEXT_LENGTH = 1000

private const val RULE_GONE = "This rule no longer exists."

val rulesCommand = CommandSpec<SlashCommandInteractionEvent>(
  data = Commands.slash("rules", "Edit the message in the rules channel")
    .setContexts(InteractionContextType.GUILD)
    .setDefaultPermissions(DefaultMemberPermissions.enabledFor(Permission.ADMINISTRATOR)),
  onButton = ::handleRulesButton,
  onModal = ::handleRulesForm,
  onSelect = ::handleRuleSelection,
  handler = { (event, farbverlauf) ->
    event.replyComponents(createEditor(farbverlauf)).useComponentsV2().setEphemeral(true).queue()
  },
)

private fun handleRulesButton(event: ButtonInteractionEvent, farbverlauf: Farbverlauf) {
  if (event.componentId == RULES_ACCEPT_ID) return acceptRules(event, farbverlauf)
  if (event.member?.hasPermission(Permission.ADMINISTRATOR) != true) return
  val rules = farbverlauf.rules

  when (event.componentId.removePrefix(RULES_PREFIX)) {
    "add" -> event.replyModal(createRuleForm(null, rules.state.draft.rules.size + 1)).queue()
    "header" -> event.replyModal(createHeaderForm(rules.state.draft)).queue()

    "discard" -> {
      rules.discardChanges()
      event.showEditor(farbverlauf)
    }

    "publish" -> {
      event.deferEdit().queue()

      suspend fun showResult(notice: String) {
        event.hook.editOriginalComponents(createEditor(farbverlauf, notice)).useComponentsV2().setReplace(true).await()
      }

      farbverlauf.launchInteraction(::showResult) {
        showResult("Published: ${rules.publish().jumpUrl}")
      }
    }
  }
}

private fun acceptRules(event: ButtonInteractionEvent, farbverlauf: Farbverlauf) {
  val member = event.member ?: return
  if (farbverlauf.rules.hasAccepted(member)) {
    event.reply("You have already accepted the rules.").setEphemeral(true).queue()
    return
  }

  event.deferReply(true).queue()

  farbverlauf.launchInteraction(showError = { event.hook.editOriginal(it).await() }) {
    farbverlauf.rules.accept(member)
    event.hook.editOriginal("Thanks for accepting the rules. Welcome!").await()
  }
}

private fun handleRuleSelection(event: StringSelectInteractionEvent, farbverlauf: Farbverlauf) {
  if (event.member?.hasPermission(Permission.ADMINISTRATOR) != true) return
  val rules = farbverlauf.rules.state.draft.rules
  val index = rules.indexOfFirst { it.id == event.values.single() }

  if (index < 0) {
    event.showEditor(farbverlauf, RULE_GONE)
  } else {
    event.replyModal(createRuleForm(rules[index], index + 1)).queue()
  }
}

private fun handleRulesForm(event: ModalInteractionEvent, farbverlauf: Farbverlauf) {
  if (event.member?.hasPermission(Permission.ADMINISTRATOR) != true) return
  fun read(field: String) = event.getValue(field)?.asOptionalString.orEmpty().trim()

  if (event.modalId == HEADER_FORM_ID) {
    farbverlauf.rules.edit { it.copy(title = read("title"), intro = read("intro"), footer = read("footer")) }
    event.showEditor(farbverlauf)
    return
  }

  val id = event.modalId.removePrefix(RULE_FORM_PREFIX)
  var notice: String? = null

  farbverlauf.rules.edit { draft ->
    if (event.getValue("delete")?.asBoolean == true) return@edit draft.without(id)

    val existing = draft.find(id)
    if (existing == null && draft.rules.size >= Rules.MAX_RULES) {
      notice = "Not added, only ${Rules.MAX_RULES} rules are allowed."
      return@edit draft
    }
    if (id != NEW_RULE && existing == null) notice = "$RULE_GONE Your text was added as a new one."

    val rule = existing?.copy(title = read("title"), text = read("text")) ?: Rule(read("title"), read("text"))
    val current = draft.rules.indexOf(existing).takeIf { it >= 0 } ?: draft.rules.size
    draft.with(rule, read("position").toIntOrNull() ?: (current + 1))
  }

  event.showEditor(farbverlauf, notice)
}

private fun createHeaderForm(rules: Rules): Modal = Modal(id = HEADER_FORM_ID, title = "Title, intro & footer") {
  label(
    label = "Title",
    child = TextInput(
      customId = "title",
      style = TextInputStyle.SHORT,
      value = rules.title.ifEmpty { null },
      requiredLength = 1..MAX_TITLE_LENGTH,
    ),
  )
  label(
    label = "Intro",
    description = "Shown above the rules",
    child = TextInput(
      customId = "intro",
      style = TextInputStyle.PARAGRAPH,
      required = false,
      value = rules.intro.ifEmpty { null },
      requiredLength = 0..MAX_TEXT_LENGTH,
    ),
  )
  label(
    label = "Footer",
    description = "Shown in small text below the rules",
    child = TextInput(
      customId = "footer",
      style = TextInputStyle.PARAGRAPH,
      required = false,
      value = rules.footer.ifEmpty { null },
      requiredLength = 0..MAX_TEXT_LENGTH,
    ),
  )
}

private fun createRuleForm(rule: Rule?, position: Int): Modal =
  Modal(id = RULE_FORM_PREFIX + (rule?.id ?: NEW_RULE), title = if (rule == null) "Add rule" else "Edit rule $position") {
    label(
      label = "Title",
      description = "Without the number, it is added automatically",
      child = TextInput(
        customId = "title",
        style = TextInputStyle.SHORT,
        value = rule?.title,
        placeholder = "Be respectful",
        requiredLength = 1..MAX_TITLE_LENGTH,
      ),
    )
    label(
      label = "Text",
      description = "Markdown works, channels can be linked with <#channel ID>",
      child = TextInput(
        customId = "text",
        style = TextInputStyle.PARAGRAPH,
        required = false,
        value = rule?.text?.ifEmpty { null },
        requiredLength = 0..MAX_TEXT_LENGTH,
      ),
    )
    label(
      label = "Position",
      description = "Change the number to move the rule",
      child = TextInput(
        customId = "position",
        style = TextInputStyle.SHORT,
        value = position.toString(),
        requiredLength = 1..2,
      ),
    )
    if (rule != null) label(label = "Delete this rule", child = Checkbox.of("delete", false))
  }

private fun createEditor(farbverlauf: Farbverlauf, notice: String? = null) = farbverlauf.rules.state.let {
  renderRulesEditor(it, farbverlauf.rules.findProblems(it.draft), notice)
}

private fun IMessageEditCallback.showEditor(farbverlauf: Farbverlauf, notice: String? = null) {
  editComponents(createEditor(farbverlauf, notice)).useComponentsV2().setReplace(true).queue()
}
