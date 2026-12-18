package dev.gradienttim.farbverlauf.features.forums

import dev.gradienttim.farbverlauf.Farbverlauf
import dev.gradienttim.farbverlauf.features.projects.Project
import dev.gradienttim.farbverlauf.features.projects.ProjectChannel
import dev.gradienttim.farbverlauf.features.projects.ProjectException
import dev.minn.jda.ktx.coroutines.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.dv8tion.jda.api.entities.channel.concrete.ForumChannel
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel

/** Sets up the project forums and tracks the status of their posts with tags. */
class ForumManager(
  private val farbverlauf: Farbverlauf,
) {
  private val mutex = Mutex()

  /** Completes forums that were created without tags, guidelines or a default reaction. */
  fun prepareForums() {
    for (project in farbverlauf.projects.all()) {
      for ([channel, id] in project.channels) {
        val kind = ForumKind.find(channel) ?: continue
        val forum = farbverlauf.guild.getForumChannelById(id) ?: continue
        farbverlauf.scope.launch { completeSetup(forum, kind, channel) }
      }
    }
  }

  fun findProject(thread: ThreadChannel, kind: ForumKind): Project? = farbverlauf.projects.all()
    .find { findChannel(it, thread)?.let(ForumKind::find) == kind }

  private fun findChannel(project: Project, thread: ThreadChannel) =
    project.channels.entries.find { it.value == thread.parentChannel.idLong }?.key

  fun handleNewThread(thread: ThreadChannel) {
    val kind = ForumKind.entries.find { findProject(thread, it) != null } ?: return
    if (thread.appliedTags.any { kind.findStatus(it.name) != null }) return
    farbverlauf.scope.launch { applyStatus(thread, kind, kind.statuses.first()) }
  }

  /** Replaces the status tag and keeps all other tags. This also reopens an archived thread. */
  suspend fun applyStatus(thread: ThreadChannel, kind: ForumKind, status: ForumStatus) {
    val forum = thread.parentChannel.asForumChannel()
    val tag = forum.availableTags.find { kind.findStatus(it.name) == status }
    if (tag == null) {
      findProject(thread, kind)?.let { findChannel(it, thread) }?.let { completeSetup(forum, kind, it) }
      throw ProjectException("The status tags were missing and have just been added. Please try again.")
    }

    val others = thread.appliedTags.filter { kind.findStatus(it.name) == null }
    if (thread.isArchived) thread.manager.setArchived(false).await()
    thread.manager.setAppliedTags(others.take(ForumChannel.MAX_POST_TAGS - 1) + tag).await()
  }

  /** Only fills in what is missing, so changes made by hand are kept. */
  private suspend fun completeSetup(forum: ForumChannel, kind: ForumKind, channel: ProjectChannel) = mutex.withLock {
    val existing = forum.availableTags
    val missing = kind.statuses.filter { status -> existing.none { kind.findStatus(it.name) == status } }
    val needsGuidelines = forum.topic.isNullOrEmpty()
    val needsReaction = forum.defaultReaction == null
    if (missing.isEmpty() && !needsGuidelines && !needsReaction) return@withLock

    val manager = forum.manager
    if (missing.isNotEmpty()) manager.setAvailableTags(existing + missing.map { it.createTag() })
    if (needsGuidelines) manager.setTopic(kind.channels.getValue(channel))
    if (needsReaction) manager.setDefaultReaction(forumReaction)
    manager.await()
  }
}
