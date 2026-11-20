package com.ch3ddarch33se.thenull.worldgen;

import java.util.Locale;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Strategy;
import net.minecraft.world.level.levelgen.Heightmap;

/** Lower solid geology, connected caves, and the deterministic central chamber. */
public final class NativeNullTerrain {
    private static final boolean PROFILE = Boolean.getBoolean("thenull.benchmark");
    private static final LongAdder CHUNKS = new LongAdder();
    private static final LongAdder NATIVE_NS = new LongAdder();
    private static final LongAdder FINISH_NS = new LongAdder();
    private static final LongAdder CARVE_NS = new LongAdder();

    /** The section holding the separator; every section between the gap floor and it is pure air. */
    private static final int SEPARATOR_SECTION_MIN_Y = -16;
    /** Cave masks cover the chunk plus a one-block neighbour halo. */
    private static final int MASK_SIZE = 18;
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState BEDROCK = Blocks.BEDROCK.defaultBlockState();
    private static final BlockState ORB = Blocks.TINTED_GLASS.defaultBlockState();
    private static final Strategy<BlockState> STRATEGY = Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY);

    private NativeNullTerrain() { }

    public static void finish(CaveSystem generator, CaveLighting lights, ChunkAccess chunk, BlockState material) {
        long start = PROFILE ? System.nanoTime() : 0;
        if (chunk.getMinY() != NullLayout.MIN_Y || chunk.getHeight() != NullLayout.HEIGHT) {
            throw new IllegalStateException("The Null requires a fresh -1760..255 world");
        }
        int x0 = chunk.getPos().getMinBlockX();
        int z0 = chunk.getPos().getMinBlockZ();
        boolean chamberInside = CentralChamber.sectionFullyInside(x0, z0);
        boolean chamberOutside = CentralChamber.sectionOutside(x0, z0);
        boolean[] caves = chamberInside
            ? generator.carveAboveCentralChamber(x0 - 1, z0 - 1, MASK_SIZE, MASK_SIZE)
            : generator.carve(x0 - 1, z0 - 1, MASK_SIZE, MASK_SIZE);
        if (PROFILE) CARVE_NS.add(System.nanoTime() - start);

        LevelChunkSection[] sections = chunk.getSections();
        for (int y0 = NullLayout.MIN_Y; y0 < 0; y0 += 16) {
            int index = chunk.getSectionIndex(y0);
            LevelChunkSection previous = sections[index];
            if (y0 >= NullLayout.GAP_MIN_Y && y0 < SEPARATOR_SECTION_MIN_Y) continue; // uniform guaranteed air

            boolean fullChamberAir = chamberInside && CentralChamber.sectionIsAir(y0);
            boolean belowTunnelNetwork = y0 + 15 < TunnelCarver.MIN_Y;
            if (y0 > NullLayout.MIN_Y && (fullChamberAir || (chamberOutside && belowTunnelNetwork))) {
                sections[index] = uniformSection(previous, fullChamberAir, material, x0, y0, z0);
                continue;
            }

            // Deep sections crossing the chamber's circular edge contain only
            // uniform Sculk columns or uniform air columns. Set the footprint
            // by column instead of scanning all 4096 voxels.
            if (y0 > NullLayout.MIN_Y && !chamberInside && !chamberOutside && belowTunnelNetwork
                && CentralChamber.sectionIsAir(y0) && !CentralChamber.orbMayIntersect(x0, y0, z0)) {
                sections[index] = chamberEdgeSection(previous, material, x0, z0);
                continue;
            }

            sections[index] = detailedSection(previous, caves, lights, chamberInside, material, x0, y0, z0);
        }
        for (var type : new Heightmap.Types[] {Heightmap.Types.WORLD_SURFACE_WG, Heightmap.Types.OCEAN_FLOOR_WG}) {
            var map = chunk.getOrCreateHeightmapUnprimed(type);
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) map.update(x, -1, z, BEDROCK);
            }
        }
        if (PROFILE) {
            CHUNKS.increment();
            FINISH_NS.add(System.nanoTime() - start);
        }
    }

    /** Solid material below the tunnels, or open chamber air with any orb shell. */
    private static LevelChunkSection uniformSection(LevelChunkSection previous, boolean chamberAir,
                                                    BlockState material, int x0, int y0, int z0) {
        boolean orbIntersects = chamberAir && CentralChamber.orbMayIntersect(x0, y0, z0);
        // Deep room sections are already empty in fresh chunks. Keep their
        // existing section and palette instead of allocating another one.
        if (chamberAir && previous.hasOnlyAir() && !orbIntersects) return previous;
        PalettedContainer<BlockState> states = new PalettedContainer<>(chamberAir ? AIR : material, STRATEGY);
        states.acquire();
        try {
            if (orbIntersects) placeOrbShell(states, x0, y0, z0);
        } finally {
            states.release();
        }
        return new LevelChunkSection(states, previous.getBiomes());
    }

    private static LevelChunkSection chamberEdgeSection(LevelChunkSection previous, BlockState material, int x0, int z0) {
        PalettedContainer<BlockState> states = new PalettedContainer<>(material, STRATEGY);
        states.acquire();
        try {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    if (!CentralChamber.containsColumn(x0 + x, z0 + z)) continue;
                    for (int y = 0; y < 16; y++) states.getAndSetUnchecked(x, y, z, AIR);
                }
            }
        } finally {
            states.release();
        }
        return new LevelChunkSection(states, previous.getBiomes());
    }

    /** Per-voxel pass for sections with caves, the surface band, bedrock or the chamber edge. */
    private static LevelChunkSection detailedSection(LevelChunkSection previous, boolean[] caves, CaveLighting lights,
                                                     boolean chamberInside, BlockState material,
                                                     int x0, int y0, int z0) {
        boolean surfaceBand = y0 >= NullLayout.SURFACE_MIN_Y;
        PalettedContainer<BlockState> states = surfaceBand
            ? previous.getStates()
            : new PalettedContainer<>(material, STRATEGY);
        boolean orbPossible = CentralChamber.orbMayIntersect(x0, y0, z0);
        states.acquire();
        try {
            for (int y = 0; y < 16; y++) {
                int wy = y0 + y;
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState desired = desiredState(states, caves, lights, chamberInside, surfaceBand,
                            orbPossible, material, x, y, z, x0 + x, wy, z0 + z);
                        if (!states.get(x, y, z).equals(desired)) states.getAndSetUnchecked(x, y, z, desired);
                    }
                }
            }
        } finally {
            states.release();
        }
        return new LevelChunkSection(states, previous.getBiomes());
    }

    private static BlockState desiredState(PalettedContainer<BlockState> states, boolean[] caves, CaveLighting lights,
                                           boolean chamberInside, boolean surfaceBand, boolean orbPossible,
                                           BlockState material, int x, int y, int z, int wx, int wy, int wz) {
        if (wy <= CentralChamber.BEDROCK_MAX_Y || wy >= NullLayout.SEPARATOR_MIN_Y) return BEDROCK;
        if (wy >= NullLayout.GAP_MIN_Y) return AIR;
        if (wy == CentralChamber.FLOOR_Y) return material;
        if (wy >= CentralChamber.AIR_MIN_Y && wy <= CentralChamber.AIR_MAX_Y && CentralChamber.containsColumn(wx, wz)) {
            return orbPossible && CentralChamber.isOrbShell(wx, wy, wz) ? ORB : AIR;
        }
        boolean inCaveRange = wy >= TunnelCarver.MIN_Y && wy <= TunnelCarver.MAX_Y;
        if (surfaceBand) {
            // Keep vanilla density geometry outside the chamber; only caves cut it.
            BlockState desired = states.get(x, y, z);
            if (!inCaveRange) return desired;
            if (chamberInside) {
                return caves[maskIndex(wy - CentralChamber.AIR_MAX_Y, x, z)] ? AIR : desired;
            }
            int index = maskIndex(wy - TunnelCarver.MIN_Y, x, z);
            return caves[index] ? lights.state(caves, index, MASK_SIZE, MASK_SIZE, wx, wy, wz) : desired;
        }
        if (inCaveRange) {
            int index = maskIndex(wy - TunnelCarver.MIN_Y, x, z);
            return caves[index] ? lights.state(caves, index, MASK_SIZE, MASK_SIZE, wx, wy, wz) : material;
        }
        return material;
    }

    private static int maskIndex(int layer, int x, int z) {
        return (layer * MASK_SIZE + z + 1) * MASK_SIZE + x + 1;
    }

    private static void placeOrbShell(PalettedContainer<BlockState> states, int x0, int y0, int z0) {
        for (int y = 0; y < 16; y++) {
            int worldY = y0 + y;
            if (worldY < CentralChamber.AIR_MIN_Y || worldY > CentralChamber.AIR_MAX_Y) continue;
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    if (CentralChamber.containsColumn(x0 + x, z0 + z)
                        && CentralChamber.isOrbShell(x0 + x, worldY, z0 + z)) {
                        states.getAndSetUnchecked(x, y, z, ORB);
                    }
                }
            }
        }
    }

    public static void recordNative(long elapsed) {
        if (PROFILE) NATIVE_NS.add(elapsed);
    }

    public static String benchmarkSummary() {
        double chunks = CHUNKS.sum();
        return String.format(Locale.ROOT,
            "chunks=%d native_ms=%.3f finish_ms=%.3f carve_ms=%.3f "
                + "(parallel task durations, includes warmup; carve included in finish)",
            CHUNKS.sum(), NATIVE_NS.sum() / chunks / 1e6, FINISH_NS.sum() / chunks / 1e6, CARVE_NS.sum() / chunks / 1e6);
    }
}
