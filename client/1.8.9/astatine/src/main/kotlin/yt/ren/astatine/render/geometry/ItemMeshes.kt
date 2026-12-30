package yt.ren.astatine.render.geometry

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap
import net.minecraft.client.render.model.block.BakedModel
import net.minecraft.client.render.vertex.BufferBuilder
import net.minecraft.item.ItemStack
import net.minecraft.util.math.Direction
import yt.ren.astatine.render.GL
import java.util.IdentityHashMap

/**
 * Stores item models as permanent meshes on the GPU, one per model and color.
 *
 * A held item is then drawn by reference instead of copying its vertices every frame. Must be used on the game thread.
 */
object ItemMeshes {
    /**
     * Whether items are drawn from meshes.
     *
     * ASTATINE_ITEM_MESHES=off draws them as immediate geometry, for comparisons.
     */
    @JvmField
    val ENABLED: Boolean = System.getenv("ASTATINE_ITEM_MESHES") != "off"

    const val NONE = 0L

    private const val PLAIN = 0x7FFFFFFE00000000L

    private const val MAX_MESHES = 2048

    private class Entry(val tinted: Boolean) {
        val meshes = Long2LongOpenHashMap(4)
    }

    private val entries = IdentityHashMap<BakedModel, Entry>()
    private var count = 0

    @JvmField
    val builder = BufferBuilder(1 shl 18)

    private fun entry(model: BakedModel): Entry = entries.getOrPut(model) {
        val tinted = Direction.entries.any { face -> model.getQuads(face).any { it.hasTint() } } || model.quads.any { it.hasTint() }
        Entry(tinted)
    }

    /**
     * Returns what makes the vertices of this draw different from another one of the same model.
     *
     * Generated item models mark every layer as tinted even when the item has no color, so the colors are asked for.
     */
    @JvmStatic
    fun key(model: BakedModel, color: Int, stack: ItemStack?): Long {
        if (color != -1 || stack == null || !entry(model).tinted) return PLAIN or (color.toLong() and 0xFFFFFFFFL)
        val item = stack.item
        return (item.getColorTint(stack, 0).toLong() shl 32) or (item.getColorTint(stack, 1).toLong() and 0xFFFFFFFFL)
    }

    /**
     * Returns the mesh for this model and key, or [NONE] if it has not been built.
     */
    @JvmStatic
    fun find(model: BakedModel, key: Long): Long = entry(model).meshes.get(key)

    @JvmStatic
    fun store(model: BakedModel, key: Long, mesh: Long) {
        if (count >= MAX_MESHES) clear()
        entry(model).meshes[key] = mesh
        count++
    }

    /**
     * Deletes the meshes.
     *
     * Models are created again on a resource reload, after which the old meshes cannot be reached.
     */
    @JvmStatic
    fun clear() {
        for (entry in entries.values) for (mesh in entry.meshes.values) GL.releaseMesh(mesh)
        entries.clear()
        count = 0
    }
}
