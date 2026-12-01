package me.zavdav.zcore.listener

import com.legacyminecraft.poseidon.event.profile.PlayerProfileIdChangedEvent
import com.legacyminecraft.poseidon.event.profile.PlayerProfileNameChangedEvent
import me.zavdav.zcore.ZCore
import me.zavdav.zcore.data.OfflinePlayers
import me.zavdav.zcore.util.syncDelayedTask
import org.bukkit.Bukkit
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.dao.entityCache
import org.jetbrains.exposed.v1.dao.flushCache
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.exceptions.ExposedSQLException
import org.jetbrains.exposed.v1.jdbc.update
import java.sql.Connection
import java.util.logging.Level

internal class ProfileMigrationListener : Listener {

    private var summaryScheduled = false
    private var renamed = 0
    private var rekeyed = 0
    private var skipped = 0
    private var failed = 0

    @EventHandler(priority = EventPriority.MONITOR)
    fun onProfileNameChanged(event: PlayerProfileNameChangedEvent) {
        val newName = event.newName ?: return
        val player = ZCore.getOfflinePlayer(event.profile.uniqueId) ?: return
        if (player.name == newName) return

        player.name = newName
        renamed++
        scheduleSummary()
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onProfileIdChanged(event: PlayerProfileIdChangedEvent) {
        val oldId = event.oldId
        val newId = event.newId
        if (oldId == newId || ZCore.getOfflinePlayer(oldId) == null) return

        if (ZCore.getOfflinePlayer(newId) != null) {
            Bukkit.getLogger().warning("[ZCore] Not migrating player data of ${event.profile.name} " +
                "from $oldId to $newId: player data already exists for the new UUID")
            skipped++
            scheduleSummary()
            return
        }

        val transaction = TransactionManager.current()
        val connection = transaction.connection
        val isolation = connection.transactionIsolation
        try {
            transaction.flushCache()
            connection.transactionIsolation = Connection.TRANSACTION_READ_COMMITTED
            OfflinePlayers.update({ OfflinePlayers.id eq oldId }) {
                it[OfflinePlayers.id] = newId
            }
            rekeyed++
        } catch (e: ExposedSQLException) {
            Bukkit.getLogger().log(Level.SEVERE, "[ZCore] Failed to migrate player data of " +
                "${event.profile.name} from $oldId to $newId", e)
            failed++
        } finally {
            connection.transactionIsolation = isolation
            transaction.entityCache.clear()
        }
        scheduleSummary()
    }

    private fun scheduleSummary() {
        if (summaryScheduled) return
        summaryScheduled = true
        syncDelayedTask(1) {
            summaryScheduled = false
            Bukkit.getLogger().info("[ZCore] Profile migration: $renamed renamed, " +
                "$rekeyed re-keyed, $skipped skipped, $failed failed")
            renamed = 0
            rekeyed = 0
            skipped = 0
            failed = 0
        }
    }
}
