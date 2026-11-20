package com.ch3ddarch33se.thenull.verification;

import com.ch3ddarch33se.thenull.worldgen.CaveLighting;
import com.ch3ddarch33se.thenull.worldgen.CaveSettings;
import com.ch3ddarch33se.thenull.worldgen.CaveSystem;
import com.ch3ddarch33se.thenull.worldgen.CavernCarver;
import com.ch3ddarch33se.thenull.worldgen.CentralChamber;
import com.ch3ddarch33se.thenull.worldgen.TunnelCarver;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;

/**
 * Regression lock for deterministic world generation. Hashes every cave mask,
 * lichen state and chamber predicate for fixed seeds and chunks, then compares
 * the digests with the committed baseline. Any change to generated terrain,
 * intentional or not, fails this check until the baseline is regenerated with
 * {@code -Pthenull.updateGolden=true}.
 */
public final class WorldgenGoldenVerification {
    private static final long[] SEEDS = {123456789L, 0L, -1L, 987654321L};
    // Chamber interior, chamber edge, open terrain, and negative coordinates.
    private static final int[][] CHUNKS = {
        {0, 0}, {1, 0}, {-1, -1}, {5, -7}, {21, 0}, {-21, 3}, {15, 15}, {-16, 14},
        {22, 22}, {40, 40}, {-40, 33}, {128, 128}, {-128, -128}, {256, -256}, {31, -2}, {-3, 60}
    };
    private static final String BASELINE = "/worldgen-golden.properties";

    private WorldgenGoldenVerification() { }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();

        Map<String, String> digests = new LinkedHashMap<>();
        for (long seed : SEEDS) {
            CaveSettings settings = CaveSettings.DEFAULT;
            CaveSystem system = new CaveSystem(seed, settings);
            CaveLighting lights = new CaveLighting(seed, settings);
            MessageDigest carve = sha256();
            MessageDigest roof = sha256();
            MessageDigest lichen = sha256();
            for (int[] chunk : CHUNKS) {
                int x0 = chunk[0] * 16;
                int z0 = chunk[1] * 16;
                boolean[] caves = system.carve(x0 - 1, z0 - 1, 18, 18);
                update(carve, caves);
                update(roof, system.carveAboveCentralChamber(x0 - 1, z0 - 1, 18, 18));
                for (int wy = TunnelCarver.MIN_Y; wy <= TunnelCarver.MAX_Y; wy++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            int index = ((wy - TunnelCarver.MIN_Y) * 18 + z + 1) * 18 + x + 1;
                            if (!caves[index]) continue;
                            lichen.update(intBytes(Block.getId(lights.state(caves, index, 18, 18, x0 + x, wy, z0 + z))));
                        }
                    }
                }
            }
            MessageDigest region = sha256();
            update(region, new TunnelCarver(seed).carve(-70, 33, 96, 80));
            update(region, new TunnelCarver(seed, TunnelCarver.Profile.ECOSYSTEM).carve(-70, 33, 96, 80));
            MessageDigest rooms = sha256();
            system.carve(-64, -64, 128, 128, null, room -> rooms.update(room.toString().getBytes(StandardCharsets.UTF_8)),
                java.util.List.of());
            digests.put(seed + ".carve", hex(carve));
            digests.put(seed + ".roof", hex(roof));
            digests.put(seed + ".lichen", hex(lichen));
            digests.put(seed + ".region", hex(region));
            digests.put(seed + ".rooms", hex(rooms));
        }
        MessageDigest chamber = sha256();
        for (int y = CentralChamber.MIN_Y; y <= 0; y += 7) {
            for (int z = -400; z <= 400; z += 9) {
                for (int x = -400; x <= 400; x += 9) {
                    chamber.update((byte) ((CentralChamber.containsColumn(x, z) ? 1 : 0)
                        | (CentralChamber.isOrbShell(x, y, z) ? 2 : 0)
                        | (CentralChamber.orbMayIntersect(x & ~15, y & ~15, z & ~15) ? 4 : 0)
                        | (CentralChamber.sectionFullyInside(x & ~15, z & ~15) ? 8 : 0)
                        | (CentralChamber.sectionOutside(x & ~15, z & ~15) ? 16 : 0)
                        | (CentralChamber.sectionIsAir(y & ~15) ? 32 : 0)));
                }
            }
        }
        digests.put("chamber", hex(chamber));

        StringBuilder report = new StringBuilder();
        digests.forEach((key, value) -> report.append(key).append(" = ").append(value).append('\n'));
        Path reportPath = Path.of("build/reports/worldgen-golden.properties");
        Files.createDirectories(reportPath.getParent());
        Files.writeString(reportPath, report);

        if (Boolean.getBoolean("thenull.updateGolden")) {
            Files.writeString(Path.of("src/verification/resources/worldgen-golden.properties"), report);
            System.out.println("Updated worldgen golden baseline.");
            return;
        }
        Properties baseline = new Properties();
        try (InputStream stream = WorldgenGoldenVerification.class.getResourceAsStream(BASELINE)) {
            if (stream == null) throw new AssertionError("Missing " + BASELINE + "; run with -Pthenull.updateGolden=true");
            baseline.load(stream);
        }
        StringBuilder mismatches = new StringBuilder();
        digests.forEach((key, value) -> {
            if (!value.equals(baseline.getProperty(key))) mismatches.append(' ').append(key);
        });
        if (baseline.size() != digests.size()) mismatches.append(" (baseline key count differs)");
        if (!mismatches.isEmpty()) throw new AssertionError("World generation changed:" + mismatches);
        System.out.println("worldgen golden: " + digests.size() + " digests match\nautomated_result = PASSED");
    }

    private static MessageDigest sha256() throws Exception { return MessageDigest.getInstance("SHA-256"); }

    private static void update(MessageDigest digest, boolean[] mask) {
        byte[] packed = new byte[(mask.length + 7) / 8];
        for (int i = 0; i < mask.length; i++) if (mask[i]) packed[i >> 3] |= (byte) (1 << (i & 7));
        digest.update(intBytes(mask.length));
        digest.update(packed);
    }

    private static byte[] intBytes(int value) { return ByteBuffer.allocate(4).putInt(value).array(); }

    private static String hex(MessageDigest digest) { return HexFormat.of().formatHex(digest.digest()); }
}
