package dev.gradienttim.farbverlauf.utilities

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Replaces the file in one step, which keeps the old version intact if the bot dies mid-write. */
fun File.writeTextAtomically(text: String) {
  val target = absoluteFile
  target.parentFile.mkdirs()

  val temporary = File(target.parentFile, "${target.name}.tmp")
  temporary.writeText(text)
  Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}
