package dev.gradienttim.farbverlauf.features.projects.posts

/** Platforms whose buttons show the server emoji named [emojiName], if it exists. */
enum class LinkPlatform(
  val label: String,
  val host: String,
  val emojiName: String,
) {
  GITHUB("GitHub", "github.com", "github"),
  MODRINTH("Modrinth", "modrinth.com", "modrinth"),
  HANGAR("Hangar", "hangar.papermc.io", "hangar"),
  CURSEFORGE("CurseForge", "curseforge.com", "curseforge"),
  ;

  companion object {
    fun find(host: String) = entries.find { host.equals(it.host, true) || host.endsWith(".${it.host}", true) }
  }
}
