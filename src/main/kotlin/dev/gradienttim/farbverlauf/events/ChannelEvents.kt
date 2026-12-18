package dev.gradienttim.farbverlauf.events

import dev.gradienttim.farbverlauf.Farbverlauf
import net.dv8tion.jda.api.entities.channel.ChannelType
import net.dv8tion.jda.api.events.channel.ChannelCreateEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter

class ChannelEvents(
  val farbverlauf: Farbverlauf,
) : ListenerAdapter() {
  override fun onChannelCreate(event: ChannelCreateEvent) {
    if (event.isFromType(ChannelType.GUILD_PUBLIC_THREAD)) {
      farbverlauf.forums.handleNewThread(event.channel.asThreadChannel())
    }
  }
}
