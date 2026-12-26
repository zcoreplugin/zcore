package me.zavdav.zcore.command

import com.mojang.brigadier.context.CommandContext
import me.zavdav.zcore.inventory.InventoryView
import me.zavdav.zcore.player.OfflinePlayer
import org.bukkit.command.CommandSender

internal val invseeCommand = command(
    "invsee",
    "Views a player's inventory",
    "zcore.invsee"
) {
    offlinePlayerArgument("player") {
        runs {
            val player: OfflinePlayer by this
            doInvSee(player)
        }
    }
}

private fun CommandContext<CommandSender>.doInvSee(target: OfflinePlayer) {
    val source = requirePlayer()
    val view = InventoryView(source, target)
    try {
        view.load()
    } catch (_: IllegalStateException) {
        throw TranslatableException("command.invsee.noData", target.name)
    }
    view.open()
}