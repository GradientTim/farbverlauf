package dev.gradienttim.farbverlauf.features.rules

import dev.gradienttim.farbverlauf.constants.ChannelConstants
import dev.minn.jda.ktx.interactions.components.Container
import dev.minn.jda.ktx.interactions.components.danger
import dev.minn.jda.ktx.interactions.components.secondary
import dev.minn.jda.ktx.interactions.components.success
import net.dv8tion.jda.api.components.MessageTopLevelComponent
import net.dv8tion.jda.api.components.actionrow.ActionRow
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.components.selections.SelectOption
import net.dv8tion.jda.api.components.selections.StringSelectMenu
import net.dv8tion.jda.api.components.separator.Separator.Spacing
import net.dv8tion.jda.api.components.textdisplay.TextDisplay

const val RULES_PREFIX = "rules:"
const val RULES_ACCEPT_ID = "${RULES_PREFIX}accept"

private const val ACCENT_COLOR = 0x5865F2

private val Rules.headerText get() = "## $title\n$intro".trim()
private val Rules.ruleTexts get() = rules.mapIndexed { index, rule -> "### ${index + 1}. ${rule.title}\n${rule.text}".trim() }
private val Rules.footerText get() = footer.lines().filter { it.isNotBlank() }.joinToString("\n") { "-# $it" }

val Rules.textLength get() = headerText.length + ruleTexts.sumOf { it.length } + footerText.length

/** The accept button is disabled in the [preview]. */
fun renderRules(rules: Rules, preview: Boolean = false): Container = Container(accentColor = ACCENT_COLOR) {
  text(rules.headerText)

  if (rules.rules.isNotEmpty()) {
    separator(spacing = Spacing.LARGE)
    rules.ruleTexts.forEach { text(it) }
  }

  if (rules.footerText.isNotEmpty()) {
    separator(spacing = Spacing.LARGE)
    text(rules.footerText)
  }

  actionRow(success(RULES_ACCEPT_ID, "Accept", disabled = preview))
}

/** Shows the rules with the given [numbers], which start at 1. */
fun renderRuleQuote(rules: Rules, numbers: List<Int>): Container = Container(accentColor = ACCENT_COLOR) {
  val texts = rules.ruleTexts
  numbers.forEach { text(texts[it - 1]) }
  text("-# All rules: <#${ChannelConstants.RULES_ID}>")
}

/** The private editor: a preview of the draft with the controls below it. */
fun renderRulesEditor(state: RulesState, problems: List<String>, notice: String? = null): List<MessageTopLevelComponent> {
  val draft = state.draft
  val status = buildString {
    append(if (state.hasChanges) "-# Draft with unpublished changes" else "-# No unpublished changes")
    append(" · ${draft.textLength}/${Rules.MAX_LENGTH} characters · only you can see this")
    for (line in listOfNotNull(notice) + problems.take(2)) append("\n- ${line.take(120)}")
  }

  return buildList {
    add(TextDisplay.of(status))
    if (draft.textLength <= Rules.MAX_LENGTH) add(renderRules(draft, preview = true))

    if (draft.rules.isNotEmpty()) {
      add(
        ActionRow.of(
          StringSelectMenu.create("${RULES_PREFIX}select")
            .setPlaceholder("Edit, move or delete a rule")
            .addOptions(
              draft.rules.mapIndexed { index, rule ->
                SelectOption.of("${index + 1}. ${rule.title}".take(SelectOption.LABEL_MAX_LENGTH), rule.id)
              },
            )
            .build(),
        ),
      )
    }

    add(
      ActionRow.of(
        success("${RULES_PREFIX}publish", "Publish", disabled = problems.isNotEmpty()),
        secondary("${RULES_PREFIX}add", "Add rule", disabled = draft.rules.size >= Rules.MAX_RULES),
        secondary("${RULES_PREFIX}header", "Title, intro & footer"),
        danger("${RULES_PREFIX}discard", "Discard changes", disabled = !state.hasChanges),
      ),
    )
  }
}
