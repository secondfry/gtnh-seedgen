package seedgen;

import java.util.Random;
import rwg.util.CellNoise;
import rwg.util.NoiseGenerator;
import rwg.util.OpenSimplexNoise;
import rwg.util.PerlinNoise;

public final class RwgRiverNoiseCheck {
    public static void main(String[] args) {
        for (long seed : new long[]{0, 123456789L, -3183369762517804546L}) {
            check(seed, new PerlinNoise(seed));
            check(seed, new OpenSimplexNoise(seed));
        }
    }

    private static void check(long seed, NoiseGenerator noise) {
        CellNoise original = new CellNoise(seed, (short) 0);
        RwgRiverNoise updated = new RwgRiverNoise(seed, noise);
        Random random = new Random(seed);
        for (int i = 0; i < 30_000; i++) {
            int x = i < 8192 ? (i >> 6) - 64 : random.nextInt(60_000_001) - 30_000_000;
            int z = i < 8192 ? (i & 63) - 32 : random.nextInt(60_000_001) - 30_000_000;
            double warpedX = (x + noise.noise1(z / 240f) * 220f) / 1250D;
            double warpedZ = (z + noise.noise1(x / 240f) * 220f) / 1250D;
            for (double width : new double[]{50D / 300D, 50D / 1300D}) {
                float expected = original.border(warpedX, warpedZ, width, 1f);
                float actual = updated.strength(x, z, width);
                if (Float.floatToRawIntBits(expected) != Float.floatToRawIntBits(actual)) {
                    throw new AssertionError(x + ", " + z + ": expected " + expected + ", got " + actual);
                }
            }
        }
    }
}
