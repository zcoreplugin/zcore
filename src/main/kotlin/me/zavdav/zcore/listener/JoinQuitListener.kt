package me.zavdav.zcore.listener

import me.zavdav.zcore.ZCore
import me.zavdav.zcore.config.ZCoreConfig
import me.zavdav.zcore.data.IpAddresses
import me.zavdav.zcore.economy.PersonalAccount
import me.zavdav.zcore.player.OfflinePlayer
import me.zavdav.zcore.player.data
import me.zavdav.zcore.player.isAfk
import me.zavdav.zcore.player.zcoreDisplayName
import me.zavdav.zcore.punishment.BanList
import me.zavdav.zcore.punishment.IpBanList
import me.zavdav.zcore.util.formatted
import me.zavdav.zcore.util.local
import me.zavdav.zcore.util.updateVanishStates
import org.bukkit.Bukkit
import org.bukkit.event.Event
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerKickEvent
import org.bukkit.event.player.PlayerLoginEvent
import org.bukkit.event.player.PlayerLoginEvent.Result
import org.bukkit.event.player.PlayerQuitEvent
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.net.Inet4Address

internal class JoinQuitListener : Listener {

    @EventHandler(priority = EventPriority.LOWEST)
    fun onPlayerLogin(event: PlayerLoginEvent) {
        if (!ZCoreConfig.getBoolean("modules.punishments.enabled")) return

        val address = event.address as Inet4Address
        val ban = IpBanList.getActiveBan(address) ?:
            ZCore.getOfflinePlayer(event.player.uniqueId)?.let { BanList.getActiveBan(it) }
        if (ban == null) return

        val duration = ban.expiration?.let { it - System.currentTimeMillis() }
        if (duration != null) {
            event.disallow(Result.KICK_BANNED,
                local("command.ban.temporary.notify", ZCore.formatDuration(duration), ban.reason))
        } else {
            event.disallow(Result.KICK_BANNED,
                local("command.ban.permanent.notify", ban.reason))
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onPlayerJoin(event: PlayerJoinEvent) {
        var player = ZCore.getOfflinePlayer(event.player.uniqueId)
        val now = System.currentTimeMillis()

        if (player == null) {
            player = OfflinePlayer.new(event.player.uniqueId) {
                this.name = event.player.name
                this.firstJoin = now
                this.lastJoin = now
                this.lastActivity = now
            }
            PersonalAccount.new { this.owner = player }
            Bukkit.broadcastMessage(formatted(
                ZCoreConfig.getString("text.new-player-announcement"),
                "player" to event.player.name
            ))
        }

        player.name = event.player.name
        player.lastJoin = now
        player.lastActivity = now

        if (ZCoreConfig.getBoolean("modules.ip-logging.enabled")) {
            val ipAddress = event.player.address.address as Inet4Address
            val entryExists = !IpAddresses.selectAll().where {
                (IpAddresses.player eq player.id) and (IpAddresses.ipAddress eq ipAddress)
            }.empty()

            if (!entryExists) {
                IpAddresses.insert {
                    it[IpAddresses.player] = player.id
                    it[IpAddresses.ipAddress] = ipAddress
                }
            }
        }

        updateVanishStates()

        ZCoreConfig.getStringList("text.message-of-the-day").forEach {
            event.player.sendMessage(formatted(
                it,
                "name" to event.player.name,
                "displayname" to event.player.zcoreDisplayName,
                "playercount" to Bukkit.getOnlinePlayers().size,
                "maxplayers" to Bukkit.getMaxPlayers()
            ))
        }

        if (!player.mail.empty()) {
            event.player.sendMessage(local("command.mail.pending"))
        }

        event.joinMessage = formatted(ZCoreConfig.getString("text.join-message"),
            "player" to event.player.name)
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onPlayerQuit(event: PlayerQuitEvent) {
        val player = event.player
        player.data._playtime = player.data.playtime
        player.isAfk = false

        event.quitMessage = formatted(ZCoreConfig.getString("text.quit-message"),
            "player" to event.player.name)
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onPlayerKick(event: PlayerKickEvent) {
        val player = event.player
        if (player.data.isBanned) {
            event.leaveMessage = formatted(ZCoreConfig.getString("text.ban-message"),
                "player" to event.player.name)
        } else {
            event.leaveMessage = formatted(ZCoreConfig.getString("text.kick-message"),
                "player" to event.player.name)
        }
    }

}