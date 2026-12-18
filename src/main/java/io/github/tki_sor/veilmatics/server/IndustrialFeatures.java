package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

import static net.minecraft.world.level.block.Blocks.*;

/** Neighbouring chunks reproduce the same world-space anchors, clipping all writes locally. */
final class IndustrialFeatures {
    private final ChunkAccess chunk;
    private final long seed;
    private final int[] heights;
    private final BlockPos spawn;
    private final int x0, z0;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    private IndustrialFeatures(ChunkAccess chunk, long seed, int[] heights) {
        this.chunk = chunk;
        this.seed = seed;
        this.heights = heights;
        spawn = IndustrialGenerator.spawn(seed);
        x0 = chunk.getPos().getMinBlockX();
        z0 = chunk.getPos().getMinBlockZ();
    }

    static void decorate(ChunkAccess chunk, long seed, int[] heights) {
        var field = new IndustrialFeatures(chunk, seed, heights);
        field.veins();
        field.gallery(field.x0, field.z0, false);
        field.mineralPockets();
        field.meadows();
        field.trees();
    }

    private static long hash(long seed, int x, int z) {
        long v = seed + 0x9e3779b97f4a7c15L * x + 0x632be59bd9b4e019L * z;
        v = (v ^ v >>> 30) * 0xbf58476d1ce4e5b9L;
        v = (v ^ v >>> 27) * 0x94d049bb133111ebL;
        return v ^ v >>> 31;
    }

    private boolean local(int x, int z) {
        return (x >> 4) == (x0 >> 4) && (z >> 4) == (z0 >> 4);
    }

    private int surface(int x, int z) {
        return local(x, z) ? heights[(z & 15) * 16 + (x & 15)] : IndustrialGenerator.surface(seed, x, z);
    }

    private void put(int x, int y, int z, Block block) {
        put(x, y, z, block.defaultBlockState());
    }

    // buildTerrain owns this protochunk. The vanilla task primes heightmaps once after it returns.
    private void put(int x, int y, int z, BlockState state) {
        assert local(x, z);
        chunk.getSection(chunk.getSectionIndex(y)).setBlockState(x & 15, y & 15, z & 15, state, false);
    }

    private record Seam(Block rock, Block deep, int bottom, int top, int count, int length) {}
    private static final Seam[] SEAMS = {
            new Seam(COAL_ORE, DEEPSLATE_COAL_ORE, 2, 82, 10, 12),
            new Seam(IRON_ORE, DEEPSLATE_IRON_ORE, -36, 66, 10, 9),
            new Seam(COPPER_ORE, DEEPSLATE_COPPER_ORE, 12, 70, 7, 12),
            new Seam(GOLD_ORE, DEEPSLATE_GOLD_ORE, -55, 20, 3, 7),
            new Seam(REDSTONE_ORE, DEEPSLATE_REDSTONE_ORE, -58, 10, 5, 9),
            new Seam(LAPIS_ORE, DEEPSLATE_LAPIS_ORE, -45, 26, 2, 6),
            new Seam(DIAMOND_ORE, DEEPSLATE_DIAMOND_ORE, -59, -15, 2, 4),
            new Seam(EMERALD_ORE, DEEPSLATE_EMERALD_ORE, 18, 98, 1, 2),
            new Seam(GRAVEL, GRAVEL, 2, 60, 5, 17)
    };

    // A short random walk rather than a scan of the stone volume. Each step stays within 4 of the anchor.
    private void veins() {
        for (int ax = x0 - 16; ax <= x0 + 16; ax += 16) {
            for (int az = z0 - 16; az <= z0 + 16; az += 16) {
                long base = hash(seed ^ 0xe602dL, ax, az);
                int attempt = 0;
                for (Seam seam : SEAMS) {
                    for (int i = 0; i < seam.count; i++) {
                        long h = hash(base, ++attempt, 31);
                        int cx = ax + ((int) h & 15), cz = az + ((int) (h >>> 4) & 15);
                        if (cx < x0 - 4 || cx > x0 + 19 || cz < z0 - 4 || cz > z0 + 19) continue;
                        int cy = seam.bottom + (int) ((h >>> 8) % (seam.top - seam.bottom + 1));
                        int x = cx, y = cy, z = cz;
                        for (int j = 0; j < seam.length; j++) {
                            if (local(x, z)) {
                                var state = chunk.getBlockState(pos.set(x, y, z));
                                if (state.is(STONE) || state.is(DEEPSLATE)) put(x, y, z, y < 0 ? seam.deep : seam.rock);
                            }
                            h = hash(h, j, attempt);
                            x = Math.clamp(x + (int) ((h >>> 1) % 3) - 1, cx - 4, cx + 4);
                            z = Math.clamp(z + (int) ((h >>> 9) % 3) - 1, cz - 4, cz + 4);
                            y = Math.clamp(y + (int) ((h >>> 17) % 3) - 1, cy - 4, cy + 4);
                        }
                    }
                }
            }
        }
    }

    // Each 64-block cell can contain a winding walk-in gallery, with space left for its full footprint.
    // A tree whose trunk is outside this chunk uses the same geometry to test its footing.
    private boolean gallery(int originX, int originZ, boolean queryRoot) {
        int gx = originX & ~63, gz = originZ & ~63;
        long h = hash(seed ^ 0x76132L, gx, gz);
        if ((h & 3) == 0) return false;
        int x = gx + 27 + (int) ((h >>> 4) % 10), z = gz + 27 + (int) ((h >>> 10) % 10);
        if (nearSpawn(x, z, 35)) return false;
        int y = surface(x, z);
        if (y < 68) return false;
        int maxX = queryRoot ? originX : originX + 15;
        int maxZ = queryRoot ? originZ : originZ + 15;
        int sign = (h & 4) == 0 ? -1 : 1;
        for (int step = 0; step <= 21; step++) {
            int bend = (int) Math.round(3.7 * Math.sin(step * 0.27 + (h & 7)));
            int cx = x + ((h & 8) == 0 ? step * sign : bend);
            int cz = z + ((h & 8) != 0 ? step * sign : bend);
            int cy = y + 1 - (step * 2 / 3);
            int radius = step >= 16 ? 4 : 2;
            for (int px = Math.max(originX, cx - radius); px <= Math.min(maxX, cx + radius); px++) {
                for (int pz = Math.max(originZ, cz - radius); pz <= Math.min(maxZ, cz + radius); pz++) {
                    int d = (px - cx) * (px - cx) + (pz - cz) * (pz - cz);
                    int top = surface(px, pz);
                    if (d > radius * radius || top <= Math.max(64,IndustrialTerrain.waterline(seed,px,pz)+1)) continue;
                    int floor = cy - 1 + (d > 6 ? 1 : 0);
                    int ceiling = Math.min(top, cy + radius - d / radius);
                    if (queryRoot) {
                        if (ceiling == top && floor <= top) return true;
                        continue;
                    }
                    for (int py = ceiling; py >= floor; py--) put(px, py, pz, AIR);
                    if (step == 0 && d <= 2 && floor <= ceiling && ceiling == top
                            && ((h & 8) == 0 ? px - cx : pz - cz) == -sign) {
                        exposeLode(px, floor - 1, pz);
                    }
                    if (step >= 16 && top > cy && (hash(h, px, pz) & 7) == 0) {
                        put(px, floor - 1, pz, (h & 32) == 0 ? IRON_ORE : COPPER_ORE);
                    }
                }
            }
        }
        return false;
    }

    /// 洞口向外一格的横向门槛最多三块。只替换已露天的土石，原有矿脉不改种。
    private void exposeLode(int x, int y, int z) {
        if (nearSpawn(x, z, 40) || y < chunk.getMinY() || y >= chunk.getMaxY()) return;
        var ground = chunk.getBlockState(pos.set(x, y, z));
        if (!ground.is(DIRT) && !ground.is(STONE)) return;
        var material = DeepLodes.at(seed, x, z).material();
        if (material == DeepLodes.Material.IRON) put(x, y, z, IRON_ORE);
        else if (material == DeepLodes.Material.COPPER) put(x, y, z, COPPER_ORE);
    }

    // One potential outcrop per 96-block region. Water, steep ground and the spawn clearing stay untouched.
    private boolean outcrop(int originX, int originZ, boolean queryRoot) {
        int gx = Math.floorDiv(originX, 96) * 96, gz = Math.floorDiv(originZ, 96) * 96;
        int maxX = queryRoot ? originX : originX + 15;
        int maxZ = queryRoot ? originZ : originZ + 15;
        long h = hash(seed + 5271, gx, gz);
        int cx = gx + 5 + (int) ((h >>> 1) % 86);
        int cz = gz + 5 + (int) ((h >>> 10) % 86);
        if ((h & 1) == 0 && !nearSpawn(cx, cz, 23)
                && cx >= originX - 3 && cx <= maxX + 3 && cz >= originZ - 3 && cz <= maxZ + 3) {
            int top = surface(cx, cz);
            if (top >= Math.max(65,IndustrialTerrain.waterline(seed,cx,cz)+2)) {
                for (int x = Math.max(cx - 3, originX); x <= Math.min(cx + 3, maxX); x++) {
                    for (int z = Math.max(cz - 3, originZ); z <= Math.min(cz + 3, maxZ); z++) {
                        long detail = hash(h, x, z);
                        int d = (x - cx) * (x - cx) + (z - cz) * (z - cz);
                        int y = surface(x, z);
                        if (d > 7 + (detail & 3) || y <= Math.max(63,IndustrialTerrain.waterline(seed,x,z)) || Math.abs(y - top) > 2) continue;
                        if (queryRoot) return true;
                        if (!chunk.getBlockState(pos.set(x, y, z)).is(GRASS_BLOCK)) continue;
                        put(x, y - 1, z, SMOOTH_BASALT);
                        put(x, y, z, CALCITE);
                        if (d <= 2 && (d == 0 || (detail & 4) != 0)) {
                            put(x, y + 1, z, BUDDING_AMETHYST);
                            put(x, y + 2, z, AMETHYST_CLUSTER);
                        } else if (d <= 4) {
                            put(x, y + 1, z, (detail & 8) == 0 ? AMETHYST_BLOCK : CALCITE);
                        }
                    }
                }
            }
        }

        return false;
    }

    private void mineralPockets() {
        outcrop(x0, z0, false);
        // Small deep reservoirs contain enough sources for a portal. No surface fire or flowing edges.
        int gx = x0 & ~63;
        int gz = z0 & ~63;
        long h = hash(seed + 7689, gx, gz);
        if ((h & 1) == 0) return;
        int cx = gx + 6 + (int) ((h >>> 1) % 52);
        int cz = gz + 6 + (int) ((h >>> 9) % 52);
        int y = -32 + (int) ((h >>> 17) % 9);
        for (int x = Math.max(cx - 5, x0); x <= Math.min(cx + 5, x0 + 15); x++) {
            for (int z = Math.max(cz - 5, z0); z <= Math.min(cz + 5, z0 + 15); z++) {
                int d = (x - cx) * (x - cx) + (z - cz) * (z - cz);
                if (d > 21 + (hash(h, x, z) & 3)) continue;
                put(x, y, z, d <= 11 ? LAVA : SMOOTH_BASALT);
                for (int dy = 1; dy <= (d < 13 ? 3 : 2); dy++) put(x, y + dy, z, AIR);
            }
        }
    }

    private void meadows() {
        for (int x = x0; x < x0 + 16; x++) {
            for (int z = z0; z < z0 + 16; z++) {
                if (nearSpawn(x, z, 6)) continue;
                int y = surface(x, z);
                long h = hash(seed ^ 0xf340L, x, z);
                if (y == 62 && (h & 3) == 0 && (surface(x + 1, z) < 62 || surface(x - 1, z) < 62
                        || surface(x, z + 1) < 62 || surface(x, z - 1) < 62)) {
                    put(x, y, z, SAND);
                    for (int i = 1; i <= 2 + ((h >>> 3) & 1); i++) put(x, y + i, z, SUGAR_CANE);
                }
                if (y < 64 || (h & 7) != 0 || !chunk.getBlockState(pos.set(x, y, z)).is(GRASS_BLOCK)) continue;
                long patch = hash(seed + 29, x >> 3, z >> 3);
                Block plant = SHORT_GRASS;
                if ((patch & 15) == 0 && (h & 8) == 0) {
                    plant = switch ((int) (patch >>> 8) & 7) {
                        case 0 -> PUMPKIN;
                        case 1 -> MELON;
                        case 2 -> SWEET_BERRY_BUSH;
                        case 3 -> CORNFLOWER;
                        case 4 -> POPPY;
                        default -> DANDELION;
                    };
                } else if ((h & 120) == 0) {
                    plant = (patch & 1) == 0 ? AZURE_BLUET : DANDELION;
                }
                put(x, y + 1, z, plant);
            }
        }
    }

    private boolean nearSpawn(int x, int z, int distance) {
        int dx = x - spawn.getX(), dz = z - spawn.getZ();
        return Math.abs(dx) <= distance && Math.abs(dz) <= distance
                && dx * dx + dz * dz <= distance * distance;
    }

    private void trees() {
        for (int ax = Math.floorDiv(x0 - 2, 6) * 6; ax <= x0 + 17; ax += 6) {
            for (int az = Math.floorDiv(z0 - 2, 6) * 6; az <= z0 + 17; az += 6) {
                long h = hash(seed + 811, ax, az);
                int x = ax + 1 + ((int) h & 3), z = az + 1 + ((int) (h >>> 2) & 3);
                boolean forest = IndustrialGenerator.forest(seed, x, z);
                if (((h >>> 4) & 15) >= (forest ? 12 : 2) || nearSpawn(x, z, 9 + ((int) (h >>> 15) & 3))) continue;
                int y = surface(x, z);
                if (y <= Math.max(64,IndustrialTerrain.waterline(seed,x,z)) || !local(x, z) && (gallery(x, z, true) || outcrop(x, z, true))) continue;
                boolean birch = (h & 768) == 0;
                int top = y + 4 + (int) ((h >>> 10) % 3) + (birch ? 1 : 0);
                if (local(x, z)) {
                    if (!chunk.getBlockState(pos.set(x, y, z)).is(GRASS_BLOCK)) continue;
                    put(x, y, z, DIRT);
                    for (int i = y + 1; i <= top; i++) put(x, i, z, birch ? BIRCH_LOG : OAK_LOG);
                }
                BlockState leaves = (birch ? BIRCH_LEAVES : OAK_LEAVES).defaultBlockState();
                for (int dy = -2; dy <= 1; dy++) {
                    int r = dy < 0 ? 2 : 1;
                    for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                        int px = x + dx, pz = z + dz;
                        if (!local(px, pz)) continue;
                        if (Math.abs(dx) == r && Math.abs(dz) == r && (dy == 1 || (hash(h + dy, px, pz) & 1) == 0)) continue;
                        int distance = Math.abs(dx) + Math.abs(dz) + Math.max(0, dy);
                        if (distance == 0 || !chunk.getBlockState(pos.set(px, top + dy, pz)).isAir()) continue;
                        put(px, top + dy, pz, leaves.setValue(LeavesBlock.DISTANCE, distance));
                    }
                }
            }
        }
    }
}
