package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.FinBankBlock;
import io.github.tki_sor.veilmatics.server.FloatSwitchBlock;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.PenstockBlock;
import io.github.tki_sor.veilmatics.server.PipeFitting;
import io.github.tki_sor.veilmatics.server.SaddlePipeBlock;
import io.github.tki_sor.veilmatics.server.ShuttleValveBlock;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

/// Hydraulic plan symbols. Read only the server's paper: a stub is a fitting,
/// never a flow direction. Port colors are applied afterwards by the atlas.
final class HydroTile {
    private static final Direction[] SIDES = Direction.values();
    private static final int PAPER = 0xff213542, IVORY = WorkshopTrim.PAPER, COPPER = WorkshopTrim.COPPER;
    private HydroTile() {}

    static @Nullable Direction mount(BlockState state) {
        var block = state.getBlock();
        if (block instanceof PipeFitting.Support || block instanceof FloatSwitchBlock || block instanceof FinBankBlock)
            return state.getValueOrElse(BlockStateProperties.FACING, null);
        return null;
    }

    private static int sockets(BlockState state) {
        var block = state.getBlock();
        if (block instanceof SaddlePipeBlock) return SaddlePipeBlock.sockets(state);
        if (block instanceof ShuttleValveBlock) return ShuttleValveBlock.sockets(state);
        if (!(block instanceof FluidPipeBlock || block instanceof PenstockBlock)) return -1;
        int mask = 0;
        for (var dir : SIDES)
            if (state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(dir))) mask |= bit(dir);
        return mask;
    }

    private static int bit(Direction face) {
        return 1 << face.ordinal();
    }

    private static Component face(Direction side) {
        return Component.translatable("factory.veilmatics.side." + side.getSerializedName());
    }

    private static Component text(String name, Object... args) {
        return Component.translatable("module.veilmatics.atlas.hydro." + name, args);
    }

    static @Nullable Component tip(BlockState state) {
        var toward = mount(state);
        if (toward != null) return text("mount", face(toward));
        int exits = sockets(state);
        if (exits < 0) return null;
        if (state.getBlock() instanceof ShuttleValveBlock)
            return text("valve", face(state.getValue(ShuttleValveBlock.COMMON)),
                    face(state.getValue(ShuttleValveBlock.REST)), face(state.getValue(ShuttleValveBlock.SHIFT)));
        if (exits == 0) return text("loose");
        var row = Component.empty();
        for (var side : SIDES) if ((exits & bit(side)) != 0) {
            if (!row.getSiblings().isEmpty()) row.append(" · ");
            row.append(face(side));
        }
        if (state.getBlock() instanceof SaddlePipeBlock)
            return text(state.getValue(SaddlePipeBlock.OVER) == Direction.Axis.X ? "over_x" : "over_z", row);
        if (state.getValueOrElse(PenstockBlock.SHUT, false)) return text("shut", row);
        return text("ends", row);
    }

    static boolean draw(GuiGraphicsExtractor g, BlockState state, int x, int y, int pitch, int inkColor) {
        int exits = sockets(state);
        if (exits < 0 || pitch < 4) return false;
        int cx = x + pitch / 2, cy = y + pitch / 2;
        int r = pitch >= 18 ? 2 : pitch >= 10 ? 1 : 0;
        int z = r + 1;
        var block = state.getBlock();
        boolean saddle = block instanceof SaddlePipeBlock;
        boolean bridgeX = saddle && state.getValue(SaddlePipeBlock.OVER) == Direction.Axis.X;
        boolean valve = block instanceof ShuttleValveBlock;
        // Cut a visible gap in the underpass. A missing upper neck must not
        // break the lower route, nor make a crossing look like a junction.
        int along = exits & (bit(Direction.WEST) | bit(Direction.EAST));
        int across = exits & (bit(Direction.NORTH) | bit(Direction.SOUTH));
        int gapX = saddle && !bridgeX && across != 0 ? z + 1 : 0;
        int gapZ = saddle && bridgeX && along != 0 ? z + 1 : 0;
        for (var d : SIDES) if ((exits & bit(d)) != 0 && d.getAxis().isHorizontal()) {
            int color = !valve ? inkColor : d == state.getValue(ShuttleValveBlock.COMMON) ? IVORY
                    : d == state.getValue(ShuttleValveBlock.REST) ? ProcessArt.WATER : COPPER;
            switch (d) {
                case EAST -> g.fill(cx + gapX, cy-r, x+pitch, cy+z, color);
                case WEST -> g.fill(x, cy-r, cx+1-gapX, cy+z, color);
                case SOUTH -> g.fill(cx-r, cy+gapZ, cx+z, y+pitch, color);
                case NORTH -> g.fill(cx-r, y, cx+z, cy+1-gapZ, color);
                default -> {}
            }
        }
        if (exits == 0 || valve || state.getValueOrElse(PenstockBlock.SHUT, false)) {
            g.fill(cx-z,cy-z,cx+z+1,cy+z+1,exits == 0 ? inkColor : COPPER);
            g.fill(cx-r,cy-r,cx+z,cy+z,PAPER);
        }
        boolean up = (exits & bit(Direction.UP)) != 0, down = (exits & bit(Direction.DOWN)) != 0;
        if (!up && !down) return true;
        int f = Math.min(z + 1, (pitch-2)/2);
        // A riser is a ring, a drop a dark plug; through-risers have both.
        g.fill(cx-f, cy-f, cx+f+1, cy+f+1, up ? IVORY : inkColor);
        if (f >= 1) g.fill(cx-f+1, cy-f+1, cx+f, cy+f, down ? PAPER : inkColor);
        if (up && down && f >= 2) g.fill(cx,cy,cx+1,cy+1,inkColor);
        return true;
    }
}
