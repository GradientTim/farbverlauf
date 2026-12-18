package dev.gradienttim.farbverlauf.events

import dev.gradienttim.farbverlauf.Farbverlauf
import dev.gradienttim.farbverlauf.constants.ChannelConstants
import dev.gradienttim.farbverlauf.features.projects.ProjectPermissions
import net.dv8tion.jda.api.Permission
import net.dv8tion.jda.api.entities.Member
import net.dv8tion.jda.api.events.message.MessageReceivedEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import java.util.concurrent.TimeUnit

class MessageEvents(
  val farbverlauf: Farbverlauf,
) : ListenerAdapter() {
  override fun onMessageReceived(event: MessageReceivedEvent) {
    val channelId = event.channel.idLong

    if (channelId == ChannelConstants.HONEYPOT_ID) {
      if (event.author.isBot || event.author.isSystem || !event.isFromGuild) return

      event.message.delete().reason("Sent a message in the honeypot channel").queue()

      val member = event.member ?: return
      if (isStaff(member)) return

      removeWithMessages(member)
      return
    }
  }

  /** Bans and directly unbans [member], because only a ban also deletes their messages in other channels. */
  private fun removeWithMessages(member: Member) {
    val reason = "Potential bot or spam account - honeypot"
    val name = member.user.name

    member.ban(1, TimeUnit.HOURS).reason(reason).queue(
      {
        farbverlauf.honeypot.recordCatch()
        member.guild.unban(member).reason(reason).queue(null) {
          farbverlauf.logger.warn("Could not unban {} after the honeypot, they are still banned", name, it)
        }
      },
      { farbverlauf.logger.warn("Could not remove {} from the honeypot channel", name, it) },
    )
  }

  /** Staff who write in the honeypot by mistake only lose their message. The bot couldn't kick higher roles anyway. */
  private fun isStaff(member: Member) = member.hasPermission(Permission.KICK_MEMBERS) ||
    !member.guild.selfMember.canInteract(member) ||
    farbverlauf.projects.all().any { ProjectPermissions.isMaintainer(member, it) }
}
