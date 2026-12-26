package me.zavdav.zcore.inventory

import me.zavdav.zcore.player.OfflinePlayer
import me.zavdav.zcore.player.inventoryView
import me.zavdav.zcore.util.getField
import me.zavdav.zcore.util.local
import me.zavdav.zcore.util.syncRepeatingTask
import net.minecraft.server.Container
import net.minecraft.server.ContainerPlayer
import net.minecraft.server.EntityHuman
import net.minecraft.server.EntityPlayer
import net.minecraft.server.IInventory
import net.minecraft.server.Packet102WindowClick
import net.minecraft.server.Packet106Transaction
import net.minecraft.server.Slot
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.craftbukkit.entity.CraftPlayer
import org.bukkit.craftbukkit.inventory.CraftInventory
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.PlayerInventory
import java.util.UUID

internal class InventoryView(val viewer: Player, target: OfflinePlayer) {

    private var taskId: Int = 0
    private val targetUuid: UUID = target.uuid
    private val viewerInventory: CraftInventory = CraftInventory(NmsInventory(target.name))
    private var container: Container? = null
    private var renderedOnline: Boolean = false

    private val nmsViewer: EntityPlayer
        get() = (viewer as CraftPlayer).handle
    private val nmsTarget: EntityPlayer?
        get() = (Bukkit.getPlayer(targetUuid) as? CraftPlayer)?.handle

    fun load() = useTargetInventory { render(it) }

    fun open() {
        nmsViewer.a(viewerInventory.inventory)
        container = nmsViewer.activeContainer
        viewer.inventoryView = this
        taskId = syncRepeatingTask(0, 1) { update() }
    }

    private fun update() {
        if (!viewer.isOnline || nmsViewer.activeContainer !== container) {
            Bukkit.getScheduler().cancelTask(taskId)
            if (viewer.inventoryView === this) viewer.inventoryView = null
            return
        }

        if (nmsTarget == null && !renderedOnline) return

        try {
            load()
        } catch (_: IllegalStateException) {
            nmsViewer.y()
        }
    }

    private fun <T : Any> useTargetInventory(action: (PlayerInventory) -> T): T =
        Bukkit.getOfflinePlayer(targetUuid).useInventory { action(it) }

    private fun render(targetInventory: PlayerInventory) {
        val nmsTarget = this.nmsTarget
        renderedOnline = nmsTarget != null

        targetInventory.contents.forEachIndexed { slot, item ->
            if (slot in 0..8) {
                viewerInventory.setItem(slot + 45, safeItem(item))
            } else {
                viewerInventory.setItem(slot + 9, safeItem(item))
            }
        }

        viewerInventory.setItem(2, safeItem(targetInventory.helmet))
        viewerInventory.setItem(3, safeItem(targetInventory.chestplate))
        viewerInventory.setItem(4, safeItem(targetInventory.leggings))
        viewerInventory.setItem(5, safeItem(targetInventory.boots))

        if (nmsTarget != null) {
            viewerInventory.setItem(VIEW_CURSOR, safeItem(nmsTarget.inventory.j()))
            val craftingInventory = (nmsTarget.defaultContainer as ContainerPlayer).craftInventory
            VIEW_CRAFTING.forEachIndexed { slot, viewSlot ->
                viewerInventory.setItem(viewSlot, safeItem(craftingInventory.getItem(slot)))
            }
        }

        for (slot in VIEW_ALL) {
            if (isFiller(slot)) {
                viewerInventory.setItem(slot, ItemStack(Material.DIODE_BLOCK_ON, 1))
            }
        }
    }

    private fun isFiller(viewSlot: Int): Boolean =
        viewSlot in VIEW_EMPTY || !renderedOnline && (viewSlot == VIEW_CURSOR || viewSlot in VIEW_CRAFTING)

    private fun setItemInInv(targetInventory: PlayerInventory, viewSlot: Int, item: ItemStack?) {
        when (viewSlot) {
            in VIEW_INVENTORY -> targetInventory.setItem(viewSlot - 9, item)
            in VIEW_HOTBAR -> targetInventory.setItem(viewSlot - 45, item)
            2 -> targetInventory.setHelmet(item)
            3 -> targetInventory.setChestplate(item)
            4 -> targetInventory.setLeggings(item)
            5 -> targetInventory.setBoots(item)
            in VIEW_CRAFTING -> setCraftingSlot(viewSlot, item)
            VIEW_CURSOR -> setCursor(item)
        }
    }

    private fun setCraftingSlot(viewSlot: Int, item: ItemStack?) {
        val craftingInventory = (nmsTarget?.defaultContainer as? ContainerPlayer)?.craftInventory ?: return
        craftingInventory.setItem(VIEW_CRAFTING.indexOf(viewSlot), toNmsItem(item))
    }

    private fun setCursor(item: ItemStack?) {
        val nmsTarget = this.nmsTarget ?: return
        nmsTarget.inventory.b(toNmsItem(item))
        nmsTarget.z()
    }

    private fun click(packet: Packet102WindowClick): net.minecraft.server.ItemStack? =
        nmsViewer.activeContainer.a(packet.b, packet.c, packet.f, nmsViewer)

    private fun clickTargetSlot(packet: Packet102WindowClick): Pair<Boolean, net.minecraft.server.ItemStack?> {
        val slot = packet.b
        if (!viewer.hasPermission("zcore.invsee.edit")) return false to null

        return useTargetInventory { targetInventory ->
            render(targetInventory)
            if (isFiller(slot) || slot == VIEW_CURSOR && viewer.uniqueId == targetUuid) {
                return@useTargetInventory false to null
            }

            val clicked = click(packet)
            setItemInInv(targetInventory, slot, safeItem(viewerInventory.getItem(slot)))

            if (!renderedOnline) {
                Bukkit.getOnlinePlayers()
                    .mapNotNull { it.inventoryView }
                    .filter { it !== this && it.targetUuid == targetUuid }
                    .forEach { it.render(targetInventory) }
            }

            true to clicked
        }
    }

    fun handleClick(packet: Packet102WindowClick) {
        val nmsViewer = this.nmsViewer
        if (nmsViewer.activeContainer !== container || container?.windowId != packet.a
            || !nmsViewer.activeContainer.c(nmsViewer))
            return

        val (allow, itemStack) = if (packet.b in VIEW_ALL) {
            try {
                clickTargetSlot(packet)
            } catch (_: IllegalStateException) {
                nmsViewer.y()
                return
            }
        } else if (!packet.f) {
            true to click(packet)
        } else {
            false to null
        }

        if (allow && net.minecraft.server.ItemStack.equals(packet.e, itemStack)) {
            nmsViewer.netServerHandler.sendPacket(Packet106Transaction(packet.a, packet.d, true))
            nmsViewer.h = true
            nmsViewer.activeContainer.a()
            nmsViewer.z()
            nmsViewer.h = false
        } else {
            val n = getField<HashMap<Any, Any>>(nmsViewer.netServerHandler, "n")
            n.put(nmsViewer.activeContainer.windowId, packet.d)
            nmsViewer.netServerHandler.sendPacket(Packet106Transaction(packet.a, packet.d, false))
            nmsViewer.activeContainer.a(nmsViewer, false)

            val list = mutableListOf<net.minecraft.server.ItemStack?>()
            for (slot in nmsViewer.activeContainer.e) {
                list.add((slot as Slot).item)
            }

            nmsViewer.a(nmsViewer.activeContainer, list)
        }
    }

    companion object {
        val VIEW_ALL: IntRange = 0..53
        val VIEW_INVENTORY: IntRange = 18..44
        val VIEW_HOTBAR: IntRange = 45..53
        val VIEW_CRAFTING: List<Int> = listOf(7, 8, 16, 17)
        val VIEW_CURSOR: Int = 0
        val VIEW_EMPTY: List<Int> = listOf(1, 6) + (9..15)

        fun safeItem(item: ItemStack?): ItemStack? =
            if (item != null && item.typeId == 0) null else item

        fun safeItem(item: net.minecraft.server.ItemStack?): ItemStack? =
            if (item == null || item.id == 0) null
            else ItemStack(item.id, item.count, item.damage.toShort())

        fun toNmsItem(item: ItemStack?): net.minecraft.server.ItemStack? =
            if (item == null) null
            else net.minecraft.server.ItemStack(item.typeId, item.amount, item.durability.toInt())
    }

    private class NmsInventory(val playerName: String) : IInventory {

        val items: Array<net.minecraft.server.ItemStack?> = arrayOfNulls(54)

        override fun getSize(): Int = items.size

        override fun getItem(i: Int): net.minecraft.server.ItemStack? = items[i]

        override fun splitStack(i: Int, j: Int): net.minecraft.server.ItemStack? {
            val item = items[i] ?: return null
            val retItem: net.minecraft.server.ItemStack

            if (item.count <= j) {
                retItem = item
                items[i] = null
                return retItem
            } else {
                retItem = item.a(j)
                if (item.count == 0) {
                    items[i] = null
                }

                return retItem
            }
        }

        override fun setItem(i: Int, itemStack: net.minecraft.server.ItemStack?) {
            if (itemStack != null && itemStack.count > 64) {
                itemStack.count = 64
            }
            items[i] = itemStack
        }

        override fun getName(): String = local("command.invsee.title", playerName)

        override fun getMaxStackSize(): Int = 64

        override fun update() {}

        override fun a_(entityHuman: EntityHuman): Boolean = true

        override fun getContents(): Array<net.minecraft.server.ItemStack?> = items

    }

}