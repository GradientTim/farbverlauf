package dev.gradienttim.farbverlauf.features.projects.posts

import dev.gradienttim.farbverlauf.features.projects.ProjectChannel
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.time.Instant

/** The [messageId] is set once the post is published, so saving it again edits that message. */
@Serializable
data class PostDraft(
  val projectKey: String,
  val type: PostType,
  val channel: ProjectChannel,
  val title: String = "",
  val summary: String = "",
  val description: String = "",
  val links: List<PostLink> = emptyList(),
  val ping: Boolean = true,
  val messageId: Long? = null,
  @Transient
  val createdAt: Instant = Instant.now(),
)
