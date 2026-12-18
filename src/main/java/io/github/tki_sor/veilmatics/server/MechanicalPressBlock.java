package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlastFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// 侧轴优先用水力。进度即机内的一份物料，达到末步后出料不再取力。
public final class MechanicalPressBlock extends Block implements PowerProbeItem.LocalReadout {
    static final int CATCH = 1;

    @FunctionalInterface public interface StopListener {
        void update(Level level, BlockPos pos, int code);
    }

    private static @Nullable StopListener stops;
    public static void receiveStops(StopListener listener) { stops = listener; }

    @Override protected boolean triggerEvent(BlockState state, Level level, BlockPos pos, int event, int data) {
        if (event != CATCH) return super.triggerEvent(state, level, pos, event, data);
        if (level.isClientSide() && stops != null && data >= 0 && data <= 6) stops.update(level, pos, data);
        return true;
    }

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty PROGRESS =
            IntegerProperty.create("progress", PressRule.EMPTY, PressRule.READY);

    public static final BooleanProperty UPGRADED = BooleanProperty.create("upgraded");
    private static final int INTERVAL = PressRule.STEP_TICKS;
    static final int RETRY_TICKS = 10;
    private static final int HOT_FIRST_STROKE = PressRule.HOT_FIRST_STROKE;
    public static final int NUGGETS_PER_BILLET = 9;
    private static final String STATUS = "status.veilmatics.press.";

    /// Stable across strokes: updating a billet never pushes an entity or changes a neighbour.
    private static final Map<Direction, VoxelShape> FRAME = Shapes.rotateHorizontal(Shapes.or(
            box(0,0,0,16,3,16), box(2,3,1,14,4,15),
            box(0,3,5,4,14,11), box(12,3,5,16,14,11),
            box(1,12,5,15,15,11), box(5,15,5,11,16,11),
            box(4,4,4,12,12,12)));

    public MechanicalPressBlock(BlockBehaviour.Properties properties) {
        super(properties.noOcclusion());
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.NORTH).setValue(PROGRESS, PressRule.EMPTY).setValue(UPGRADED, false));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return FRAME.get(state.getValue(FACING));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PROGRESS, UPGRADED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    /// 读机内物料，不读前箱。热坯和冷坯都只在投料、成板和出料时改变信号。
    private static int signal(int progress) {
        return switch (progress) {
            case PressRule.EMPTY -> 0;
            case PressRule.READY -> 15;
            default -> 1;
        };
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return signal(state.getValue(PROGRESS));
    }

    private void notifyTransition(ServerLevel level, BlockPos pos, int before, int after) {
        if (after != PressRule.EMPTY || before == PressRule.READY)
            ModuleBench.press(level, pos, ModuleBench.Stop.RUNNING);
        if (before == PressRule.EMPTY && after != PressRule.EMPTY) WorkshopMeter.press(level, pos, false);
        if (signal(before) != signal(after)) ComparatorOutput.update(level, pos, this);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        WorkshopMeter.removePress(level, pos);
        MachinePorts.removed(level, pos);
        notifyTransition(level, pos, state.getValue(PROGRESS), PressRule.EMPTY);
        ModuleBench.clearPress(level, pos);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && old.getBlock() != this) {
            server.scheduleTick(pos, this, INTERVAL);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // 原版计划刻随区块暂停和恢复。即使缺料、停机或出口堵塞也保留下一次检查。
        if (!PowerCableBlock.activePosition(level, pos)) {
            level.scheduleTick(pos, this, 10);
            return;
        }
        boolean upgraded = state.getValue(UPGRADED);
        Direction front = state.getValue(FACING);
        int progress = state.getValue(PROGRESS);
        var feed = feed(level, pos, state);
        SlotChange input = feed.input;
        if (spentBucket(input)) {
            ModuleBench.press(level, pos, ModuleBench.Stop.MATERIAL);
            level.scheduleTick(pos, this, 10);
            returnBucket(level, pos, state, feed, true);
            return;
        }
        if (!canTakeBillet(level, pos, front, input)) {
            ModuleBench.press(level, pos, ModuleBench.Stop.UNKNOWN);
            level.scheduleTick(pos, this, 10);
            return;
        }
        boolean ore = rawIron(input);
        boolean needsOutlet = feed.needsOutlet();
        // 未接通产线的水力冷轧仍可先暂存一张板，接通后则按下游工位的真实余位启停。
        if (needsOutlet && (ore && feed.heat == null || level.getBlockState(pos) != state)) {
            ModuleBench.press(level, pos, ore && feed.heat == null ? ModuleBench.Stop.MATERIAL : ModuleBench.Stop.OUTPUT);
            level.scheduleTick(pos, this, 10);
            return;
        }
        if (needsOutlet || input != null) {
            var outlet = plateOutlet(level, pos, state);
            if (needsOutlet ? !outlet.ready() : outlet.backedUp()) {
                outlet.refused(level, pos, state);
                level.scheduleTick(pos, this, 10);
                return;
            }
        }
        boolean powered = false;
        Drive source = Drive.NO_INPUT;
        int retry = RETRY_TICKS;
        if (progress != PressRule.READY && (progress != PressRule.EMPTY || feed.hasBillet())) {
            source = drive(level, pos, front, state, feed, DriveIntent.RUN);
            powered = source.running();
            if (source == Drive.MOTOR_POWER) retry++;
        }
        var output = progress == PressRule.READY ? plateOutlet(level, pos, state) : null;
        if (output == PlateOutlet.BELT_WAIT) {
            // Announce an actual stalled plate only here, never from a HUD or
            // recipe dry run. The junction rechecks READY and the selected face.
            Direction exit = discharge(level, pos, state);
            if (TransportBlockEntity.present(level, pos.relative(exit)) instanceof TransportBlockEntity belt)
                belt.waitingSide(exit);
        }
        int next = PressRule.next(progress, powered, feed.hasBillet(), output != null && output.ready());
        int interval = PressRule.stepTicks(progress, upgraded);
        level.scheduleTick(pos, this, next == progress ? retry : interval);
        if (next == progress) {
            if (output != null) output.refused(level, pos, state);
            else {
                boolean backPressure = source == Drive.MOTOR_BLOCKED || source == Drive.HOPPER_WAIT;
                ModuleBench.press(level, pos, ModuleBench.drive(source),
                        backPressure ? discharge(level, pos, state) : null);
            }
            return;
        }

        if (output != null && output.slot == null) {
            deliverPlate(level, pos, state, output);
            return;
        }

        if (needsOutlet) {
            var live = feed(level, pos, state);
            if (!feed.matches(live) || rawIron(live.input) != ore || level.getBlockState(pos) != state
                    || (feed.nuggetBatch() && !canTakeBillet(level, pos, front, live.input))
                    || !plateOutlet(level, pos, state).ready()) return;
            input = live.input;
        }

        if (feed.belt != null) {
            // 带端的锭仍归皮带所有。首冲落定才取件，停轴、换向或下游背压时均不借料。
            var loaded = state.setValue(PROGRESS, next);
            if (!level.setBlock(pos, loaded, UPDATE_KNOWN_SHAPE)) return;
            if (PowerCableBlock.loaded(level, pos) != loaded || !feed.belt.takeBillet(level, pos)) {
                if (PowerCableBlock.loaded(level, pos) == loaded) level.setBlock(pos, state, UPDATE_KNOWN_SHAPE);
                return;
            }
            if (PowerCableBlock.loaded(level, pos) == loaded) {
                level.sendBlockUpdated(pos, state, loaded, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
                notifyTransition(level, pos, progress, next);
            }
            return;
        }

        /// 余热只还原粗铁或预热普通锭。九粒成坯和双料塔借锭均走完整冷轧。
        var bridge = ore ? feed.heat : input == null || feed.tower() || feed.nuggetBatch()
                ? null : HeatBridgeBlock.preheat(level, pos, front);
        if (bridge != null && (needsOutlet || plateOutlet(level, pos, state).ready())) {
            if (!needsOutlet)
                input = findInput(level, pos.relative(intake(level, pos, front)), Items.IRON_INGOT.getDefaultInstance());
            if (input == null || level.getBlockState(pos) != state) return;
            int first = ore ? next : HOT_FIRST_STROKE;
            if (bridge.begin(level, pos, state.setValue(PROGRESS, first))) {
                takeBillet(input);
                if (ore) FrontierOrders.oreReduced(level);
                notifyTransition(level, pos, progress, first);
                level.updateNeighbourForOutputSignal(bridge.pos(), bridge.state().getBlock());
                return;
            }
            if (ore || level.getBlockState(pos) != state) return;
        }

        // 在服务端同一计划刻内提交。槽位先只做预览，机器写入失败时不改变箱子。
        // 进度变化不影响形状，避免在两次写入之间触发相邻方块的形状更新。
        if (level.setBlock(pos, state.setValue(PROGRESS, next), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) {
            if (input != null) {
                if (feed.nuggetBatch()) feed.takeNuggets((BarrelBlockEntity) input.box());
                else takeBillet(input);
            } else if (output != null && output.slot != null) {
                output.slot.apply();
                WorkshopMeter.press(level, pos, true);
                FrontierOrders.plate(level, upgraded);
            }
            notifyTransition(level, pos, progress, next);
        }
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (!stack.is(ContentRegistry.MOON_STEEL.get()) || !player.mayBuild()) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server))
            return state.getValue(UPGRADED) ? InteractionResult.PASS : InteractionResult.SUCCESS;
        if (player.level() != server || player.isSpectator() || !player.isWithinBlockInteractionRange(pos, 0.0)
                || !PowerCableBlock.activePosition(server, pos) || !server.mayInteract(player, pos))
            return InteractionResult.FAIL;
        BlockState current = PowerCableBlock.loaded(server, pos);
        if (current == null || !current.is(this)) return InteractionResult.FAIL;
        if (current.getValue(UPGRADED)) return InteractionResult.PASS;
        ItemStack held = player.getItemInHand(hand);
        if (!ItemStack.isSameItemSameComponents(held, ContentRegistry.MOON_STEEL.get().getDefaultInstance()))
            return InteractionResult.FAIL;
        if (current.getValue(PROGRESS) != PressRule.EMPTY) {
            player.sendOverlayMessage(Component.translatable(STATUS + "upgrade_busy"));
            return InteractionResult.SUCCESS;
        }
        if (!server.setBlock(pos, current.setValue(UPGRADED, true), UPDATE_CLIENTS)) return InteractionResult.FAIL;
        held.consume(1, player);
        FrontierOrders.upgrade(server);
        player.sendOverlayMessage(Component.translatable(STATUS + "upgrade"));
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) {
            if (state.getValue(UPGRADED) && removeGesture(player)) return removeUpgrade(server, pos, player);
            if (player instanceof ServerPlayer viewer && MachinePortsMenu.open(viewer, pos)) return InteractionResult.SUCCESS;
            player.sendOverlayMessage(status(server, pos, state, DriveIntent.PREVIEW));
        }
        return InteractionResult.SUCCESS;
    }

    private static boolean removeGesture(Player player) {
        return player.isSecondaryUseActive() && player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty();
    }

    private static boolean canRemove(ServerLevel level, BlockPos pos, Player player) {
        return player.level() == level && player.isAlive() && !player.isSpectator() && player.mayBuild()
                && player.isWithinBlockInteractionRange(pos, 0.0) && PowerCableBlock.activePosition(level, pos)
                && level.mayInteract(player, pos);
    }

    private InteractionResult removeUpgrade(ServerLevel level, BlockPos pos, Player player) {
        if (!canRemove(level, pos, player)) return InteractionResult.FAIL;
        var current = PowerCableBlock.loaded(level, pos);
        if (current == null || !current.is(this) || !current.getValue(UPGRADED)) return InteractionResult.FAIL;
        if (current.getValue(PROGRESS) != PressRule.EMPTY) {
            player.sendOverlayMessage(Component.translatable(STATUS + "remove_busy"));
            return InteractionResult.SUCCESS;
        }
        int slot = player.getInventory().getSelectedSlot();
        boolean creative = player.hasInfiniteMaterials();
        var normal = current.setValue(UPGRADED, false);
        int flags = UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE;
        if (!level.setBlock(pos, normal, flags) || PowerCableBlock.loaded(level, pos) != normal)
            return InteractionResult.FAIL;
        if (!canRemove(level, pos, player) || !removeGesture(player) || slot != player.getInventory().getSelectedSlot()
                || creative != player.hasInfiniteMaterials()) {
            level.setBlock(pos, current, flags);
            return InteractionResult.FAIL;
        }
        if (!creative) player.setItemInHand(InteractionHand.MAIN_HAND, ContentRegistry.MOON_STEEL.get().getDefaultInstance());
        player.sendOverlayMessage(Component.translatable(STATUS + "removed"));
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        String rate = state.getValue(UPGRADED) ? "fast" : "normal";
        return Component.translatable(STATUS + rate, status(level, pos, state, DriveIntent.LOCAL));
    }

    private static Component status(ServerLevel level, BlockPos pos, BlockState state, DriveIntent intent) {
        if (!PowerCableBlock.activePosition(level, pos)) return Component.translatable("status.veilmatics.power_probe.unloaded");
        Direction front = state.getValue(FACING);
        int progress = state.getValue(PROGRESS);
        if (progress == PressRule.READY) {
            return Component.translatable(STATUS + plateOutlet(level, pos, state).status);
        }
        var feed = feed(level, pos, state);
        var input = feed.input;
        if (spentBucket(input)) return Component.translatable(STATUS + returnBucket(level, pos, state, feed, false));
        if (!canTakeBillet(level, pos, front, input)) return Component.translatable(STATUS + "unloaded");
        Drive drive = drive(level, pos, front, state, feed, intent);
        if (!drive.running()) {
            if (drive == Drive.NO_INPUT) return missingIngot(level, pos, front, feed, intent);
            String message = drive == Drive.MOTOR_BLOCKED
                    ? plateOutlet(level, pos, state).blockage(drive.message) : drive.message;
            var reason = Component.translatable(STATUS + message);
            if (intent == DriveIntent.PREVIEW) return reason;
            if (progress != PressRule.EMPTY)
                return Component.translatable(STATUS + "working", progress).append(" · ").append(reason);
            if (drive == Drive.INTAKE_PAUSED) StockSensorBlock.appendDirectSignal(level, pos, front, reason);
            return reason;
        }
        if (progress == PressRule.EMPTY) {
            if (feed.belt != null) {
                var outlet = plateOutlet(level, pos, state);
                return Component.translatable(STATUS + (outlet.ready() ? "intake" : outlet.status));
            }
            if (input == null) return missingIngot(level, pos, front, feed, intent);
            if (feed.nuggetBatch()) {
                var outlet = plateOutlet(level, pos, state);
                return Component.translatable(STATUS + (outlet.ready() ? "nugget_ready" : outlet.blockage("nugget_outlet")));
            }
            if (rawIron(input)) {
                if (feed.heat == null)
                    return Component.translatable(STATUS + "ore_heat");
                var outlet = plateOutlet(level, pos, state);
                return Component.translatable(STATUS + (outlet.ready() ? "ore_ready" : outlet.blockage("ore_outlet")));
            }
            var receiver = plateOutlet(level, pos, state);
            if (receiver.backedUp()) return Component.translatable(STATUS + receiver.status);
            boolean direct = input.box() instanceof AbstractFurnaceBlockEntity;
            boolean hot = !feed.tower() && HeatBridgeBlock.preheat(level, pos, front) != null;
            if (direct || hot) {
                var outlet = plateOutlet(level, pos, state);
                if (!outlet.ready())
                    return Component.translatable(STATUS + (direct ? outlet.blockage("furnace_outlet") : drive.message));
            }
            if (feed.tower()) return Component.translatable(STATUS + "tower_ready");
            return Component.translatable(STATUS + (hot ? "hot_ready" : direct ? "furnace_ready" : drive.message));
        }
        return intent == DriveIntent.PREVIEW ? Component.translatable(STATUS + "action_working")
                : Component.translatable(STATUS + "working", progress);
    }

    static boolean active(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && level.isPositionTickingWithEntitiesLoaded(ChunkPos.pack(pos));
    }

    enum DriveIntent { LOCAL, PREVIEW, RUN, RUN_STORED, RELAY, WORKSHOP_OFFER }

    enum Drive {
        NO_SHAFT("shaft"), MISALIGNED("axis"), CLUTCH("clutch"), NO_WATER("water"), RUNNING("ready"),
        CRANK_READY("crank_ready"), CRANK_DRY("crank_dry"), CRANK_AXIS("crank_axis"), CRANK_STANDBY("crank_standby"),
        MOTOR_READY("motor_ready"), MOTOR_POWER("motor_power"), MOTOR_AXIS("motor_axis"),
        MOTOR_WINDING("motor_winding"),
        MOTOR_PAUSED("motor_paused"), MOTOR_BLOCKED("motor_blocked"), MOTOR_STANDBY("motor_standby"),
        PRESS_PAUSED("press_paused"), HOPPER_WAIT("hopper_wait"),
        NO_INPUT("no_input"), ORE_HEAT("ore_heat"), INTAKE_PAUSED("paused"), UNLOADED("unloaded"),
        MOTOR_OPEN("motor_blocked");

        final String message;
        Drive(String message) { this.message = message; }
        boolean running() { return this == RUNNING || this == MOTOR_READY || this == CRANK_READY; }
    }

    static Drive waterShaft(ServerLevel level, BlockPos pos, Direction side) {
        return trace(level, pos, side, false).water;
    }

    static Drive drive(ServerLevel level, BlockPos pos, Direction front) {
        return drive(level, pos, front, null, Feed.NONE, DriveIntent.LOCAL);
    }

    /// 普通铁锭仍可用水力先压后接箱。已装落板漏斗时，首冲要等它能接货。
    private static Drive waterStroke(ServerLevel level, BlockPos pos, @Nullable BlockState press, Feed feed) {
        if (press == null || !press.getValue(UPGRADED) || press.getValue(PROGRESS) != PressRule.EMPTY
                || feed.input == null || feed.needsOutlet()) return Drive.RUNNING;
        var outlet = pos.relative(discharge(level, pos, press));
        var port = inWorld(level, outlet) ? PowerCableBlock.loaded(level, outlet) : null;
        if (port == null || !port.is(Blocks.HOPPER)) return Drive.RUNNING;
        var delivery = plateOutlet(level, pos, press);
        if (delivery == PlateOutlet.UNLOADED) return Drive.UNLOADED;
        return delivery.hopper != null ? Drive.RUNNING : Drive.HOPPER_WAIT;
    }

    private static Drive drive(ServerLevel level, BlockPos pos, Direction front, @Nullable BlockState press,
                               Feed feed, DriveIntent intent) {
        /// 红石先挡住新坯。已投料的水力冲压仍可完成，电驱仍受停机信号控制。
        boolean starting = press != null && press.getValue(PROGRESS) == PressRule.EMPTY;
        if (starting) {
            if (!level.isAreaLoaded(pos, 2)) return Drive.UNLOADED;
            if (level.hasNeighborSignal(pos)) return Drive.INTAKE_PAUSED;
        }
        boolean inspectingPress = press != null && (intent == DriveIntent.LOCAL || intent == DriveIntent.PREVIEW);
        Direction side = front.getClockWise();
        Shaft right = trace(level, pos, side, inspectingPress);
        if (right.water == Drive.RUNNING) return waterStroke(level, pos, press, feed);
        Shaft left = trace(level, pos, side.getOpposite(), inspectingPress);
        if (left.water == Drive.RUNNING) return waterStroke(level, pos, press, feed);
        // The crank has an integral bevel drive. Under-floor or overhead
        // transmission can meet the press directly through its pedestal.
        if (press != null && right.motor == null && left.motor == null) {
            var floor = vertical(level, pos, Direction.DOWN);
            var roof = vertical(level, pos, Direction.UP);
            if (floor.motor != null) right = floor;
            if (roof.motor != null) left = roof;
        }
        if (press != null && (right.motor != null || left.motor != null)) {
            if (!starting) {
                if (!level.isAreaLoaded(pos, 2)) return Drive.UNLOADED;
                if (level.hasNeighborSignal(pos)) return Drive.PRESS_PAUSED;
            }
            if (intent != DriveIntent.RUN && starting) {
                if (!feed.hasBillet() || spentBucket(feed.input)) return Drive.NO_INPUT;
                if (rawIron(feed.input) && feed.heat == null) return Drive.ORE_HEAT;
            }
            BlockPos inventoryOwner = feed.needsOutlet() ? pos : null;
            var outlet = plateOutlet(level, pos, press);
            if (outlet == PlateOutlet.HOPPER_WAIT) return Drive.HOPPER_WAIT;
            if (outlet == PlateOutlet.UNLOADED) return Drive.UNLOADED;
            if (outlet == PlateOutlet.MISSING) return Drive.MOTOR_OPEN;
            if (!outlet.ready()) return Drive.MOTOR_BLOCKED;
            SlotChange plate = inventoryOwner == null ? outlet.emptyBarrelSlot() : null;
            boolean upgraded = press.getValue(UPGRADED);
            /// 双电机先用现有余力。左机停转时再由右机承担本冲。
            if (right.motor != null && left.motor != null
                    && left.preferStored(level, right, upgraded)) {
                var stored = intent == DriveIntent.RUN ? DriveIntent.RUN_STORED : DriveIntent.LOCAL;
                Drive reserve = left.stroke(level, upgraded, inventoryOwner, plate, stored);
                if (reserve.running()) return reserve;
                return right.stroke(level, upgraded, inventoryOwner, plate, intent);
            }
            Drive first = right.stroke(level, upgraded, inventoryOwner, plate, intent);
            if (first.running() || left.motor == null) return first;
            Drive second = left.stroke(level, upgraded, inventoryOwner, plate, intent);
            if (intent == DriveIntent.RUN && !second.running()
                    && (first == Drive.MOTOR_WINDING || first == Drive.MOTOR_POWER && second != Drive.MOTOR_WINDING))
                return first;
            return second;
        }
        if (left.water == Drive.CLUTCH || right.water == Drive.CLUTCH) return Drive.CLUTCH;
        if (left.water == Drive.UNLOADED || right.water == Drive.UNLOADED) return Drive.UNLOADED;
        if (left.water == Drive.NO_WATER || right.water == Drive.NO_WATER) return Drive.NO_WATER;
        return left.water == Drive.MISALIGNED ? left.water : right.water;
    }

    static Drive inspectLift(ServerLevel level, BlockPos base, BlockPos source, boolean tracePower) {
        return lift(level, base, source, tracePower ? DriveIntent.PREVIEW : DriveIntent.LOCAL);
    }

    static Drive drawLift(ServerLevel level, BlockPos base, BlockPos source) {
        return lift(level, base, source, DriveIntent.RUN);
    }

    static boolean relayLift(ServerLevel level, BlockPos pos) {
        var source = lift(level, pos, pos, DriveIntent.RELAY);
        return source.running() || source == Drive.MOTOR_WINDING;
    }

    /// 同段共用底节的轴，只有实际向上交货的那节占用出料口。
    private static Drive lift(ServerLevel level, BlockPos base, BlockPos source, DriveIntent intent) {
        if (!PowerCableBlock.activePosition(level, base)) return Drive.UNLOADED;
        Drive issue = Drive.NO_SHAFT;
        EnumMap<Direction, Shaft> motors = null;
        int charged = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            Shaft shaft = trace(level, base, side, false);
            if (shaft.water == Drive.RUNNING) return Drive.RUNNING;
            if (issue == Drive.NO_SHAFT || shaft.water == Drive.CLUTCH
                    || issue != Drive.CLUTCH && shaft.water == Drive.NO_WATER) issue = shaft.water;
            if (shaft.motor != null) {
                if (motors == null) motors = new EnumMap<>(Direction.class);
                /// 按底节的接入面分开记录。两路拐弯后可能朝向相同的电机。
                motors.put(side.getOpposite(), shaft);
                if (shaft.charged(level, 1)) charged++;
            }
        }
        // A vertical line needs no horizontal run beside the lift.
        var foot = vertical(level, base, Direction.DOWN);
        if (foot.motor != null) {
            if (motors == null) motors = new EnumMap<>(Direction.class);
            motors.put(Direction.UP, foot);
            if (foot.charged(level, 1)) charged++;
        }
        if (motors == null) return issue;
        if (!level.isAreaLoaded(base, 2)) return Drive.UNLOADED;
        if (level.hasNeighborSignal(base) || (!base.equals(source) && level.hasNeighborSignal(source)))
            return Drive.MOTOR_PAUSED;
        issue = Drive.MOTOR_PAUSED;
        /// 先扣一份已有余力，试过的电机不再参加本次取电。
        if (intent != DriveIntent.LOCAL && charged > 0 && charged < motors.size()) {
            var stored = intent == DriveIntent.RUN ? DriveIntent.RUN_STORED : DriveIntent.LOCAL;
            var candidates = motors.values().iterator();
            while (candidates.hasNext()) {
                Shaft shaft = candidates.next();
                if (!shaft.charged(level, 1)) continue;
                Drive drive = shaft.lift(level, source, stored);
                if (drive.running()) return drive;
                if (drive == Drive.MOTOR_AXIS || drive == Drive.CRANK_AXIS) issue = drive;
                candidates.remove();
            }
        }
        for (var shaft : motors.values()) {
            Drive drive = shaft.lift(level, source, intent);
            if (drive.running() || intent == DriveIntent.LOCAL && (drive == Drive.MOTOR_STANDBY || drive == Drive.CRANK_STANDBY)) return drive;
            if (drive == Drive.MOTOR_WINDING || drive == Drive.MOTOR_POWER && issue != Drive.MOTOR_WINDING
                    || (drive == Drive.MOTOR_AXIS || drive == Drive.CRANK_AXIS || drive == Drive.CRANK_DRY) && issue == Drive.MOTOR_PAUSED) {
                issue = drive;
            }
        }
        return issue;
    }

    private record Shaft(Drive water, @Nullable BlockPos motor, @Nullable BlockState motorState,
                         @Nullable Direction towardLoad, RotorTakeoffBlock.@Nullable Link takeoff) {
        Shaft(Drive water,@Nullable BlockPos motor,@Nullable BlockState motorState,@Nullable Direction towardLoad){
            this(water,motor,motorState,towardLoad,null);
        }
        static Shaft takeoff(ServerLevel l,BlockPos p,BlockState s,Direction towardLoad){
            if(s.getValue(RotorTakeoffBlock.FACING)!=towardLoad)return CROOKED;
            var link=RotorTakeoffBlock.resolve(l,p,towardLoad);
            return link==null?NONE:new Shaft(Drive.NO_SHAFT,link.crank(),l.getBlockState(link.crank()),link.crankOut(),link);
        }
        private Drive steamTurn(ServerLevel level,int cost,DriveIntent intent){
            var result=dynamo()?RotaryMachine.turn(level,motor,towardLoad,cost,intent):waterworks()?MillwheelDrive.turn(level,motor,towardLoad,cost,intent):reciprocating()?EngineShaft.turn(level,motor,towardLoad,cost,intent):pneumatic()?AirWorks.turn(level,motor,towardLoad,cost,intent):geared()?GearCaseBlock.Port.turn(level,motor,towardLoad,cost,intent):runner()?HeadRunnerBlock.turn(level,motor,towardLoad,cost,intent):flywheel()?InertiaBlock.Clutch.turn(level,motor,towardLoad,cost,intent):SteamEngineBlock.turn(level,motor,towardLoad,cost,intent);
            if(takeoff!=null && result==Drive.CRANK_READY && (intent==DriveIntent.RUN||intent==DriveIntent.RUN_STORED)
                    && TransportBlockEntity.present(level,takeoff.collector()) instanceof AlternatorBlock.CoilBuffer collector)
                collector.mechanicalWork(level,takeoff.collector(),cost);
            return result;
        }
        static final Shaft NONE = new Shaft(Drive.NO_SHAFT);
        static final Shaft CROOKED = new Shaft(Drive.MISALIGNED);
        static final Shaft OPEN = new Shaft(Drive.CLUTCH);
        static final Shaft UNKNOWN = new Shaft(Drive.UNLOADED);
        static final Shaft DRY = new Shaft(Drive.NO_WATER);
        static final Shaft WET = new Shaft(Drive.RUNNING);

        Shaft(Drive water) { this(water, null, null, null); }

        boolean flywheel(){return motorState!=null&&motorState.getBlock() instanceof InertiaBlock.Clutch;}

        boolean reciprocating(){return motorState!=null&&EngineHouseBlock.Fitting.output(motorState);}
        boolean waterworks(){return motorState!=null&&MillwheelBlock.Face.outlet(motorState);}
        boolean dynamo(){return motorState!=null&&(motorState.getBlock() instanceof RotaryParts.Bearing||motorState.is(ContentRegistry.THROUGH_BEARING.get()));}
        boolean formedShaft(){return reciprocating()||waterworks()||dynamo();}
        boolean pneumatic(){return motorState!=null&&PneumaticBlock.Port.outlet(motorState);}
        boolean geared(){return motorState!=null&&motorState.getBlock() instanceof GearCaseBlock.Port p&&!p.isPlantCore();}
        boolean runner(){ return motorState!=null && motorState.getBlock() instanceof HeadRunnerBlock; }

        boolean steam() { return motorState != null && motorState.getBlock() instanceof SteamEngineBlock; }
        boolean electric(){return motorState!=null&&motorState.is(ContentRegistry.ELECTRIC_MOTOR.get());}
        boolean workshopSource(){return steam()||flywheel()||runner()||geared()||pneumatic()||formedShaft()||electric();}

        boolean charged(ServerLevel level, int cost) {
            if(dynamo())return RotaryMachine.turn(level,motor,towardLoad,cost,DriveIntent.LOCAL)==Drive.CRANK_READY;
            if(waterworks())return MillwheelDrive.turn(level,motor,towardLoad,cost,DriveIntent.LOCAL)==Drive.CRANK_READY;
            if(reciprocating())return EngineShaft.turn(level,motor,towardLoad,cost,DriveIntent.LOCAL)==Drive.CRANK_READY;
            if(pneumatic())return AirWorks.turn(level,motor,towardLoad,cost,DriveIntent.LOCAL)==Drive.CRANK_READY;
            if(geared())return GearCaseBlock.Port.turn(level,motor,towardLoad,cost,DriveIntent.LOCAL)==Drive.CRANK_READY;
            if(runner())return HeadRunnerBlock.turn(level,motor,towardLoad,cost,DriveIntent.LOCAL)==Drive.CRANK_READY;
            if(flywheel())return InertiaBlock.Clutch.charged(level,motor,cost);
            if (steam()) return EnergyBuffer.storedJ(level, motor, motorState) >=
                    cost * io.github.tki_sor.veilmatics.simulation.CrankTravel.TOOTH_J;
            return motorState != null && motorState.getValue(ElectricMotorBlock.WORK) >= cost;
        }

        private boolean fits(ServerLevel level) {
            if(dynamo())return RotaryMachine.output(level,motor,towardLoad);
            if(waterworks())return motorState.getValue(MillwheelBlock.Face.FACING)==towardLoad;
            if(reciprocating())return motorState.getValue(EngineHouseBlock.Fitting.FACE)==towardLoad;
            if(pneumatic())return motorState.getValue(PneumaticBlock.Port.FACING)==towardLoad;
            if(geared())return motorState.getValue(GearCaseBlock.Port.FACING)==towardLoad;
            if(runner())return HeadRunnerBlock.outlet(level,motor,motorState)==towardLoad && HeadRunnerBlock.shafted(level,motor,motorState);
            if(flywheel())return motorState.getValue(InertiaBlock.Clutch.FACING)==towardLoad;
            return steam() ? SteamEngineBlock.output(level, motor, motorState) == towardLoad
                    : motorState != null && motorState.getValue(ElectricMotorBlock.FACING) == towardLoad;
        }

        boolean preferStored(ServerLevel level, Shaft other, boolean upgraded) {
            if (!steam() && !other.steam() && !flywheel() && !other.flywheel() && !runner() && !other.runner() && !geared() && !other.geared() && !pneumatic() && !other.pneumatic() && !formedShaft() && !other.formedShaft()) return ElectricMotorBlock.preferStored(
                    motorState, towardLoad, other.motorState, other.towardLoad, upgraded);
            int cost = upgraded ? 1 : 2;
            return fits(level) && other.fits(level) && charged(level, cost) && !other.charged(level, cost);
        }

        Drive lift(ServerLevel level, BlockPos source, DriveIntent intent) {
            if(flywheel()||runner()||geared()||pneumatic()||formedShaft())return steamTurn(level,1,intent);
            return steam() ? steamTurn(level,1,intent)
                    : ElectricMotorBlock.lift(level, motor, towardLoad, source, intent);
        }

        Drive stroke(ServerLevel level, boolean upgraded, @Nullable BlockPos inventoryOwner,
                     @Nullable SlotChange plate, DriveIntent intent) {
            if(flywheel()||runner()||geared()||pneumatic()||formedShaft())return steamTurn(level,upgraded?1:2,intent);
            if (steam()) return steamTurn(level,upgraded?1:2,intent);
            return motor == null ? Drive.NO_SHAFT
                    : ElectricMotorBlock.step(level, motor, towardLoad, upgraded, inventoryOwner, plate, intent);
        }
    }

    static Drive gearFeed(ServerLevel level,BlockPos inlet,Direction towardSource,int teeth,DriveIntent intent){
        if(teeth<1||teeth>5)return Drive.CRANK_STANDBY;
        Shaft shaft=towardSource.getAxis().isVertical()?vertical(level,inlet,towardSource):trace(level,inlet,towardSource,false);
        return gearedShaft(level,shaft,teeth,intent);
    }

    /// Drives that buy a stroke on demand have no stored stroke to advertise.
    /// Check a properly seated dynamo at its actual electrical price, without
    /// charging anything; retain the original weak-grid starter relay behavior.
    static Drive workshopOffer(ServerLevel level,BlockPos inlet,Direction side){
        return gearFeed(level,inlet,side,1,DriveIntent.WORKSHOP_OFFER);
    }
    private static Drive gearedShaft(ServerLevel level,Shaft shaft,int teeth,DriveIntent intent){
        // A gearbox carries the inquiry to the prime mover. It cannot tell whether
        // the next physical shaft is an on-demand dynamo or a starter with credit.
        if(intent==DriveIntent.WORKSHOP_OFFER&&!shaft.geared())intent=shaft.dynamo()?DriveIntent.PREVIEW:DriveIntent.RELAY;
        if(!shaft.fits(level))return Drive.CRANK_AXIS;
        if(shaft.steam()||shaft.flywheel()||shaft.runner()||shaft.geared()||shaft.pneumatic()||shaft.formedShaft())return shaft.steamTurn(level,teeth,intent);
        return shaft.motorState!=null&&shaft.motorState.is(ContentRegistry.ELECTRIC_MOTOR.get())
                ?ElectricMotorBlock.gearbox(level,shaft.motor,shaft.towardLoad,teeth,intent):Drive.NO_SHAFT;
    }

    /// The direct-work coupling is deliberately separate from a live waterwheel.
    /// A winding port cannot also be an output. Preview first so a small remaining
    /// charge can still run one head of an otherwise larger fabrication line.
    /// Mechanical continuity for already paid movement; never reserves power.
    static boolean shopCoupled(ServerLevel level,BlockPos load,Direction towardSource){
        // An axle can be physically seated while the upstream part of its
        // gearbox has been opened. Follow the installed drives, not a quote
        // that might fail only because a movement bought the last joules.
        it.unimi.dsi.fastutil.longs.LongOpenHashSet visited=null;
        for(int reductions=0;reductions<=32;reductions++){
            var shaft=towardSource.getAxis().isVertical()?vertical(level,load,towardSource):trace(level,load,towardSource,false);
            if(!shaft.workshopSource()||!shaft.fits(level))return false;
            if(!shaft.geared())return !shaft.steam()||PowerDispatch.terminalOpen(level,shaft.motor);
            var gear=GearCaseBlock.find(level,shaft.motor);
            if(gear==null||!gear.layout.driven().containsKey(shaft.motor)||!gear.clear(level))return false;
            if(!(shaft.motorState.getBlock() instanceof GearShiftBlock)&&SignalLanes.held(level,shaft.motor)
                    ||SignalLanes.held(level,gear.getBlockPos()))return false;
            if(visited==null)visited=new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
            load=gear.getBlockPos();if(!visited.add(load.asLong()))return false;
            towardSource=gear.getBlockState().getValue(GearCaseBlock.Port.FACING);
        }
        return false;
    }

    static int shopTeeth(ServerLevel level,BlockPos load,Direction towardSource,int max){
        if(max<=0)return 0;
        var shaft=towardSource.getAxis().isVertical()?vertical(level,load,towardSource):trace(level,load,towardSource,false);
        if(!shaft.workshopSource()||!shaft.fits(level))return 0;
        // The ordinary motor advances at most its two existing detents per drive stroke.
        // A preview cannot spend a pulse; RUN draws through the actual rear cable and
        // updates the real motor's WORK state, never the consuming press's electrical socket.
        for(int teeth=Math.min(max,shaft.electric()?2:5);teeth>0;teeth--)
            if(gearedShaft(level,shaft,teeth,DriveIntent.PREVIEW).running())
                return gearedShaft(level,shaft,teeth,DriveIntent.RUN).running()?teeth:0;
        // A fitted weak-grid starter must be allowed to charge under a real work request.
        // RELAY can distinguish it from a broken/disconnected line; turning its wheel is
        // not purchased press travel until RUN actually releases a paid motor detent.
        if(shaft.electric()&&gearedShaft(level,shaft,1,DriveIntent.RELAY)==Drive.MOTOR_WINDING)
            return gearedShaft(level,shaft,1,DriveIntent.RUN).running()?1:0;
        return 0;
    }

    /// A winding tooth must originate in flowing water or work actually paid
    /// by a steam crank. Neither an electric motor nor a second reserve can
    /// charge this reserve through a zero-cost circular shaft.
    static boolean windingStroke(ServerLevel level,BlockPos clutch,Direction towardSource){
        Shaft shaft=towardSource.getAxis().isVertical()?vertical(level,clutch,towardSource):trace(level,clutch,towardSource,false);
        return shaft.water==Drive.RUNNING||(shaft.steam()||shaft.runner()||shaft.formedShaft()&&!shaft.dynamo())&&shaft.fits(level)&&shaft.steamTurn(level,1,DriveIntent.RUN)==Drive.CRANK_READY;
    }

    private static Shaft vertical(ServerLevel level, BlockPos pos, Direction side) {
        for (int i = 1; i <= PressRule.MAX_SHAFTS + 1; i++) {
            var cursor = pos.relative(side, i);
            var state = PowerCableBlock.loaded(level, cursor);
            if (state == null || !PowerCableBlock.activePosition(level, cursor)) return Shaft.NONE;
            if (state.getBlock() instanceof RotorTakeoffBlock)
                return Shaft.takeoff(level,cursor,state,side.getOpposite());
            if (state.getBlock() instanceof SteamEngineBlock || state.getBlock() instanceof InertiaBlock.Clutch || state.getBlock() instanceof HeadRunnerBlock || state.getBlock() instanceof GearCaseBlock.Port port&&!port.isPlantCore() || PneumaticBlock.Port.outlet(state) || EngineHouseBlock.Fitting.output(state) || MillwheelBlock.Face.outlet(state) || state.getBlock() instanceof RotaryParts.Bearing || state.is(ContentRegistry.THROUGH_BEARING.get()))
                return new Shaft(Drive.NO_SHAFT, cursor, state, side.getOpposite());
            if (!state.is(ContentRegistry.SHAFT.get()) || state.getValue(BlockStateProperties.AXIS) != Direction.Axis.Y)
                return Shaft.NONE;
        }
        return Shaft.NONE;
    }

    private static Shaft trace(ServerLevel level, BlockPos pos, Direction side, boolean inspectingPress) {
        int turn = 0;
        boolean fork = false;
        BlockPos cursor = pos;
        for (int distance = 1; distance <= PressRule.MAX_SHAFTS + 1; distance++) {
            cursor = cursor.relative(side);
            if (!PowerCableBlock.activePosition(level, cursor))
                return inspectingPress && distance > 1 && inWorld(level, cursor) ? Shaft.UNKNOWN : Shaft.NONE;
            BlockState state = level.getBlockState(cursor);
            if (state.getBlock() instanceof ShaftForkBlock) {
                Direction exit = side.getOpposite();
                if (turn != 0 || distance > PressRule.MAX_SHAFTS || !ShaftForkBlock.outlet(state, exit))
                    return Shaft.CROOKED;
                var live = ShaftForkBlock.live(level, cursor, state);
                if (live == null) return Shaft.UNKNOWN;
                if (!ShaftForkBlock.engaged(live, exit)) return Shaft.OPEN;
                // The case includes both bearings. Either end may couple
                // directly, but its crown already counts as the bend.
                turn = distance;
                fork = true;
                side = state.getValue(ShaftForkBlock.FACING).getOpposite();
                continue;
            }
            if (state.is(ContentRegistry.SHAFT_ELBOW.get())) {
                Direction exit = ShaftElbowBlock.turn(state, side, distance, turn);
                if (exit == null) return Shaft.CROOKED;
                turn = distance;
                side = exit;
                continue;
            }
            if (state.getBlock() instanceof RotorTakeoffBlock)
                return Shaft.takeoff(level,cursor,state,side.getOpposite());
            if (state.getBlock() instanceof SteamEngineBlock || state.getBlock() instanceof InertiaBlock.Clutch || state.getBlock() instanceof HeadRunnerBlock || state.getBlock() instanceof GearCaseBlock.Port port&&!port.isPlantCore() || PneumaticBlock.Port.outlet(state) || EngineHouseBlock.Fitting.output(state) || MillwheelBlock.Face.outlet(state) || state.getBlock() instanceof RotaryParts.Bearing || state.is(ContentRegistry.THROUGH_BEARING.get()))
                return new Shaft(Drive.NO_SHAFT, cursor, state, side.getOpposite());
            if (state.is(ContentRegistry.ELECTRIC_MOTOR.get()))
                return !fork && distance == turn + 1 ? Shaft.NONE : new Shaft(Drive.NO_SHAFT, cursor, state, side.getOpposite());
            if (state.is(ContentRegistry.WATER_WHEEL.get())) {
                if (fork || distance == turn + 1) return Shaft.NONE;
                if (state.getValue(BlockStateProperties.AXIS) != side.getAxis()) return Shaft.CROOKED;
                return waterWheel(level, cursor, side.getAxis(), inspectingPress);
            }
            Drive stop = ShaftClutchBlock.obstruction(level, cursor, state, side.getAxis());
            if (stop != null) return switch (stop) {
                case MISALIGNED -> Shaft.CROOKED;
                case CLUTCH -> Shaft.OPEN;
                case UNLOADED -> Shaft.UNKNOWN;
                default -> Shaft.NONE;
            };
        }
        return Shaft.NONE;
    }

    private static boolean inWorld(ServerLevel level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos);
    }

    static Drive inspectWheel(ServerLevel level, BlockPos pos, BlockState wheel) {
        var axis = wheel.getValue(BlockStateProperties.AXIS);
        return axis.isHorizontal() ? waterWheel(level, pos, axis, true).water : Drive.MISALIGNED;
    }

    private static Shaft waterWheel(ServerLevel level, BlockPos wheel, Direction.Axis axis, boolean inspectingPress) {
        Shaft result = Shaft.DRY;
        for (Direction face : Direction.values()) {
            if (face.getAxis() == axis) {
                continue;
            }
            BlockPos neighbor = wheel.relative(face);
            if (PowerCableBlock.activePosition(level, neighbor)) {
                FluidState fluid = level.getFluidState(neighbor);
                if (fluid.getType() == Fluids.WATER && !fluid.isSource()) return Shaft.WET;
            } else if (inspectingPress && inWorld(level, neighbor)) result = Shaft.UNKNOWN;
        }
        return result;
    }

    /// 先筛掉非箱桶端口，读数不能替相邻机器创建方块实体。
    static @Nullable Container inventory(ServerLevel level, BlockPos pos) {
        if (!TransportBlockEntity.available(level, pos)) return null;
        return inventoryAtActivePort(level, pos, level.getBlockState(pos));
    }

    /// 只接收本次确认位置可用后读到的原位状态。
    static @Nullable Container inventoryAtActivePort(ServerLevel level, BlockPos pos, BlockState state) {
        if (!WorksCrateBlock.dock(state) && !state.is(Blocks.CHEST)) return null;
        var endpoint = TransportBlockEntity.present(level, pos);
        if (endpoint == null || endpoint.getBlockState() != state) return null;
        return TransportBlockEntity.storage(level, endpoint);
    }

    /// 机架方向只决定轴和热桥。原料、出板分别随六面设置，不改旧厂的默认方向。
    static Direction intake(ServerLevel level, BlockPos pos, Direction front) {
        return MachinePorts.resolved(level, pos, MachinePorts.Role.FEED, front.getOpposite());
    }

    static boolean waitingPlate(ServerLevel level, BlockPos pos, Direction exit) {
        var state = PowerCableBlock.loaded(level, pos);
        return state != null && state.getBlock() instanceof MechanicalPressBlock
                && state.getValue(PROGRESS) == PressRule.READY && discharge(level, pos, state) == exit;
    }

    private static Direction discharge(ServerLevel level, BlockPos pos, BlockState press) {
        return MachinePorts.resolved(level, pos, MachinePorts.Role.PRODUCT, press.getValue(FACING));
    }

    /// 旧布局后方留空可从炉底直供。显式改口后只从指定面接料。
    private static @Nullable AbstractFurnaceBlockEntity furnaceAbove(ServerLevel level, BlockPos pos, Direction front) {
        var entry = intake(level, pos, front);
        if (entry == Direction.UP) return topFurnace(level, pos);
        if (entry != front.getOpposite()) return null;
        var rear = pos.relative(entry);
        if (!TransportBlockEntity.available(level, rear) || !level.getBlockState(rear).isAir()) return null;
        return topFurnace(level, pos);
    }

    private static @Nullable AbstractFurnaceBlockEntity topFurnace(ServerLevel level, BlockPos pos) {
        var top = pos.above();
        if (!TransportBlockEntity.available(level, top)
                || !(TransportBlockEntity.present(level, top) instanceof AbstractFurnaceBlockEntity furnace)
                || furnace.getLevel() != level || !top.equals(furnace.getBlockPos())
                || furnace.getBlockState() != level.getBlockState(top) || !TransportBlockEntity.furnacePort(furnace))
            return null;
        return furnace;
    }

    private record Grain(int slot, int count, int remaining) {
        ItemStack remainder() {
            return remaining == 0 ? ItemStack.EMPTY : new ItemStack(Items.IRON_NUGGET, remaining);
        }
    }

    /// 选择与提交各读一次；双料塔补锭时只核对后桶和桥，不消耗它们。
    private record Feed(@Nullable SlotChange input, HeatBridgeBlock.@Nullable Link heat, @Nullable SlotChange queuedOre,
                        List<Grain> grains, boolean mixedNuggets, @Nullable TransportBlockEntity belt) {
        Feed(@Nullable SlotChange input, HeatBridgeBlock.@Nullable Link heat, @Nullable SlotChange queuedOre,
             List<Grain> grains, boolean mixedNuggets) {
            this(input, heat, queuedOre, grains, mixedNuggets, null);
        }

        boolean hasBillet() { return input != null || belt != null; }

        private static final Feed NONE = new Feed(null, null, null, List.of(), false);
        private static final Feed MIXED_NUGGETS = new Feed(null, null, null, List.of(), true);

        static Feed single(@Nullable SlotChange input) {
            return input == null ? NONE : new Feed(input, null, null, List.of(), false);
        }

        boolean tower() { return queuedOre != null; }

        boolean nuggetBatch() { return !grains.isEmpty(); }

        boolean needsOutlet() {
            return belt != null || input != null && (nuggetBatch() || input.box() instanceof AbstractFurnaceBlockEntity || rawIron(input));
        }

        boolean matches(Feed live) {
            return belt == live.belt && sameSlot(input, live.input) && sameSlot(queuedOre, live.queuedOre)
                    && Objects.equals(heat, live.heat) && grains.equals(live.grains);
        }

        void takeNuggets(BarrelBlockEntity barrel) {
            for (var grain : grains) barrel.setItem(grain.slot, grain.remainder(), true);
            barrel.setChanged();
        }

        private static boolean sameSlot(@Nullable SlotChange first, @Nullable SlotChange second) {
            if (first == null || second == null) return first == second;
            return first.box() == second.box() && first.slot() == second.slot()
                    && ItemStack.matches(first.replacement(), second.replacement());
        }
    }

    private static Feed feed(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getValue(PROGRESS) != PressRule.EMPTY) return Feed.NONE;
        var front = state.getValue(FACING);
        var source = pressInput(level, pos, front, state.getValue(UPGRADED));
        var input = source.input;
        if (!rawIron(input)) return source;
        boolean tower = state.getValue(UPGRADED) && input.box() instanceof BarrelBlockEntity rear
                && WorksCrateBlock.accepts(rear.getBlockState())
                && rear.getBlockState().getValue(BlockStateProperties.FACING) == Direction.UP;
        var heat = tower ? HeatBridgeBlock.towerHeat(level, pos, front) : HeatBridgeBlock.reduction(level, pos, front);
        if (heat == null) return source;
        if (heat.full()) return new Feed(input, heat, null, List.of(), false);
        var top = furnaceInput(topFurnace(level, pos), true);
        return top == null ? source : new Feed(top, heat, input, List.of(), false);
    }

    private static Feed pressInput(ServerLevel level, BlockPos pos, Direction front, boolean upgraded) {
        var rearPos = pos.relative(intake(level, pos, front));
        var rear = inventory(level, rearPos);
        ItemStack ingot = Items.IRON_INGOT.getDefaultInstance();
        if (rear != null) {
            if (rear.getClass() != BarrelBlockEntity.class) return Feed.single(findInput(rear, ingot));
            var barrel = (BarrelBlockEntity) rear;
            boolean grainBarrel = upgraded && barrel.getLevel() == level && rearPos.equals(barrel.getBlockPos())
                    && WorksCrateBlock.accepts(barrel.getBlockState())
                    && barrel.getBlockState().getValue(BlockStateProperties.FACING) == Direction.UP;
            boolean hasNuggets = false;
            boolean onlyNuggets = true;
            int need = NUGGETS_PER_BILLET;
            List<Grain> grains = List.of();
            /// 凑够九粒仍看完后桶，避免混料改变原有的铁锭优先级。
            int oreSlot = -1;
            boolean pure = true;
            for (int i = 0; i < rear.getContainerSize(); i++) {
                var stack = rear.getItem(i);
                if (stack.isEmpty()) continue;
                if (ItemStack.isSameItemSameComponents(stack, ingot))
                    return Feed.single(new SlotChange(rear, i, stack.copyWithCount(stack.getCount() - 1)));
                if (!stack.is(Items.RAW_IRON) || !stack.getComponentsPatch().isEmpty()) pure = false;
                else if (oreSlot < 0) oreSlot = i;
                if (!grainBarrel) continue;
                if (!stack.is(Items.IRON_NUGGET) || !stack.getComponentsPatch().isEmpty()) {
                    onlyNuggets = false;
                    continue;
                }
                hasNuggets = true;
                if (onlyNuggets && need > 0) {
                    if (grains.isEmpty()) grains = new ArrayList<>(NUGGETS_PER_BILLET);
                    int take = Math.min(need, stack.getCount());
                    grains.add(new Grain(i, stack.getCount(), stack.getCount() - take));
                    need -= take;
                }
            }
            if (hasNuggets && !onlyNuggets) return Feed.MIXED_NUGGETS;
            if (!grains.isEmpty()) {
                var first = grains.getFirst();
                var input = need == 0 ? new SlotChange(rear, first.slot, first.remainder()) : null;
                return new Feed(input, null, null, grains, false);
            }
            if (!pure || oreSlot < 0) return Feed.NONE;
            var ore = rear.getItem(oreSlot);
            return Feed.single(new SlotChange(rear, oreSlot, ore.copyWithCount(ore.getCount() - 1)));
        }
        var candidate = rearPos.getY() == pos.getY() ? feedBelt(level, rearPos) : null;
        if (candidate != null && candidate.intakeReason(level, pos) == TransportBlockEntity.Billet.READY)
            return new Feed(null, null, null, List.of(), false, candidate);
        return Feed.single(furnaceInput(furnaceAbove(level, pos, front), false));
    }

    private static @Nullable TransportBlockEntity feedBelt(ServerLevel level, BlockPos rear) {
        if (!TransportBlockEntity.available(level, rear)) return null;
        var segment = level.isEmptyBlock(rear) ? rear.below() : rear;
        if (!TransportBlockEntity.available(level, segment)
                || !(level.getBlockState(segment).getBlock() instanceof TransportBlock.Belt)
                || !(TransportBlockEntity.present(level, segment) instanceof TransportBlockEntity line)) return null;
        return (segment.equals(rear) || ConveyorGeometry.slope(line.getBlockState()) == TransportBlock.Slope.UP)
                ? line : null;
    }

    private static @Nullable SlotChange furnaceInput(@Nullable AbstractFurnaceBlockEntity furnace, boolean tower) {
        if (furnace == null) return null;
        var ingot = Items.IRON_INGOT.getDefaultInstance();
        SlotChange bucket = null;
        for (int slot : furnace.getSlotsForFace(Direction.DOWN)) {
            var stack = furnace.getItem(slot);
            if (stack.isEmpty() || !furnace.canTakeItemThroughFace(slot, stack, Direction.DOWN)) continue;
            if (slot == AbstractFurnaceMenu.RESULT_SLOT && ItemStack.isSameItemSameComponents(stack, ingot))
                return new SlotChange(furnace, slot, stack.copyWithCount(stack.getCount() - 1));
            if (slot == AbstractFurnaceMenu.FUEL_SLOT
                    && ItemStack.isSameItemSameComponents(stack, Items.BUCKET.getDefaultInstance())
                    && (tower ? towerBucket(furnace, stack) : !dryingSponge(furnace)))
                bucket = new SlotChange(furnace, slot, stack.copyWithCount(stack.getCount() - 1));
        }
        return bucket;
    }

    /// 普通熔炉烘干湿海绵时，燃料槽的空桶还要接水。
    private static boolean dryingSponge(AbstractFurnaceBlockEntity furnace) {
        return furnace.getClass() == FurnaceBlockEntity.class
                && furnace.getItem(AbstractFurnaceMenu.INGREDIENT_SLOT).is(Blocks.WET_SPONGE.asItem());
    }

    /// 双料塔只在铁料炉的成品格已空时退桶。
    private static boolean towerBucket(AbstractFurnaceBlockEntity furnace, ItemStack bucket) {
        boolean blast = furnace.getClass() == BlastFurnaceBlockEntity.class;
        if ((!blast && furnace.getClass() != FurnaceBlockEntity.class) || bucket.getCount() != 1
                || !bucket.getComponentsPatch().isEmpty() || !furnace.getItem(AbstractFurnaceMenu.RESULT_SLOT).isEmpty())
            return false;
        var ore = furnace.getItem(AbstractFurnaceMenu.INGREDIENT_SLOT);
        return ore.isEmpty() || ore.getComponentsPatch().isEmpty()
                && (ore.is(Items.RAW_IRON) || ore.is(Items.IRON_ORE) || ore.is(Blocks.DEEPSLATE_IRON_ORE.asItem())
                || blast && ore.is(Blocks.RAW_IRON_BLOCK.asItem()));
    }

    private static boolean spentBucket(@Nullable SlotChange input) {
        return input != null && input.box() instanceof AbstractFurnaceBlockEntity
                && input.slot() == AbstractFurnaceMenu.FUEL_SLOT;
    }

    /// 顶炉优先下锭。空桶只在压机空闲时穿过机身，落入专用的下桶。
    private static String returnBucket(ServerLevel level, BlockPos pos, BlockState state, Feed expected, boolean commit) {
        BlockPos below = pos.below();
        if (!level.isAreaLoaded(pos, 2) || !TransportBlockEntity.available(level, below)) return "unloaded";
        if (level.hasNeighborSignal(pos)) return "bucket_paused";
        var barrel = inventory(level, below);
        if (barrel == null || barrel.getClass() != BarrelBlockEntity.class) return "bucket_barrel";
        if (bucketSpace(barrel) == null) return "bucket_room";
        if (commit) {
            var live = feed(level, pos, state);
            if (!spentBucket(live.input) || !expected.matches(live) || level.getBlockState(pos) != state
                    || inventory(level, below) != barrel) return "unloaded";
            var output = bucketSpace(barrel);
            if (output == null) return "bucket_room";
            live.input.exchangeOne(output);
        }
        return "bucket_ready";
    }

    static @Nullable SlotChange bucketSpace(Container barrel) {
        ItemStack bucket = Items.BUCKET.getDefaultInstance();
        int empty = -1, merge = -1;
        for (int slot = 0; slot < barrel.getContainerSize(); slot++) {
            var stack = barrel.getItem(slot);
            if (stack.isEmpty()) {
                if (empty < 0) empty = slot;
            } else {
                if (!ItemStack.isSameItemSameComponents(stack, bucket)) return null;
                if (merge < 0 && stack.getCount() < barrel.getMaxStackSize(stack)) merge = slot;
            }
        }
        int slot = merge < 0 ? empty : merge;
        return slot < 0 ? null : new SlotChange(barrel, slot, bucket.copyWithCount(barrel.getItem(slot).getCount() + 1));
    }

    private static boolean rawIron(@Nullable SlotChange input) {
        return input != null && input.box().getItem(input.slot()).is(Items.RAW_IRON);
    }

    private static boolean canTakeBillet(ServerLevel level, BlockPos pos, Direction front, @Nullable SlotChange input) {
        return input == null || input.box() instanceof AbstractFurnaceBlockEntity
                || input.canSetItem(level, pos.relative(intake(level, pos, front)));
    }

    private static void takeBillet(SlotChange input) {
        input.apply();
        if (input.box() instanceof AbstractFurnaceBlockEntity furnace) furnace.setChanged();
    }

    /// 只取面板已打开时的当前读数。没有记录的上批料型不从下一件倒推。
    static int program(ServerLevel level, BlockPos pos, BlockState state, boolean inspect) {
        int stage = state.getValue(PROGRESS);
        int code = stage | (state.getValue(UPGRADED) ? 16 : 0);
        if (!inspect || !PowerCableBlock.activePosition(level, pos)) return code;
        if (stage == PressRule.EMPTY) {
            var stock = feed(level, pos, state);
            if (stock.hasBillet() && !spentBucket(stock.input)) {
                boolean hot = stock.input != null && !stock.tower() && !stock.nuggetBatch() && !rawIron(stock.input)
                        && HeatBridgeBlock.preheat(level, pos, state.getValue(FACING)) != null;
                int recipe = stock.nuggetBatch() ? 4 : rawIron(stock.input) ? 3 : hot ? 2 : 1;
                code |= recipe << 5;
                if (recipe == 3 && stock.heat == null) code |= 1024;
                if (stock.needsOutlet()) code |= 2048;
            }
        }
        var output = plateOutlet(level, pos, state);
        if (output.ready()) code |= 256;
        else if (output.backedUp() || output == PlateOutlet.HOPPER_WAIT
                || stage == PressRule.READY && output == PlateOutlet.FULL) code |= 2048;
        if (level.isAreaLoaded(pos, 2) && level.hasNeighborSignal(pos)) code |= 512;
        return code;
    }

    String billetStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getValue(PROGRESS) != PressRule.EMPTY) return "port_occupied";
        if (!level.isAreaLoaded(pos, 2)) return "unloaded";
        if (level.hasNeighborSignal(pos)) return "port_paused";
        if (!plateOutlet(level, pos, state).ready()) return "press_outlet";
        var feed = feed(level, pos, state);
        return drive(level, pos, state.getValue(FACING), state, feed, DriveIntent.PREVIEW).running()
                ? "ready" : "press_drive";
    }

    private static Component missingIngot(ServerLevel level, BlockPos pos, Direction front, Feed feed,
                                          DriveIntent intent) {
        if (feed.mixedNuggets) return Component.translatable(STATUS + "nugget_mixed");
        if (feed.nuggetBatch())
            return Component.translatable(STATUS + "nugget_wait", feed.grains.stream().mapToInt(Grain::count).sum());
        var entry = intake(level, pos, front);
        var line = entry.getAxis().isHorizontal() ? feedBelt(level, pos.relative(entry)) : null;
        if (line != null) {
            var fault = line.intakeReason(level, pos);
            return Component.translatable(fault == TransportBlockEntity.Billet.EMPTY
                    ? STATUS + "intake_wait" : "status.veilmatics.transport." + fault.phase);
        }
        if (furnaceAbove(level, pos, front) != null) return Component.translatable(STATUS + "furnace_wait");
        return Component.translatable(STATUS + (intent == DriveIntent.PREVIEW ? "action_input" : "no_input"));
    }

    /// 留在箱内的模具和控制件只查是否存在，不创建扣料计划。
    static boolean hasModule(@Nullable Container box, Item module) {
        if (box == null) return false;
        var plain = module.getDefaultInstance();
        for (int i = 0; i < box.getContainerSize(); i++) {
            if (ItemStack.isSameItemSameComponents(box.getItem(i), plain)) return true;
        }
        return false;
    }

    static SlotChange findInput(ServerLevel level, BlockPos pos, ItemStack plain) {
        return findInput(inventory(level, pos), plain);
    }

    static @Nullable SlotChange findInput(@Nullable Container box, ItemStack plain) {
        if (box == null) {
            return null;
        }
        for (int i = 0; i < box.getContainerSize(); i++) {
            ItemStack stack = box.getItem(i);
            if (ItemStack.isSameItemSameComponents(stack, plain)) {
                return new SlotChange(box, i, stack.copyWithCount(stack.getCount() - 1));
            }
        }
        return null;
    }

    private record PlateOutlet(@Nullable SlotChange slot, @Nullable HopperBlockEntity hopper,
                               @Nullable TransportBlockEntity line, @Nullable ProcessBuffer station, String status) {
        PlateOutlet(@Nullable SlotChange slot, @Nullable HopperBlockEntity hopper, String status) {
            this(slot, hopper, null, null, status);
        }
        private static final PlateOutlet BELT_WAIT = new PlateOutlet(null, null, "belt_wait");
        private static final PlateOutlet WRONG_FACE = new PlateOutlet(null, null, "peer_face");
        private static final PlateOutlet WRONG_RECIPE = new PlateOutlet(null, null, "peer_recipe");
        private static final PlateOutlet PAUSED = new PlateOutlet(null, null, "peer_paused");
        private static final PlateOutlet BUSY = new PlateOutlet(null, null, "peer_full");
        private static final PlateOutlet MISSING = new PlateOutlet(null, null, "outlet");
        private static final PlateOutlet FULL = new PlateOutlet(null, null, "output_full");
        private static final PlateOutlet UNLOADED = new PlateOutlet(null, null, "unloaded");
        private static final PlateOutlet HOPPER_WAIT = new PlateOutlet(null, null, "hopper_wait");

        boolean ready() { return slot != null || hopper != null || line != null || station != null; }

        /// A plate parked for manual pickup has not been refused by a receiver.
        void refused(ServerLevel level, BlockPos pos, BlockState state) {
            if (this == UNLOADED) ModuleBench.press(level, pos, ModuleBench.Stop.UNKNOWN);
            else if (this == MISSING) ModuleBench.press(level, pos, state.getValue(PROGRESS) == PressRule.READY
                    ? ModuleBench.Stop.IDLE : ModuleBench.Stop.OUTPUT);
            else ModuleBench.press(level, pos, ModuleBench.Stop.OUTPUT, discharge(level, pos, state));
        }

        boolean backedUp() {
            return this == BELT_WAIT || this == WRONG_FACE || this == WRONG_RECIPE || this == PAUSED || this == BUSY;
        }

        boolean transfer(ServerLevel level, BlockPos press, Direction front) {
            if (station != null)
                return WorkshopHatch.accepts(level, station, front.getOpposite(),
                        ContentRegistry.IRON_PLATE.get().getDefaultInstance(), true);
            if (line != null) return line.receivePlate(level, press, front, true);
            return hopper != null && HopperBlockEntity.addItem(null, hopper,
                    ContentRegistry.IRON_PLATE.get().getDefaultInstance(), front.getOpposite()).isEmpty();
        }

        @Nullable SlotChange emptyBarrelSlot() {
            return slot != null && slot.replacement.getCount() == 1 && slot.box.getClass() == BarrelBlockEntity.class
                    ? slot : null;
        }

        String blockage(String fallback) {
            return this == HOPPER_WAIT || this == UNLOADED || backedUp() ? status : fallback;
        }
    }

    /// 出板口只预留一张铁板。魔钢压机可直接落入空漏斗，下送由漏斗自己完成。
    private static PlateOutlet plateOutlet(ServerLevel level, BlockPos pos, BlockState state) {
        var exit = discharge(level, pos, state);
        var outlet = pos.relative(exit);
        if (!TransportBlockEntity.available(level, outlet)) return PlateOutlet.UNLOADED;
        var port = level.getBlockState(outlet);
        var plate = ContentRegistry.IRON_PLATE.get().getDefaultInstance();
        if (state.getValue(UPGRADED) && port.is(Blocks.HOPPER)) {
            if (port.getValue(HopperBlock.FACING) != Direction.DOWN || !port.getValue(HopperBlock.ENABLED))
                return PlateOutlet.HOPPER_WAIT;
            if (!(TransportBlockEntity.present(level, outlet) instanceof HopperBlockEntity hopper)
                    || hopper.getClass() != HopperBlockEntity.class || hopper.getType() != BlockEntityTypes.HOPPER
                    || hopper.getLevel() != level || !outlet.equals(hopper.getBlockPos()) || hopper.getBlockState() != port
                    || hopper.getLootTable() != null || hopper.getContainerSize() != HopperBlockEntity.HOPPER_CONTAINER_SIZE
                    || !ComparatorOutput.canNotify(level, outlet)) return PlateOutlet.UNLOADED;
            if (!hopper.isEmpty() || !hopper.canPlaceItem(0, plate) || hopper.getMaxStackSize(plate) < 1)
                return PlateOutlet.HOPPER_WAIT;
            return new PlateOutlet(null, hopper, "hopper_ready");
        }
        // 直贴机器与皮带遵循同一个入料判定。预览时不创建入口库存，也不提前转移材料。
        if (port.getBlock() instanceof AlloyFurnaceBlock || port.getBlock() instanceof ElectricWorkshopBlock) {
            if (!(TransportBlockEntity.present(level, outlet) instanceof ProcessBuffer station))
                return PlateOutlet.UNLOADED;
            return switch (WorkshopHatch.admission(level, station, exit.getOpposite(), plate, false)) {
                case OPEN -> new PlateOutlet(null, null, null, station, "peer_ready");
                case UNLOADED -> PlateOutlet.UNLOADED;
                case WRONG_FACE -> PlateOutlet.WRONG_FACE;
                case CUSTOM, WRONG_RECIPE -> PlateOutlet.WRONG_RECIPE;
                case PAUSED -> PlateOutlet.PAUSED;
                case OCCUPIED -> PlateOutlet.BUSY;
            };
        }
        // 下行坡带的接料唇与压床齐平，其方块本体位于前下方。
        var segment = port.isAir() && exit.getAxis().isHorizontal() ? outlet.below() : outlet;
        if (exit.getAxis().isHorizontal() && TransportBlockEntity.available(level, segment)
                && level.getBlockState(segment).getBlock() instanceof TransportBlock.Belt) {
            if (!(TransportBlockEntity.present(level, segment) instanceof TransportBlockEntity line))
                return PlateOutlet.UNLOADED;
            if (line.receivePlate(level, pos, exit, false))
                return new PlateOutlet(null, null, line, null, "belt_ready");
            if (segment.equals(outlet) || ConveyorGeometry.slope(line.getBlockState()) == TransportBlock.Slope.DOWN)
                return PlateOutlet.BELT_WAIT;
        }
        var box = inventoryAtActivePort(level, outlet, port);
        if (box == null) return PlateOutlet.MISSING;
        var slot = findOutput(box, plate);
        if (slot == null) return PlateOutlet.FULL;
        if (!slot.canSetItem(level, outlet)) return PlateOutlet.UNLOADED;
        return new PlateOutlet(slot, null, "output_ready");
    }

    /// 向带、漏斗和机台接头交接可能立即更新比较器。先交出 READY 的所有权，接头失效则原位还板。
    private void deliverPlate(ServerLevel level, BlockPos pos, BlockState ready, PlateOutlet receiver) {
        var empty = ready.setValue(PROGRESS, PressRule.EMPTY);
        if (PowerCableBlock.loaded(level, pos) != ready || !level.setBlock(pos, empty, UPDATE_KNOWN_SHAPE)) return;
        if (PowerCableBlock.loaded(level, pos) != empty || !receiver.equals(plateOutlet(level, pos, empty))
                || !receiver.transfer(level, pos, discharge(level, pos, ready))) {
            if (PowerCableBlock.loaded(level, pos) == empty) level.setBlock(pos, ready, UPDATE_KNOWN_SHAPE);
            return;
        }
        WorkshopMeter.press(level, pos, true);
        FrontierOrders.plate(level, ready.getValue(UPGRADED));
        if (PowerCableBlock.loaded(level, pos) == empty) {
            level.sendBlockUpdated(pos, ready, empty, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
            notifyTransition(level, pos, PressRule.READY, PressRule.EMPTY);
        }
    }

    static SlotChange findOutput(ServerLevel level, BlockPos pos, ItemStack plate) {
        return findOutput(inventory(level, pos), plate);
    }

    static @Nullable SlotChange findOutput(@Nullable Container box, ItemStack plate) {
        if (box == null) {
            return null;
        }
        int empty = -1;
        for (int i = 0; i < box.getContainerSize(); i++) {
            ItemStack stack = box.getItem(i);
            if (stack.isEmpty()) {
                if (empty == -1) {
                    empty = i;
                }
            } else if (ItemStack.isSameItemSameComponents(stack, plate)
                    && stack.getCount() < box.getMaxStackSize(stack)) {
                return new SlotChange(box, i, stack.copyWithCount(stack.getCount() + 1));
            }
        }
        return empty == -1 ? null : new SlotChange(box, empty, plate);
    }

    record SlotChange(Container box, int slot, ItemStack replacement) {
        boolean canSetItem(ServerLevel level, BlockPos port) {
            return ComparatorOutput.canSetItem(level, port, box, slot);
        }

        /// 两端的槽位已预留。先静默取一件，让比较器看到完整的交割结果。
        void exchangeOne(SlotChange output) {
            ItemStack input = box.getItem(slot);
            if (input.getCount() == 1) box.removeItemNoUpdate(slot);
            else input.shrink(1);
            output.apply();
            box.setChanged();
        }

        void apply() {
            // 原版箱子和木桶的 setItem 已负责标脏和更新比较器。
            box.setItem(slot, replacement);
        }
    }
}
