package dev.gradienttim.farbverlauf.features.projects

import dev.gradienttim.farbverlauf.utilities.writeTextAtomically
import kotlinx.serialization.json.Json
import java.io.File

class ProjectStorage(
  private val file: File = File("data/projects.json"),
) {
  private val json = Json {
    prettyPrint = true
    encodeDefaults = true
  }

  @Volatile
  private var projects: Map<String, Project> =
    if (file.exists()) json.decodeFromString(file.readText()) else emptyMap()

  fun all() = projects.values
  fun find(key: String) = projects[key]

  @Synchronized
  fun save(project: Project) = write(projects + (project.key to project))

  @Synchronized
  fun delete(key: String) = write(projects - key)

  private fun write(updated: Map<String, Project>) {
    file.writeTextAtomically(json.encodeToString(updated))
    projects = updated
  }
}
