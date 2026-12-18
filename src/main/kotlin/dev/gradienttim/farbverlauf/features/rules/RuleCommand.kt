package dev.gradienttim.farbverlauf.features.rules

import dev.gradienttim.farbverlauf.Farbverlauf
import dev.gradienttim.farbverlauf.commands.CommandSpec
import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.interactions.InteractionContextType
import net.dv8tion.jda.api.interactions.commands.Command
import net.dv8tion.jda.api.interactions.commands.OptionType
import net.dv8tion.jda.api.interactions.commands.build.Commands
import net.dv8tion.jda.api.interactions.commands.build.OptionData

private const val MAX_QUOTED_RULES = 5

private fun ruleOption(position: Int) = OptionData(
  OptionType.INTEGER,
  if (position == 1) "rule" else "rule-$position",
  if (position == 1) "The number of the rule" else "Another rule",
  position == 1,
  true,
)

/** Quotes published rules in the current channel. Everyone can use it. */
val ruleCommand = CommandSpec<SlashCommandInteractionEvent>(
  data = Commands.slash("rule", "Show one or more rules in this channel")
    .setContexts(InteractionContextType.GUILD)
    .addOptions((1..MAX_QUOTED_RULES).map(::ruleOption)),
  autocomplete = ::completeRule,
  handler = { (event, farbverlauf) -> quoteRules(event, farbverlauf) },
)

private fun completeRule(event: CommandAutoCompleteInteractionEvent, farbverlauf: Farbverlauf) {
  val input = event.focusedOption.value.trim()
  val rules = farbverlauf.rules.state.published?.rules.orEmpty()

  val choices = rules
    .mapIndexed { index, rule -> index + 1 to rule.title }
    .filter { [number, title] -> number.toString().startsWith(input) || title.contains(input, ignoreCase = true) }
    .take(OptionData.MAX_CHOICES)
    .map { [number, title] -> Command.Choice("$number. $title".take(OptionData.MAX_CHOICE_NAME_LENGTH), number.toLong()) }

  event.replyChoices(choices).queue()
}

private fun quoteRules(event: SlashCommandInteractionEvent, farbverlauf: Farbverlauf) {
  val rules = farbverlauf.rules.state.published
  val numbers = event.options.map { it.asLong }.distinct().sorted()
  val unknown = numbers.filter { it !in 1..(rules?.rules?.size ?: 0) }

  val problem = when {
    rules == null -> "No rules have been published yet."
    unknown.isNotEmpty() -> "There is no rule ${unknown.joinToString()}. Choose a number from 1 to ${rules.rules.size}."
    else -> null
  }
  if (rules == null || problem != null) {
    event.reply(problem.orEmpty()).setEphemeral(true).queue()
    return
  }

  event.replyComponents(renderRuleQuote(rules, numbers.map { it.toInt() }))
    .useComponentsV2()
    .setAllowedMentions(emptyList())
    .queue()
}
