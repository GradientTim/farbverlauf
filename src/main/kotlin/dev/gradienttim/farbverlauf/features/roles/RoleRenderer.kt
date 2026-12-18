package dev.gradienttim.farbverlauf.features.roles

import dev.gradienttim.farbverlauf.features.projects.Project
import dev.gradienttim.farbverlauf.features.projects.posts.toMarkdown
import dev.minn.jda.ktx.interactions.components.Container
import dev.minn.jda.ktx.interactions.components.InlineContainer
import dev.minn.jda.ktx.interactions.components.Thumbnail
import dev.minn.jda.ktx.interactions.components.primary
import dev.minn.jda.ktx.interactions.components.secondary
import net.dv8tion.jda.api.components.buttons.Button
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.components.selections.SelectOption
import net.dv8tion.jda.api.components.selections.StringSelectMenu
import net.dv8tion.jda.api.components.separator.Separator.Spacing
import net.dv8tion.jda.api.entities.Message
import net.dv8tion.jda.api.utils.FileUpload

const val ROLES_CHOOSE_ID = "roles:choose"
const val ROLES_SELECT_ID = "roles:select"

const val ROLES_PICKER_PREFIX = "roles:picker:"

private const val ACCENT_COLOR = 0x5865F2

// Without buttons, each project with a logo takes up four components.
private const val MAX_DETAILED_PROJECTS = 8

// The container and its header.
private const val PICKER_COMPONENTS = 2

// Discord allows 4000 characters per message, the rest is reserved for the header.
private const val MAX_DETAILS_LENGTH = 3800

/** The public card, which looks the same for everyone. */
fun renderRoleCard(projects: List<FollowableProject>): Container = Container(accentColor = ACCENT_COLOR) {
  val showLinks = fitsLinks(projects)

  text("## Follow projects\nGet access to the channels of a project and a ping when there is news.")
  separator(spacing = Spacing.LARGE)

  when {
    projects.isEmpty() -> {
      text("There are no projects to follow yet.")
      separator(spacing = Spacing.LARGE)
    }

    projects.size <= MAX_DETAILED_PROJECTS -> for (project in projects) {
      projectBlock(project, showLinks)
      separator(spacing = Spacing.LARGE)
    }

    else -> {
      text(projects.joinToString("\n") { "- **${it.project.name}**${archivedSuffix(it.project)}" })
      separator(spacing = Spacing.LARGE)
    }
  }

  actionRow(primary(ROLES_CHOOSE_ID, "Choose projects", disabled = projects.isEmpty()))
}

/** The private list, where each button matches whether the member is in [followed]. */
fun renderRolePicker(projects: List<FollowableProject>, followed: Set<String>, showLogos: Boolean = true): Container =
  Container(accentColor = ACCENT_COLOR) {
    if (projects.isEmpty()) {
      text("## Your projects\nThere are no projects to follow yet.")
    } else if (fitsButtons(projects)) {
      val showLinks = fitsLinks(projects)

      text("## Your projects\nOnly you can see this. Changes apply right away.")
      for (project in projects) {
        separator(spacing = Spacing.LARGE)
        projectBlock(
          if (showLogos) project else project.copy(logo = null),
          showLinks,
          followButton(project.project, project.project.key in followed),
        )
      }
    } else {
      roleMenu(projects, followed)
    }
  }

/** The button contains the action, so clicking an outdated one can't do the opposite of its label. */
private fun followButton(project: Project, following: Boolean): Button =
  if (following) {
    secondary("${ROLES_PICKER_PREFIX}unfollow:${project.key}", "Unfollow")
  } else {
    primary("${ROLES_PICKER_PREFIX}follow:${project.key}", "Follow")
  }

private fun InlineContainer.projectBlock(followable: FollowableProject, showLinks: Boolean, button: Button? = null) {
  val [project, _, logo] = followable
  val content = describeProject(project, showLinks)

  if (logo == null) {
    text(content)
  } else {
    section(accessory = Thumbnail(FileUpload.fromData(logo.readBytes(), logo.name))) { text(content) }
  }
  if (button != null) actionRow(button)
}

private fun InlineContainer.roleMenu(projects: List<FollowableProject>, followed: Set<String>) {
  val names = projects.filter { it.project.key in followed }.joinToString { "**${it.project.name}**" }

  text("## Your projects\n" + if (names.isEmpty()) "You don't follow any projects yet." else "You follow $names.")
  actionRow(
    StringSelectMenu.create(ROLES_SELECT_ID)
      .setPlaceholder("Choose projects")
      .setRequiredRange(0, projects.size)
      .addOptions(
        projects.map { [project, _, _] ->
          SelectOption.of(project.name, project.key)
            .withDescription(menuDescription(project))
            .withDefault(project.key in followed)
        },
      )
      .build(),
  )
  text("-# Select everything you want to follow. Changes apply right away.")
}

/** Counts the text, row, button and separator of each project, plus the section and thumbnail around a logo. */
private fun fitsButtons(projects: List<FollowableProject>) =
  PICKER_COMPONENTS + projects.sumOf { if (it.logo == null) 4 else 6 } <= Message.MAX_COMPONENT_COUNT_IN_COMPONENT_TREE

private fun fitsLinks(projects: List<FollowableProject>) =
  projects.sumOf { describeProject(it.project, showLinks = true).length } <= MAX_DETAILS_LENGTH

private fun describeProject(project: Project, showLinks: Boolean) = listOfNotNull(
  "### ${project.name}${archivedSuffix(project)}",
  project.description.ifEmpty { null },
  project.links.toMarkdown().takeIf { showLinks && it.isNotEmpty() },
).joinToString("\n")

private fun archivedSuffix(project: Project) = if (project.archived) " · archived" else ""

private fun menuDescription(project: Project): String? =
  listOfNotNull("Archived".takeIf { project.archived }, project.description.ifEmpty { null })
    .joinToString(" · ")
    .take(SelectOption.DESCRIPTION_MAX_LENGTH)
    .ifEmpty { null }
