package dev.gradienttim.farbverlauf

import kotlin.system.exitProcess

fun main() {
  val discordToken = System.getenv("DISCORD_TOKEN")?.takeIf { it.isNotBlank() }
  if (discordToken == null) {
    println("DISCORD_TOKEN environment variable is not set or is empty.")
    exitProcess(1)
  }

  val bot = Farbverlauf(discordToken)
  bot.start()
}
