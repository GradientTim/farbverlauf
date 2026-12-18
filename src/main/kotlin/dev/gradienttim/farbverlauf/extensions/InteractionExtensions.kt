package dev.gradienttim.farbverlauf.extensions

import dev.gradienttim.farbverlauf.Farbverlauf
import dev.gradienttim.farbverlauf.features.projects.ProjectException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Runs [block] in the background and passes a readable message to [showError] if it fails. */
fun Farbverlauf.launchInteraction(showError: suspend (String) -> Unit, block: suspend () -> Unit) {
  scope.launch {
    try {
      block()
    } catch (exception: CancellationException) {
      throw exception
    } catch (exception: ProjectException) {
      showError(exception.message.orEmpty())
    } catch (exception: Exception) {
      logger.error("An interaction failed", exception)
      showError("Something went wrong: ${exception.message?.take(500)}")
    }
  }
}
