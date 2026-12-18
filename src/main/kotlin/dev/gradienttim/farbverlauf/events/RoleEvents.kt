package dev.gradienttim.farbverlauf.events

import dev.gradienttim.farbverlauf.Farbverlauf
import net.dv8tion.jda.api.events.role.RoleDeleteEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter

class RoleEvents(
  val farbverlauf: Farbverlauf,
) : ListenerAdapter() {
  override fun onRoleDelete(event: RoleDeleteEvent) {
    if (farbverlauf.projects.all().any { it.projectRoleId == event.role.idLong }) {
      farbverlauf.roles.refreshCard()
    }
  }
}
