package dev.gradienttim.farbverlauf.events

import dev.gradienttim.farbverlauf.constants.RoleConstants
import net.dv8tion.jda.api.events.guild.member.GuildMemberJoinEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter

class MemberEvents : ListenerAdapter() {
  override fun onGuildMemberJoin(event: GuildMemberJoinEvent) {
    val memberRole = event.guild.getRoleById(RoleConstants.MEMBER_ID) ?: return
    event.guild.addRoleToMember(event.member, memberRole).queue()
  }
}
