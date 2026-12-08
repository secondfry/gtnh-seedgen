package seedgen;

import java.util.Random;
import rwg.util.CellNoise;
import rwg.util.NoiseGenerator;

final class RwgRiverNoise {
    private static final double SQRT_2 = 1.4142135623730950488;
    private final long seed, offset;
    private final NoiseGenerator noise;
    private final double[] cellX = new double[25], cellZ = new double[25];
    private int windowX, windowZ, lastX, lastZ;
    private boolean hasWindow, hasSample;
    private double lastDistance;

    RwgRiverNoise(long seed, NoiseGenerator noise) {
        this.noise = noise;
        this.seed = seed;
        offset = new Random(seed).nextLong();
    }

    float strength(int x, int z, double width) {
        if (!hasSample || x != lastX || z != lastZ) {
            lastDistance = borderDistance(
                    (x + noise.noise1(z / 240f) * 220f) / 1250D,
                    (z + noise.noise1(x / 240f) * 220f) / 1250D);
            lastX = x;
            lastZ = z;
            hasSample = true;
        }
        return lastDistance < width ? (float) (lastDistance / width) - 1f : 0f;
    }

    // RWG's CellNoise scans the same 5x5 Voronoi window for nearby columns.
    private double borderDistance(double x, double z) {
        int centerX = x > 0 ? (int) x : (int) x - 1;
        int centerZ = z > 0 ? (int) z : (int) z - 1;
        if (!hasWindow || windowX != centerX || windowZ != centerZ) {
            int index = 0;
            for (int dz = -2; dz <= 2; dz++) {
                for (int dx = -2; dx <= 2; dx++) {
                    int cx = centerX + dx, cz = centerZ + dz;
                    cellX[index] = cx + CellNoise.valueNoise2D(cx, cz, seed);
                    cellZ[index] = cz + CellNoise.valueNoise2D(cx, cz, offset);
                    index++;
                }
            }
            windowX = centerX;
            windowZ = centerZ;
            hasWindow = true;
        }
        double nearest = Double.POSITIVE_INFINITY, next = Double.POSITIVE_INFINITY;
        for (int i = 0; i < cellX.length; i++) {
            double dx = cellX[i] - x, dz = cellZ[i] - z;
            double distance = dx * dx + dz * dz;
            if (distance < nearest) {
                next = nearest;
                nearest = distance;
            } else if (distance < next) {
                next = distance;
            }
        }
        // The original distance transform preserves order, so only the two minima need it.
        return Math.sqrt(next) / SQRT_2 - Math.sqrt(nearest) / SQRT_2;
    }
}
