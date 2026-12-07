package me.zavdav.zcore.command

import com.mojang.brigadier.context.CommandContext
import me.zavdav.zcore.command.event.AliasDeleteEvent
import me.zavdav.zcore.player.OfflinePlayer
import me.zavdav.zcore.player.data
import me.zavdav.zcore.util.local
import org.bukkit.command.CommandSender

internal val delaliasCommand = command(
    "delalias",
    "Deletes a player's command alias",
    "zcore.delalias"
) {
    intArgument("index") {
        runs {
            val source = requirePlayer()
            val index: Int by this
            doDelAlias(source.data, index)
        }
    }
    offlinePlayerArgument("player") {
        requiresPermission("zcore.delalias.other")
        intArgument("index") {
            runs {
                val player: OfflinePlayer by this
                val index: Int by this
                doDelAlias(player, index)
            }
        }
    }
}

private fun CommandContext<CommandSender>.doDelAlias(target: OfflinePlayer, index: Int) {
    val alias = target.sortedAliases.getOrNull(index - 1)
        ?: throw TranslatableException("command.delalias.unknown", target.name, index)
    if (!AliasDeleteEvent(source, target, alias).call()) return

    val pattern = alias.alias
    alias.delete()
    source.sendMessage(local("command.delalias", target.name, pattern))
}
