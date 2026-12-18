package dev.gradienttim.farbverlauf.features.rules

import dev.gradienttim.farbverlauf.utilities.writeTextAtomically
import kotlinx.serialization.json.Json
import java.io.File

class RulesStorage(
  private val file: File = File("data/rules.json"),
) {
  private val json = Json {
    prettyPrint = true
    encodeDefaults = true
  }

  @Volatile
  var state: RulesState = if (file.exists()) json.decodeFromString(file.readText()) else RulesState()
    private set

  @Synchronized
  fun update(change: (RulesState) -> RulesState) {
    val updated = change(state)
    file.writeTextAtomically(json.encodeToString(updated))
    state = updated
  }
}
