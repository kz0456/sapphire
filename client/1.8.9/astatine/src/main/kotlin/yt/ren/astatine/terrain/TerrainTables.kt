package yt.ren.astatine.terrain

import net.minecraft.block.Block
import net.minecraft.block.LiquidBlock
import net.minecraft.block.SlabBlock
import net.minecraft.block.material.Material
import net.minecraft.block.state.BlockState
import net.minecraft.client.Minecraft
import net.minecraft.client.render.model.block.BakedModel
import net.minecraft.client.render.model.block.WeightedBakedModel
import net.minecraft.client.render.texture.TextureAtlas
import net.minecraft.client.resource.model.BlockModelShaper
import net.minecraft.client.world.ClientWorld
import net.minecraft.util.math.Direction
import yt.ren.astatine.Native
import yt.ren.astatine.memory.Memory
import yt.ren.astatine.mixin.terrain.ModelEntryAccessor
import yt.ren.astatine.mixin.terrain.WeightedBakedModelAccessor
import yt.ren.astatine.mixin.terrain.WeightedEntryAccessor
import yt.ren.astatine.shaderpack.Shaderpacks
import java.util.IdentityHashMap

object TerrainTables {
    const val STATES = 65536

    const val VIRTUAL = 1
    const val FACES = 2
    const val TINT = 4
    const val ENTITY = 8
    const val LIQUID = 16
    const val CTM = 32

    private const val OPAQUE = 1
    private const val FULL_CUBE = 2
    private const val AO_BLOCKING = 4
    private const val TRANSLUCENT = 8
    private const val NEIGHBOR_LIGHT = 16
    private const val SLAB = 32
    private const val AIR = 64
    private const val SOLID_MATERIAL = 128

    private const val BLOCK_INFO_SIZE = 16L

    var javaFlags = ByteArray(STATES)
    var tableModels = IntArray(STATES)
    var stateModels = IdentityHashMap<BlockState, Int>()

    @JvmField
    var ctmStates = arrayOfNulls<Ctm.StateEntry>(STATES)

    @JvmField
    var ctmActual = IdentityHashMap<BlockState, Ctm.StateEntry>()

    /**
     * The number of times the block atlas was stitched or the block models were created.
     *
     * Everything [export] derives from models and sprites is kept until this changes.
     */
    @Volatile
    private var resourceGeneration = 0

    /**
     * The model numbering, the serialized model stream and the ids of the baked block entities of one resource
     * generation.
     */
    private class ModelData(
        val generation: Int,
        val states: IdentityHashMap<BlockState, Int>,
        val tintedBlocks: IdentityHashMap<Block, Boolean>,
        val stream: IntStream,
    )

    /**
     * One bake of the connected textures and the render types it was created for, as a block's render type can change
     * at runtime.
     */
    private class CtmData(val generation: Int, val excluded: BooleanArray, val baked: Ctm.Baked)

    private var modelData: ModelData? = null
    private var ctmData: CtmData? = null

    /**
     * The [VIRTUAL], [FACES] and [TINT] overrides of each block's class, found by reflection once.
     */
    private val overrides = IdentityHashMap<Block, Int>()

    /**
     * What the native side has now, so that a reload with identical inputs, such as a world switch, sends nothing.
     */
    private val table = Memory.allocate(STATES * BLOCK_INFO_SIZE)
    private val sentTable = Memory.allocate(STATES * BLOCK_INFO_SIZE)
    private var sentModels: ModelData? = null
    private var sentCtm: CtmData? = null
    private val sentSprites = FloatArray(16)
    private var sentFlags = -1
    private var sentAoLevel = Float.NaN
    private var sentPackIds = 0L
    private var sentPackCopy: LongArray? = null

    /**
     * Invoked when the atlas is stitched and when the model shaper is created again.
     */
    @JvmStatic
    fun resourcesChanged() {
        resourceGeneration++
        modelData = null
        ctmData = null
    }

    /**
     * Builds the model data of freshly loaded resources during loading, rather than when joining the next world.
     */
    @JvmStatic
    fun prepare(shaper: BlockModelShaper, atlas: TextureAtlas) {
        modelData(shaper, atlas)
        val excluded = BooleanArray(STATES)
        for (raw in 0 until STATES) {
            val state = Block.STATE_REGISTRY.get(raw) ?: continue
            if (state.block.renderType != 3) excluded[raw] = true
        }
        ctmData(shaper, atlas, excluded)
    }

    private fun modelData(shaper: BlockModelShaper, atlas: TextureAtlas): ModelData {
        val generation = resourceGeneration
        modelData?.let { if (it.generation == generation) return it }
        val data = buildModelData(shaper, atlas, generation)
        modelData = data
        return data
    }

    private fun buildModelData(shaper: BlockModelShaper, atlas: TextureAtlas, generation: Int): ModelData {
        val ids = IdentityHashMap<BakedModel, Int>()
        val models = ArrayList<BakedModel>()

        fun id(model: BakedModel): Int {
            ids[model]?.let { return it }
            val id = models.size
            ids[model] = id
            models += model
            if (model is WeightedBakedModel) {
                for (entry in (model as WeightedBakedModelAccessor).astatineEntries) id((entry as ModelEntryAccessor).astatineModel)
            }
            return id
        }

        val states = IdentityHashMap<BlockState, Int>()
        val tintedBlocks = IdentityHashMap<Block, Boolean>()
        for (block in Block.REGISTRY) {
            var tinted = false
            for (state in block.stateDefinition().all()) {
                val model = shaper.getModel(state) ?: continue
                states[state] = id(model)
                tinted = tinted || hasTint(model)
            }
            tintedBlocks[block] = tinted
        }
        BakedBlockEntities.bake(atlas) { id(it) }
        return ModelData(generation, states, tintedBlocks, serialize(models, ids))
    }

    private fun ctmData(shaper: BlockModelShaper, atlas: TextureAtlas, excluded: BooleanArray): CtmData {
        val generation = resourceGeneration
        ctmData?.let { if (it.generation == generation && it.excluded.contentEquals(excluded)) return it }
        val baked = Ctm.bake(atlas, { raw ->
            if (excluded[raw]) null else Block.STATE_REGISTRY.get(raw)?.let { shaper.getModel(it) }
        }, { shaper.getModel(it) })
        val data = CtmData(generation, excluded, baked)
        ctmData = data
        return data
    }

    /**
     * Sends the block, model and connected texture tables to the native mesher.
     *
     * The model stream and the connected texture bake are created once per resource reload, or for the bake when the
     * render types of blocks change. The table of block states reads live block properties and is built every time.
     * Nothing is sent when every input equals what the native side already has.
     */
    fun export(minecraft: Minecraft, world: ClientWorld) {
        val shaper = minecraft.blockRenderDispatcher.modelShaper
        val models = modelData(shaper, minecraft.blocksAtlas)
        val states = models.states
        val tintedBlocks = models.tintedBlocks

        val flags = ByteArray(STATES)
        val modelsByState = IntArray(STATES)
        val ctmExcluded = BooleanArray(STATES)
        Memory.fill(table, STATES * BLOCK_INFO_SIZE, 0)
        val blockFlags = IdentityHashMap<Block, Int>()
        for (raw in 0 until STATES) {
            val at = table + raw * BLOCK_INFO_SIZE
            val state = Block.STATE_REGISTRY.get(raw)
            if (state == null) {
                Memory.putInt(at, AIR)
                continue
            }
            val block = state.block
            val material = block.material
            val renderType = when (block.renderType) {
                1 -> 1
                2 -> 2
                3 -> 3
                else -> 0
            }
            var native = 0
            if (block.isSolidRender && block.renderType >= 0) native = native or OPAQUE
            if (block.isCube) native = native or FULL_CUBE
            if (block.ambientOcclusionLight < 0.5f) native = native or AO_BLOCKING
            if (block.isTranslucent) native = native or TRANSLUCENT
            if (block.usesNeighborLight()) native = native or NEIGHBOR_LIGHT
            if (block is SlabBlock) native = native or SLAB
            if (material == Material.AIR) native = native or AIR
            if (material.isSolid) native = native or SOLID_MATERIAL
            val model = states[state] ?: 0
            Memory.putInt(at, native)
            Memory.putInt(at + 4, model)
            Memory.putByte(at + 8, block.light.toByte())
            Memory.putByte(at + 9, (if (BakedBlockEntities.bakeable(block)) 2 else block.renderLayer.ordinal).toByte())
            Memory.putByte(at + 10, renderType.toByte())
            Memory.putByte(at + 11, block.offsetType.ordinal.toByte())
            Memory.putByte(at + 12, insetFaces(block).toByte())
            Memory.putByte(at + 13, (if (material == Material.WATER) 1 else if (material == Material.LAVA) 2 else 0).toByte())
            Memory.putByte(at + 14, (if (block is LiquidBlock) state.get(LiquidBlock.LEVEL) else 0).toByte())
            modelsByState[raw] = model
            flags[raw] = blockFlags.getOrPut(block) { javaFlags(block, renderType, tintedBlocks[block] == true) }.toByte()
            if (renderType != 3) ctmExcluded[raw] = true
        }
        val ctmCache = ctmData(shaper, minecraft.blocksAtlas, ctmExcluded)
        val ctm = ctmCache.baked
        for (raw in 0 until STATES) if (ctm.states[raw] != null) flags[raw] = (flags[raw].toInt() or CTM).toByte()

        val sprites = FloatArray(16)
        val atlas = minecraft.blocksAtlas
        var cursor = 0
        for (name in listOf("water_still", "water_flow", "lava_still", "lava_flow")) {
            val sprite = atlas.getSprite("minecraft:blocks/$name")
            sprites[cursor] = sprite.uMin
            sprites[cursor + 1] = sprite.uMax
            sprites[cursor + 2] = sprite.vMin
            sprites[cursor + 3] = sprite.vMax
            cursor += 4
        }
        val ambientOcclusion = Minecraft.isAmbientOcclusionEnabled()
        val alternatives = minecraft.options.allowBlockAlternatives
        val sky = !world.dimension.hasNoSky()
        val packIds = Shaderpacks.terrainBlockIds()
        val aoLevel = Shaderpacks.ambientOcclusionLevel()
        val directional = Shaderpacks.directionalShading()
        val separateAo = Shaderpacks.separateAo()
        // the sky flag of the native tables is never read, as the mesher takes sky light from the flags of each section
        // snapshot
        // a dimension change alone therefore does not send the tables again
        val scalarFlags = (if (ambientOcclusion) 1 else 0) or (if (alternatives) 2 else 0) or
            (if (directional) 8 else 0) or (if (separateAo) 16 else 0)

        val same = sentModels === models && sentCtm === ctmCache && sentFlags == scalarFlags &&
            sentAoLevel.toRawBits() == aoLevel.toRawBits() && sprites.contentEquals(sentSprites) &&
            samePackIds(packIds) && sameMemory(table, sentTable, STATES * BLOCK_INFO_SIZE)
        if (!same) {
            val stream = models.stream
            val ctmRects = if (ctm.rects.isEmpty()) 0L else Memory.allocate(ctm.rects.size * 4L)
            val modelBuffer = Memory.allocate(stream.size * 4L)
            val spriteBuffer = Memory.allocate(16 * 4L)
            try {
                if (ctmRects != 0L) Memory.copy(ctm.rects, ctmRects)
                Memory.copy(stream.values, 0, modelBuffer, stream.size)
                Memory.copy(sprites, spriteBuffer)
                // forget what was sent first, so that the next reload sends again if the call fails
                sentModels = null
                Native.terrainTables(
                    table,
                    modelBuffer,
                    stream.size,
                    spriteBuffer,
                    ambientOcclusion,
                    alternatives,
                    sky,
                    packIds,
                    aoLevel,
                    directional,
                    separateAo,
                    ctmRects,
                    ctm.rects.size / 8,
                )
            } finally {
                Memory.free(modelBuffer)
                Memory.free(spriteBuffer)
                if (ctmRects != 0L) Memory.free(ctmRects)
            }
            Memory.copy(table, sentTable, STATES * BLOCK_INFO_SIZE)
            sprites.copyInto(sentSprites)
            sentFlags = scalarFlags
            sentAoLevel = aoLevel
            rememberPackIds(packIds)
            sentCtm = ctmCache
            sentModels = models
        }
        exported = !same
        if (CHECK) check(shaper, minecraft.blocksAtlas, models, ctmCache)
        ctmStates = ctm.states
        ctmActual = ctm.actual
        javaFlags = flags
        tableModels = modelsByState
        stateModels = states
    }

    private val CHECK = java.lang.Boolean.getBoolean("astatine.tablesCheck")

    /**
     * Creates the model stream and the connected texture bake again and compares them with the kept ones
     * (`-Dastatine.tablesCheck=true`).
     */
    private fun check(shaper: BlockModelShaper, atlas: TextureAtlas, kept: ModelData, keptCtm: CtmData) {
        val fresh = buildModelData(shaper, atlas, kept.generation)
        val freshCtm = Ctm.bake(atlas, { raw ->
            if (keptCtm.excluded[raw]) null else Block.STATE_REGISTRY.get(raw)?.let { shaper.getModel(it) }
        }, { shaper.getModel(it) })
        val stream = fresh.stream.size == kept.stream.size &&
            java.util.Arrays.equals(fresh.stream.values, 0, fresh.stream.size, kept.stream.values, 0, kept.stream.size)
        // IdentityHashMap.equals compares the boxed values by reference, so compare the numbers
        val states = fresh.states.size == kept.states.size && kept.states.all { (state, id) -> fresh.states[state] == id } &&
            fresh.tintedBlocks.size == kept.tintedBlocks.size && kept.tintedBlocks.all { (block, tinted) -> fresh.tintedBlocks[block] == tinted }
        val rects = freshCtm.rects.contentEquals(keptCtm.baked.rects)
        var entries = freshCtm.actual.keys == keptCtm.baked.actual.keys
        for (raw in 0 until STATES) if ((freshCtm.states[raw] == null) != (keptCtm.baked.states[raw] == null)) entries = false
        logger.info(
            "Terrain tables check: model stream {} ({} words), states {}, ctm rects {} ({}), ctm entries {}",
            if (stream) "same" else "DIFFERENT", kept.stream.size, if (states) "same" else "DIFFERENT",
            if (rects) "same" else "DIFFERENT", keptCtm.baked.rects.size / 8, if (entries) "same" else "DIFFERENT"
        )
    }

    private val logger = org.apache.logging.log4j.LogManager.getLogger("Astatine/Terrain")

    /**
     * Whether the last [export] sent new tables to the native side, for the log line of the reload.
     */
    @JvmField
    var exported = false

    private fun sameMemory(a: Long, b: Long, bytes: Long): Boolean {
        var offset = 0L
        while (offset < bytes) {
            if (Memory.getLong(a + offset) != Memory.getLong(b + offset)) return false
            offset += 8
        }
        return true
    }

    private const val PACK_ID_BYTES = STATES * 2L

    /**
     * Whether a shader pack's block id table is the same.
     *
     * Compared by content, as the address of a freed table can be handed out again.
     */
    private fun samePackIds(packIds: Long): Boolean {
        if (packIds != sentPackIds) return false
        if (packIds == 0L) return true
        val copy = sentPackCopy ?: return false
        for (i in copy.indices) if (Memory.getLong(packIds + i * 8L) != copy[i]) return false
        return true
    }

    private fun rememberPackIds(packIds: Long) {
        sentPackIds = packIds
        sentPackCopy = if (packIds == 0L) null else LongArray((PACK_ID_BYTES / 8).toInt()) { Memory.getLong(packIds + it * 8L) }
    }

    private fun javaFlags(block: Block, renderType: Int, tinted: Boolean): Int {
        var flags = 0
        if (block.hasBlockEntity()) flags = flags or ENTITY
        when (renderType) {
            1 -> flags = flags or LIQUID
            3 -> {
                val found = overrides.getOrPut(block) {
                    (if (Overrides.resolvesVirtualProperties(block)) VIRTUAL else 0) or
                        (if (Overrides.cullsFaces(block)) FACES else 0) or
                        (if (Overrides.tints(block)) TINT else 0)
                }
                flags = flags or (found and (VIRTUAL or FACES))
                if (tinted) flags = flags or (found and TINT)
            }
        }
        return flags
    }

    private fun insetFaces(block: Block): Int {
        var faces = 0
        if (block.minY > 0.0) faces = faces or (1 shl 0)
        if (block.maxY < 1.0) faces = faces or (1 shl 1)
        if (block.minZ > 0.0) faces = faces or (1 shl 2)
        if (block.maxZ < 1.0) faces = faces or (1 shl 3)
        if (block.minX > 0.0) faces = faces or (1 shl 4)
        if (block.maxX < 1.0) faces = faces or (1 shl 5)
        return faces
    }

    private fun hasTint(model: BakedModel): Boolean {
        if (model is WeightedBakedModel) {
            return (model as WeightedBakedModelAccessor).astatineEntries.any { hasTint((it as ModelEntryAccessor).astatineModel) }
        }
        for (direction in Direction.entries) if (model.getQuads(direction).any { it.hasTint() }) return true
        return model.quads.any { it.hasTint() }
    }

    private class IntStream {
        var values = IntArray(1 shl 16)
        var size = 0

        fun put(value: Int) {
            if (size == values.size) values = values.copyOf(size * 2)
            values[size++] = value
        }
    }

    private fun serialize(models: List<BakedModel>, ids: IdentityHashMap<BakedModel, Int>): IntStream {
        val stream = IntStream()
        stream.put(models.size)
        val directions = Direction.entries.toTypedArray()
        for (model in models) {
            val weighted = model is WeightedBakedModel
            stream.put((if (model.useAmbientOcclusion()) 1 else 0) or (if (weighted) 2 else 0))
            if (weighted) {
                val entries = (model as WeightedBakedModelAccessor).astatineEntries
                stream.put(entries.size)
                for (entry in entries) {
                    stream.put(ids.getValue((entry as ModelEntryAccessor).astatineModel))
                    stream.put((entry as WeightedEntryAccessor).astatineWeight)
                }
                repeat(7) { stream.put(0) }
                continue
            }
            for (direction in directions) stream.put(model.getQuads(direction).size)
            stream.put(model.quads.size)
            for (face in 0..6) {
                val quads = if (face < 6) model.getQuads(directions[face]) else model.quads
                for (quad in quads) {
                    val vertices = quad.vertices
                    for (i in 0 until 28) stream.put(if (i < vertices.size) vertices[i] else 0)
                    stream.put(quad.face.id)
                    stream.put(quad.tintIndex)
                }
            }
        }
        return stream
    }
}
