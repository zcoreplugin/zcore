package me.zavdav.zcore.command

import com.mojang.brigadier.context.CommandContext
import me.zavdav.zcore.player.OfflinePlayer
import me.zavdav.zcore.player.data
import me.zavdav.zcore.util.PagingList
import me.zavdav.zcore.util.line
import me.zavdav.zcore.util.local
import org.bukkit.ChatColor
import org.bukkit.command.CommandSender

internal val aliasesCommand = command(
    "aliases",
    "Shows a player's command aliases",
    "zcore.aliases"
) {
    runs {
        val source = requirePlayer()
        doAliases(source.data, 1)
    }
    intArgument("page") {
        runs {
            val source = requirePlayer()
            val page: Int by this
            doAliases(source.data, page)
        }
    }
    offlinePlayerArgument("player") {
        requiresPermission("zcore.aliases.other")
        runs {
            val player: OfflinePlayer by this
            doAliases(player, 1)
        }
        intArgument("page") {
            runs {
                val player: OfflinePlayer by this
                val page: Int by this
                doAliases(player, page)
            }
        }
    }
}

private fun CommandContext<CommandSender>.doAliases(target: OfflinePlayer, page: Int) {
    val list = PagingList(target.sortedAliases, 10)
    if (list.isEmpty())
        throw TranslatableException("command.aliases.none", target.name)

    val index = page.coerceIn(1..list.pages()) - 1
    source.sendMessage(local("command.aliases", target.name, index + 1, list.pages()))
    source.sendMessage(line(ChatColor.GRAY))
    list.page(index).forEachIndexed { i, alias ->
        source.sendMessage(local("command.aliases.line", index * list.pageSize + i + 1, alias.alias, alias.command))
    }
}
