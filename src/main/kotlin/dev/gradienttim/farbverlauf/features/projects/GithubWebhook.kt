package dev.gradienttim.farbverlauf.features.projects

import dev.gradienttim.farbverlauf.features.projects.posts.LinkPlatform
import dev.minn.jda.ktx.coroutines.await
import dev.minn.jda.ktx.interactions.components.Container
import dev.minn.jda.ktx.interactions.components.link
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.entities.Guild
import java.net.URI

private const val WEBHOOK_NAME = "GitHub"
private const val ACCENT_COLOR = 0x5865F2

private val mutex = Mutex()

/**
 * Returns the address that GitHub has to send its events to. It isn't stored because everyone who knows it can post in
 * the channel. Discord deletes the webhook together with the channel.
 */
suspend fun findOrCreateGithubWebhook(guild: Guild, project: Project): String = mutex.withLock {
  val channel = project.channels[ProjectChannel.GITHUB]?.let(guild::getTextChannelById)
    ?: throw ProjectException("**${project.name}** has no `${ProjectChannel.GITHUB.channelName}` channel.")
  if (!guild.selfMember.hasPermission(channel, Permission.MANAGE_WEBHOOKS)) {
    throw ProjectException("The bot needs the \"Manage Webhooks\" permission in ${channel.asMention}. Then click **GitHub webhook**.")
  }

  val webhook = channel.retrieveWebhooks().await()
    .find { it.token != null && it.ownerAsUser?.idLong == guild.selfMember.idLong }
    ?: channel.createWebhook(WEBHOOK_NAME).await()

  // Discord understands GitHub's events if the address ends with "/github".
  "https://discord.com/api/webhooks/${webhook.id}/${webhook.token}/github"
}

fun renderGithubSetup(project: Project, webhookUrl: String): Container = Container(accentColor = ACCENT_COLOR) {
  text(
    """
    ## Connect GitHub
    1. Open the webhook settings of your repository and click **Add webhook**.
    2. Paste this as the **Payload URL**:
    ```
    $webhookUrl
    ```
    3. Set the **Content type** to `application/json`.
    4. Choose the events you want and save.

    -# Keep the address private, everyone who knows it can post in the channel.
    """.trimIndent(),
  )
  findWebhookSettings(project)?.let { actionRow(link(it, "Open webhook settings")) }
}

private fun findWebhookSettings(project: Project): String? {
  val url = project.links.find { it.platform == LinkPlatform.GITHUB }?.url ?: return null
  val path = URI(url).path.orEmpty().split("/").filter { it.isNotEmpty() }
  return if (path.size < 2) null else "https://github.com/${path[0]}/${path[1]}/settings/hooks"
}
