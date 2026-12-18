package dev.gradienttim.farbverlauf.features.projects

import dev.gradienttim.farbverlauf.features.projects.posts.toMarkdown
import dev.minn.jda.ktx.interactions.components.Container
import dev.minn.jda.ktx.interactions.components.Thumbnail
import dev.minn.jda.ktx.interactions.components.danger
import dev.minn.jda.ktx.interactions.components.secondary
import dev.minn.jda.ktx.interactions.components.success
import net.dv8tion.jda.api.components.container.Container
import net.dv8tion.jda.api.components.selections.SelectOption
import net.dv8tion.jda.api.components.selections.StringSelectMenu
import net.dv8tion.jda.api.components.separator.Separator.Spacing
import net.dv8tion.jda.api.utils.FileUpload
import java.io.File

private const val ACTIVE_COLOR = 0x57F287
private const val ARCHIVED_COLOR = 0xFFB300
private const val HIDDEN_COLOR = 0x80848E
private const val DANGER_COLOR = 0xED4245

private fun panelId(action: String, project: Project) = "$PROJECT_PANEL_PREFIX$action:${project.key}"

fun renderProjectPanel(
  project: Project,
  logo: File?,
  notice: String? = null,
  busy: Boolean = false,
): Container {
  val color = when {
    project.archived -> ARCHIVED_COLOR
    project.visible -> ACTIVE_COLOR
    else -> HIDDEN_COLOR
  }

  return Container(accentColor = color) {
    val role = "<@&${project.projectRoleId}>"
    val header = listOfNotNull(
      "-# Project · `${project.key}`",
      "## ${project.name}",
      project.description.ifEmpty { "*No description yet*" },
      project.links.toMarkdown().ifEmpty { null },
    ).joinToString("\n")

    if (logo == null) {
      text(header)
    } else {
      section(accessory = Thumbnail(FileUpload.fromData(logo.readBytes(), logo.name))) { text(header) }
    }
    actionRow(
      secondary(panelId("rename", project), "Rename", disabled = busy),
      secondary(panelId("description", project), "Description", disabled = busy),
      secondary(panelId("links", project), "Links", disabled = busy),
      secondary(panelId("logo", project), if (project.logo == null) "Add logo" else "Change logo", disabled = busy),
      secondary(panelId("logo-remove", project), "Remove logo", disabled = busy || project.logo == null),
    )
    separator(spacing = Spacing.LARGE)

    val visibility = if (project.visible) {
      secondary(panelId("hide", project), "Hide", disabled = busy)
    } else {
      success(panelId("show", project), "Show", disabled = busy)
    }
    section(accessory = visibility) {
      text(
        if (project.visible) "### 👁️ Visible\n$role can see the channels" else "### 🙈 Hidden\n$role can't see the channels",
      )
    }

    val status = if (project.archived) {
      success(panelId("unarchive", project), "Unarchive", disabled = busy)
    } else {
      secondary(panelId("archive", project), "Archive", disabled = busy)
    }
    section(accessory = status) {
      text(if (project.archived) "### ⚠️ Archived\n$role can only read" else "### 🟢 Active\n$role can write")
    }
    separator(spacing = Spacing.LARGE)

    val channels = project.channels.toSortedMap().values.joinToString(" ") { "<#$it>" }
    text("### 💬 Channels\n$channels\n-# Select the optional channels this project should have.")
    actionRow(
      StringSelectMenu.create(panelId("channels", project))
        .setPlaceholder("No optional channels")
        .setRequiredRange(0, ProjectChannel.optional.size)
        .addOptions(
          ProjectChannel.optional.map {
            SelectOption.of(it.channelName, it.channelName).withDefault(it in project.channels)
          },
        )
        .setDisabled(busy)
        .build(),
    )
    separator(spacing = Spacing.LARGE)

    actionRow(
      listOfNotNull(
        secondary(panelId("github", project), "GitHub webhook", disabled = busy).takeIf { ProjectChannel.GITHUB in project.channels },
        danger(panelId("delete", project), "Delete project", disabled = busy),
      ),
    )
    if (notice != null) text(notice)
  }
}

fun renderDeleteConfirmation(project: Project, channelCount: Int): Container = Container(accentColor = DANGER_COLOR) {
  text(
    "## Delete ${project.name}?\nThis deletes **$channelCount channels** with all their messages and both roles. " +
      "It can't be undone.",
  )
  actionRow(
    danger(panelId("delete-confirm", project), "Delete project"),
    secondary(panelId("back", project), "Back"),
  )
}

/** The locked menu also tells the confirm button which [channels] to delete. */
fun renderChannelConfirmation(project: Project, channels: List<ProjectChannel>): Container =
  Container(accentColor = DANGER_COLOR) {
    text("## Delete these channels?\nAll their posts in **${project.name}** are deleted too. It can't be undone.")
    if (ProjectChannel.GITHUB in channels) {
      text("The webhook in `${ProjectChannel.GITHUB.channelName}` is deleted too. Remember to remove it from your repository on GitHub.")
    }
    actionRow(
      StringSelectMenu.create(panelId("channels-locked", project))
        .setRequiredRange(channels.size, channels.size)
        .addOptions(channels.map { SelectOption.of(it.channelName, it.channelName).withDefault(true) })
        .setDisabled(true)
        .build(),
    )
    actionRow(
      danger(panelId("channels-confirm", project), if (channels.size == 1) "Delete channel" else "Delete channels"),
      secondary(panelId("back", project), "Back"),
    )
  }
