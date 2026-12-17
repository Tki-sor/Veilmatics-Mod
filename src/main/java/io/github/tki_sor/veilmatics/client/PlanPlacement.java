package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.PalletFrameBlock;
import io.github.tki_sor.veilmatics.server.SurplusCoilBlock;
import io.github.tki_sor.veilmatics.server.SpurArmBlock;
import io.github.tki_sor.veilmatics.server.RouteFlagBlock;
import io.github.tki_sor.veilmatics.server.StockGateBlock;
import io.github.tki_sor.veilmatics.server.WorksCrateBlock;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.AmethystCollectorBlock;
import io.github.tki_sor.veilmatics.server.KitTrussBlock;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.PowerInlet;
import io.github.tki_sor.veilmatics.server.YardLightBlock;
import io.github.tki_sor.veilmatics.server.WireBridgeBlock;
import io.github.tki_sor.veilmatics.server.AzimuthTileBlock;
import io.github.tki_sor.veilmatics.server.HeliostatBlock;
import io.github.tki_sor.veilmatics.server.MoonLensBlock;
import io.github.tki_sor.veilmatics.server.DuskGlassBlock;
import io.github.tki_sor.veilmatics.server.PowerPlant;
import io.github.tki_sor.veilmatics.server.ShuttleValveBlock;
import io.github.tki_sor.veilmatics.server.FloatSwitchBlock;
import io.github.tki_sor.veilmatics.server.PoweredMineBlock;
import io.github.tki_sor.veilmatics.server.ShaftElbowBlock;
import io.github.tki_sor.veilmatics.server.ShaftForkBlock;
import io.github.tki_sor.veilmatics.server.SluiceBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.BeltLoom;
import io.github.tki_sor.veilmatics.server.LoomBrace;
import io.github.tki_sor.veilmatics.server.Conduits;
import io.github.tki_sor.veilmatics.server.CisternValveBlock;
import io.github.tki_sor.veilmatics.server.LoomGauge;
import io.github.tki_sor.veilmatics.server.WorkshopBlockItem;
import io.github.tki_sor.veilmatics.server.IndicatorRodBlock;
import io.github.tki_sor.veilmatics.server.FlapBoardBlock;
import io.github.tki_sor.veilmatics.server.ShiftClockBlock;
import io.github.tki_sor.veilmatics.server.LineSemaphoreBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Status;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import io.github.tki_sor.veilmatics.server.SpanMastBlock;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

public final class PlanPlacement {
    private static final Direction[] FACES = {Direction.UP, Direction.NORTH, Direction.SOUTH,
            Direction.WEST, Direction.EAST, Direction.DOWN};
    private record Attempt(BlockPos pos, BlockState state, BlockHitResult hit, boolean powerPort) {}
    private static @Nullable Attempt active;

    private PlanPlacement() {}

    /// The camera sets a draft's reference once. Walking is never a rotate command.
    public static Direction direction(net.minecraft.world.entity.player.Player player) {
        if (!CameraController.active() || player != Minecraft.getInstance().player) return player.getDirection();
        var fixed = WorkshopPlan.reference();
        return fixed != null ? fixed : Direction.fromYRot(CameraController.yaw());
    }

    public static boolean authorized(InteractionHand hand, BlockHitResult hit, BlockPos target) {
        return hand == InteractionHand.MAIN_HAND && active != null && active.hit == hit && active.pos.equals(target);
    }

    static boolean frontOutputMachine(BlockState state) {
        return state.is(ContentRegistry.SHUTTLE_DOCK.get())
                || state.is(ContentRegistry.MECHANICAL_PRESS.get()) || state.is(ContentRegistry.MOON_INFUSER.get())
                || state.is(ContentRegistry.ALLOY_FURNACE.get())
                || state.is(ContentRegistry.MOON_RESONATOR.get()) || state.is(ContentRegistry.STEAM_GENERATOR.get())
                || state.is(ContentRegistry.ELECTROLYSIS_CELL.get()) || state.is(ContentRegistry.ARCANE_ASSEMBLER.get())
                || state.is(ContentRegistry.POWERED_MINE.get()) || state.is(ContentRegistry.POWER_ACCUMULATOR.get())
                || state.is(ContentRegistry.MOON_CELL_GENERATOR.get()) || state.is(ContentRegistry.METERED_FEEDER.get())
                || state.is(ContentRegistry.FLYWHEEL_STARTER.get()) || state.is(ContentRegistry.SUPPLY_YOKE.get())
                || state.getBlock() instanceof SpanMastBlock || state.is(ContentRegistry.GRAVITY_WINCH.get())
                || state.is(ContentRegistry.ELECTRIC_MOTOR.get()) || state.is(ContentRegistry.RIVER_PUMP.get())
                || state.is(ContentRegistry.RELAY_PUMP.get()) || state.is(ContentRegistry.REFLUX_STILL.get())
                || state.is(ContentRegistry.HEAD_RUNNER.get())
                || state.is(ContentRegistry.SPILL_WEIR.get())
                || state.is(ContentRegistry.LAVA_LADLE.get())
                || state.is(ContentRegistry.CRYSTAL_RETORT.get())
                || state.is(ContentRegistry.PLATING_BATH.get())
                || state.is(ContentRegistry.OPTICAL_POLISHER.get())
                || state.is(ContentRegistry.BUCKET_DOCK.get())
                || state.is(ContentRegistry.GLASS_KILN.get())
                || state.is(ContentRegistry.COPPICE_MILL.get())
                || state.is(ContentRegistry.ROCK_CONDENSER.get())
                || state.is(ContentRegistry.HEAT_BRIDGE.get()) || state.is(ContentRegistry.RIDGE_TURBINE.get())
                || state.is(ContentRegistry.FOLDWING_TURBINE.get())
                || state.getBlock() instanceof PowerPlant && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                || state.is(ContentRegistry.YARD_LIGHT.get()) || state.is(ContentRegistry.YARD_LENS.get());
    }

    /// 计件表和库存传感器朝向被读取的设备，红石从背面输出。
    static boolean readsStock(BlockState state) {
        return state.is(ContentRegistry.STOCK_SENSOR.get()) || state.is(ContentRegistry.TALLY_COUNTER.get());
    }

    static @Nullable BlockState preview(BlockPos pos, Direction.@Nullable Axis preferred, @Nullable Direction output) {
        var player = Minecraft.getInstance().player;
        if (player == null || !(player.getMainHandItem().getItem() instanceof BlockItem item)) return null;
        var state = item.getBlock().defaultBlockState();
        if (state.is(ContentRegistry.SAMPLE_TRACK.get()))
            return io.github.tki_sor.veilmatics.server.SampleTrackBlock.connect(player.level(), pos, state);
        if (state.is(ContentRegistry.CRYSTAL_BED.get()))
            return io.github.tki_sor.veilmatics.server.CrystalBedBlock.connect(player.level(), pos, state);
        if (state.getBlock() instanceof PalletFrameBlock) {
            var below = Minecraft.getInstance().level.getBlockState(pos.below());
            var guide = BlockStateProperties.HORIZONTAL_FACING;
            state = state.setValue(guide, state.is(ContentRegistry.PALLET_RACK.get())
                    && below.getBlock() instanceof PalletFrameBlock
                    ? below.getValue(guide) : direction(player).getOpposite());
        } else if (state.is(ContentRegistry.ROUTE_FLAG.get())) {
            state = RouteFlagBlock.orient(player.level(), pos, state, direction(player).getOpposite());
        } else if (state.is(ContentRegistry.CASING_PRESS.get())) {
            state = io.github.tki_sor.veilmatics.server.CasingPressBlock.align(player.level(), pos, state);
            if (state == null) return null;
        } else if (state.is(ContentRegistry.ROLL_STAND.get())) {
            state = io.github.tki_sor.veilmatics.server.RollStandBlock.align(player.level(), pos, state);
            if (state == null) return null;
        } else if (state.is(ContentRegistry.CAPACITOR_TAP.get())) {
            Direction face = output == null ? direction(player).getOpposite() : output;
            if (Minecraft.getInstance().hitResult instanceof BlockHitResult hit && !hit.isInside()
                    && pos.equals(hit.getBlockPos().relative(hit.getDirection()))) face = hit.getDirection();
            return ContentRegistry.CAPACITOR_TAP.get().layout(player.level(), pos, face);
        } else if (state.is(ContentRegistry.SURPLUS_COIL.get())) {
            Direction back = Direction.DOWN;
            if (Minecraft.getInstance().hitResult instanceof BlockHitResult hit && !hit.isInside()
                    && pos.equals(hit.getBlockPos().relative(hit.getDirection()))) back = hit.getDirection().getOpposite();
            return ContentRegistry.SURPLUS_COIL.get().layout(player.level(), pos, back);
        } else if (state.is(ContentRegistry.CAPACITOR_BANK.get())) {
            return io.github.tki_sor.veilmatics.server.CapacitorBankBlock.fit(player.level(), pos, state);
        } else if (state.getBlock() instanceof KitTrussBlock) {
            return KitTrussBlock.frame(player.level(), pos, state);
        } else if (state.is(ContentRegistry.ASSEMBLY_GANTRY.get())) {
            return io.github.tki_sor.veilmatics.server.AssemblyGantryBlock.fit(player.level(), pos);
        } else if (state.getBlock() instanceof SpurArmBlock || state.is(ContentRegistry.MERGE_GATE.get())) {
            var bed = player.level().getBlockState(pos.below());
            if (!bed.is(ContentRegistry.BELT.get()) || bed.getValue(TransportBlock.SLOPE) != Slope.FLAT) return null;
            var front = TransportBlock.output(bed);
            state = state.setValue(TransportBlock.FACING, state.getBlock() instanceof SpurArmBlock ? front.getClockWise() : front);
        } else if (state.is(ContentRegistry.ROPE_TURN.get())) {
            state = io.github.tki_sor.veilmatics.server.RopeTurnBlock.aim(player.level(), pos, state, direction(player));
        } else if (state.is(ContentRegistry.FREIGHT_GATE.get())) {
            state = io.github.tki_sor.veilmatics.server.FreightGateBlock.aim(player.level(), pos, state, direction(player));
        } else if (state.is(ContentRegistry.FREIGHT_GALLERY.get())) {
            state = io.github.tki_sor.veilmatics.server.FreightGalleryBlock.joined(player.level(), pos, state);
        } else if (state.is(ContentRegistry.FREIGHT_DISPATCHER.get())) {
            state = io.github.tki_sor.veilmatics.server.FreightDispatcherBlock.aim(player.level(), pos, state, direction(player));
        } else if (state.is(ContentRegistry.ROPE_LOADER.get())) {
            state = io.github.tki_sor.veilmatics.server.RopeLoaderBlock.aim(player.level(), pos, state, direction(player));
        } else if (state.is(ContentRegistry.CRANE_INDEXER.get())) {
            if (!player.level().getBlockState(pos.below()).is(ContentRegistry.BRIDGE_CRANE.get())) return null;
        } else if (state.is(ContentRegistry.CRANE_STOP.get())) {
            var rail = Minecraft.getInstance().level.getBlockState(pos.below());
            if (!rail.is(ContentRegistry.CRANE_RAIL.get())) return null;
            state = state.setValue(BlockStateProperties.HORIZONTAL_AXIS, rail.getValue(BlockStateProperties.HORIZONTAL_AXIS));
        } else if (state.is(ContentRegistry.CRANE_RAIL.get())) {
            var axis = preferred != null && preferred.isHorizontal() ? preferred : direction(player).getAxis();
            state = state.setValue(BlockStateProperties.HORIZONTAL_AXIS, axis);
        } else if (state.getBlock() instanceof io.github.tki_sor.veilmatics.server.RopeMastBlock section) {
            return section.preview(player.level(), pos);
        } else if (state.getBlock() instanceof SpanMastBlock mast) {
            state = mast.orient(player.level(), pos, direction(player).getOpposite(), player.isSecondaryUseActive());
        } else if (state.getBlock() instanceof MoonLensBlock) {
            return MoonLensBlock.align(player.level(), pos, state, direction(player));
        } else if (state.getBlock() instanceof AzimuthTileBlock) {
            return AzimuthTileBlock.align(player.level(), pos, state, direction(player));
        } else if (state.getBlock() instanceof HeliostatBlock) {
            return HeliostatBlock.align(player.level(), pos, state, direction(player));
        } else if (state.is(ContentRegistry.DEMAND_WATCH.get()) || state.is(ContentRegistry.INDUSTRIAL_ANALYZER.get())) {
            return state.setValue(BlockStateProperties.HORIZONTAL_FACING, direction(player).getOpposite());
        } else if (state.getBlock() instanceof DuskGlassBlock) {
            return DuskGlassBlock.align(player.level(), pos, state, direction(player));
        } else if (state.getBlock() instanceof ShaftForkBlock) {
            return ShaftForkBlock.align(player.level(), pos, state, direction(player).getOpposite());
        } else if (state.getBlock() instanceof WireBridgeBlock) {
            return WireBridgeBlock.align(player.level(), pos, state);
        } else if (state.getBlock() instanceof YardLightBlock || state.getBlock() instanceof YardLightBlock.Receiver) {
            state = YardLightBlock.orient(player.level(), pos, state, direction(player).getOpposite());
        } else if (frontOutputMachine(state) || state.is(ContentRegistry.SHAFT_ELBOW.get())
                || state.is(ContentRegistry.PICKING_BENCH.get())) {
            state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, direction(player).getOpposite());
        } else if (state.is(ContentRegistry.RESTOCK_GAUGE.get())) {
            state = io.github.tki_sor.veilmatics.server.RestockGaugeBlock.aim(player.level(), pos, state, Direction.DOWN);
        } else if (state.is(ContentRegistry.STOCK_GATE.get())) {
            state = state.setValue(StockGateBlock.SOURCE, direction(player));
        } else if (readsStock(state) || state.is(ContentRegistry.LANDING_HEAD.get()) || state.is(ContentRegistry.BANDER.get())
                || state.is(ContentRegistry.CAM_DRUM.get()) || state.is(ContentRegistry.GAP_WATCH.get())
                || state.is(ContentRegistry.RATIO_BALANCE.get()) || state.is(ContentRegistry.WET_TOWER.get())
                || state.is(ContentRegistry.WITNESS_RELAY.get())
                || state.is(ContentRegistry.DEVIATION_RELAY.get())
                || state.is(ContentRegistry.GALLERY_STEPS.get())
                || state.is(ContentRegistry.BRIDGE_CRANE.get()) || state.is(ContentRegistry.ROPEWAY_STATION.get())) {
            state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, direction(player));
        }
        if (state.getBlock() instanceof TransportBlock.Horizontal) {
            return state.setValue(BlockStateProperties.HORIZONTAL_FACING, output == null ? direction(player) : output);
        }
        if (preferred != null && state.hasProperty(BlockStateProperties.AXIS)) {
            state = state.setValue(BlockStateProperties.AXIS, preferred);
        }
        if (check(pos, state) != Status.READY) return state;
        boolean crafter = state.is(Blocks.CRAFTER);
        boolean runway = state.is(ContentRegistry.CRANE_RAIL.get()) || state.is(ContentRegistry.BRIDGE_CRANE.get())
                || state.is(ContentRegistry.ROPEWAY_STATION.get()) || state.is(ContentRegistry.ROPE_TURN.get())
                || state.is(ContentRegistry.FREIGHT_DISPATCHER.get())
                || state.is(ContentRegistry.FREIGHT_GATE.get()) || state.is(ContentRegistry.ROPE_LOADER.get());
        var attempt = find(pos, preferred == null || readsStock(state) || crafter || runway || state.is(ContentRegistry.SADDLE_PIPE.get()) || state.is(ContentRegistry.CAM_DRUM.get())
                || state.is(ContentRegistry.MOON_POST.get()) || state.is(ContentRegistry.PRISM_MIRROR.get())
                || state.is(ContentRegistry.RATIO_BALANCE.get()) || state.is(ContentRegistry.WET_TOWER.get())
                || state.is(ContentRegistry.WITNESS_RELAY.get())
                || state.is(ContentRegistry.DEVIATION_RELAY.get())
                || state.is(ContentRegistry.ROUTE_FLAG.get())
                || state.is(ContentRegistry.PRISM_SELECTOR.get())
                || state.is(ContentRegistry.GAP_WATCH.get()) || StockGateBlock.attaches(player.getMainHandItem()) ? null : state);
        if (attempt == null) return state;
        /// 合成器只锁定原版给出的正面和顶面，红石变化不重置已展示的设计。
        if (crafter) return state.setValue(BlockStateProperties.ORIENTATION,
                attempt.state.getValue(BlockStateProperties.ORIENTATION));
        return attempt.state;
    }

    static Status status(BlockPos pos, BlockState state, Map<BlockPos, BlockState> supports) {
        Status result = check(pos, state);
        if (result != Status.READY || find(pos, state) != null) return result;
        // Only funded cells may supply a hypothetical face. Never send this hit to useItemOn.
        if (supports.isEmpty() || !Minecraft.getInstance().level.getBlockState(pos).isAir()) return Status.BLOCKED;
        for (Direction face : FACES) {
            var support = pos.relative(face.getOpposite());
            for (int lift = 0; lift <= (canLift(state, face) ? 1 : 0); lift++) {
                var base = supports.get(support.below(lift));
                if (base == null || lift == 1 && supports.containsKey(support)) continue;
                var predicted = against(pos, face, base, state, lift, null);
                if (predicted != null && matches(predicted.state, state)) return Status.SUPPORT_NEEDED;
            }
        }
        return Status.BLOCKED;
    }

    static boolean visibleCorner(BlockPos pos, BlockState state, Set<BlockPos> siblings) {
        return check(pos, state) == Status.READY
                && against(pos, Direction.UP, null, state, 0, siblings) != null;
    }

    static boolean place(BlockPos pos, BlockState state, @Nullable Set<BlockPos> siblings) {
        var mc = Minecraft.getInstance();
        if (active != null || PlacementAck.pending() || !CameraController.controlsActive() || !CameraController.planning()
                || check(pos, state) != Status.READY) return false;
        var attempt = siblings == null ? find(pos, state) : against(pos, Direction.UP, null, state, 0, siblings);
        if (attempt == null) return false;
        var level = mc.level;
        int before = PlacementAck.sequence(level);
        active = attempt;
        try {
            var result = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, attempt.hit);
            return result.consumesAction() && matches(level.getBlockState(pos), state);
        } finally {
            active = null;
            PlacementAck.track(level, pos, before);
        }
    }

    private static boolean loaded(ClientLevel level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos)
                && level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ()));
    }

    // Only known building blocks can serve as automatic right-click targets.
    private static boolean passive(Block block) {
        var type = block.getClass();
        return type == Block.class || type == RotatedPillarBlock.class || type == TransparentBlock.class
                || type == StairBlock.class || type == SlabBlock.class || block == Blocks.GRASS_BLOCK
                || block == ContentRegistry.SHAFT.get() || block == ContentRegistry.WATER_WHEEL.get()
                || block instanceof AzimuthTileBlock
                || block == ContentRegistry.CRANE_RAIL.get()
                || block == ContentRegistry.PIPE_STAND.get() || block == ContentRegistry.FIN_BANK.get()
                || block == ContentRegistry.WET_TOWER.get()
                || block == ContentRegistry.SADDLE_PIPE.get()
                || block == ContentRegistry.POWER_CABLE.get() || block == ContentRegistry.POWER_DISCONNECT.get()
                || block == ContentRegistry.FEEDER_GOVERNOR.get() || block == ContentRegistry.SUPPLY_YOKE.get()
                || block == ContentRegistry.THERMAL_BREAKER.get() || block == ContentRegistry.WIRE_BRIDGE.get();
    }

    static boolean inlinePart(BlockState state) {
        return state.is(ContentRegistry.POWER_DISCONNECT.get()) || state.is(ContentRegistry.FEEDER_GOVERNOR.get())
                || state.is(ContentRegistry.THERMAL_BREAKER.get());
    }

    static boolean inlinePart(ItemStack stack) {
        return stack.is(ContentRegistry.POWER_DISCONNECT_ITEM.get()) || stack.is(ContentRegistry.FEEDER_GOVERNOR_ITEM.get())
                || stack.is(ContentRegistry.THERMAL_BREAKER_ITEM.get());
    }

    static boolean powerPart(ItemStack stack) {
        return stack.is(ContentRegistry.POWER_CABLE_ITEM.get()) || inlinePart(stack)
                || stack.is(ContentRegistry.WIRE_BRIDGE_ITEM.get())
                || stack.is(ContentRegistry.SUPPLY_YOKE_ITEM.get()) || stack.is(ContentRegistry.SPAN_MAST_ITEM.get());
    }

    /// face 是支撑物朝向待放格的那一面，接头判断则从待放格看回支撑物。
    static boolean powerPort(BlockState base, Direction face, ItemStack held) {
        /// 凝岩器背口只接受铜缆；闸刀接在铜缆之外。
        if (base.is(ContentRegistry.ROCK_CONDENSER.get()) && !held.is(ContentRegistry.POWER_CABLE_ITEM.get())) return false;
        return (!base.hasBlockEntity() || base.is(ContentRegistry.POWER_ACCUMULATOR.get())
                || base.is(ContentRegistry.SUPPLY_YOKE.get()) || base.getBlock() instanceof PowerInlet
                || base.getBlock() instanceof PowerPlant)
                && PowerCableBlock.connects(face.getOpposite(), base);
    }

    /// Pick a named anchor deliberately; other machines keep the normal clearance rules.
    static boolean anchorPart(ItemStack held) {
        return held.is(ContentRegistry.CHART_RECORDER_ITEM.get()) || held.is(ContentRegistry.TAPE_DECK_ITEM.get())
                || held.is(ContentRegistry.TAPE_SPLICER_ITEM.get()) || held.is(ContentRegistry.WEIGHT_FRAME_ITEM.get())
                || held.is(ContentRegistry.ROPE_MAST_ITEM.get())
                || held.is(ContentRegistry.SUN_RISER_ITEM.get()) || held.is(ContentRegistry.SUN_CROWN_ITEM.get())
                || held.is(ContentRegistry.DUSK_GLASS_ITEM.get())
                || held.is(ContentRegistry.DEMAND_WATCH_ITEM.get()) || held.is(ContentRegistry.INDUSTRIAL_ANALYZER_ITEM.get())
                || held.is(ContentRegistry.CANOPY_OPTIC_ITEM.get())
                || held.is(ContentRegistry.WAYSIDE_LOADER_ITEM.get())
                || held.is(ContentRegistry.LOADING_YOKE_ITEM.get())
                || held.is(ContentRegistry.DISPATCH_MAST_ITEM.get())
                || held.is(ContentRegistry.PHASE_LENS_ITEM.get()) || held.is(ContentRegistry.SAMPLE_CAROUSEL_ITEM.get())
                || held.is(ContentRegistry.SAMPLE_TRACK_ITEM.get())
                || held.is(ContentRegistry.MOON_LENS_ITEM.get())
                || held.is(ContentRegistry.MOON_CAROUSEL_ITEM.get()) || held.is(ContentRegistry.CELL_RACK_ITEM.get())
                || held.is(ContentRegistry.CAPACITOR_BANK_ITEM.get()) || held.is(ContentRegistry.SURPLUS_COIL_ITEM.get())
                || held.is(ContentRegistry.CAPACITOR_TAP_ITEM.get())
                || held.is(ContentRegistry.CELL_DOCK_ITEM.get())
                || held.is(ContentRegistry.SHAFT_FORK_ITEM.get())
                || held.is(ContentRegistry.CALL_BOARD_ITEM.get()) || held.is(ContentRegistry.GAP_WATCH_ITEM.get())
                || held.is(ContentRegistry.RATIO_BALANCE_ITEM.get())
                || held.is(ContentRegistry.WITNESS_RELAY_ITEM.get())
                || held.is(ContentRegistry.DEVIATION_RELAY_ITEM.get())
                || held.is(ContentRegistry.ROUTE_FLAG_ITEM.get())
                || held.is(ContentRegistry.FLOAT_SWITCH_ITEM.get()) || held.is(ContentRegistry.CAM_DRUM_ITEM.get())
                || held.is(ContentRegistry.RISER_GLASS_ITEM.get())
                || held.is(ContentRegistry.RAIN_CROWN_ITEM.get()) || held.is(ContentRegistry.RAIN_TROUGH_ITEM.get())
                || held.is(ContentRegistry.FIN_BANK_ITEM.get()) || held.is(ContentRegistry.RECUPERATOR_ITEM.get())
                || held.is(ContentRegistry.WET_TOWER_ITEM.get())
                || held.is(ContentRegistry.PIPE_STAND_ITEM.get()) || held.is(ContentRegistry.DOSE_METER_ITEM.get())
                || held.is(ContentRegistry.CISTERN_VALVE_ITEM.get())
                || held.is(ContentRegistry.EQUALIZING_VALVE_ITEM.get())
                || held.is(ContentRegistry.MAKEUP_VALVE_ITEM.get())
                || held.is(ContentRegistry.FLOW_VANE_ITEM.get())
                || held.is(ContentRegistry.SPLIT_YOKE_ITEM.get())
                || held.is(ContentRegistry.FLOW_PLOTTER_ITEM.get())
                || held.is(ContentRegistry.MOON_POST_ITEM.get()) || held.is(ContentRegistry.PRISM_MIRROR_ITEM.get())
                || held.is(ContentRegistry.PRISM_SELECTOR_ITEM.get())
                || held.is(ContentRegistry.MERGE_GATE_ITEM.get())
                || held.is(ContentRegistry.FREIGHT_GATE_ITEM.get()) || held.is(ContentRegistry.FREIGHT_HUB_ITEM.get())
                || held.is(ContentRegistry.FREIGHT_GALLERY_ITEM.get())
                || held.is(ContentRegistry.ASSEMBLY_GANTRY_ITEM.get())
                || held.is(ContentRegistry.KITTING_RAIL_ITEM.get()) || held.is(ContentRegistry.STOCK_GRIP_ITEM.get())
                || held.is(ContentRegistry.ASSEMBLY_OUTFEED_ITEM.get())
                || held.is(ContentRegistry.PREASSEMBLY_HEAD_ITEM.get())
                || held.is(ContentRegistry.SPUR_ARM_ITEM.get()) || held.is(ContentRegistry.SAMPLE_SORTER_ITEM.get())
                || held.is(ContentRegistry.ROLL_STAND_ITEM.get()) || held.is(ContentRegistry.FUEL_BALANCER_ITEM.get())
                || held.is(ContentRegistry.CRANE_STOP_ITEM.get()) || held.is(ContentRegistry.CRANE_INDEXER_ITEM.get())
                || held.is(ContentRegistry.LINE_WINDING_ITEM.get())
                || held.is(ContentRegistry.INDICATOR_ROD_ITEM.get())
                || held.is(ContentRegistry.FLAP_BOARD_ITEM.get())
                || held.is(ContentRegistry.SHIFT_CLOCK_ITEM.get())
                || held.is(ContentRegistry.LANDING_HEAD_ITEM.get()) || held.is(ContentRegistry.LINE_SEMAPHORE_ITEM.get());
    }

    private static boolean hydraulicClip(ItemStack held) {
        return held.is(ContentRegistry.EQUALIZING_VALVE_ITEM.get()) || held.is(ContentRegistry.MAKEUP_VALVE_ITEM.get())
                || held.is(ContentRegistry.DOSE_METER_ITEM.get()) || held.is(ContentRegistry.FLOW_VANE_ITEM.get())
                || held.is(ContentRegistry.FLOW_PLOTTER_ITEM.get()) || held.is(ContentRegistry.SPLIT_YOKE_ITEM.get());
    }

    static boolean frameMount(ClientLevel level, BlockPos at, BlockState base, ItemStack held, Direction face) {
        return held.is(ContentRegistry.PIPE_STAND_ITEM.get()) && Conduits.is(base)
                ? LoomBrace.deckTop(base,face) || LoomBrace.grips(level,at,base,face) : frameMount(base,held,face);
    }

    static boolean frameMount(BlockState base, ItemStack held, Direction face) {
        if (held.is(ContentRegistry.CANOPY_OPTIC_ITEM.get()))
            return face == Direction.UP && (base.is(ContentRegistry.COPPICE_MILL.get())
                    || base.is(ContentRegistry.COPPICE_BED.get()));
        if (held.is(ContentRegistry.LOADING_YOKE_ITEM.get()))
            return face == Direction.UP && base.is(ContentRegistry.WAYSIDE_LOADER.get());
        if (held.is(ContentRegistry.WAYSIDE_LOADER_ITEM.get()) || held.is(ContentRegistry.DISPATCH_MAST_ITEM.get()))
            return face == Direction.UP && base.is(ContentRegistry.SHUTTLE_DOCK.get());
        if (held.is(ContentRegistry.PHASE_LENS_ITEM.get()))
            return face == Direction.UP && base.is(ContentRegistry.INDUSTRIAL_ANALYZER.get());
        if (held.is(ContentRegistry.CELL_DOCK_ITEM.get()))
            return base.is(ContentRegistry.CELL_RACK.get()) || face.getAxis().isHorizontal()
                    && (base.is(ContentRegistry.FREIGHT_HUB.get())
                    || (base.is(ContentRegistry.FREIGHT_GATE.get()) || base.is(ContentRegistry.ROPE_LOADER.get()))
                    && base.getValue(BlockStateProperties.HORIZONTAL_FACING) == face);
        if (held.is(ContentRegistry.FUEL_BALANCER_ITEM.get())) return face == Direction.UP && base.is(ContentRegistry.SPLITTER.get());
        if (held.is(ContentRegistry.SURPLUS_COIL_ITEM.get())) return SurplusCoilBlock.host(base);
        if (held.is(ContentRegistry.CAPACITOR_TAP_ITEM.get())) return base.is(ContentRegistry.CAPACITOR_BANK.get());
        if (held.is(ContentRegistry.CAPACITOR_BANK_ITEM.get()))
            return base.is(ContentRegistry.CAPACITOR_BANK.get()) || base.is(ContentRegistry.POWER_ACCUMULATOR.get());
        if (held.is(ContentRegistry.CELL_RACK_ITEM.get()))
            return base.is(ContentRegistry.CELL_RACK.get()) || base.is(ContentRegistry.MOON_CAROUSEL.get())
                    || base.is(ContentRegistry.CELL_DOCK.get());
        if (held.is(ContentRegistry.MOON_CAROUSEL_ITEM.get()))
            return base.is(ContentRegistry.CELL_RACK.get())
                    || base.is(ContentRegistry.MOON_INFUSER.get()) || base.is(ContentRegistry.MOON_RESONATOR.get())
                    || base.is(ContentRegistry.MOON_CELL_GENERATOR.get());
        if (held.is(ContentRegistry.MOON_LENS_ITEM.get()))
            return face == Direction.UP && base.is(ContentRegistry.MOON_INFUSER.get());
        if (held.is(ContentRegistry.DEMAND_WATCH_ITEM.get()))
            return face == Direction.UP && PowerCableBlock.isConductor(base);
        if (held.is(ContentRegistry.SHAFT_FORK_ITEM.get()))
            return shaftEnd(base, face) || base.is(ContentRegistry.ELECTRIC_MOTOR.get())
                    && face == base.getValue(BlockStateProperties.HORIZONTAL_FACING);
        if (held.is(ContentRegistry.DUSK_GLASS_ITEM.get()))
            return face.getAxis().isHorizontal() && base.is(ContentRegistry.SUNWELL.get());
        if (held.is(ContentRegistry.RAIN_TROUGH_ITEM.get()))
            return face.getAxis().isHorizontal()
                    && (base.is(ContentRegistry.RAIN_CROWN.get()) || base.is(ContentRegistry.RAIN_TROUGH.get()));
        if (held.is(ContentRegistry.RISER_GLASS_ITEM.get()) || held.is(ContentRegistry.RAIN_CROWN_ITEM.get()))
            return face == Direction.UP && (base.is(ContentRegistry.SURGE_TANK.get()) || base.is(ContentRegistry.RISER_GLASS.get()));
        if (held.is(ContentRegistry.RECUPERATOR_ITEM.get()))
            return face.getAxis().isHorizontal() && (base.is(ContentRegistry.SURGE_TANK.get())
                    || io.github.tki_sor.veilmatics.server.RecuperatorBlock.receiver(base, face));
        if (held.is(ContentRegistry.WET_TOWER_ITEM.get()))
            return face.getAxis().isHorizontal() && base.is(ContentRegistry.SURGE_TANK.get());
        if (held.is(ContentRegistry.FIN_BANK_ITEM.get()))
            return base.is(ContentRegistry.SURGE_TANK.get()) || base.is(ContentRegistry.STEAM_GENERATOR.get())
                    || base.is(ContentRegistry.FIN_BANK.get())
                    && face == base.getValue(BlockStateProperties.FACING).getOpposite();
        if (held.is(ContentRegistry.LINE_WINDING_ITEM.get())) return face == Direction.UP && base.is(ContentRegistry.SPAN_MAST.get());
        if (held.is(ContentRegistry.SUN_RISER_ITEM.get()) || held.is(ContentRegistry.SUN_CROWN_ITEM.get()))
            return face == Direction.UP && (base.is(ContentRegistry.SUNWELL.get()) || base.is(ContentRegistry.SUN_RISER.get()));
        if (held.is(ContentRegistry.ROPE_MAST_ITEM.get()))
            return face == Direction.UP && (base.is(ContentRegistry.ROPEWAY_STATION.get())
                    || base.is(ContentRegistry.ROPE_MAST.get()));
        if (held.is(ContentRegistry.WEIGHT_FRAME_ITEM.get()))
            return face == Direction.UP && (base.is(ContentRegistry.GRAVITY_WINCH.get())
                    || base.is(ContentRegistry.WEIGHT_FRAME.get()));
        if (held.is(ContentRegistry.FLOAT_SWITCH_ITEM.get())) return FloatSwitchBlock.accepts(base);
        if (held.is(ContentRegistry.MOON_POST_ITEM.get()))
            return io.github.tki_sor.veilmatics.server.MoonPostBlock.store(base);
        if (held.is(ContentRegistry.PRISM_MIRROR_ITEM.get())
                || held.is(ContentRegistry.PRISM_SELECTOR_ITEM.get()))
            return base.is(ContentRegistry.SERVICE_DECK.get()) || base.is(ContentRegistry.CRANE_RAIL.get());
        if (held.is(ContentRegistry.KITTING_RAIL_ITEM.get()) || held.is(ContentRegistry.STOCK_GRIP_ITEM.get())
                || held.is(ContentRegistry.ASSEMBLY_OUTFEED_ITEM.get())
                || held.is(ContentRegistry.PREASSEMBLY_HEAD_ITEM.get())) {
            if (base.getBlock() instanceof KitTrussBlock || base.is(ContentRegistry.ASSEMBLY_GANTRY.get()))
                return face != Direction.DOWN || base.is(ContentRegistry.KITTING_RAIL.get());
            return face == Direction.UP && (base.is(ContentRegistry.WORKS_CRATE.get())
                    || base.is(ContentRegistry.PALLET_RACK.get()) || base.is(net.minecraft.world.level.block.Blocks.BARREL));
        }
        if (held.is(ContentRegistry.ASSEMBLY_GANTRY_ITEM.get()))
            return face == Direction.UP && base.is(ContentRegistry.LOCATOR_TABLE.get());
        if (held.is(ContentRegistry.SPUR_ARM_ITEM.get()) || held.is(ContentRegistry.SAMPLE_SORTER_ITEM.get())
                || held.is(ContentRegistry.ROLL_STAND_ITEM.get()))
            return face == Direction.UP && base.is(ContentRegistry.BELT.get())
                    && base.getValue(TransportBlock.SLOPE) == Slope.FLAT;
        if (held.is(ContentRegistry.CRANE_INDEXER_ITEM.get()))
            return face == Direction.UP && base.is(ContentRegistry.BRIDGE_CRANE.get());
        if (held.is(ContentRegistry.CRANE_STOP_ITEM.get()))
            return face == Direction.UP && base.is(ContentRegistry.CRANE_RAIL.get());
        if (held.is(ContentRegistry.CRANE_RAIL_ITEM.get()))
            return base.is(ContentRegistry.BRIDGE_CRANE.get())
                    && face == base.getValue(BlockStateProperties.HORIZONTAL_FACING);
        if (held.is(ContentRegistry.LANDING_HEAD_ITEM.get()))
            return face.getAxis().isHorizontal() && base.is(ContentRegistry.MECHANICAL_LIFT.get());
        if (held.is(ContentRegistry.CAM_DRUM_ITEM.get()) || held.is(ContentRegistry.CALL_BOARD_ITEM.get())
                || held.is(ContentRegistry.RATIO_BALANCE_ITEM.get())
                || held.is(ContentRegistry.WITNESS_RELAY_ITEM.get())
                || held.is(ContentRegistry.GAP_WATCH_ITEM.get()) || held.is(ContentRegistry.CHART_RECORDER_ITEM.get())
                || held.is(ContentRegistry.TAPE_DECK_ITEM.get()) || held.is(ContentRegistry.TAPE_SPLICER_ITEM.get())) {
            if (!face.getAxis().isHorizontal()) return false;
            if (readsStock(base))
                return face == base.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
            if (base.is(ContentRegistry.DOSE_METER.get()) || base.is(ContentRegistry.FLOAT_SWITCH.get())
                    || base.is(ContentRegistry.SPLIT_YOKE.get())
                    || base.is(ContentRegistry.FLOW_VANE.get()))
                return face != base.getValue(BlockStateProperties.FACING);
            if (base.is(ContentRegistry.SHIFT_CLOCK.get())) return face == base.getValue(ShiftClockBlock.FACING).getOpposite();
        if (base.is(ContentRegistry.LINE_SEMAPHORE.get())) return face == base.getValue(LineSemaphoreBlock.FACING).getOpposite();
            if (base.is(ContentRegistry.DEVIATION_RELAY.get()))
                return face == base.getValue(BlockStateProperties.HORIZONTAL_FACING);
            if (base.is(ContentRegistry.WITNESS_RELAY.get()))
                return face == base.getValue(BlockStateProperties.HORIZONTAL_FACING);
            if (base.is(ContentRegistry.RATIO_BALANCE.get()))
                return face.getAxis() == base.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis();
            return (base.is(ContentRegistry.CAM_DRUM.get()) || base.is(ContentRegistry.GAP_WATCH.get()))
                    && face.getAxis() != base.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis();
        }
        if (held.is(ContentRegistry.DEVIATION_RELAY_ITEM.get()))
            return face.getAxis().isHorizontal() && FlapBoardBlock.accepts(base);
        if (held.is(ContentRegistry.INDICATOR_ROD_ITEM.get())) return IndicatorRodBlock.accepts(base);
        if (held.is(ContentRegistry.FLAP_BOARD_ITEM.get())) return FlapBoardBlock.accepts(base);
        if (held.is(ContentRegistry.SHIFT_CLOCK_ITEM.get())) return ShiftClockBlock.accepts(base);
        if (held.is(ContentRegistry.ROUTE_FLAG_ITEM.get())) return face == Direction.UP && RouteFlagBlock.mount(base);
        if (held.is(ContentRegistry.LINE_SEMAPHORE_ITEM.get())) return LineSemaphoreBlock.accepts(base);
        if (held.is(ContentRegistry.CISTERN_VALVE_ITEM.get())) return CisternValveBlock.wall(base);
        if (held.is(ContentRegistry.EQUALIZING_VALVE_ITEM.get()) || held.is(ContentRegistry.MAKEUP_VALVE_ITEM.get()))
            return base.is(ContentRegistry.FLUID_PIPE.get()) || Conduits.is(base);
        if (held.is(ContentRegistry.DOSE_METER_ITEM.get()) || held.is(ContentRegistry.FLOW_VANE_ITEM.get())
                || held.is(ContentRegistry.SPLIT_YOKE_ITEM.get())
                || held.is(ContentRegistry.FLOW_PLOTTER_ITEM.get()))
            return base.is(ContentRegistry.FLUID_PIPE.get()) || base.is(ContentRegistry.SERVICE_DECK.get())
                    || Conduits.is(base) || base.getBlock() instanceof ShuttleValveBlock;
        return held.is(ContentRegistry.PIPE_STAND_ITEM.get())
                && (LoomBrace.exposed(base,face) || LoomBrace.deckTop(base,face) || base.is(ContentRegistry.FLUID_PIPE.get()) || base.is(ContentRegistry.PIPE_STAND.get())
                || base.is(ContentRegistry.SADDLE_PIPE.get()) && face == Direction.DOWN
                || base.getBlock() instanceof ShuttleValveBlock
                || base.is(ContentRegistry.SERVICE_DECK.get()));
    }

    static boolean stockSupport(BlockState base) {
        return !base.hasBlockEntity() && !base.canBeReplaced() && passive(base.getBlock());
    }

    /// 合金炉侧面可供热或受热，蒸汽机只供热，压机和谐振器只受热。
    static boolean bridgeSupport(BlockState base, Direction face, Direction flow) {
        return !base.hasBlockEntity() && face.getAxis().isHorizontal() && face.getAxis() == flow.getAxis()
                && (base.is(ContentRegistry.ALLOY_FURNACE.get())
                || base.is(ContentRegistry.STEAM_GENERATOR.get()) && face == flow
                || (base.is(ContentRegistry.MECHANICAL_PRESS.get()) || base.is(ContentRegistry.MOON_RESONATOR.get()))
                    && face == flow.getOpposite())
                && face.getAxis() != base.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis();
    }

    static boolean shaftPart(ItemStack held) {
        return held.is(ContentRegistry.SHAFT_ITEM.get()) || held.is(ContentRegistry.SHAFT_CLUTCH_ITEM.get());
    }

    static boolean shaftEnd(BlockState base, Direction face) {
        return face.getAxis().isHorizontal() && (base.is(ContentRegistry.SHAFT.get())
                || base.is(ContentRegistry.SHAFT_CLUTCH.get())) && base.getValue(BlockStateProperties.AXIS) == face.getAxis();
    }

    /// 从底节或加装钢齿轮的分段起点横接传动轴。
    static boolean liftShaft(ClientLevel level, BlockPos support, BlockState base, ItemStack held, Direction face) {
        if (!base.is(ContentRegistry.MECHANICAL_LIFT.get()) || !face.getAxis().isHorizontal()
                || !shaftPart(held) || !held.getComponentsPatch().isEmpty()) return false;
        var below = support.below();
        return base.getValue(TransportBlock.Lift.GEARED)
                || loaded(level, below) && !level.getBlockState(below).is(ContentRegistry.MECHANICAL_LIFT.get());
    }

    /// 河泵和谐振器的侧轴只取水力，供电另接。
    private static boolean waterShaftLoad(BlockState base) {
        return base.is(ContentRegistry.RIVER_PUMP.get()) || base.is(ContentRegistry.MOON_RESONATOR.get());
    }

    /// 弯头接出的第一节仍须是直轴或离合，不能直接贴电机。
    static boolean shaftMount(ItemStack held, BlockState base, Direction face) {
        if (!shaftPart(held) || !face.getAxis().isHorizontal() || base.hasBlockEntity())
            return false;
        if (base.is(ContentRegistry.SHAFT_ELBOW.get()))
            return ShaftElbowBlock.otherPort(base.getValue(ShaftElbowBlock.FACING), face) != null;
        if (base.getBlock() instanceof ShaftForkBlock)
            return face != base.getValue(ShaftForkBlock.FACING);
        if (base.is(ContentRegistry.ELECTRIC_MOTOR.get()))
            return face == base.getValue(BlockStateProperties.HORIZONTAL_FACING);
        return (base.is(ContentRegistry.MECHANICAL_PRESS.get())
                || waterShaftLoad(base) && held.getComponentsPatch().isEmpty())
                && face.getAxis() != base.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis();
    }

    static boolean collectorCap(ClientLevel level, BlockPos tip, BlockState base, ItemStack held, Direction outward) {
        return held.is(ContentRegistry.AMETHYST_COLLECTOR_ITEM.get()) && AmethystCollectorBlock.mountFace(base) == outward
                && !base.canBeReplaced() && AmethystCollectorBlock.mounted(level, tip, outward);
    }

    static boolean emptyCauldron(ItemStack held) {
        return held.is(Items.CAULDRON) && held.getComponentsPatch().isEmpty()
                && held.getItem() instanceof BlockItem item && item.getBlock() == Blocks.CAULDRON;
    }

    /// 凝岩器正面接木桶，空锅只贴左右侧。加液仍是独立的原版操作。
    static boolean vesselMount(BlockState base, ItemStack held, Direction face) {
        if (emptyCauldron(held)) {
            return base.is(ContentRegistry.ROCK_CONDENSER.get()) && face.getAxis().isHorizontal()
                    && base.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis() != face.getAxis();
        }
        if (!WorksCrateBlock.accepts(held) || !held.getComponentsPatch().isEmpty()) return false;
        if (face != Direction.UP) {
            if (!face.getAxis().isHorizontal()) return false;
            /// 两机都有后进前出，只有电解槽右侧是固定副产口。
            boolean cell = base.is(ContentRegistry.ELECTROLYSIS_CELL.get());
            if (cell || base.is(ContentRegistry.ARCANE_ASSEMBLER.get())) {
                Direction front = base.getValue(BlockStateProperties.HORIZONTAL_FACING);
                return face.getAxis() == front.getAxis() || cell && face == front.getClockWise();
            }
            /// 河泵可选前后任一桶位；锅炉只从背面取水。
            if (base.is(ContentRegistry.RIVER_PUMP.get()))
                return face.getAxis() == base.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis();
            if (base.is(ContentRegistry.STEAM_GENERATOR.get()))
                return face == base.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
            return (base.is(ContentRegistry.POWERED_MINE.get()) || base.is(ContentRegistry.ROCK_CONDENSER.get())
                    || base.is(ContentRegistry.LANDING_HEAD.get()))
                    && base.getValue(BlockStateProperties.HORIZONTAL_FACING) == face;
        }
        if (verticalTransport(base.getBlock())) return true;
        if (base.hasBlockEntity()) return false;
        if (base.is(ContentRegistry.POWERED_MINE.get())) return base.getValue(PoweredMineBlock.SORTING);
        if (base.is(ContentRegistry.AMETHYST_COLLECTOR.get()))
            return base.getValue(AmethystCollectorBlock.INTAKE) != Direction.UP;
        return SluiceBlock.usesTopInput(base) || base.is(ContentRegistry.ALLOY_FURNACE.get())
                || base.is(ContentRegistry.STEAM_GENERATOR.get()) || base.is(ContentRegistry.MOON_RESONATOR.get())
                || base.is(ContentRegistry.MOON_CELL_GENERATOR.get())
                || base.is(ContentRegistry.ELECTROLYSIS_CELL.get()) || base.is(ContentRegistry.ARCANE_ASSEMBLER.get());
    }

    private static boolean vesselReceiver(ClientLevel level, BlockPos pos, ItemStack held) {
        var seat = WorkshopPlan.mountSeat(pos);
        if (seat == null) return false;
        var support = pos.relative(seat.face().getOpposite());
        return loaded(level, support) && seat.accepts(level.getBlockState(support), held);
    }

    static boolean verticalTransport(Block block) {
        return block == ContentRegistry.CHUTE.get() || block == ContentRegistry.MECHANICAL_LIFT.get();
    }

    static boolean transport(BlockState state) {
        return state.is(ContentRegistry.BELT.get()) || state.is(ContentRegistry.SPLITTER.get())
                || state.is(ContentRegistry.LOT_GATE.get())
                || state.is(ContentRegistry.LANDING_HEAD.get()) || state.is(ContentRegistry.PAIRING_DRUM.get())
                || verticalTransport(state.getBlock());
    }

    /// 比对安装方向，不把进度、阈值或采样结果视作重装要求。
    private static boolean matches(BlockState actual, BlockState planned) {
        if (!actual.is(planned.getBlock())) return false;
        if (planned.is(ContentRegistry.ROLL_STAND.get()) || planned.is(ContentRegistry.CASING_PRESS.get())) return planned == actual;
        if (planned.is(ContentRegistry.MOON_POST.get()) || planned.is(ContentRegistry.PRISM_MIRROR.get())
                || planned.is(ContentRegistry.PRISM_SELECTOR.get()))
            return planned == actual;
        if (planned.is(ContentRegistry.CRANE_RAIL.get()) || planned.is(ContentRegistry.CRANE_STOP.get()))
            return actual.getValue(BlockStateProperties.HORIZONTAL_AXIS) == planned.getValue(BlockStateProperties.HORIZONTAL_AXIS);
        if (planned.is(ContentRegistry.SADDLE_PIPE.get()))
            return actual.getValue(BlockStateProperties.HORIZONTAL_AXIS) == planned.getValue(BlockStateProperties.HORIZONTAL_AXIS);
        if (planned.is(ContentRegistry.SURPLUS_COIL.get()) || planned.is(ContentRegistry.CAPACITOR_TAP.get()))
            return actual.getValue(BlockStateProperties.FACING) == planned.getValue(BlockStateProperties.FACING);
        if (planned.getBlock() instanceof ShuttleValveBlock) {
            return actual.setValue(ShuttleValveBlock.POWERED, planned.getValue(ShuttleValveBlock.POWERED)) == planned;
        }
        if (planned.is(Blocks.CRAFTER)) {
            return actual.getValue(BlockStateProperties.ORIENTATION) == planned.getValue(BlockStateProperties.ORIENTATION);
        }
        if (planned.is(ContentRegistry.STOCK_GATE.get()) || planned.is(ContentRegistry.RESTOCK_GAUGE.get())
                || WorksCrateBlock.accepts(planned)
                || planned.is(ContentRegistry.FIN_BANK.get())
                || planned.is(ContentRegistry.PIPE_STAND.get()) || planned.is(ContentRegistry.DOSE_METER.get())
                || planned.is(ContentRegistry.FLOW_VANE.get())
                || planned.is(ContentRegistry.SPLIT_YOKE.get())
                || planned.is(ContentRegistry.FLOW_PLOTTER.get())
                || planned.is(ContentRegistry.INDICATOR_ROD.get())
                || planned.is(ContentRegistry.FLAP_BOARD.get())
                || planned.is(ContentRegistry.SHIFT_CLOCK.get())
                || planned.is(ContentRegistry.FLOAT_SWITCH.get()) || planned.is(ContentRegistry.LINE_SEMAPHORE.get())
                || planned.is(ContentRegistry.INSET_LAMP.get()) || planned.is(ContentRegistry.WORK_LAMP.get())) {
            return actual.getValue(BlockStateProperties.FACING) == planned.getValue(BlockStateProperties.FACING);
        }
        if (planned.getBlock() instanceof AzimuthTileBlock) return actual == planned;
        if (planned.is(ContentRegistry.HELIOSTAT.get()))
            return actual.getValue(HeliostatBlock.AIM) == planned.getValue(HeliostatBlock.AIM);
        if (planned.is(ContentRegistry.AMETHYST_COLLECTOR.get())) {
            return actual.getValue(AmethystCollectorBlock.INTAKE) == planned.getValue(AmethystCollectorBlock.INTAKE);
        }
        if (planned.hasProperty(TransportBlock.SLOPE)
                && actual.getValue(TransportBlock.SLOPE) != planned.getValue(TransportBlock.SLOPE)) return false;
        if (planned.getBlock() instanceof SpanMastBlock && (
                planned.getValue(SpanMastBlock.RECEIVE) != actual.getValue(SpanMastBlock.RECEIVE)
                || planned.getValue(SpanMastBlock.DOWN) != actual.getValue(SpanMastBlock.DOWN))) return false;
        if (frontOutputMachine(planned) || readsStock(planned) || planned.is(ContentRegistry.LANDING_HEAD.get())
                || planned.is(ContentRegistry.DUSK_GLASS.get())
                || planned.is(ContentRegistry.DEMAND_WATCH.get()) || planned.is(ContentRegistry.INDUSTRIAL_ANALYZER.get())
                || planned.is(ContentRegistry.MOON_LENS.get())
                || planned.is(ContentRegistry.SHAFT_FORK.get())
                || planned.is(ContentRegistry.CAM_DRUM.get()) || planned.is(ContentRegistry.GAP_WATCH.get())
                || planned.is(ContentRegistry.RATIO_BALANCE.get()) || planned.is(ContentRegistry.WET_TOWER.get())
                || planned.is(ContentRegistry.ROUTE_FLAG.get())
                || planned.is(ContentRegistry.WITNESS_RELAY.get())
                || planned.is(ContentRegistry.DEVIATION_RELAY.get())
                || planned.is(ContentRegistry.ROPEWAY_STATION.get()) || planned.is(ContentRegistry.ROPE_TURN.get())
                || planned.is(ContentRegistry.FREIGHT_DISPATCHER.get())
                || planned.is(ContentRegistry.FREIGHT_GATE.get()) || planned.is(ContentRegistry.ROPE_LOADER.get())
                || planned.is(ContentRegistry.BRIDGE_CRANE.get()) || planned.is(ContentRegistry.RECUPERATOR.get())
                || planned.is(ContentRegistry.LOT_GATE.get())
                || planned.is(ContentRegistry.BELT.get()) || planned.is(ContentRegistry.PAIRING_DRUM.get())
                || planned.is(ContentRegistry.SPLITTER.get()) || planned.is(ContentRegistry.SHAFT_ELBOW.get())) {
            return actual.getValue(BlockStateProperties.HORIZONTAL_FACING)
                    == planned.getValue(BlockStateProperties.HORIZONTAL_FACING);
        }
        if (planned.is(ContentRegistry.SHAFT.get()) || planned.is(ContentRegistry.SHAFT_CLUTCH.get())
                || planned.is(ContentRegistry.WATER_WHEEL.get())
                || planned.is(ContentRegistry.WIRE_BRIDGE.get()) || inlinePart(planned)) {
            return actual.getValue(BlockStateProperties.AXIS) == planned.getValue(BlockStateProperties.AXIS);
        }
        return true;
    }

    private static Status check(BlockPos pos, BlockState state) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var player = mc.player;
        if (level == null || player == null || mc.gameMode == null || !loaded(level, pos)) return Status.BLOCKED;
        if (pos.equals(PlacementAck.position())) return Status.BLOCKED;
        if (state.is(ContentRegistry.SHAFT_CLUTCH.get())
                && state.getValue(BlockStateProperties.AXIS) == Direction.Axis.Y) return Status.BLOCKED;
        var current = level.getBlockState(pos);
        if (state.getValueOrElse(TransportBlock.SLOPE, Slope.FLAT) != Slope.FLAT
                && (!loaded(level, pos.above()) || !level.isEmptyBlock(pos.above()))) return Status.BLOCKED;
        var below = level.getBlockState(pos.below());
        if (below.getValueOrElse(TransportBlock.SLOPE, Slope.FLAT) != Slope.FLAT) return Status.BLOCKED;
        if (current.is(state.getBlock())) return matches(current, state) ? Status.BUILT : Status.BLOCKED;
        if ((!current.canBeReplaced() || current.hasBlockEntity())
                && !(BeltLoom.supports(state) && BeltLoom.canCover(level, pos))) return Status.BLOCKED;
        var stack = player.getMainHandItem();
        if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem item) || item.getBlock() != state.getBlock())
            return Status.MISSING;
        boolean crafter = state.is(Blocks.CRAFTER) && stack.is(Items.CRAFTER);
        boolean cauldron = state.is(Blocks.CAULDRON) && emptyCauldron(stack);
        boolean receiver = (WorksCrateBlock.accepts(state) || cauldron) && current.isAir() && vesselReceiver(level, pos, stack);
        boolean elbow = state.is(ContentRegistry.SHAFT_ELBOW.get()) && current.isAir()
                && WorkshopPlan.aimedSingle(pos, state.getBlock());
        if ((item.getClass() != BlockItem.class && !(item instanceof WorkshopBlockItem)
                && item.getClass() != TransportBlock.BeltItem.class
                && !(cauldron && receiver)) || (!passive(item.getBlock()) && !RailSketch.accepts(item.getBlock()) && !anchorPart(stack)
                && !state.is(ContentRegistry.FLUID_PIPE.get())
                && !frontOutputMachine(state) && !readsStock(state) && !state.is(ContentRegistry.SLUICE.get())
                && !state.is(ContentRegistry.HELIOSTAT.get())
                && !state.is(ContentRegistry.SHAFT_CLUTCH.get()) && !StockGateBlock.attaches(stack) && !elbow
                && !state.is(ContentRegistry.FREIGHT_DISPATCHER.get())
                && !state.is(ContentRegistry.ROPE_TURN.get()) && !state.is(ContentRegistry.ROPE_LOADER.get())
                && !state.is(ContentRegistry.BRIDGE_CRANE.get()) && !state.is(ContentRegistry.ROPEWAY_STATION.get())
                && !state.is(ContentRegistry.AMETHYST_COLLECTOR.get()) && !transport(state) && !crafter && !receiver)
                || stack.has(DataComponents.CONSUMABLE) || stack.has(DataComponents.BLOCK_ENTITY_DATA)
                || stack.has(DataComponents.BLOCK_STATE) || !stack.isItemEnabled(level.enabledFeatures())
                || !player.isAlive() || player.isSpectator() || !player.mayBuild() || !level.mayInteract(player, pos)
                || player.isUsingItem() || mc.gameMode.isDestroying() || player.getCooldowns().isOnCooldown(stack))
            return Status.BLOCKED;
        return WorkshopPicking.inReach(player.getEyePosition(), Vec3.atCenterOf(pos),
                player.blockInteractionRange() + Math.sqrt(3.0) / 2) ? Status.READY : Status.FAR;
    }

    /// A low pipe bundle is itself the real support for a bridge belt.
    /// Clip to a junction instead of clicking through it at the buried floor.
    private static @Nullable Attempt cover(BlockPos pos, BlockState state) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var player = mc.player;
        var stack = player.getMainHandItem();
        if (!BeltLoom.canCover(level, pos) || !state.canSurvive(level, pos)
                || !level.isUnobstructed(state, pos, CollisionContext.placementContext(player))) return null;
        var eye = player.getEyePosition();
        for (var pipe : Conduits.at(level, pos)) {
            var point = Vec3.atLowerCornerOf(pos).add(pipe.x()/16., pipe.y()/16., pipe.z()/16.);
            var hit = level.clip(new ClipContext(eye, point, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
            if (hit.getType() != HitResult.Type.BLOCK || hit.isInside() || !pos.equals(hit.getBlockPos())
                    || !WorkshopPicking.inReach(eye, hit.getLocation(), player.blockInteractionRange())
                    || !player.mayUseItemAt(pos, hit.getDirection(), stack)) continue;
            var context = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit);
            if (context.replacingClickedOnBlock() && context.canPlace() && context.getClickedPos().equals(pos))
                return new Attempt(pos, state, hit, false);
        }
        return null;
    }

    private static @Nullable Attempt find(BlockPos pos, @Nullable BlockState state) {
        var mc = Minecraft.getInstance();
        var held = mc.player.getMainHandItem();
        if (state != null && BeltLoom.supports(state) && Conduits.is(mc.level.getBlockState(pos)))
            return cover(pos, state);
        if (StockGateBlock.attaches(held)) {
            // Prefer an actual store over the floor; an already-pinned inlet must never swivel.
            if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                    && !hit.isInside() && pos.equals(hit.getBlockPos().relative(hit.getDirection()))
                    && loaded(mc.level, hit.getBlockPos()) && StockGateBlock.accepts(held, mc.level.getBlockState(hit.getBlockPos()))) {
                var direct = against(pos, hit.getDirection(), null, state, 0, null);
                if (direct != null && (state == null || matches(direct.state, state))) return direct;
            }
            for (var outward : FACES) {
                if (state != null && state.getValue(StockGateBlock.SOURCE) != outward.getOpposite()) continue;
                var box = pos.relative(outward.getOpposite());
                if (!loaded(mc.level, box) || !StockGateBlock.accepts(held, mc.level.getBlockState(box))) continue;
                var seat = against(pos, outward, null, state, 0, null);
                if (seat != null && (state == null || matches(seat.state, state))) return seat;
            }
        }
        if (held.is(ContentRegistry.RESTOCK_GAUGE_ITEM.get())) return null;
        boolean looseSwitch = state == null && inlinePart(held);
        boolean sensor = state == null && (held.is(ContentRegistry.STOCK_SENSOR_ITEM.get())
                || held.is(ContentRegistry.TALLY_COUNTER_ITEM.get()));
        Direction.Axis preferred = state != null && state.hasProperty(BlockStateProperties.AXIS)
                ? state.getValue(BlockStateProperties.AXIS) : Direction.Axis.Y;
        if ((looseSwitch || sensor) && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && !hit.isInside() && pos.equals(hit.getBlockPos().relative(hit.getDirection()))) {
            if (sensor) {
                var clicked = against(pos, hit.getDirection(), null, null, 0, null);
                if (clicked != null) return clicked;
            } else preferred = hit.getDirection().getAxis();
        }
        Attempt fallback = null;
        for (int pass = 0; pass < 2; pass++) {
            for (Direction face : FACES) {
                if ((face.getAxis() == preferred) != (pass == 0)) continue;
                for (int lift = 0; lift <= (canLift(state, face) ? 1 : 0); lift++) {
                    var attempt = against(pos, face, null, state, lift, null);
                    if (attempt == null || state != null && !matches(attempt.state, state)) continue;
                    if (!looseSwitch || attempt.powerPort) return attempt;
                    if (fallback == null) fallback = attempt;
                }
            }
        }
        return fallback;
    }

    static @Nullable Vec3 cornerPoint(BlockPos pos, BlockHitResult hit, Set<BlockPos> siblings) {
        var side = hit.getDirection();
        var step = pos.subtract(hit.getBlockPos());
        if (hit.getType() != HitResult.Type.BLOCK || hit.isInside() || !siblings.contains(hit.getBlockPos())
                || !side.getAxis().isHorizontal() || step.getY() != 0 || step.get(side.getAxis()) != 0
                || step.distManhattan(BlockPos.ZERO) != 1) return null;
        return Vec3.atBottomCenterOf(pos).add(Vec3.atLowerCornerOf(step.relative(side)).scale(0.375));
    }

    private static boolean canLift(@Nullable BlockState state, Direction face) {
        return state != null && state.is(ContentRegistry.BELT.get()) && face.getAxis().isHorizontal();
    }

    /// A half run can move the outline centre into empty space between two arms.
    /// On tubes the contact lies on the axis through the hub, not the box centre.
    static Vec3 supportPoint(BlockPos support, AABB bounds, Direction face, boolean hub) {
        var center = hub ? Vec3.atCenterOf(support) : bounds.getCenter();
        return center.with(face.getAxis(), face.getAxisDirection() == Direction.AxisDirection.POSITIVE
                ? bounds.max(face.getAxis()) : bounds.min(face.getAxis()));
    }

    /// An existing crossing can hide the offset normally used to express an
    /// exit. A planned belt has an explicit direction, so a visible corner of
    /// the same solid floor tile is just as good. Never try its neighbour or
    /// a machine, nor reach through another belt. Keep the ordinary hit checks.
    private static BlockHitResult floorCorner(ClientLevel level, BlockPos support,
                                               Vec3 eye, BlockHitResult first) {
        var player = Minecraft.getInstance().player;
        int sx = eye.x < support.getX() + .5 ? 1 : -1;
        int sz = eye.z < support.getZ() + .5 ? 1 : -1;
        for (int i = 0; i < 4; i++) {
            var point = Vec3.atCenterOf(support).add(
                    (i & 1) == 0 ? sx * .375 : -sx * .375, .5,
                    (i & 2) == 0 ? sz * .375 : -sz * .375);
            if (!WorkshopPicking.inReach(eye, point, player.blockInteractionRange())) continue;
            var end = point.add(point.subtract(eye).scale(.001));
            var hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
            if (hit.getType() == HitResult.Type.BLOCK && !hit.isInside()
                    && hit.getDirection() == Direction.UP && hit.getBlockPos().equals(support)) return hit;
        }
        return first;
    }

    private static @Nullable Attempt against(BlockPos pos, Direction face, @Nullable BlockState projected,
                                              @Nullable BlockState desired, int lift, @Nullable Set<BlockPos> siblings) {
        if (desired != null && inlinePart(desired)
                && desired.getValue(BlockStateProperties.AXIS) != face.getAxis()) return null;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        var player = mc.player;
        var stack = player.getMainHandItem();
        boolean cauldron = emptyCauldron(stack);
        boolean vessel = WorksCrateBlock.accepts(stack) || cauldron;
        boolean bracket = anchorPart(stack);
        var seat = vessel || bracket ? WorkshopPlan.mountSeat(pos) : null;
        if (vessel && seat == null) return null;
        if (seat != null && (projected != null || siblings != null || lift != 0 || seat.face() != face)) return null;
        var support = pos.relative(face.getOpposite()).below(lift);
        if (!loaded(level, support) || !level.mayInteract(player, support)) return null;
        if (projected == null && support.equals(PlacementAck.position())) return null;
        var base = projected == null ? level.getBlockState(support) : projected;
        if (lift == 1) {
            var slope = base.getValueOrElse(TransportBlock.SLOPE, Slope.FLAT);
            if (slope == Slope.FLAT || base.getValue(TransportBlock.FACING) != (slope == Slope.UP ? face : face.getOpposite())
                    || !level.isEmptyBlock(pos.below()) || !level.isEmptyBlock(support.above())
                    || !player.isWithinBlockInteractionRange(pos, 0.0)) return null;
        }
        if (base.canBeReplaced()) return null;
        if (seat != null && (!level.getBlockState(pos).isAir() || !seat.accepts(base, stack))) return null;
        boolean tube = PipeSketch.support(support, base, face, stack);
        if (PipeSketch.holds(stack) && !tube && (base.is(ContentRegistry.SADDLE_PIPE.get())
                || base.is(ContentRegistry.FLUID_PIPE.get()) || base.is(ContentRegistry.PIPE_STAND.get()))) return null;
        boolean conductor = powerPart(stack);
        if ((stack.is(ContentRegistry.STOCK_SENSOR_ITEM.get()) || stack.is(Items.CRAFTER))
                && !stockSupport(base)) return null;
        boolean port = conductor && powerPort(base, face, stack);
        if (conductor && !port && (inlinePart(base) || base.is(ContentRegistry.WIRE_BRIDGE.get()))) return null;
        boolean bridge = projected == null && stack.is(ContentRegistry.HEAT_BRIDGE_ITEM.get())
                && bridgeSupport(base, face, direction(player).getOpposite());
        boolean shaft = projected == null && shaftMount(stack, base, face);
        if (shaft && waterShaftLoad(base) && !level.getBlockState(pos).isAir()) return null;
        boolean wheel = stack.is(ContentRegistry.WATER_WHEEL_ITEM.get());
        if (wheel && WorkshopPlan.aimedSingle(pos, ContentRegistry.WATER_WHEEL.get())) {
            if (projected != null || siblings != null || !stack.getComponentsPatch().isEmpty()
                    || !level.getBlockState(pos).isAir() || !shaftEnd(base, face)) return null;
            shaft = true;
        }
        if (base.is(ContentRegistry.MECHANICAL_LIFT.get()) && shaftPart(stack) && face.getAxis().isHorizontal()) {
            if (projected != null || !level.getBlockState(pos).isAir() || !liftShaft(level, support, base, stack, face))
                return null;
            shaft = true;
        }
        boolean elbow = stack.is(ContentRegistry.SHAFT_ELBOW_ITEM.get());
        if (elbow && (projected != null || siblings != null || !shaftEnd(base, face))) return null;
        if (base.is(ContentRegistry.SHAFT_ELBOW.get()) && (!shaft || siblings != null || desired == null
                || !level.getBlockState(pos).isAir() || !WorkshopPlan.aimedSingle(pos, desired.getBlock()))) return null;
        boolean clutchEnd = !wheel && projected == null && base.is(ContentRegistry.SHAFT_CLUTCH.get()) && shaftEnd(base, face)
                && WorkshopPicking.drivePart(stack, face, direction(player));
        if (stack.is(ContentRegistry.SHAFT_CLUTCH_ITEM.get())
                && (base.is(ContentRegistry.SHAFT.get()) || base.is(ContentRegistry.WATER_WHEEL.get()))
                && base.getValue(BlockStateProperties.AXIS) != face.getAxis()) return null;
        boolean cap = projected == null && stack.is(ContentRegistry.AMETHYST_COLLECTOR_ITEM.get())
                && WorkshopPlan.aimedSingle(pos, ContentRegistry.AMETHYST_COLLECTOR.get())
                && collectorCap(level, support, base, stack, face);
        if (!cap && desired != null && desired.is(ContentRegistry.AMETHYST_COLLECTOR.get())
                && desired.getValue(AmethystCollectorBlock.INTAKE) != Direction.DOWN) return null;
        boolean mount = frameMount(level, support, base, stack, face);
        if (mount && Conduits.is(base) && hydraulicClip(stack) && LoomGauge.id(level, support, face) < 1)
            return null;
        boolean gate = projected == null && siblings == null && lift == 0 && StockGateBlock.attaches(stack)
                && stack.getComponentsPatch().isEmpty() && level.getBlockState(pos).isAir() && StockGateBlock.accepts(stack, base);
        // A manifest specifies its own grade. Clip the real centre of a narrow
        // beam, not the off-centre click previously used to encode direction.
        // This is a top seat only, not a general-purpose automatic interaction.
        boolean seatBelt = projected == null && lift == 0 && face == Direction.UP
                && desired != null && desired.is(ContentRegistry.BELT.get()) && !base.hasBlockEntity()
                && (base.getBlock() instanceof io.github.tki_sor.veilmatics.server.PierColumnBlock || base.is(ContentRegistry.GALLERY_TRUSS.get())
                || base.is(ContentRegistry.BAY_PANEL.get()) || base.is(ContentRegistry.SERVICE_DECK.get()));
        if (!seatBelt && !tube && !gate && !mount && !vessel && !port && !bridge && !shaft && !clutchEnd && !cap
                && !transport(base)
                && (base.hasBlockEntity() || !passive(base.getBlock()))) return null;
        boolean cable = base.is(ContentRegistry.POWER_CABLE.get());
        boolean span = base.is(ContentRegistry.FLUID_PIPE.get());
        if ((span || cable) && projected != null) base = base.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(face), false);
        var shape = base.getShape(level, support, CollisionContext.of(player));
        if (shape.isEmpty()) return null;
        var bounds = shape.bounds().move(support);
        var eye = player.getEyePosition();
        boolean hub = cable || tube && (span || base.is(ContentRegistry.SADDLE_PIPE.get()))
                || base.is(ContentRegistry.SHAFT_FORK.get())
                || base.is(ContentRegistry.SHAFT_ELBOW.get())
                || mount && (base.is(ContentRegistry.FLUID_PIPE.get()) || base.getBlock() instanceof ShuttleValveBlock);
        // Re-clip a pinned contact from the current eye. A nearby floor may not steal the stand.
        var point = mount && seat != null ? seat.point() : supportPoint(support, bounds, face, hub);
        // Aim at the output side of the support. The actual clipped hit must reproduce the preview.
        if (!seatBelt && desired != null && desired.getBlock() instanceof TransportBlock.Horizontal) {
            var facing = desired.getValue(TransportBlock.FACING);
            var slope = desired.getValueOrElse(TransportBlock.SLOPE, Slope.FLAT);
            point = Vec3.atCenterOf(support).with(face.getAxis(), point.get(face.getAxis()))
                    .add(TransportBlock.placementOffset(face, facing, slope));
            /// 提升机顶面在 3/8 处收边，沿主轴内移，仍保留朝向和坡度编码。
            if (projected == null && face == Direction.UP && slope != Slope.DOWN
                    && base.is(ContentRegistry.MECHANICAL_LIFT.get())) point = point.relative(facing, -1.0 / 2048);
            if (face.getAxis().isHorizontal()) point = point.add(0, lift - 0.25, 0);
        }
        if (!WorkshopPicking.inReach(eye, point, player.blockInteractionRange())) return null;
        var end = point.add(point.subtract(eye).scale(0.001));
        var hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (projected == null && siblings == null && lift == 0 && face == Direction.UP
                && desired != null && desired.is(ContentRegistry.BELT.get()) && !base.hasBlockEntity()
                && hit.getType() == HitResult.Type.BLOCK && !hit.isInside()
                && !support.equals(hit.getBlockPos()) && Block.isShapeFullBlock(shape)) {
            hit = floorCorner(level, support, eye, hit);
        }
        if (siblings != null) {
            var floor = base.getBlock().getClass();
            if (floor != Block.class && floor != RotatedPillarBlock.class && !base.is(Blocks.GRASS_BLOCK)) return null;
            if (desired == null || desired.getBlock().getClass() != Block.class
                    || !desired.isCollisionShapeFullBlock(level, pos) || !Block.isShapeFullBlock(shape)) return null;
            var corner = cornerPoint(pos, hit, siblings);
            if (corner == null || !WorkshopPicking.inReach(eye, corner, player.blockInteractionRange())) return null;
            end = corner.add(corner.subtract(eye).scale(0.001));
            hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        }
        if (projected != null || lift == 1) {
            if (hit.getType() != HitResult.Type.MISS && !hit.getBlockPos().equals(support)) return null;
            hit = shape.clip(eye, end, support);
            if (hit == null) return null;
        }
        if (hit.getType() != HitResult.Type.BLOCK || hit.isInside() || !hit.getBlockPos().equals(support)
                || hit.getDirection() != face || !WorkshopPicking.inReach(eye, hit.getLocation(), player.blockInteractionRange()))
            return null;
        var context = projected == null ? new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit)
                : new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit) {
                    // The future support occupies its own cell even though the live world still contains air.
                    { replaceClicked = false; }
                };
        if (!context.canPlace()) return null;
        if (projected != null && lift == 1) {
            context = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit.withPosition(pos));
        }
        if (projected == null || lift != 1 || stack.getItem() instanceof WorkshopBlockItem) {
            context = ((BlockItem) stack.getItem()).updatePlacementContext(context);
        }
        if (context == null || !context.canPlace() || !pos.equals(context.getClickedPos())
                || !player.mayUseItemAt(pos, face, stack)) return null;
        // A belt manifest carries its own exact compass and grade. A clicked rib or
        // a walking player's yaw cannot override it while testing the support.
        var placement = desired != null && desired.is(ContentRegistry.BELT.get()) ? desired
                : ((BlockItem) stack.getItem()).getBlock().getStateForPlacement(context);
        if (placement == null || cauldron && !placement.is(Blocks.CAULDRON) || !placement.canSurvive(level, pos)
                || !level.isUnobstructed(placement, pos, CollisionContext.placementContext(player))) return null;
        if (gate && placement.getValue(StockGateBlock.SOURCE) != face.getOpposite()) return null;
        if (mount && placement.is(ContentRegistry.MOON_POST.get())
                && placement.getValue(BlockStateProperties.FACING) != face) return null;
        if (mount && placement.is(ContentRegistry.LANDING_HEAD.get())
                && placement.getValue(TransportBlock.FACING) != face) return null;
        if (bridge && !bridgeSupport(base, face, placement.getValue(BlockStateProperties.HORIZONTAL_FACING))) return null;
        if (shaft && placement.getValue(BlockStateProperties.AXIS) != face.getAxis()) return null;
        if (elbow && ShaftElbowBlock.otherPort(placement.getValue(ShaftElbowBlock.FACING), face.getOpposite()) == null)
            return null;
        return new Attempt(pos, placement, hit, port);
    }
}
