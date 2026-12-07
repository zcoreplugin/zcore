package me.zavdav.zcore.listener

import com.legacyminecraft.poseidon.event.network.ServerReceivePacketEvent
import me.zavdav.zcore.config.ZCoreConfig
import me.zavdav.zcore.player.data
import me.zavdav.zcore.player.inventoryView
import me.zavdav.zcore.player.lastPowerToolUse
import me.zavdav.zcore.player.spawnerType
import me.zavdav.zcore.util.checkIgnoring
import me.zavdav.zcore.util.checkMuted
import me.zavdav.zcore.util.colored
import me.zavdav.zcore.util.displayName
import me.zavdav.zcore.util.formatted
import me.zavdav.zcore.util.local
import me.zavdav.zcore.util.syncTask
import net.minecraft.server.Packet102WindowClick
import org.bukkit.Material
import org.bukkit.block.CreatureSpawner
import org.bukkit.entity.Player
import org.bukkit.event.Event
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.SignChangeEvent
import org.bukkit.event.entity.EntityDamageByEntityEvent
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.entity.EntityTargetEvent
import org.bukkit.event.player.PlayerAnimationEvent
import org.bukkit.event.player.PlayerChatEvent
import org.bukkit.event.player.PlayerCommandPreprocessEvent
import org.bukkit.event.player.PlayerDropItemEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerPickupItemEvent

internal class ActionListener : Listener {

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    fun onPlayerChat(event: PlayerChatEvent) {
        val player = event.player
        if (player.hasPermission("zcore.chat.color"))
            event.message = event.message.colored()

        if (player.checkMuted()) {
            event.isCancelled = true
            return
        }

        event.format = formatted(ZCoreConfig.getString("text.chat-format"),
            "player" to "%1\$s", "message" to "%2\$s")
        event.recipients.removeIf { it.data.checkIgnoring(player) }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onPlayerCommandPreprocess(event: PlayerCommandPreprocessEvent) {
        val message = event.message
        if (!message.startsWith("/")) return
        val expanded = event.player.data.expandAlias(message.substring(1)) ?: return
        event.message = "/$expanded"
    }

    @EventHandler(priority = EventPriority.LOW)
    fun onPlayerInteract(event: PlayerInteractEvent) {
        val player = event.player
        val creature = player.spawnerType ?: return
        val blockState = event.clickedBlock?.state ?: return

        player.spawnerType = null
        if (blockState !is CreatureSpawner) {
            player.sendMessage(local("command.spawner.cancelled"))
            return
        }

        blockState.setCreatureType(creature)
        player.sendMessage(local("command.spawner", creature.displayName))
    }

    @EventHandler(priority = EventPriority.LOW)
    fun onPlayerAnimation(event: PlayerAnimationEvent) {
        val player = event.player
        val item = player.itemInHand
        if (item.type == Material.AIR) return

        val powerTool = player.data.getPowerTool(item.type!!, item.durability) ?: return
        if (powerTool.command.contains("<player>", true))
            return

        val now = System.currentTimeMillis()
        if (now - player.lastPowerToolUse <= 200) return
        player.lastPowerToolUse = now
        player.performCommand(powerTool.command)
    }

    @EventHandler(priority = EventPriority.LOW)
    fun onEntityDamage(event: EntityDamageEvent) {
        val target = event.entity as? Player ?: return
        if (target.data.isInvincible && target.hasPermission("zcore.god")) {
            target.fireTicks = 0
            target.remainingAir = target.maximumAir
            event.isCancelled = true
        }

        if (event !is EntityDamageByEntityEvent) return
        val damager = event.damager as? Player ?: return
        val item = damager.itemInHand
        if (item.type == Material.AIR) return

        val powerTool = damager.data.getPowerTool(item.type!!, item.durability) ?: return
        if (!powerTool.command.contains("<player>", true))
            return

        val now = System.currentTimeMillis()
        if (now - damager.lastPowerToolUse <= 200) return
        damager.lastPowerToolUse = now
        damager.performCommand(powerTool.command.replaceFirst("<player>", target.name, true))
        event.isCancelled = true
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onEntityTarget(event: EntityTargetEvent) {
        val player = (event.target as? Player)?.data ?: return
        if (player.isVanished) event.isCancelled = true
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onPlayerDropItem(event: PlayerDropItemEvent) {
        val player = event.player.data
        if (player.isVanished) event.isCancelled = true
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onPlayerPickupItem(event: PlayerPickupItemEvent) {
        val player = event.player.data
        if (player.isVanished) event.isCancelled = true
    }

    @EventHandler(priority = EventPriority.LOW)
    fun onPacketReceived(event: ServerReceivePacketEvent) {
        val player = event.player
        if (player == null || player.isDead) return
        val packet = event.packet as? Packet102WindowClick ?: return

        val view = player.inventoryView ?: return
        event.isCancelled = true

        syncTask { view.handleClick(packet) }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    fun onSignChange(event: SignChangeEvent) {
        val player = event.player
        if (player.hasPermission("zcore.sign.color")) {
            for (i in event.lines.indices) {
                event.setLine(i, event.getLine(i).colored())
            }
        }
    }

}