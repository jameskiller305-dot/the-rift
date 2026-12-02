package dev.therift;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Lantern;

/** Builds the Nightshade castle: outer wall, 4 corner towers, central keep (boss arena). Entrance faces +Z (south). */
public final class Castle {

    private final World w;
    private final int cx, cz, base;

    private Castle(World w, int cx, int cz, int base) {
        this.w = w; this.cx = cx; this.cz = cz; this.base = base;
    }

    public static void build(World w, int cx, int cz, int base) {
        new Castle(w, cx, cz, base).run();
    }

    private void set(int x, int y, int z, Material m) {
        w.getBlockAt(cx + x, base + y, cz + z).setType(m, false);
    }

    private void fill(int x1, int y1, int z1, int x2, int y2, int z2, Material m) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++)
                    set(x, y, z, m);
    }

    private void run() {
        final Material PB = Material.POLISHED_BLACKSTONE_BRICKS;

        // 1. foundation + courtyard floor
        for (int x = -24; x <= 24; x++) {
            for (int z = -24; z <= 24; z++) {
                int top = w.getHighestBlockYAt(cx + x, cz + z);
                for (int y = top + 1; y <= base - 2; y++)
                    w.getBlockAt(cx + x, y, cz + z).setType(Material.BLACKSTONE, false);
                set(x, -1, z, ((x + z) & 1) == 0 ? Material.POLISHED_BLACKSTONE : PB);
                fill(x, 0, z, x, 36, z, Material.AIR);
            }
        }

        // 2. outer wall (thickness 2, height 10) + crenellations
        for (int x = -22; x <= 22; x++) {
            for (int z = -22; z <= 22; z++) {
                int m = Math.max(Math.abs(x), Math.abs(z));
                if (m < 21) continue;
                fill(x, 0, z, x, 9, z, PB);
                if (m == 22 && ((x + z) & 1) == 0) set(x, 10, z, PB);
            }
        }
        // gate (south) + frame
        fill(-2, 0, 21, 2, 5, 22, Material.AIR);
        fill(-3, 0, 21, -3, 6, 22, Material.CHISELED_POLISHED_BLACKSTONE);
        fill(3, 0, 21, 3, 6, 22, Material.CHISELED_POLISHED_BLACKSTONE);
        fill(-2, 6, 21, 2, 6, 22, Material.CHISELED_POLISHED_BLACKSTONE);

        // 3. corner towers
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                tower(22 * sx, 22 * sz);
            }
        }

        // 4. central keep
        fill(-10, 0, -10, 10, 20, 10, PB);
        fill(-8, 0, -8, 8, 19, 8, Material.AIR);
        fill(-2, 0, 9, 2, 5, 10, Material.AIR);                       // keep door
        fill(-3, 0, 9, -3, 6, 10, Material.CHISELED_POLISHED_BLACKSTONE);
        fill(3, 0, 9, 3, 6, 10, Material.CHISELED_POLISHED_BLACKSTONE);
        fill(-2, 6, 9, 2, 6, 10, Material.CHISELED_POLISHED_BLACKSTONE);
        for (int x = -10; x <= 10; x++)
            for (int z = -10; z <= 10; z++)
                if (Math.max(Math.abs(x), Math.abs(z)) == 10 && ((x + z) & 1) == 0) set(x, 21, z, PB);
        // windows
        for (int s = -1; s <= 1; s += 2) {
            for (int o = -1; o <= 1; o += 2) {
                fill(5 * o - 1, 8, 9 * s, 5 * o, 12, 10 * s, Material.PURPLE_STAINED_GLASS);   // N/S walls
                fill(9 * s, 8, 5 * o - 1, 10 * s, 12, 5 * o, Material.PURPLE_STAINED_GLASS);   // E/W walls
            }
        }
        // interior floor
        for (int x = -8; x <= 8; x++) {
            for (int z = -8; z <= 8; z++) {
                Material f = (x == 0 || z == 0) ? Material.CRYING_OBSIDIAN
                        : (Math.max(Math.abs(x), Math.abs(z)) % 3 == 0 ? Material.POLISHED_DEEPSLATE : Material.DEEPSLATE_TILES);
                set(x, -1, z, f);
            }
        }
        set(0, -1, 0, Material.CRYING_OBSIDIAN); // marker: castle exists
        // pillars + lanterns
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                fill(5 * sx, 0, 5 * sz, 5 * sx, 19, 5 * sz, PB);
                set(4 * sx, 0, 5 * sz, Material.SOUL_LANTERN);
                hangingLantern(3 * sx, 19, 3 * sz);
            }
        }

        // 5. path + lamp posts
        fill(-1, -1, 11, 1, -1, 21, Material.GILDED_BLACKSTONE);
        for (int z = 12; z <= 20; z += 4) {
            for (int sx = -1; sx <= 1; sx += 2) {
                set(3 * sx, 0, z, Material.POLISHED_BLACKSTONE_BRICK_WALL);
                set(3 * sx, 1, z, Material.POLISHED_BLACKSTONE_BRICK_WALL);
                set(3 * sx, 2, z, Material.SOUL_LANTERN);
            }
        }
    }

    private void tower(int tx, int tz) {
        final Material DB = Material.DEEPSLATE_BRICKS;
        fill(tx - 3, 0, tz - 3, tx + 3, 19, tz + 3, DB);
        fill(tx - 2, 0, tz - 2, tx + 2, 19, tz + 2, Material.AIR);
        // windows
        for (int y = 9; y <= 11; y++) {
            set(tx + 3, y, tz, Material.PURPLE_STAINED_GLASS);
            set(tx - 3, y, tz, Material.PURPLE_STAINED_GLASS);
            set(tx, y, tz + 3, Material.PURPLE_STAINED_GLASS);
            set(tx, y, tz - 3, Material.PURPLE_STAINED_GLASS);
        }
        // roof: overhang + pyramid + beacon rod
        fill(tx - 4, 20, tz - 4, tx + 4, 20, tz + 4, DB);
        for (int k = 0; k <= 3; k++) {
            int half = 3 - k;
            fill(tx - half, 21 + k, tz - half, tx + half, 21 + k, tz + half, Material.DEEPSLATE_TILES);
        }
        set(tx, 25, tz, Material.END_ROD);
        set(tx, 26, tz, Material.SOUL_LANTERN);
    }

    private void hangingLantern(int x, int y, int z) {
        Block b = w.getBlockAt(cx + x, base + y, cz + z);
        Lantern d = (Lantern) Material.SOUL_LANTERN.createBlockData();
        d.setHanging(true);
        b.setBlockData(d, false);
    }
}
