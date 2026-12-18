package dev.gradienttim.farbverlauf.features.projects.posts

enum class PostType(
  val key: String,
  val label: String,
  val color: Int,
  val linkLabel: String,
  val titleExample: String,
) {
  RELEASE("release", "Release", 0x57F287, "View release", "0.5.0"),
  PRE_RELEASE("pre-release", "Pre-release", 0x9B59B6, "View release", "0.6.0-beta.1"),
  HOTFIX("hotfix", "Hotfix", 0xE67E22, "View release", "0.5.1"),
  BREAKING("breaking", "Breaking change", 0xED4245, "Read more", "Config format changes in 0.6.0"),
  ANNOUNCEMENT("announcement", "Announcement", 0x5865F2, "Read more", "We are looking for translators"),
  ;

  companion object {
    fun find(key: String) = entries.find { it.key == key }
  }
}
