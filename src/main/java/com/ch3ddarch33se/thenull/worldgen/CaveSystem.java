package com.ch3ddarch33se.thenull.worldgen;

import java.util.List;
import java.util.function.Consumer;

/**
 * Seed-bound cave generation for the lower Null. The original surface and
 * entrances stay unchanged; the dense network and caverns operate only below
 * the protected native surface band.
 */
public final class CaveSystem {
    private static final int CHAMBER_ROOF_MASK_MIN_Y = CentralChamber.AIR_MAX_Y - 3;
    private static final int CHAMBER_ROOF_OUTPUT_MIN_Y = CentralChamber.AIR_MAX_Y;
    /** Halo carved around the request so neighbour joins are seam-safe. */
    private static final int HALO = 5;

    private final TunnelCarver original;
    private final TunnelCarver dense;
    private final CavernCarver caverns;
    private final CaveSettings settings;

    public CaveSystem(long seed, CaveSettings settings) {
        // Keep the proven full-depth graph so the dense network inherits its
        // deep links as well as the original entrances.
        this.original = new TunnelCarver(seed);
        this.dense = new TunnelCarver(seed, TunnelCarver.Profile.ECOSYSTEM);
        this.caverns = new CavernCarver(seed, settings);
        this.settings = settings;
    }

    public CaveSettings settings() { return settings; }

    /** Packed air mask, {@code ((y - TunnelCarver.MIN_Y) * nz + z) * nx + x}. */
    public boolean[] carve(int x, int z, int nx, int nz) {
        return carve(x, z, nx, nz, null, null, List.of());
    }

    public boolean[] carve(int x, int z, int nx, int nz, Consumer<TunnelCarver.CavePath> paths,
                           Consumer<CavernCarver.Room> rooms, List<CaveReservation> reservations) {
        int width = nx + 2 * HALO;
        int length = nz + 2 * HALO;
        int plane = width * length;
        int depth = TunnelCarver.MAX_Y - TunnelCarver.MIN_Y + 1;
        boolean[] raw = original.carve(x - HALO, z - HALO, width, length, paths);
        dense.carveInto(raw, x - HALO, z - HALO, width, length, paths);
        caverns.carve(raw, x - HALO, z - HALO, width, length, rooms);

        // Join pass over the halo minus one block, so every probe stays in range.
        int fw = nx + 8;
        int fl = nz + 8;
        boolean[] joined = new boolean[fw * fl * depth];
        for (int y = 0; y < depth; y++) {
            int worldY = y + TunnelCarver.MIN_Y;
            if (worldY < CavernCarver.FLOOR || worldY > CavernCarver.CEILING) {
                for (int iz = 0; iz < fl; iz++) {
                    System.arraycopy(raw, (y * length + iz + 1) * width + 1, joined, (y * fl + iz) * fw, fw);
                }
                continue;
            }
            for (int iz = 0; iz < fl; iz++) {
                for (int ix = 0; ix < fw; ix++) {
                    int source = (y * length + iz + 1) * width + ix + 1;
                    joined[(y * fl + iz) * fw + ix] = raw[source]
                        || closesGap(raw, source, ix, iz, y, width, plane, fw, fl, depth);
                }
            }
        }

        boolean[] air = new boolean[nx * nz * depth];
        for (int y = 0; y < depth; y++) {
            for (int iz = 0; iz < nz; iz++) {
                System.arraycopy(joined, (y * fl + iz + 4) * fw + 4, air, (y * nz + iz) * nx, nx);
            }
        }
        for (var reservation : reservations) reservation.apply(air, x, z, nx, nz);
        return air;
    }

    /**
     * Opens a solid voxel where adjacent connected paths nearly meet. The
     * extra reach on each axis also removes thin rock webs.
     */
    private static boolean closesGap(boolean[] raw, int source, int ix, int iz, int y,
                                     int width, int plane, int fw, int fl, int depth) {
        int horizontal = (raw[source - 1] ? 1 : 0) + (raw[source + 1] ? 1 : 0)
            + (raw[source - width] ? 1 : 0) + (raw[source + width] ? 1 : 0);
        int vertical = (y > 0 && raw[source - plane] ? 1 : 0) + (y + 1 < depth && raw[source + plane] ? 1 : 0);
        boolean open = horizontal > 0 && horizontal + vertical >= 2;
        if (!open && ix >= 1 && ix + 2 < fw) open = bridges(raw, source, 1);
        if (!open && iz >= 1 && iz + 2 < fl) open = bridges(raw, source, width);
        if (!open && y >= 2 && y + 2 < depth) open = bridges(raw, source, plane);
        return open;
    }

    /** True when air on one side of {@code source} along {@code step} meets air two or three steps opposite. */
    private static boolean bridges(boolean[] raw, int source, int step) {
        boolean open = false;
        if (raw[source - step]) open = raw[source + 2 * step] || raw[source + 3 * step];
        if (!open && raw[source + step]) open = raw[source - 2 * step] || raw[source - 3 * step];
        if (!open && raw[source - 2 * step]) open = raw[source + 2 * step];
        return open;
    }

    /**
     * The small cave slice that can remain visible above the central chamber.
     * The caverns and dense graph end at {@link CavernCarver#CEILING}; only
     * original entrance paths reach above the chamber ceiling. Packed as
     * {@code ((y - AIR_MAX_Y) * nz + z) * nx + x}.
     */
    public boolean[] carveAboveCentralChamber(int x, int z, int nx, int nz) {
        int rawMin = CHAMBER_ROOF_MASK_MIN_Y;
        int rawMax = TunnelCarver.MAX_Y;
        int rawWidth = nx + 2 * HALO;
        int rawLength = nz + 2 * HALO;
        int rawDepth = rawMax - rawMin + 1;
        boolean[] raw = new boolean[rawWidth * rawLength * rawDepth];
        original.carveInto(raw, x - HALO, z - HALO, rawWidth, rawLength, rawMin, rawMax, null);

        int outputMin = CHAMBER_ROOF_OUTPUT_MIN_Y;
        int outputMax = TunnelCarver.MAX_Y;
        int outputDepth = outputMax - outputMin + 1;
        boolean[] result = new boolean[nx * nz * outputDepth];
        for (int y = outputMin; y <= outputMax; y++) {
            for (int iz = 0; iz < nz; iz++) {
                System.arraycopy(raw, ((y - rawMin) * rawLength + iz + HALO) * rawWidth + HALO,
                    result, ((y - outputMin) * nz + iz) * nx, nx);
            }
        }
        return result;
    }
}
