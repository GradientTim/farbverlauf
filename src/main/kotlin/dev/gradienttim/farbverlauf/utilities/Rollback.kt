package dev.gradienttim.farbverlauf.utilities

import dev.minn.jda.ktx.coroutines.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.dv8tion.jda.api.requests.RestAction
import org.slf4j.LoggerFactory

/** Collects the steps that undo what was already created in Discord. */
class Rollback {
  private val logger = LoggerFactory.getLogger(this::class.java)
  private val steps = mutableListOf<() -> RestAction<*>>()

  fun undo(step: () -> RestAction<*>) {
    steps += step
  }

  /** Runs all steps, newest first. A failing step doesn't stop the others. */
  suspend fun run() {
    for (step in steps.asReversed()) {
      try {
        step().await()
      } catch (exception: CancellationException) {
        throw exception
      } catch (exception: Exception) {
        logger.warn("Could not roll back a step", exception)
      }
    }
  }
}

/** Rolls back every step registered in [block] if it fails. */
suspend fun <T> withRollback(block: suspend Rollback.() -> T): T {
  val rollback = Rollback()

  try {
    return rollback.block()
  } catch (exception: Exception) {
    withContext(NonCancellable) { rollback.run() }
    throw exception
  }
}
