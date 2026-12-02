package dev.therift;

import org.bukkit.Material;
import org.bukkit.block.Biome;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;
import org.bukkit.util.noise.SimplexOctaveGenerator;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Random;

/** Dark underworld terrain: deepslate + blackstone hills, lava lakes, bedrock floor (no void). */
public final class RiftGenerator extends ChunkGenerator {

    public static final int SEA = 40;
    private SimplexOctaveGenerator noise;

    @Override
    public void generateNoise(@NotNull WorldInfo info, @NotNull Random random, int chunkX, int chunkZ, @NotNull ChunkData data) {
        if (noise == null) {
            noise = new SimplexOctaveGenerator(info.getSeed(), 6);
            noise.setScale(1.0 / 90.0);
        }
        int min = info.getMinHeight();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int wx = chunkX * 16 + x, wz = chunkZ * 16 + z;
                double n = noise.noise(wx, wz, 0.5, 0.5, true);
                int height = (int) (52 + n * 24);
                for (int y = min; y <= Math.max(height, SEA); y++) {
                    Material m;
                    if (y == min) m = Material.BEDROCK;
                    else if (y > height) m = Material.LAVA;
                    else if (y < height - 5) m = Material.DEEPSLATE;
                    else if (y < height) m = Material.BLACKSTONE;
                    else {
                        int h = Math.floorMod(wx * 31 + wz * 17, 7);
                        m = h == 0 ? Material.SMOOTH_BASALT : h == 1 ? Material.SOUL_SOIL : Material.BLACKSTONE;
                    }
                    data.setBlock(x, y, z, m);
                }
            }
        }
    }

    @Override
    public BiomeProvider getDefaultBiomeProvider(@NotNull WorldInfo info) {
        return new BiomeProvider() {
            @Override
            public @NotNull Biome getBiome(@NotNull WorldInfo w, int x, int y, int z) { return Biome.DEEP_DARK; }
            @Override
            public @NotNull List<Biome> getBiomes(@NotNull WorldInfo w) { return List.of(Biome.DEEP_DARK); }
        };
    }
}
