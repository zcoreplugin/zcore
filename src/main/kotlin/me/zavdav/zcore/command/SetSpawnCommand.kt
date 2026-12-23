package me.zavdav.zcore.command

import com.mojang.brigadier.context.CommandContext
import me.zavdav.zcore.util.local
import me.zavdav.zcore.util.normalizedDirection
import org.bukkit.command.CommandSender

internal val setspawnCommand = command(
    "setspawn",
    "Sets the spawn point",
    "zcore.setspawn"
) {
    runs {
        doSetSpawn()
    }
}

private fun CommandContext<CommandSender>.doSetSpawn() {
    val source = requirePlayer()
    val location = source.location
    val yaw = location.normalizedDirection().yaw

    location.world.setSpawnLocation(location.blockX, location.blockY, location.blockZ, yaw)
    source.sendMessage(local("command.setspawn", location.world.name, location.blockX, location.blockY, location.blockZ))
}