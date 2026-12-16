package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.AzimuthWalk;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.simulation.SolarArc.*;

/// A passive outside calibration rail. Only the tile in the operator's
/// sights is read; 48 blocks do not mean 48 entities or 48 ticking scans.
public final class AzimuthTileBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty INDEX = IntegerProperty.create("index", 0, AzimuthWalk.QUARTER - 1);
    private static final Direction[] SIDES = { Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST };

    public AzimuthTileBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(INDEX, 3));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, INDEX);
    }

    public static BlockState engraved(BlockState state, AzimuthWalk mark) {
        return state.setValue(FACING, SIDES[mark.turn()]).setValue(INDEX, mark.index());
    }

    public static AzimuthWalk mark(BlockState state) {
        int turn = switch (state.getValue(FACING)) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
        return AzimuthWalk.at(turn, state.getValue(INDEX));
    }

    /// Prefer the nearest real tower; matching plates to its left and
    /// right break ties. Never consult the viewer's yaw for a known site.
    public static BlockState align(Level level, BlockPos pos, BlockState state, Direction facing) {
        var best = state.setValue(FACING, facing);
        int score = Integer.MAX_VALUE;
        var cursor = new BlockPos.MutableBlockPos();
        for (var m : AzimuthWalk.RING) {
            int weight = 3 * (m.x() * m.x() + m.z() * m.z());
            if (weight - 2 >= score) continue;
            cursor.setWithOffset(pos, -m.x(), 1, -m.z());
            var tower = PowerCableBlock.loaded(level, cursor);
            if (tower == null || !(tower.getBlock() instanceof SunwellBlock)) continue;
            int i = m.turn() * AzimuthWalk.QUARTER + m.index();
            weight -= neighbour(level, cursor, i + 1) + neighbour(level, cursor, i - 1);
            if (weight < score) {
                score = weight;
                best = engraved(state, m);
            }
        }
        return best;
    }

    private static int neighbour(Level level, BlockPos base, int index) {
        var next = AzimuthWalk.RING.get(Math.floorMod(index, AzimuthWalk.RING.size()));
        var floor = PowerCableBlock.loaded(level, base.offset(next.x(), -1, next.z()));
        return floor != null && floor.getBlock() instanceof AzimuthTileBlock && mark(floor).equals(next) ? 1 : 0;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return align(context.getLevel(), context.getClickedPos(), defaultBlockState(), context.getHorizontalDirection());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return mirror == Mirror.NONE ? state : engraved(state, mark(state).mirror(mirror == Mirror.FRONT_BACK));
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer viewer)) return InteractionResult.SUCCESS;
        if (!MachinePorts.permitted(viewer, server, pos)) return InteractionResult.FAIL;
        var tile = align(server, pos, state, state.getValue(FACING));
        if (tile != state) server.setBlock(pos, tile, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
        viewer.sendOverlayMessage(readStatus(server, pos, tile));
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return survey(level, pos, state).hint();
    }

    public enum Finding { READY, EMPTY, WAIT, OFF, FAULT }

    public record Reading(BlockPos base, int height, @Nullable BlockPos seat,
                          @Nullable BlockPos stop, Finding finding, Component hint) {}

    /// One inspection only follows the indexed path. An intervening tower
    /// owns nearer mirrors even when that tower itself has no crown.
    public static Reading survey(Level level, BlockPos tile, BlockState state) {
        var m = mark(state);
        BlockPos base = tile.offset(-m.x(), 1, -m.z());
        var tower = PowerCableBlock.loaded(level, base);
        if (tower == null || !(tower.getBlock() instanceof SunwellBlock))
            return new Reading(base, 0, null, null, Finding.OFF,
                    tower == null ? reason("offline") : tip("ring"));

        int ray = m.ray(), d = m.step(), height = SolarField.roof(level, base);
        var seat = base.offset(d * east(ray), 0, d * south(ray));
        var bearing = reason("ray." + ray);
        if (height == 0) return new Reading(base, 0, null, null, Finding.OFF,
                Component.translatable("plan.veilmatics.solar.column"));
        if (!inFocus(height, ray, d)) {
            int need = height + 1;
            while (need < HEIGHT && !inFocus(need, ray, d)) ++need;
            return new Reading(base, need, seat, null, Finding.WAIT, tip("height", bearing, d, need));
        }
        for (int i = 1; i < d; ++i) {
            var at = base.offset(i * east(ray), 0, i * south(ray));
            var stateAt = PowerCableBlock.loaded(level, at);
            if (stateAt == null || stateAt.getBlock() instanceof SunwellBlock)
                return new Reading(base, height, seat, stateAt == null ? null : at, Finding.FAULT,
                        tip("row", bearing, d, stateAt == null ? reason("offline") : tip("nearer")));
        }
        var actual = PowerCableBlock.loaded(level, seat);
        boolean present = actual != null && actual.getBlock() instanceof HeliostatBlock;
        if (actual == null) return new Reading(base, height, null, null, Finding.OFF, reason("offline"));
        if (!present && !actual.canBeReplaced())
            return new Reading(base, height, seat, seat, Finding.FAULT, tip("row", bearing, d, tip("occupied")));
        if (present && actual.getValue(HeliostatBlock.AIM) != opposite(ray))
            return new Reading(base, height, seat, null, Finding.FAULT,
                    tip("row", bearing, d, Component.translatable("plan.veilmatics.solar.turn", reason("ray." + opposite(ray)))));
        int bad = SolarField.condition(level, seat);
        if (bad != 0) return new Reading(base, height, seat, null, Finding.FAULT, tip("row", bearing, d,
                reason(bad == PARKED ? "parked" : bad == SHADED ? "shaded" : "offline")));
        var stop = SolarField.obstruction(level, base, height, ray, d);
        if (stop != null) {
            boolean loaded = level.hasChunkAt(stop);
            return new Reading(base, height, seat, loaded ? stop : null, Finding.FAULT,
                    tip("row", bearing, d, reason(loaded ? "blocked" : "offline")));
        }
        int light = SolarField.irradiance(level, base);
        return new Reading(base, height, seat, null,
                !present ? Finding.EMPTY : light == 0 ? Finding.WAIT : Finding.READY,
                tip("row", bearing, d, !present ? tip("empty") : light == 0 ? tip("night") :
                        tip("light", EngineeringUnits.power(light * J_PER_MB))));
    }

    private static Component tip(String key, Object... args) {
        return Component.translatable("plan.veilmatics.dial." + key, args);
    }

    private static Component reason(String key) {
        return Component.translatable(SunwellBlock.STATUS + key);
    }
}
