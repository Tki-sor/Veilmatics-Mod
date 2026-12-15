package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.MechanicalPressBlock.findInput;
import static io.github.tki_sor.veilmatics.server.MechanicalPressBlock.findOutput;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.util.TriState;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jspecify.annotations.Nullable;

/// 朝向为出口。红石只拦下一批，不打断采月和已投料的灌注。
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class MoonInfuserBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final int READY = MoonCycle.READY;
    public static final IntegerProperty PROGRESS =
            IntegerProperty.create("progress", 0, READY);

    private static final int CAPACITY = MoonCycle.CAPACITY;
    public static final IntegerProperty CHARGE = IntegerProperty.create("charge", 0, CAPACITY);
    public static final BooleanProperty UPGRADED = BooleanProperty.create("upgraded");
    private static final int INTERVAL = MoonCycle.STEP;
    private static final String STATUS = "status.veilmatics.moon.";
    private static final EnumProperty<Role> ROLE = EnumProperty.create("role", Role.class);

    /// The front and rear rollers, counterweights and armillary keep one footprint
    /// through all eight charge levels. A sliding plate must not push entities.
    private static final Map<Direction, VoxelShape> ENVELOPES = Shapes.rotateHorizontal(Shapes.or(
            box(0, 0, 0, 16, 4, 16),
            box(4, 4, 0, 12, 5, 16),
            box(0, 4, 5, 16, 6, 14),
            box(0, 6, 8, 16, 11, 11),
            box(3, 11, 8, 13, 14, 11),
            box(5, 14, 9, 11, 16, 11),
            box(6, 8, 7, 10, 13, 8)));

    private enum Role implements StringRepresentable {
        AUTO, STEEL, CHARGE;

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    public MoonInfuserBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.NORTH).setValue(PROGRESS, 0).setValue(CHARGE, 0)
                .setValue(ROLE, Role.AUTO).setValue(UPGRADED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PROGRESS, CHARGE, ROLE, UPGRADED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return ENVELOPES.get(state.getValue(FACING));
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
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    /// 比较器读机内余量，不预支下一刻的月光或侧箱里的满匣。
    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return state.getValue(CHARGE);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        var current = PowerCableBlock.loaded(level, pos);
        if (current != null && !current.is(this)) FrontierOrders.infuserRemoved(level, pos);
        if (state.getValue(CHARGE) > 0) ComparatorOutput.update(level, pos, this);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && old.getBlock() != this) {
            server.scheduleTick(pos, this, INTERVAL);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.scheduleTick(pos, this, INTERVAL);
        Step step = preview(level, pos, state);
        BlockState next = state.setValue(CHARGE, step.charge).setValue(PROGRESS, step.progress);
        if (state == next || !level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return;
        if (step.exchange != null) step.exchange.run();
        if (step.charge != state.getValue(CHARGE)) ComparatorOutput.update(level, pos, this);
    }

    /// 读数和计划刻共用预览；只有方块状态写入成功才提交箱子变化。
    private record Step(int charge, int progress, String phase, Runnable exchange) {
        Step(int charge, int progress, String phase) {
            this(charge, progress, phase, null);
        }
    }

    private static Step preview(ServerLevel level, BlockPos pos, BlockState state) {
        Direction front = state.getValue(FACING);
        BlockPos outlet = pos.relative(front);
        int progress = state.getValue(PROGRESS);
        int charge = state.getValue(CHARGE);
        if (!PowerCableBlock.activePosition(level, pos)) return new Step(charge, progress, "unloaded");
        boolean gathered = charge < CAPACITY && moonlight(level, pos);
        if (gathered) charge++;

        if (progress == READY) {
            var steel = findOutput(level, outlet, ContentRegistry.MOON_STEEL.get().getDefaultInstance());
            if (steel == null) return new Step(charge, READY, "full");
            if (!steel.canSetItem(level, outlet)) return new Step(charge, READY, "unloaded");
            return new Step(charge, 0, "ready", () -> {
                steel.apply();
                FrontierOrders.steel(level,pos);
            });
        }
        if (progress > 0) {
            int next = progress == 1 && state.getValue(UPGRADED) ? READY : progress + 1;
            return new Step(charge, next, "working");
        }

        if (!level.isAreaLoaded(pos, 2)) return new Step(charge, 0, "unloaded");
        if (level.hasNeighborSignal(pos)) return new Step(charge, 0, "paused");

        BlockPos inlet = pos.relative(front.getOpposite());
        var rear = MechanicalPressBlock.inventory(level, inlet);
        Role role = state.getValue(ROLE);
        var plate = role == Role.CHARGE ? null
                : findInput(rear, ContentRegistry.IRON_PLATE.get().getDefaultInstance());
        if (plate != null) {
            if (role == Role.AUTO && state.getValue(CHARGE) == CAPACITY) {
                Step alternate = fitCellInstead(level, pos, inlet, outlet, plate.box());
                if (alternate != null) return alternate;
            }
            if ((charge > 0 || role == Role.STEEL) && !plate.canSetItem(level, inlet))
                return new Step(charge, 0, "unloaded");
            if (charge > 0) {
                if (role == Role.STEEL) {
                    var blocked = steelBlockage(level, outlet, charge);
                    if (blocked != null) return blocked;
                }
                return new Step(charge - 1, 1, "queued", plate::apply);
            }
            BlockPos left = pos.relative(front.getCounterClockWise());
            BlockPos right = pos.relative(front.getClockWise());
            if (role == Role.STEEL) {
                if (!TransportBlockEntity.available(level, right)) return new Step(0, 0, "unloaded");
                if (level.getBlockState(right).isAir()) return swapInBarrel(level, pos, left, outlet);
            }
            var supply = findInput(level, left, ContentRegistry.CHARGED_MOON_CELL.get().getDefaultInstance());
            if (supply == null) return new Step(0, 0, "wait");
            var empty = findOutput(level, right, ContentRegistry.MOON_CELL.get().getDefaultInstance());
            if (empty == null) return new Step(0, 0, "cell_return");
            if (role == Role.STEEL) {
                var blocked = steelBlockage(level, outlet, 0);
                if (blocked != null) return blocked;
            } else if (findOutput(level, outlet, ContentRegistry.MOON_STEEL.get().getDefaultInstance()) == null) {
                return new Step(0, 0, "full");
            }
            if (!ComparatorOutput.canMarkChanged(level, left, supply.box()) || !empty.canSetItem(level, right))
                return new Step(0, 0, "unloaded");
            return new Step(CAPACITY, 0, "cell_power", () -> {
                supply.exchangeOne(empty);
                FrontierOrders.dischargeCell(level,pos);
            });
        }

        if (role == Role.STEEL) return new Step(charge, 0, "feed");
        if (role == Role.CHARGE && charge == CAPACITY && rear instanceof BarrelBlockEntity
                && MoonCellBarrel.chargingPort(level, inlet, outlet)
                && (gathered || level.dimension() == Level.OVERWORLD && SkyExposure.above(level, pos))) {
            var plan = MoonCellBarrel.charge(level, inlet, rear);
            if (plan.exchange() == null) return new Step(charge, 0, plan.phase());
            if (!ComparatorOutput.canNotify(level, inlet)) return new Step(charge, 0, "unloaded");
            return chargeCell(level, pos, plan.exchange());
        }
        var cell = findInput(rear, ContentRegistry.MOON_CELL.get().getDefaultInstance());
        if (cell == null) return new Step(charge, 0, role == Role.CHARGE ? "need_cell" : "missing");
        if (charge < CAPACITY) return new Step(charge, 0, "cell_wait");
        var filled = findOutput(level, outlet, ContentRegistry.CHARGED_MOON_CELL.get().getDefaultInstance());
        if (filled == null) return new Step(charge, 0, "cell_full");
        return chargeCell(level, pos, inlet, cell, outlet, filled);
    }

    /// 专用钢机出不了货时，铁板和满匣都留在共用仓。自动档仍可先接一件。
    private static @Nullable Step steelBlockage(ServerLevel level, BlockPos outlet, int charge) {
        var steel = findOutput(level, outlet, ContentRegistry.MOON_STEEL.get().getDefaultInstance());
        if (steel == null)
            return new Step(charge, 0, TransportBlockEntity.available(level, outlet) ? "full" : "unloaded");
        return steel.canSetItem(level, outlet) ? null : new Step(charge, 0, "unloaded");
    }

    /// 钢专机右口留空时，左桶换匣前仍要为魔钢预留位置。
    private static Step swapInBarrel(ServerLevel level, BlockPos pos, BlockPos left, BlockPos outlet) {
        var box = MechanicalPressBlock.inventory(level, left);
        if (box == null) return new Step(0, 0, TransportBlockEntity.available(level, left) ? "wait" : "unloaded");
        var swap = MoonCellBarrel.plan(level, left, box);
        var exchange = swap.exchange();
        if (exchange == null) return new Step(0, 0, swap.phase());
        var blocked = steelBlockage(level, outlet, 0);
        if (blocked != null) return blocked;
        if (!ComparatorOutput.canNotify(level, left)) return new Step(0, 0, "unloaded");
        return new Step(CAPACITY, 0, swap.phase(), () -> {
            exchange.run();
            FrontierOrders.dischargeCell(level, pos);
        });
    }

    /// 仅在本刻开始时已蓄满、前箱只能合堆收匣时让出这批铁板。
    private static @Nullable Step fitCellInstead(ServerLevel level, BlockPos pos, BlockPos inlet,
                                                BlockPos outlet, Container rear) {
        var cell = findInput(rear, ContentRegistry.MOON_CELL.get().getDefaultInstance());
        if (cell == null) return null;
        var front = MechanicalPressBlock.inventory(level, outlet);
        if (front == null || findOutput(front, ContentRegistry.MOON_STEEL.get().getDefaultInstance()) != null)
            return null;
        var filled = findOutput(front, ContentRegistry.CHARGED_MOON_CELL.get().getDefaultInstance());
        return filled == null ? null : chargeCell(level, pos, inlet, cell, outlet, filled);
    }

    private static Step chargeCell(ServerLevel level, BlockPos pos, BlockPos inlet, SlotChange cell,
                                   BlockPos outlet, SlotChange filled) {
        if (!ComparatorOutput.canMarkChanged(level, inlet, cell.box()) || !filled.canSetItem(level, outlet))
            return new Step(CAPACITY, 0, "unloaded");
        return chargeCell(level, pos, () -> cell.exchangeOne(filled));
    }

    private static Step chargeCell(ServerLevel level, BlockPos pos, Runnable exchange) {
        return new Step(0, 0, "cell_ready", () -> {
            exchange.run();
            FrontierOrders.infuserChargedCell(level, pos);
        });
    }

    public static int moonChargeCapacity() { return CAPACITY; }
    public static int cellChargeTicks() { return MoonCycle.cellChargeTicks(); }
    public static int steelPerCellTicks(boolean upgraded) { return MoonCycle.steelPerCellTicks(upgraded); }

    private static boolean moonlight(ServerLevel level, BlockPos pos) {
        if (level.dimension() != Level.OVERWORLD) return false;
        return MoonCycle.open(level.getOverworldClockTime()) && SkyExposure.above(level, pos);
    }

    private static boolean removingDrive(Player player) {
        var tool = player.getOffhandItem();
        return player.isAlive() && player.isSecondaryUseActive() && player.getMainHandItem().isEmpty()
                && tool.is(Items.SHEARS) && tool.getComponentsPatch().isEmpty();
    }

    /// 潜行持剪刀时只放行对已装驱动器的灌注机检修。
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void allowDriveRemoval(PlayerInteractEvent.RightClickBlock event) {
        var player = event.getEntity();
        if (event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().isEmpty()
                || !event.getUseBlock().isDefault() || event.getUseItem().isFalse()
                || !removingDrive(player) || !canAdjust(player, event.getPos())) return;
        var state = PowerCableBlock.loaded(event.getLevel(), event.getPos());
        if (state != null && state.is(ContentRegistry.MOON_INFUSER.get()) && state.getValue(UPGRADED))
            event.setUseBlock(TriState.TRUE);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand == InteractionHand.MAIN_HAND && stack.isEmpty() && state.getValue(UPGRADED) && removingDrive(player)) {
            if (!canAdjust(player, pos)) return InteractionResult.FAIL;
            return level instanceof ServerLevel server ? removeDrive(server, pos, state, player) : InteractionResult.SUCCESS;
        }
        if (stack.getItem() instanceof BlockItem) return InteractionResult.PASS;
        if (hand != InteractionHand.MAIN_HAND || player.isSecondaryUseActive()
                || !stack.is(ContentRegistry.MOON_DRIVE.get())) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (!canAdjust(player, pos)) return InteractionResult.FAIL;
        if (!(level instanceof ServerLevel server))
            return state.getValue(UPGRADED) ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.SUCCESS;

        BlockState current = editableState(server, pos, player);
        ItemStack held = player.getMainHandItem();
        var plainDrive = ContentRegistry.MOON_DRIVE.get().getDefaultInstance();
        if (current == null || !ItemStack.isSameItemSameComponents(held, plainDrive)) return InteractionResult.FAIL;
        if (current.getValue(UPGRADED)) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (current.getValue(PROGRESS) != 0) {
            player.sendOverlayMessage(Component.translatable(STATUS + "drive_busy"));
            return InteractionResult.SUCCESS;
        }
        if (!server.setBlock(pos, current.setValue(UPGRADED, true), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE))
            return InteractionResult.FAIL;
        held.consume(1, player);
        player.sendOverlayMessage(Component.translatable(STATUS + "drive_installed"));
        return InteractionResult.SUCCESS;
    }

    private InteractionResult removeDrive(ServerLevel level, BlockPos pos, BlockState state, Player player) {
        if (editableState(level, pos, player) != state || !removingDrive(player)) return InteractionResult.FAIL;
        if (state.getValue(PROGRESS) != 0) {
            player.sendOverlayMessage(Component.translatable(STATUS + "drive_busy"));
            return InteractionResult.SUCCESS;
        }
        int slot = player.getInventory().getSelectedSlot();
        var tool = player.getOffhandItem();
        boolean creative = player.hasInfiniteMaterials();
        var normal = state.setValue(UPGRADED, false);
        int flags = UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE;
        if (!level.setBlock(pos, normal, flags)) return InteractionResult.FAIL;
        if (editableState(level, pos, player) != normal || !canAdjust(player, pos) || !removingDrive(player)
                || player.getInventory().getSelectedSlot() != slot || player.getOffhandItem() != tool
                || player.hasInfiniteMaterials() != creative) {
            if (PowerCableBlock.loaded(level, pos) == normal) level.setBlock(pos, state, flags);
            return InteractionResult.FAIL;
        }
        if (!creative) player.setItemInHand(InteractionHand.MAIN_HAND, ContentRegistry.MOON_DRIVE.get().getDefaultInstance());
        player.sendOverlayMessage(Component.translatable(STATUS + "drive_removed"));
        return InteractionResult.SUCCESS;
    }

    private static boolean canAdjust(Player player, BlockPos pos) {
        return player.mayBuild() && !player.isSpectator() && player.isWithinBlockInteractionRange(pos, 0.0);
    }

    private @Nullable BlockState editableState(ServerLevel level, BlockPos pos, Player player) {
        if (player.level() != level || !PowerCableBlock.activePosition(level, pos)
                || !level.mayInteract(player, pos)) return null;
        BlockState current = PowerCableBlock.loaded(level, pos);
        return current != null && current.is(this) ? current : null;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (player.isSecondaryUseActive() && player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()) {
            if (!canAdjust(player, pos)) return InteractionResult.FAIL;
            if (level instanceof ServerLevel server) {
                BlockState current = editableState(server, pos, player);
                if (current == null) return InteractionResult.FAIL;
                BlockState next = current.cycle(ROLE);
                if (!server.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return InteractionResult.FAIL;
                player.sendOverlayMessage(Component.translatable(STATUS + "role_changed", roleName(next)));
            }
            return InteractionResult.SUCCESS;
        }
        if (level instanceof ServerLevel server) player.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    private static MutableComponent roleName(BlockState state) {
        return Component.translatable(STATUS + "role." + state.getValue(ROLE).getSerializedName());
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var role = roleName(state);
        if (state.getValue(UPGRADED)) role.append(" · ").append(Component.translatable(STATUS + "drive_fast"));
        return Component.translatable(STATUS + "status", state.getValue(CHARGE), state.getValue(PROGRESS),
                role.append(" · ").append(phase(level, pos, state)));
    }

    private static Component phase(ServerLevel level, BlockPos pos, BlockState state) {
        Direction front = state.getValue(FACING);
        Step step = preview(level, pos, state);
        String phase = step.phase;
        if (phase.equals("working") && level.isAreaLoaded(pos, 2) && level.hasNeighborSignal(pos)) {
            phase = "last";
        } else if (phase.equals("wait")) {
            if (level.dimension() != Level.OVERWORLD) phase = "world";
            else if (!SkyExposure.above(level, pos)) phase = "roof";
        } else if (phase.equals("full") || phase.equals("cell_full")) {
            phase = blockedOutlet(level, pos.relative(front), state, phase);
        } else if (phase.equals("missing") && step.charge > state.getValue(CHARGE)) {
            phase = "charging";
        }
        return switch (phase) {
            case "wait", "world", "roof", "cell_power", "cell_return" -> Component.translatable(STATUS + phase,
                    direction(front.getCounterClockWise()), direction(front.getClockWise()));
            case "cell_barrel", "cell_barrel_wait", "cell_barrel_full", "cell_barrel_ready" ->
                    state.getValue(ROLE) == Role.CHARGE ? Component.translatable("status.veilmatics.moon_resonator." + phase)
                            : Component.translatable(STATUS + phase, direction(front.getCounterClockWise()));
            default -> Component.translatable(STATUS + phase);
        };
    }

    private static String blockedOutlet(ServerLevel level, BlockPos outlet, BlockState state, String phase) {
        boolean present = MechanicalPressBlock.inventory(level, outlet) != null;
        if (state.getValue(ROLE) != Role.CHARGE || state.getValue(PROGRESS) != READY)
            return present ? phase : "outlet";
        if (present) return "steel_space";
        if (!TransportBlockEntity.available(level, outlet)) return "outlet";
        var target = level.getBlockState(outlet);
        return target.is(Blocks.BARREL) || target.is(Blocks.CHEST) ? "outlet" : "steel_outlet";
    }

    private static Component direction(Direction direction) {
        return Component.translatable("hud.veilmatics." + direction.getSerializedName());
    }
}
