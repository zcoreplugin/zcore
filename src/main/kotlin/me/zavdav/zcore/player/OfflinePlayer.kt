package me.zavdav.zcore.player

import me.zavdav.zcore.ZCore
import me.zavdav.zcore.data.Aliases
import me.zavdav.zcore.data.BankAccounts
import me.zavdav.zcore.data.Homes
import me.zavdav.zcore.data.Ignores
import me.zavdav.zcore.data.IpAddresses
import me.zavdav.zcore.data.Mails
import me.zavdav.zcore.data.OfflinePlayers
import me.zavdav.zcore.data.PersonalAccounts
import me.zavdav.zcore.data.PowerTools
import me.zavdav.zcore.economy.BankAccount
import me.zavdav.zcore.economy.PersonalAccount
import me.zavdav.zcore.location.Home
import me.zavdav.zcore.punishment.BanList
import me.zavdav.zcore.punishment.MuteList
import me.zavdav.zcore.util.updateVanishStates
import org.bukkit.Material
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.lowerCase
import org.jetbrains.exposed.v1.dao.java.UUIDEntity
import org.jetbrains.exposed.v1.dao.java.UUIDEntityClass
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import java.math.BigDecimal
import java.net.Inet4Address
import java.util.UUID

/** Represents an offline player that has played before. */
class OfflinePlayer internal constructor(id: EntityID<UUID>) : UUIDEntity(id) {

    companion object : UUIDEntityClass<OfflinePlayer>(OfflinePlayers)

    /** This player's UUID. */
    val uuid: UUID get() = id.value

    /** This player's username. */
    var name: String by OfflinePlayers.name
        internal set

    /** This player's nickname. Can be `null` if this player has no nickname. */
    var nickname: String? by OfflinePlayers.nickname

    /** The timestamp of this player's first join. */
    var firstJoin: Long by OfflinePlayers.firstJoin
        internal set

    /** The timestamp of this player's last join. */
    var lastJoin: Long by OfflinePlayers.lastJoin
        internal set

    /** The timestamp of this player's last activity. */
    var lastActivity: Long by OfflinePlayers.lastActivity
        internal set

    /** This player's account where their balance is stored. */
    val account by PersonalAccount backReferencedOn PersonalAccounts.owner

    /** The bank accounts that this player owns. */
    val bankAccounts by BankAccount referrersOn BankAccounts.owner

    /** This player's homes. */
    val homes by Home referrersOn Homes.player

    /** This player's mail. */
    val mail by Mail referrersOn Mails.recipient

    /** The players that this player is ignoring. */
    val ignoredPlayers by OfflinePlayer.via(Ignores.player, Ignores.target)

    /** This player's power tools. */
    val powerTools by PowerTool referrersOn PowerTools.player

    /** This player's command aliases. */
    val aliases by Alias referrersOn Aliases.player

    /** This player's command aliases, ordered by creation time. */
    val sortedAliases: List<Alias>
        get() = aliases.sortedBy { it.timeCreated }

    /** Determines if this player is invincible. */
    var isInvincible: Boolean by OfflinePlayers.isInvincible

    private var _isVanished: Boolean by OfflinePlayers.isVanished

    /** Determines if this player is vanished. */
    var isVanished: Boolean
        get() = _isVanished
        set(value) {
            _isVanished = value
            updateVanishStates()
        }

    /** Determines if this player sees messages sent by others through /msg or /mail. */
    var isSocialSpy: Boolean by OfflinePlayers.isSocialSpy

    internal var _playtime: Long by OfflinePlayers.playtime

    /** This player's playtime in milliseconds. */
    val playtime: Long
        get() =
            if (isOnline)
                _playtime + System.currentTimeMillis() - lastJoin
            else
                _playtime

    /** The amount of blocks this player has placed. */
    var blocksPlaced: Long by OfflinePlayers.blocksPlaced
        internal set

    /** The amount of blocks this player has broken. */
    var blocksBroken: Long by OfflinePlayers.blocksBroken
        internal set

    /** The amount of blocks this player has traveled. */
    var blocksTraveled: BigDecimal by OfflinePlayers.blocksTraveled
        internal set

    /** The amount of damage this player has dealt to entities. */
    var damageDealt: Long by OfflinePlayers.damageDealt
        internal set

    /** The amount of damage this player has taken. */
    var damageTaken: Long by OfflinePlayers.damageTaken
        internal set

    /** The amount of times this player has killed other players. */
    var playersKilled: Long by OfflinePlayers.playersKilled
        internal set

    /** The amount of mobs this player has killed. */
    var mobsKilled: Long by OfflinePlayers.mobsKilled
        internal set

    /** The amount of times this player has perished. */
    var deaths: Long by OfflinePlayers.deaths
        internal set

    /** @return `true` if this player is online */
    val isOnline: Boolean get() = ZCore.getPlayer(uuid) != null

    /** @return `true` if this player is banned */
    val isBanned: Boolean get() = BanList.getActiveBan(this) != null

    /** @return `true` if this player is muted */
    val isMuted: Boolean get() = MuteList.getActiveMute(this) != null

    /** All previous IP addresses of this player. */
    val ipAddresses: List<Inet4Address>
        get() = IpAddresses.select(IpAddresses.ipAddress)
            .where { IpAddresses.player eq this@OfflinePlayer.id }
            .map { it[IpAddresses.ipAddress] }

    /** All alternate accounts of this player. */
    val altAccounts: List<OfflinePlayer>
        get() {
            val ipAddresses = this.ipAddresses
            return IpAddresses.select(IpAddresses.player)
                .where { IpAddresses.ipAddress inList ipAddresses }.withDistinct()
                .map { it[IpAddresses.player] }
                .map { get(it) }
                .minus(this)
        }

    /** Gets the location of a home by its [name], or `null` if no home with this name exists. */
    fun getHome(name: String): Home? =
        Home.find {
            (Homes.player eq id) and (Homes.name.lowerCase() eq name.lowercase())
        }.firstOrNull()

    /**
     * Sets a new home with a [name] and a [location].
     * Returns `null` on success, or the home with this name if it already exists.
     */
    fun setHome(name: String, location: org.bukkit.Location): Home? {
        val home = getHome(name)
        if (home == null) {
            Home.new {
                this.player = this@OfflinePlayer
                this.name = name
                this.world = location.world.name
                this.x = location.x
                this.y = location.y
                this.z = location.z
                this.pitch = location.pitch
                this.yaw = location.yaw
            }
        }
        return home
    }

    /**
     * Moves a home to a new location.
     *
     * @param name the home name
     * @param location the new location
     * @return the home if it was moved, `null` if no home with this name was found
     */
    fun moveHome(name: String, location: org.bukkit.Location): Home? {
        val home = getHome(name)
        if (home != null) {
            home.world = location.world.name
            home.x = location.x
            home.y = location.y
            home.z = location.z
            home.pitch = location.pitch
            home.yaw = location.yaw
        }
        return home
    }

    /**
     * Deletes the home with the specified [name].
     * Returns the home that was deleted, or `null` if no home with this name exists.
     */
    fun deleteHome(name: String): Home? {
        val home = getHome(name)
        home?.delete()
        return home
    }

    /** Adds a [message] to the mail of a [recipient]. */
    fun sendMail(recipient: OfflinePlayer, message: String) {
        Mail.new {
            this.sender = this@OfflinePlayer
            this.recipient = recipient
            this.message = message
        }
    }

    /** Clears this player's mail. */
    fun clearMail() {
        mail.forEach { it.delete() }
    }

    /**
     * Returns `true` if this player ignores a player.
     *
     * @param player the other player
     * @return `true` if this player ignores the player
     */
    fun ignores(player: OfflinePlayer): Boolean = player in ignoredPlayers

    /**
     * Makes this player ignore a [player].
     * Returns `true` on success, `false` if that player is already ignored.
     */
    fun addIgnore(player: OfflinePlayer): Boolean {
        val notIgnored = !ignores(player)
        if (notIgnored) {
            Ignores.insert {
                it[this.player] = this@OfflinePlayer.id
                it[target] = player.id
            }
        }
        return notIgnored
    }

    /**
     * Makes this player stop ignoring a [player].
     * Returns `true` on success, `false` if that player is not ignored.
     */
    fun removeIgnore(player: OfflinePlayer): Boolean {
        val ignored = ignores(player)
        if (ignored) {
            Ignores.deleteWhere { (Ignores.player eq this@OfflinePlayer.id) and (Ignores.target eq player.id) }
        }
        return ignored
    }

    /**
     * Gets a power tool by its material and data.
     *
     * For items that can take damage, the data value represents durability and
     * is therefore ignored.
     *
     * @param material the item material
     * @param data the item data
     * @return the power tool, or `null` if it does not exist
     */
    fun getPowerTool(material: Material, data: Short): PowerTool? {
        val normalized = normalizePowerToolData(material, data)
        return powerTools.firstOrNull {
            it.material == material && normalizePowerToolData(it.material, it.data) == normalized
        }
    }

    /**
     * Sets a new power tool.
     *
     * For items that can take damage, the data value represents durability and
     * is therefore ignored.
     *
     * @param material the item material
     * @param data the item data
     * @param command the command that will be executed by the power tool
     */
    fun setPowerTool(material: Material, data: Short, command: String) {
        deletePowerTool(material, data)
        PowerTool.new {
            this.player = this@OfflinePlayer
            this.material = material
            this.data = normalizePowerToolData(material, data)
            this.command = command
        }
    }

    /**
     * Deletes a power tool.
     *
     * For items that can take damage, the data value represents durability and
     * is therefore ignored.
     *
     * @param material the item material
     * @param data the item data
     * @return the power tool if it was deleted, `null` if it was not found
     */
    fun deletePowerTool(material: Material, data: Short): PowerTool? {
        val normalized = normalizePowerToolData(material, data)
        val matching = powerTools.filter {
            it.material == material && normalizePowerToolData(it.material, it.data) == normalized
        }
        matching.forEach { it.delete() }
        return matching.firstOrNull()
    }

    private fun normalizePowerToolData(material: Material, data: Short): Short =
        if (material.maxDurability > 0) 0 else data

    /**
     * Sets a new command alias. If an alias with the same pattern already
     * exists, its command is replaced instead.
     *
     * @param alias the alias pattern, without a leading slash
     * @param command the command the alias expands to, without a leading slash
     * @return the alias that was created or updated
     */
    fun setAlias(alias: String, command: String): Alias {
        val key = aliasPatternKey(alias)
        val normalized = tokenizeAlias(alias).joinToString(" ")
        val existing = aliases.firstOrNull { aliasPatternKey(it.alias) == key }
        if (existing != null) {
            existing.alias = normalized
            existing.command = command
            return existing
        }

        return Alias.new {
            this.player = this@OfflinePlayer
            this.alias = normalized
            this.command = command
            this.timeCreated = System.currentTimeMillis()
        }
    }

    /**
     * Deletes a command alias by its 1-based [index] in [sortedAliases].
     * Returns the alias that was deleted, or `null` if the index is out of range.
     */
    fun deleteAlias(index: Int): Alias? {
        val alias = sortedAliases.getOrNull(index - 1)
        alias?.delete()
        return alias
    }

    /**
     * Expands an input command using this player's aliases. If several aliases
     * match, the one with the most tokens is used.
     *
     * @param input the input command, without a leading slash
     * @return the expanded command, or `null` if no alias matches
     */
    fun expandAlias(input: String): String? {
        var best: Alias? = null
        var result: String? = null
        for (alias in sortedAliases) {
            val expanded = alias.expand(input) ?: continue
            if (best == null || alias.specificity > best.specificity) {
                best = alias
                result = expanded
            }
        }
        return result
    }

}
