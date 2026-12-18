package dev.gradienttim.farbverlauf.features.projects.posts

import dev.gradienttim.farbverlauf.utilities.writeTextAtomically
import kotlinx.serialization.json.Json
import java.io.File

/** Remembers the content of published posts by their message ID, so they can be edited later. */
class PostStorage(
  private val file: File = File("data/posts.json"),
) {
  private val json = Json {
    prettyPrint = true
    encodeDefaults = true
  }

  @Volatile
  private var posts: Map<Long, PostDraft> =
    if (file.exists()) json.decodeFromString(file.readText()) else emptyMap()

  fun find(messageId: Long) = posts[messageId]

  @Synchronized
  fun save(messageId: Long, post: PostDraft) {
    val updated = posts + (messageId to post)
    file.writeTextAtomically(json.encodeToString(updated))
    posts = updated
  }
}
