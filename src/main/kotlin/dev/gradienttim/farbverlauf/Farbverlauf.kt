package dev.gradienttim.farbverlauf

import dev.gradienttim.farbverlauf.commands.CommandManager
import dev.gradienttim.farbverlauf.constants.GuildConstants
import dev.gradienttim.farbverlauf.events.ChannelEvents
import dev.gradienttim.farbverlauf.events.InteractionEvents
import dev.gradienttim.farbverlauf.events.MemberEvents
import dev.gradienttim.farbverlauf.events.MessageEvents
import dev.gradienttim.farbverlauf.events.RoleEvents
import dev.gradienttim.farbverlauf.features.honeypot.HoneypotManager
import dev.gradienttim.farbverlauf.features.projects.ProjectManager
import dev.gradienttim.farbverlauf.features.projects.posts.PostManager
import dev.gradienttim.farbverlauf.features.forums.ForumManager
import dev.gradienttim.farbverlauf.features.roles.RoleManager
import dev.gradienttim.farbverlauf.features.rules.RulesManager
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import net.dv8tion.jda.api.JDA
import net.dv8tion.jda.api.JDABuilder
import net.dv8tion.jda.api.OnlineStatus
import net.dv8tion.jda.api.entities.Activity
import net.dv8tion.jda.api.entities.Guild
import net.dv8tion.jda.api.requests.GatewayIntent
import net.dv8tion.jda.api.utils.cache.CacheFlag
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import kotlin.system.exitProcess

class Farbverlauf(
  discordToken: String,
) {
  private val intents = listOf(
    GatewayIntent.GUILD_MEMBERS,
    GatewayIntent.GUILD_MESSAGES,
    GatewayIntent.GUILD_MODERATION,
    GatewayIntent.MESSAGE_CONTENT,
  )

  val logger: Logger = LoggerFactory.getLogger(this::class.java)

  val jda: JDA = JDABuilder.createLight(discordToken, intents)
    // Light mode drops forum tags, which the project forums need.
    .enableCache(CacheFlag.FORUM_TAGS)
    .setStatus(OnlineStatus.ONLINE)
    .setActivity(Activity.customStatus("Playing with gradients"))
    .build()

  lateinit var guild: Guild

  val scope = CoroutineScope(
    SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, exception ->
      logger.error("A background task failed", exception)
    },
  )

  val projects = ProjectManager(onChange = { roles.refreshCard() })
  val posts = PostManager(projects)
  val commands = CommandManager()
  val honeypot = HoneypotManager(this)
  val roles: RoleManager = RoleManager(this)
  val rules = RulesManager(this)
  val forums = ForumManager(this)

  fun start() {
    jda.awaitReady()

    val targetGuild = jda.getGuildById(GuildConstants.ID)?.let {
      guild = it
    }

    if (targetGuild == null) {
      logger.error("Target guild was not found.")
      stop()
      jda.awaitShutdown()
      exitProcess(1)
    }

    commands.registerCommands(guild)
    registerEvents()
    honeypot.sendMessage()
    projects.addChannelEmojis(guild)
    projects.sortChannels(guild)
    forums.prepareForums()
    roles.refreshCard()
    rules.refreshMessage()

    jda.awaitShutdown()
    exitProcess(0)
  }

  fun stop() {
    jda.shutdown()
  }

  private fun registerEvents() {
    jda.addEventListener(
      ChannelEvents(this),
      MemberEvents(),
      MessageEvents(this),
      RoleEvents(this),
      InteractionEvents(this),
    )
  }
}
