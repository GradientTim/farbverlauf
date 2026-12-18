package dev.gradienttim.farbverlauf.features.projects.posts

import dev.gradienttim.farbverlauf.features.projects.Project
import dev.minn.jda.ktx.interactions.components.Container
import dev.minn.jda.ktx.interactions.components.Thumbnail
import dev.minn.jda.ktx.interactions.components.link
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.components.separator.Separator.Spacing
import net.dv8tion.jda.api.entities.emoji.Emoji
import net.dv8tion.jda.api.utils.FileUpload
import java.io.File

fun renderPost(project: Project, draft: PostDraft, logo: File?, emojis: Map<LinkPlatform, Emoji>): Container {
  val text = PostText.parse(draft.description)
  val sections = buildList {
    if (text.intro.isNotEmpty()) add(text.intro)
    for ([group, items] in text.changes) {
      add("### ${group.heading}\n" + items.joinToString("\n") { "- $it" })
    }
    if (text.outro.isNotEmpty()) add(text.outro)
  }

  return Container(accentColor = draft.type.color) {
    val subtitle = "-# ${project.name} · ${draft.type.label}"
    if (logo == null) {
      text("$subtitle\n## ${draft.title}")
      if (draft.summary.isNotEmpty()) text(draft.summary)
    } else {
      section(accessory = Thumbnail(FileUpload.fromData(logo.readBytes(), logo.name))) {
        text("$subtitle\n# ${draft.title}")
        if (draft.summary.isNotEmpty()) text(draft.summary)
      }
    }
    if (sections.isNotEmpty()) separator(spacing = Spacing.LARGE)

    sections.forEachIndexed { index, section ->
      if (index > 0) separator(isDivider = false)
      text(section)
    }

    val mention = "<@&${project.projectRoleId}>"
    val links = draft.links.filter { it.problem == null }.take(PostLink.MAX_LINKS)
    val mainLink = links.firstOrNull { it.label == null }
    val buttons = links.map { link ->
      val label = if (link === mainLink) draft.type.linkLabel else link.displayLabel
      link(link.url, label, link.platform?.let(emojis::get))
    }

    if (draft.ping || buttons.isNotEmpty()) separator(spacing = Spacing.LARGE)
    if (draft.ping && buttons.size == 1) {
      section(accessory = buttons.single()) { text(mention) }
    } else {
      if (draft.ping) text(mention)
      if (buttons.isNotEmpty()) actionRow(buttons)
    }
  }
}
