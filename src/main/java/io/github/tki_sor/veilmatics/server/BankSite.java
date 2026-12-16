package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.CrystalBank.Circuit;
import io.github.tki_sor.veilmatics.server.CrystalBank.Part;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

/// Maps a relative drawing onto one boiler, keeping the surroundings and
/// inventory out of the drawing. This is a fit check, not a production test.
public final class BankSite {
    public enum Fit { PRESENT, ABSENT, OBSTRUCTION, TURN, CLOSED, UPGRADE, UNSEEN }

    public record Slot(BlockPos pos, Part part, Rotation rotation) {
        public Direction side(Direction local) { return rotation.rotate(local); }

        public Fit inspect(BlockState actual) {
            var expected = part.state();
            if (!actual.is(expected.getBlock())) return actual.canBeReplaced() ? Fit.ABSENT : Fit.OBSTRUCTION;
            var facing = BlockStateProperties.HORIZONTAL_FACING;
            if (expected.hasProperty(facing) && side(expected.getValue(facing)) != actual.getValue(facing))
                return Fit.TURN;
            var axis = BlockStateProperties.AXIS;
            if (expected.hasProperty(axis)) {
                var along = Direction.fromAxisAndDirection(expected.getValue(axis), Direction.AxisDirection.POSITIVE);
                if (side(along).getAxis() != actual.getValue(axis)) return Fit.TURN;
            }
            if (expected.hasProperty(ServiceDeckBlock.AXIS)) {
                var along = Direction.fromAxisAndDirection(expected.getValue(ServiceDeckBlock.AXIS), Direction.AxisDirection.POSITIVE);
                if (side(along).getAxis() != actual.getValue(ServiceDeckBlock.AXIS)) return Fit.TURN;
            }
            if (expected.getBlock() instanceof TransportBlock) {
                if (actual.getValue(TransportBlock.SLOPE) != expected.getValue(TransportBlock.SLOPE))
                    return Fit.TURN;
                if (expected.getValue(TransportBlock.UPGRADED) && !actual.getValue(TransportBlock.UPGRADED))
                    return Fit.UPGRADE;
            }
            if (expected.getBlock() instanceof FluidPipeBlock) {
                var joint = actual.getValue(FluidPipeBlock.JOINT);
                for (var arm : PipeBlock.PROPERTY_BY_DIRECTION.entrySet()) {
                    if (expected.getValue(arm.getValue()) && !joint.passes(side(arm.getKey()))) return Fit.CLOSED;
                }
            }
            return Fit.PRESENT;
        }
    }

    /// A geometric match cannot prove that a custom fitting points into the line.
    /// Compare only the surveyed boiler, when the normal inspection supplied it.
    public record Fitting(Role role, Direction relative) {}

    private final MachinePorts expected;
    private final Circuit layer;
    private final boolean cooling;
    private final BlockPos origin;
    private final Direction front;
    private final List<Slot> slots;

    public BankSite(CrystalBank bank, Circuit layer, BlockPos boiler, Direction front) {
        this.front = front;
        this.layer = layer;
        this.cooling = bank.setup().condense();
        expected = PortPlan.of(bank.ports().get(BlockPos.ZERO)).facing(front);
        origin = boiler.immutable();
        Rotation rotation = switch (front) {
            case EAST -> Rotation.NONE;
            case NORTH -> Rotation.COUNTERCLOCKWISE_90;
            case SOUTH -> Rotation.CLOCKWISE_90;
            case WEST -> Rotation.CLOCKWISE_180;
            default -> throw new IllegalArgumentException("The boiler must face horizontally");
        };
        var list = new ArrayList<Slot>();
        for (var part : bank.parts().values()) {
            if (layer != Circuit.CORE && part.circuit() != Circuit.CORE && part.circuit() != layer) continue;
            var site = origin.offset(part.at().rotate(rotation));
            list.add(new Slot(site, part, rotation));
        }
        slots = List.copyOf(list);
    }

    public @Nullable Fitting mismatch(@Nullable MachinePorts actual) {
        if (actual == null || actual.type() != PortStencil.STEAM || actual.front() != front) return null;
        for (var role : PortStencil.STEAM.roles()) {
            Circuit family = switch (role) {
                case POWER_OUT -> Circuit.POWER;
                case FUEL -> Circuit.BELT;
                case WATER, COOLING -> Circuit.WATER;
                default -> Circuit.CORE;
            };
            if (role == Role.COOLING && !cooling || layer != Circuit.CORE && layer != family) continue;
            var side = expected.side(role);
            if (side != actual.side(role)) return new Fitting(role,PortPlan.local(front,side));
        }
        return null;
    }

    public boolean at(BlockPos pos, Direction facing) { return origin.equals(pos) && front == facing; }
    public BlockPos origin() { return origin; }
    public List<Slot> slots() { return slots; }
}
