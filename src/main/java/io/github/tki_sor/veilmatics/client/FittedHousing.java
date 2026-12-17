package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.SeatCasting.Finish.*;
import io.github.tki_sor.veilmatics.client.SeatCasting.Piece;
import io.github.tki_sor.veilmatics.server.CellRackBlock;
import io.github.tki_sor.veilmatics.server.FinBankBlock;
import io.github.tki_sor.veilmatics.server.DraftStackBlock;
import io.github.tki_sor.veilmatics.server.DraughtDuctBlock;
import io.github.tki_sor.veilmatics.server.MoonCarouselBlock;
import io.github.tki_sor.veilmatics.server.ReturnCasingBlock;
import java.util.List;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

/// Select once-baked directional castings when compiling the chunk.
/// No per-frame block neighbors or per-combination models are needed.
@SuppressWarnings("deprecation")
final class FittedHousing implements BlockStateModel {
    private static final Direction[] SIDES = Direction.values();
    private final BlockStateModel source;
    private final BlockStateModelPart[][] parts;
    private final int flags;

    private interface Joint { int profile(BlockState state, BlockState adjacent, Direction face); }
    private final Joint joint;

    static FittedHousing jacket(BlockStateModel source, MachineSeats foundry) {
        var seam = List.of(new Piece(3,3,0,10,10,3.48f,IRON,false),
                new Piece(4,12.85f,0,2,.46f,3.30f,BLACK,false),
                new Piece(10,12.85f,0,2,.46f,3.30f,BLACK,false));
        var collar = List.of(new Piece(4,4,.8f,8,8,2.49f,BLACK,false),
                new Piece(4.42f,4.42f,0,7.16f,7.16f,.89f,IRON,false),
                new Piece(3.56f,3.56f,.87f,8.88f,8.88f,.91f,BRASS,false),
                new Piece(7,11.8f,1.72f,2,.68f,1.64f,TEAL,true));
        var fins = List.of(new Piece(3.66f,5.22f,2.34f,8.68f,5.56f,.9f,BLACK,false),
                new Piece(4.3f,6.8f,.56f,2.4f,2.4f,1.82f,BRASS,false),
                new Piece(9.3f,6.8f,.56f,2.4f,2.4f,1.82f,BRASS,false),
                new Piece(3.87f,5.92f,0,8.26f,4.16f,.72f,IRON,false));
        // A capped port wears a recessed dark blind flange and one low-key
        // copper locking bar. Its outline deliberately ends before the face.
        var blind = List.of(new Piece(4.25f,4.25f,1.58f,7.5f,7.5f,1.13f,IRON,true),
                new Piece(5.05f,5.05f,1.35f,5.9f,5.9f,.32f,BLACK,false),
                new Piece(5.95f,7.45f,1.08f,4.1f,1.1f,.33f,BRASS,true));
        var neck = List.of(new Piece(5,5,0,6,6,2.45f,IRON,false),
                new Piece(4.48f,4.48f,1.10f,7.04f,7.04f,1.02f,BRASS,false),
                new Piece(3.84f,3.84f,2.08f,8.32f,8.32f,.65f,BLACK,false),
                new Piece(7.05f,11.5f,1.1f,1.9f,.45f,.78f,BRASS,true));
        return new FittedHousing(source, foundry, List.of(seam, collar, fins, blind, neck), (state, neighbor, side) -> {
            if (!ReturnCasingBlock.open(state,side)) return 3;
            if (!ReturnCasingBlock.fits(state,neighbor,side)) return -1;
            var block = neighbor.getBlock();
            if (block instanceof DraughtDuctBlock) return 4;
            return block instanceof ReturnCasingBlock ? 0 : block instanceof FinBankBlock || block instanceof DraftStackBlock ? 2 : 1;
        });
    }

    static FittedHousing shelf(BlockStateModel source, MachineSeats foundry) {
        var rail = List.of(new Piece(5.5f,1,0,5,2.9f,1.45f,IRON,false),
                new Piece(6.8f,3.85f,0,2.4f,.45f,1.32f,BRASS,true));
        var dock = List.of(new Piece(5.52f,1.56f,-.8f,4.96f,2.6f,2.16f,BLACK,false),
                new Piece(6.62f,4.12f,-.82f,2.76f,.54f,2.42f,BRASS,true));
        var socket = List.of(new Piece(6.24f,6.24f,0,3.52f,3.52f,1.03f,BRASS,false));
        var shoe = List.of(new Piece(6.69f,6.69f,-1.85f,2.62f,2.62f,1.98f,IRON,false));
        return new FittedHousing(source, foundry, List.of(rail, dock, socket, shoe), (state, neighbor, side) -> {
            if (neighbor.getBlock() instanceof CellRackBlock) return side.getAxis().isHorizontal() ? 0 : 2;
            if (!(neighbor.getBlock() instanceof MoonCarouselBlock)) return -1;
            return side.getAxis().isHorizontal() ? 1 : side == Direction.DOWN ? 3 : 2;
        });
    }

    private FittedHousing(BlockStateModel source, MachineSeats foundry, List<List<Piece>> profiles, Joint joint) {
        this.source = source;
        this.joint = joint;
        parts = new BlockStateModelPart[profiles.size()][6];
        int bits = 0;
        for (int k = 0; k < profiles.size(); ++k) {
            for (var side : SIDES) {
                var oriented = profiles.get(k).stream().map(p -> aim(p, side)).toList();
                var shape = foundry.cast(oriented);
                parts[k][side.ordinal()] = shape;
                bits |= shape.materialFlags();
            }
        }
        flags = bits;
    }

    private static Piece aim(Piece p, Direction side) {
        return switch (side) {
            case NORTH -> p;
            case SOUTH -> p.mirrorDepth();
            case EAST -> p.turn();
            case WEST -> p.turn().turn().turn();
            case UP, DOWN -> new Piece(p.x(),side == Direction.UP ? 16-p.z()-p.d() : p.z(),p.y(),
                    p.w(),p.d(),p.h(),p.finish(),p.detail());
        };
    }

    @Override public void collectParts(BlockAndTintGetter world, BlockPos pos, BlockState state, RandomSource random,
                                       List<BlockStateModelPart> output) {
        if (world == null || pos == null) {
            source.collectParts(random, output);
            return;
        }
        source.collectParts(world, pos, state, random, output);
        var at = new BlockPos.MutableBlockPos();
        for (var side : SIDES) {
            var neighbor = world.getBlockState(at.setWithOffset(pos, side));
            int profile = joint.profile(state, neighbor, side);
            if (profile >= 0) output.add(parts[profile][side.ordinal()]);
        }
    }

    @Override public void collectParts(RandomSource random, List<BlockStateModelPart> output) {
        source.collectParts(random, output);
    }

    @Override public Material.Baked particleMaterial() { return source.particleMaterial(); }
    @Override public int materialFlags() { return source.materialFlags() | flags; }
    @Override public Material.Baked particleMaterial(BlockAndTintGetter world, BlockPos pos, BlockState state) {
        return source.particleMaterial(world, pos, state);
    }
    @Override public int materialFlags(BlockAndTintGetter world, BlockPos pos, BlockState state) {
        return source.materialFlags(world, pos, state) | flags;
    }
}
