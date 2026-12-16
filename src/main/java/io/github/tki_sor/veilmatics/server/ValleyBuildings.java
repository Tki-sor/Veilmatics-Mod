package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.ValleyTerrain.*;
import static io.github.tki_sor.veilmatics.server.ValleyWorks.BASE;
import static net.minecraft.core.Direction.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;

/// Open factory: the only full-width roofs are over the tool yard, not the machinery.
final class ValleyBuildings {
    private ValleyBuildings() {}

    /// An owner may already have placed a block by the time the last tower
    /// enters simulation. Decline the whole job rather than flattening it.
    static boolean clear(ServerLevel level) {
        var at = new BlockPos.MutableBlockPos();
        for (int x = -43; x <= 36; x++) for (int z = -17; z <= 34; z++) {
            if (!upper(x, z) && !lower(x, z)) continue;
            int y = lower(x, z) ? LOWER : DATUM;
            if (level.getBlockState(at.set(x, y, z)) != apron(x, z)
                    || !level.getBlockState(at.set(x, y - 1, z)).is(Blocks.STONE)) return false;
            for (int h = 1; h <= 12; h++) if (!level.getBlockState(at.set(x, y + h, z)).isAir()) return false;
        }
        for (int x = QUAY + 1; x < -6; x++) for (int z = WALK - 1; z <= WALK + 1; z++) {
            for (int y = surface(x, z) + 1; y <= walkway(x) + 3; y++) {
                var state = level.getBlockState(at.set(x, y, z));
                if (!state.isAir() && !state.is(Blocks.WATER)) return false;
            }
        }
        return true;
    }

    static void build(ServerLevel level) {
        floor(level);
        catwalk(level);
        access(level);
        toolhouse(level);
    }

    private static BlockState lens() {
        return INSET_LAMP.get().defaultBlockState().setValue(WorkLampBlock.FACING, UP);
    }

    /// Same canonical state in terrain generation and commissioning checks.
    static BlockState apron(int x, int z) {
        boolean bay = lower(x, z) ? x >= -40 && x < -32 && z >= -10 && z < 0
                : (x >= 0 && x < 18 || x >= 20 && x < 34) && z >= -10 && z < 6;
        return bay ? BAY_PANEL.get().defaultBlockState().setValue(BayPanelBlock.CORNER, BayPanelBlock.grid(x, z))
                : MILL_FLOOR.get().defaultBlockState();
    }

    private static void floor(ServerLevel level) {
        var deck = SERVICE_DECK.get().defaultBlockState().setValue(ServiceDeckBlock.AXIS, Direction.Axis.X);
        var lens = lens();
        for (int x = -43; x <= 34; x++) for (int z = -17; z <= 34; z++) {
            boolean west = lower(x, z);
            if (!west && !upper(x, z)) continue;
            BlockState ground = null;
            if (west) {
                if (z == -11 && x > -42 && x < -31 || z == 4 && x > -39) ground = deck;
                if (x == -42 && z % 5 == 0 || x == -33 && (z == 4 || z == -8 || z == -4)) ground = lens;
            } else {
                if (z == -2 && x > 1 && x < 19 && (x < 12 || x > 14) || z == 10 && x > -3 && x < 18) ground = deck;
                if (z == 4 && x < -1 || z == -12 && x >= 0 && x <= 12) ground = deck;
                // Small pools to either side of the installed line, not
                // another stripe travelling through the actual cargo.
                if ((z == -7 && (x == 2 || x == 8 || x == 13 || x == 16))
                        || (z == -2 && (x == 4 || x == 10 || x == 17))
                        || (z == 4 && (x == 4 || x == 10 || x == 16 || x == 21 || x == 28))
                        || (z == 10 && (x == 2 || x == 12 || x == 25))) ground = lens;
                if ((x == -3 || x == 19 || x == 32) && (z == -10 || z == 0 || z == 10)
                        || (z == -11 || z == 7) && (x == 1 || x == 8 || x == 15 || x == 24)
                        || x == -1 && (z == -8 || z == -4) || x == 18 && z == 7 || x == 33 && (z == 1 || z == 3)) ground = lens;
            }
            if (ground == null) continue;
            var pos = new BlockPos(x, west ? LOWER : DATUM, z);
            level.setBlock(pos, ground, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    private static void pier(ServerLevel level, BlockPos foot, int count) {
        for (int i = 0; i < count; i++) {
            var at = foot.above(i);
            var state = PIER_COLUMN.get().defaultBlockState().setValue(BlockStateProperties.WATERLOGGED,
                    level.getFluidState(at).is(Fluids.WATER));
            level.setBlockAndUpdate(at, PierColumnBlock.fitted(state, level, at));
        }
    }

    private static void beam(ServerLevel level, BlockPos at, Direction.Axis axis) {
        var state = GALLERY_TRUSS.get().defaultBlockState().setValue(GalleryTrussBlock.AXIS, axis);
        level.setBlockAndUpdate(at, state);
    }

    private static void lamp(ServerLevel level, BlockPos at, Direction side) {
        level.setBlockAndUpdate(at, WORK_LAMP.get().defaultBlockState().setValue(WorkLampBlock.FACING, side));
    }

    /// Keep the light and the sightline to the side. Neither the mast nor
    /// the mirror occupies a berth, a lifting clearance or the expansion jig.
    private static void heron(ServerLevel level, BlockPos foot, Direction side, boolean watch) {
        pier(level, foot, 3);
        var light = HERON_LAMP.get().defaultBlockState().setValue(HeronLampBlock.FACING, side);
        if (watch) light = light.setValue(HeronLampBlock.AIM, HeronLampBlock.OUTBOARD);
        level.setBlockAndUpdate(foot.above(3), light);
    }

    private static void railing(ServerLevel level, BlockPos at) {
        var state = GUARD_RAIL.get().defaultBlockState();
        level.setBlockAndUpdate(at, Block.updateFromNeighbourShapes(state, level, at));
    }

    private static void catwalk(ServerLevel level) {
        var deck = SERVICE_DECK.get().defaultBlockState().setValue(ServiceDeckBlock.AXIS, Direction.Axis.X);
        for (int x = QUAY + 1; x < -6; x++) {
            int height = walkway(x);
            for (int z = WALK - 1; z <= WALK + 1; z++) {
                var top = new BlockPos(x, height, z);
                level.setBlockAndUpdate(top, deck);
                if (z == WALK) {
                    if (height < walkway(x + 1)) level.setBlockAndUpdate(top.above(),
                            Blocks.POLISHED_DEEPSLATE_SLAB.defaultBlockState());
                    continue;
                }
                if (height > walkway(x - 1)) {
                    int first = surface(x, z) + 1;
                    pier(level, new BlockPos(x, first, z), height - first);
                } else {
                    beam(level, top.below(), Direction.Axis.X);
                }
                if (x == -29 || x == -20 || x == -11) {
                    pier(level, top.above(), 1);
                    lamp(level, top.above(2), UP);
                } else railing(level, top.above());
            }
        }
    }

    private static void access(ServerLevel level) {
        var steel = MILL_FLOOR.get().defaultBlockState();
        level.setBlockAndUpdate(ValleyWorks.INPUT.below(), steel);
        for (int z = -8; z <= -7; z++) level.setBlockAndUpdate(new BlockPos(QUAY, LOWER + 1, z), steel);
        for (int z = -12; z <= 6; z++) {
            if (Math.abs(z - WALK) > 1 && Math.abs(z - ROPE) > 3)
                railing(level, new BlockPos(QUAY, LOWER + 1, z));
            if (Math.abs(z - WALK) > 1 && Math.abs(z - ROPE) > 2)
                railing(level, new BlockPos(-6, DATUM + 1, z));
        }
        // Dock lights sit off the line of sight to the moving hanger.
        heron(level, ValleyWorks.INPUT.north().below(), SOUTH, true);
        heron(level, BASE.offset(6, 1, -10), SOUTH, false);
        heron(level, BASE.offset(15, 1, -10), SOUTH, true);
        heron(level, BASE.offset(18, 1, 5), WEST, true);
        heron(level, BASE.offset(35, 1, 1), SOUTH, true);
        for (var at : new BlockPos[] {BASE.offset(-1, 1, -8), BASE.offset(18, 1, -3)}) {
            pier(level, at, 3);
            lamp(level, at.above(3), UP);
        }
        for (int x : new int[] {-41, -32}) pier(level, new BlockPos(x, LOWER + 1, -11), 4);
        for (int x = -40; x <= -33; x++) beam(level, new BlockPos(x, LOWER + 4, -11), Direction.Axis.X);
        for (int x : new int[] {-39, -34}) lamp(level, new BlockPos(x, LOWER + 3, -11), DOWN);
    }

    private static void toolhouse(ServerLevel level) {
        // An open-sided northern apron leaves the entire ground-copy rectangle
        // and enough space for its half-turn counterpart clear.
        for (int x : new int[] {20, 26, 32}) {
            for (int z : new int[] {-14, -5}) pier(level, BASE.offset(x, 1, z), 5);
            for (int z = -13; z <= -6; z++) beam(level, BASE.offset(x, 5, z), Direction.Axis.Z);
        }
        for (int z : new int[] {-14, -5})
            for (int x = 21; x <= 31; x++) if (x != 26) beam(level, BASE.offset(x, 5, z), Direction.Axis.X);
        var grate = SERVICE_DECK.get().defaultBlockState().setValue(ServiceDeckBlock.AXIS, Direction.Axis.X);
        for (int x = 20; x <= 32; x++) for (int z = -14; z <= -5; z++) {
            boolean clerestory = z == -10 || z == -9;
            var roof = clerestory ? Blocks.GLASS.defaultBlockState()
                    : z == -5 || z == -14 ? grate : MILL_FLOOR.get().defaultBlockState();
            level.setBlockAndUpdate(BASE.offset(x, 6, z), roof);
        }
        for (int x : new int[] {22, 24, 28, 30}) lamp(level, BASE.offset(x, 4, -5), DOWN);
    }
}
