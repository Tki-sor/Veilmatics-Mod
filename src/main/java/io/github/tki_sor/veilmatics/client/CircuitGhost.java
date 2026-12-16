package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.WorkshopOverlay.part;

import io.github.tki_sor.veilmatics.server.FeederGovernorBlock;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.PowerAccumulatorBlock;
import io.github.tki_sor.veilmatics.server.PowerDisconnectBlock;
import io.github.tki_sor.veilmatics.server.SupplyYokeBlock;
import io.github.tki_sor.veilmatics.server.ThermalBreakerBlock;
import io.github.tki_sor.veilmatics.server.WireBridgeBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/// Dry copper and empty cabinets. A latch remembers its setting, not the
/// former line load. An axis alone is never a direction of supply.
final class CircuitGhost {
    private static final Direction[] FACES = Direction.values();
    private CircuitGhost() {}

    static boolean shows(BlockState state) {
        var block = state.getBlock();
        return block instanceof PowerAccumulatorBlock || block instanceof SupplyYokeBlock
                || block instanceof WireBridgeBlock || block instanceof PowerDisconnectBlock
                || block instanceof FeederGovernorBlock || block instanceof ThermalBreakerBlock;
    }

    static int outputs(BlockState state, int outlets) {
        if (outlets >= 0) return outlets;
        var block = state.getBlock();
        if (block instanceof PowerDisconnectBlock) {
            var output = PowerDisconnectBlock.output(state);
            return output == null ? 0 : 1 << output.ordinal();
        }
        if (block instanceof SupplyYokeBlock) return 1 << state.getValue(SupplyYokeBlock.FACING).ordinal();
        if (block instanceof PowerAccumulatorBlock)
            return 1 << PortStencil.ACCUMULATOR.standard(Role.POWER_OUT, state.getValue(PowerAccumulatorBlock.FACING)).ordinal();
        return 0;
    }

    static double draw(Vec3 c, BlockState state, GizmoStyle main, int inlet) {
        var block = state.getBlock();
        var fine = GizmoStyle.strokeAndFill(0xb0000000 | (main.stroke() & 0xffffff), 1, main.fill());
        boolean near = Minecraft.getInstance().gameRenderer.mainCamera().position().distanceToSqr(c) < 28 * 28;
        if (block instanceof PowerAccumulatorBlock) {
            var front = state.getValue(PowerAccumulatorBlock.FACING);
            Gizmos.cuboid(new AABB(c,c).inflate(.5), main).setAlwaysOnTop();
            if (near) part(c,front,fine, 0,15.75,4, 16,16,12);
            if (inlet != 0) {
                var face = inlet < 0 ? PortStencil.ACCUMULATOR.standard(Role.POWER,front)
                        : FACES[Integer.numberOfTrailingZeros(inlet)];
                var core = c.relative(face, .3125);
                Gizmos.rect(core.add(-.1875,-.1875,-.1875),core.add(.1875,.1875,.1875),
                        face, main).setAlwaysOnTop();
            }
            return 1;
        }
        if (block instanceof SupplyYokeBlock) {
            var front = state.getValue(SupplyYokeBlock.FACING);
            part(c,front,main, 1,0,1, 15,2.875,15);
            part(c,front,main, 2.25,2.875,2.25, 13.75,8.875,13.75);
            part(c,front,main, 5.75,5.75,0, 10.25,9.5,2.25);
            part(c,front,fine, 0,5.75,8.375, 2.25,9.5,12.625);
            part(c,front,fine, 13.75,5.75,8.375, 16,9.5,12.625);
            if (near) {
                double x = state.getValue(SupplyYokeBlock.SECOND) ? 9.25 : 6.75;
                part(c,front,main, x-1,8.375,9.125, x+1,9.625,11.5);
                part(c,front,fine, 5.25,8.875,12.25, 10.75,11.625,15);
            }
            return 9.5/16;
        }
        var axis = state.getValue(BlockStateProperties.AXIS);
        var front = axis == Direction.Axis.X ? Direction.EAST : Direction.NORTH;
        var upright = block instanceof WireBridgeBlock || block instanceof PowerDisconnectBlock;
        var frame = new Frame(c, front, upright != (axis == Direction.Axis.Y));
        if (block instanceof WireBridgeBlock) {
            // The lower run passes under the two shoulders. Keep the air
            // between layers even in a wall-mounted crossing.
            frame.box(fine, 6.5,6.5,0, 9.5,9.5,16);
            frame.box(main, 5.4,5.25,2.5, 10.6,10.1,13.5);
            frame.box(fine, 0,6.5,6.5, 3.5,9.5,9.5);
            frame.box(fine, 12.5,6.5,6.5, 16,9.5,9.5);
            frame.box(main, 2.75,5.45,5.05, 4.875,12.85,10.95);
            frame.box(main, 11.125,5.45,5.05, 13.25,12.85,10.95);
            frame.box(main, 3.35,11.4,5.65, 12.65,13.6,10.35);
        } else if (block instanceof PowerDisconnectBlock) {
            frame.box(main, 4,4,4, 12,12,12);
            frame.box(fine, 6.5,0,6.5, 9.5,4,9.5);
            frame.box(fine, 6.5,12,6.5, 9.5,16,9.5);
            var side = PowerDisconnectBlock.output(state);
            if (near && side != null) {
                var collar = c.relative(side, .215);
                Gizmos.rect(collar.add(-.149,-.149,-.149), collar.add(.149,.149,.149),
                        side, main).setAlwaysOnTop();
            }
            return .75;
        } else {
            frame.box(fine, 6,6,0, 10,10,16);
            if (block instanceof FeederGovernorBlock) {
                frame.box(main, 2.25,4.5,3.5, 13.75,11,12.5);
                frame.box(fine, 3,3,3, 13,4.5,13);
                frame.box(fine, 3,11,4.75, 13,12.875,11.25);
                double x = 3.5 + state.getValue(FeederGovernorBlock.LIMIT);
                if (near) frame.box(main, x-.57,12.875,7.875, x+.57,14.375,11);
            } else {
                frame.box(main, 2,2,2.75, 14,4.5,13.25);
                frame.box(fine, 2,4.5,3, 14,10,13);
                frame.box(main, 6.15,9.45,4.7, 9.85,12.3,11.3);
                double z = 4.15 + 2.06 * state.getValue(ThermalBreakerBlock.SETTING);
                if (near) frame.box(main, 1.975,10.5,z, 4.825,11.62,z+1.5);
            }
        }
        return 1;
    }

    /// Same quarter turns as the blockstates: tipped X=90 first, then yaw.
    private record Frame(Vec3 center, Direction front, boolean tipped) {
        void box(GizmoStyle ink, double x, double y, double z, double r, double t, double b) {
            if (tipped) part(center,front,ink, x,z,16-t, r,b,16-y);
            else part(center,front,ink, x,y,z, r,t,b);
        }
    }
}
