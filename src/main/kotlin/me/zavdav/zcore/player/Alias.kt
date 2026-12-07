package me.zavdav.zcore.player

import me.zavdav.zcore.data.Aliases
import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.dao.java.UUIDEntity
import org.jetbrains.exposed.v1.dao.java.UUIDEntityClass
import java.util.UUID

private val PLACEHOLDER_PATTERN = Regex("\\{([^{}\\s]+)\\}")

/** Represents a user-defined command alias that belongs to a player. */
class Alias internal constructor(id: EntityID<UUID>) : UUIDEntity(id) {

    companion object : UUIDEntityClass<Alias>(Aliases)

    /** The player this alias belongs to. */
    var player by OfflinePlayer referencedOn Aliases.player
        internal set

    /** The alias pattern, without a leading slash. */
    var alias: String by Aliases.alias
        internal set

    /** The command this alias expands to, without a leading slash. */
    var command: String by Aliases.command
        internal set

    /** The timestamp of when this alias was created. */
    var timeCreated: Long by Aliases.timeCreated
        internal set

    /** The number of tokens in this alias pattern. */
    internal val specificity: Int get() = tokenizeAlias(alias).size

    /**
     * Expands an input command using this alias.
     *
     * @param input the input command, without a leading slash
     * @return the expanded command, or `null` if the input does not match this alias
     */
    internal fun expand(input: String): String? {
        val pattern = tokenizeAlias(alias)
        val tokens = tokenizeAlias(input)
        if (pattern.isEmpty() || tokens.isEmpty() || !tokens[0].equals(pattern[0], true))
            return null

        val greedy = pattern.size > 1 && placeholderName(pattern.last()) != null
        if (greedy && tokens.size < pattern.size) return null
        if (!greedy && tokens.size != pattern.size) return null

        val values = mutableMapOf<String, String>()
        for (i in 1 until pattern.size) {
            val name = placeholderName(pattern[i])
            if (name == null) {
                if (!tokens[i].equals(pattern[i], true)) return null
                continue
            }

            values[name] =
                if (greedy && i == pattern.lastIndex)
                    tokens.subList(i, tokens.size).joinToString(" ")
                else
                    tokens[i]
        }

        return PLACEHOLDER_PATTERN.replace(command) {
            values[it.groupValues[1].lowercase()] ?: it.value
        }
    }
}

internal fun tokenizeAlias(string: String): List<String> = string.split(' ').filter { it.isNotEmpty() }

/**
 * Returns the lowercase placeholder name if the token is entirely a
 * placeholder, otherwise `null`.
 */
internal fun placeholderName(token: String): String? =
    PLACEHOLDER_PATTERN.matchEntire(token)?.groupValues[1]?.lowercase()

/** Returns a key that is equal for aliases that match the same inputs. */
internal fun aliasPatternKey(alias: String): String =
    tokenizeAlias(alias).joinToString(" ") { if (placeholderName(it) != null) "{}" else it.lowercase() }

/** Returns all placeholders used anywhere in a string, including their braces. */
internal fun placeholdersIn(string: String): List<String> =
    PLACEHOLDER_PATTERN.findAll(string).map { it.value }.toList()
