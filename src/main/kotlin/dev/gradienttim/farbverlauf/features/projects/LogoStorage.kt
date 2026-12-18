package dev.gradienttim.farbverlauf.features.projects

import java.io.File

/** Keeps logos as local files because Discord's URLs for uploads expire. */
class LogoStorage(
  private val directory: File = File("data/logos"),
) {
  fun find(project: Project): File? = project.logo?.let { File(directory, it) }?.takeIf { it.isFile }

  /** Returns the file name to store in the project. */
  fun save(project: Project, extension: String, data: ByteArray): String {
    directory.mkdirs()
    val fileName = "${project.key}.$extension"
    File(directory, fileName).writeBytes(data)
    return fileName
  }

  fun delete(project: Project) {
    find(project)?.delete()
  }

  companion object {
    val EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif")
  }
}
