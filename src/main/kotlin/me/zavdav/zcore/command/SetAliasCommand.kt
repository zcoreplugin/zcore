package me.zavdav.zcore.command

import com.mojang.brigadier.context.CommandContext
import me.zavdav.zcore.command.event.AliasSetEvent
import me.zavdav.zcore.player.data
import me.zavdav.zcore.player.placeholderName
import me.zavdav.zcore.player.placeholdersIn
import me.zavdav.zcore.player.tokenizeAlias
import me.zavdav.zcore.util.local
import org.bukkit.command.CommandSender

internal val setaliasCommand = command(
    "setalias",
    "Sets a command alias",
    "zcore.setalias"
) {
    quotedStringArgument("alias") {
        quotedStringArgument("command") {
            runs {
                val alias: String by this
                val command: String by this
                doSetAlias(alias, command)
            }
        }
    }
}

private fun CommandContext<CommandSender>.doSetAlias(aliasInput: String, commandInput: String) {
    val source = requirePlayer()
    val alias = validateSlashed(aliasInput)
    val command = validateSlashed(commandInput)

    val tokens = tokenizeAlias(alias)
    if (placeholdersIn(tokens[0]).isNotEmpty())
        throw TranslatableException("command.setalias.invalidLabel")
    if (tokens[0].equals(setaliasCommand.name, true) || tokens[0].equals(delaliasCommand.name, true))
        throw TranslatableException("command.setalias.reservedLabel", tokens[0].lowercase())

    val defined = mutableSetOf<String>()
    for (token in tokens.drop(1)) {
        if (placeholdersIn(token).isEmpty()) continue
        val name = placeholderName(token)
            ?: throw TranslatableException("command.setalias.invalidPlaceholder", token)
        if (!defined.add(name))
            throw TranslatableException("command.setalias.duplicatePlaceholder", token)
    }

    for (placeholder in placeholdersIn(command)) {
        if (placeholderName(placeholder) !in defined)
            throw TranslatableException("command.setalias.undefinedPlaceholder", placeholder)
    }

    if (!AliasSetEvent(source, alias, command).call()) return
    val result = source.data.setAlias(alias, command)
    source.sendMessage(local("command.setalias", result.alias, result.command))
}

private fun validateSlashed(input: String): String {
    val trimmed = input.trim()
    if (!trimmed.startsWith("/") || trimmed.length < 2 || trimmed[1] == ' ')
        throw TranslatableException("command.setalias.invalid")
    return trimmed.substring(1)
}
