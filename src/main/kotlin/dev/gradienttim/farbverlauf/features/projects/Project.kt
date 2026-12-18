package dev.gradienttim.farbverlauf.features.projects

import dev.gradienttim.farbverlauf.features.projects.posts.PostLink
import kotlinx.serialization.Serializable

const val MAX_PROJECT_NAME_LENGTH = 80

@Serializable
data class Project(
  val key: String,
  val name: String,
  val description: String = "",
  val categoryId: Long,
  val projectRoleId: Long,
  val maintainerRoleId: Long,
  val channels: Map<ProjectChannel, Long> = emptyMap(),
  val visible: Boolean = true,
  val archived: Boolean = false,
  val logo: String? = null,
  val links: List<PostLink> = emptyList(),
)
