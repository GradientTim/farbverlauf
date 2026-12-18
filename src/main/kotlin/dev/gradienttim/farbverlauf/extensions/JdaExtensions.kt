package dev.gradienttim.farbverlauf.extensions

import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel
import org.slf4j.LoggerFactory
import java.util.concurrent.CompletableFuture

private val logger = LoggerFactory.getLogger("JdaExtensions")

/** Deletes the messages matching [filter] and returns the remaining ones, newest first. */
fun MessageChannel.deleteMessages(
  limit: Int = 1000,
  filter: (Message) -> Boolean = { true },
): CompletableFuture<List<Message>> {
  val messages = mutableListOf<Message>()

  return iterableHistory.cache(false).forEachAsync {
    messages.add(it)
    messages.size < limit
  }.thenApply {
    val [matching, remaining] = messages.partition(filter)
    purgeMessages(matching).forEach { deletion ->
      deletion.whenComplete { _, failure ->
        if (failure != null) logger.warn("Could not delete messages in {}", name, failure)
      }
    }
    remaining
  }
}
