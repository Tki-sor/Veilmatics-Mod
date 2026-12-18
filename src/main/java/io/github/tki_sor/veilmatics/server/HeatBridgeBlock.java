package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/// 从合金炉出料或蒸汽机耗水点火中回收余热。
public final class HeatBridgeBlock extends Block implements PowerProbeItem.LocalReadout {
    static final int CAPACITY = io.github.tki_sor.veilmatics.simulation.CondensingJacket.BANK_SIZE;
    private static final int UPDATE = UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE;
    private static final String STATUS = "status.veilmatics.heat_bridge.";
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty HEAT = IntegerProperty.create("heat", 0, CAPACITY);
    private static final BooleanProperty STEAM_HEAT = BooleanProperty.create("steam_heat");
    private static final BooleanProperty TURN = BooleanProperty.create("turn");

    public HeatBridgeBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(HEAT, 0).setValue(STEAM_HEAT, false).setValue(TURN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HEAT, STEAM_HEAT, TURN);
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

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return state.getValue(HEAT);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (state.getValue(HEAT) > 0) ComparatorOutput.update(level, pos, this);
    }

    private enum Phase { UNLOADED, PAUSED, SOURCE, TARGET, RESONATOR_PURE, CHARGING, STEAM_CHARGING, WARM, HOT, STORED_STEAM }

    private static boolean active(ServerLevel level, BlockPos pos) {
        return level.getWorldBorder().isWithinBounds(pos) && MechanicalPressBlock.active(level, pos);
    }

    private static boolean sideOfFurnace(BlockState state, Direction flow) {
        return state.getBlock() instanceof AlloyFurnaceBlock
                && state.getValue(AlloyFurnaceBlock.FACING).getAxis() != flow.getAxis();
    }

    private static boolean registeredFurnaceSide(BlockState state, Direction flow) {
        return state.is(ContentRegistry.ALLOY_FURNACE.get()) && sideOfFurnace(state, flow);
    }

    private static boolean sideOfPress(BlockState state, Direction flow) {
        return state.is(ContentRegistry.MECHANICAL_PRESS.get())
                && state.getValue(MechanicalPressBlock.FACING).getAxis() != flow.getAxis();
    }

    private static Phase phase(ServerLevel level, BlockPos pos, BlockState bridge) {
        Direction flow = bridge.getValue(FACING);
        BlockPos source = pos.relative(flow.getOpposite());
        BlockPos target = pos.relative(flow);
        if (!active(level, source) || !active(level, target) || !level.isAreaLoaded(pos, 2)) return Phase.UNLOADED;
        if (level.hasNeighborSignal(pos)) return Phase.PAUSED;
        BlockState sender = level.getBlockState(source);
        /// 拆走锅炉后，已存满的蒸汽热仍能给合金炉起一批。
        if (sender.is(Blocks.AIR) && bridge.getValue(HEAT) == CAPACITY && bridge.getValue(STEAM_HEAT)) {
            var receiver = level.getBlockState(target);
            if (registeredFurnaceSide(receiver, flow) || receiver.getBlock() instanceof CharcoalKilnBlock)
                return Phase.STORED_STEAM;
        }
        boolean steam = sender.is(ContentRegistry.STEAM_GENERATOR.get())
                && sender.getValue(SteamGeneratorBlock.FACING).getAxis() != flow.getAxis();
        if (!steam && !sideOfFurnace(sender, flow)) return Phase.SOURCE;
        BlockState receiver = level.getBlockState(target);
        if(receiver.getBlock() instanceof KilnRecuperator){
            if(!KilnRecuperator.takes(level,target,receiver,flow.getOpposite()))return Phase.TARGET;
        }else if (receiver.getBlock() instanceof LunarHeatReceiverBlock) {
            if (steam || bridge.getValue(STEAM_HEAT)) return Phase.RESONATOR_PURE;
            if (!LunarHeatReceiverBlock.takes(level,target,receiver,flow.getOpposite())) return Phase.TARGET;
        } else if (!sideOfFurnace(receiver, flow) && !sideOfPress(receiver, flow)
                && !(receiver.getBlock() instanceof CharcoalKilnBlock)) {
            if (!receiver.is(ContentRegistry.MOON_RESONATOR.get())
                    || receiver.getValue(MoonResonatorBlock.FACING).getAxis() == flow.getAxis()) return Phase.TARGET;
            if (steam || bridge.getValue(STEAM_HEAT)) return Phase.RESONATOR_PURE;
        }
        if (bridge.getValue(HEAT) < CAPACITY) return steam ? Phase.STEAM_CHARGING : Phase.CHARGING;
        /// 混过蒸汽热的整桥只能预热，换掉供热端也不能把它当作纯炉热。
        return steam || bridge.getValue(STEAM_HEAT) ? Phase.WARM : Phase.HOT;
    }

    /// 一笔交割只用一座桥。预热可以用纯炉热，还原粗铁则跳过温度不足的桥。
    private static @Nullable Link find(ServerLevel level, BlockPos machine, Direction front, Phase wanted) {
        return find(level, machine, front, wanted, false);
    }

    private static @Nullable Link find(ServerLevel level, BlockPos machine, Direction front, Phase wanted,
                                       boolean allowStored) {
        boolean release = wanted == Phase.WARM || wanted == Phase.HOT;
        Direction side = front.getClockWise();
        Link right = null;
        Link stored = null;
        boolean known = true;
        for (int i = 0; i < 2; i++, side = side.getOpposite()) {
            BlockPos pos = machine.relative(side);
            if (!active(level, pos)) {
                known = false;
                continue;
            }
            BlockState bridge = level.getBlockState(pos);
            Direction flow = release ? side.getOpposite() : side;
            if (wanted == Phase.WARM && bridge.getBlock() instanceof RecuperatorBlock) {
                if (RecuperatorBlock.ready(level, pos, bridge, flow)) return new Link(pos, bridge);
                continue;
            }
            if (!(bridge.getBlock() instanceof HeatBridgeBlock) || bridge.getValue(FACING) != flow) continue;
            if (release != (bridge.getValue(HEAT) == CAPACITY)
                    && !(allowStored && bridge.getValue(HEAT) > 0 && !bridge.getValue(STEAM_HEAT))) continue;
            /// 纯炉热双桥同位先右、异位先左，收满才翻位。换桥会重排次序，不保证产量平分。
            if (right != null && wanted == Phase.CHARGING) {
                if (bridge.getValue(STEAM_HEAT)) return right;
                boolean leftTurn = bridge.getValue(TURN);
                if (leftTurn == right.state.getValue(TURN)) return right;
            }
            Phase actual = phase(level, pos, bridge);
            if (actual == Phase.UNLOADED) known = false;
            /// 只记住部分纯炉热。另一侧若有满桥，仍优先直接还原。
            if (allowStored && actual == Phase.CHARGING && stored == null) stored = new Link(pos, bridge);
            if (actual != wanted && !(wanted == Phase.WARM && (actual == Phase.HOT || actual == Phase.STORED_STEAM)))
                continue;
            /// 锅炉两侧都能接热时才轮换。右桥与左桥同位先右，异位先左。
            if (wanted == Phase.STEAM_CHARGING && right != null) {
                boolean leftTurn = bridge.getValue(TURN);
                return leftTurn == right.state.getValue(TURN)
                        ? new Link(right.pos, right.state, true) : new Link(pos, bridge, true);
            }
            var link = new Link(pos, bridge);
            if (release || i == 1 || wanted == Phase.CHARGING && bridge.getValue(STEAM_HEAT)) return link;
            right = link;
        }
        return right != null ? right : known ? stored : null;
    }

    static void recover(ServerLevel level, BlockPos furnace, Direction front) {
        recover(level, furnace, front, Phase.CHARGING);
    }

    static void recoverSteam(ServerLevel level, BlockPos generator, Direction front) {
        recover(level, generator, front, Phase.STEAM_CHARGING);
    }

    private static void recover(ServerLevel level, BlockPos machine, Direction front, Phase source) {
        Link link = find(level, machine, front, source);
        if (link == null) return;
        BlockState next = link.state.setValue(HEAT, link.state.getValue(HEAT) + 1);
        if (source == Phase.STEAM_CHARGING) next = next.setValue(STEAM_HEAT, true);
        if (next.getValue(HEAT) == CAPACITY && (!next.getValue(STEAM_HEAT) || link.pairedSteam))
            next = next.cycle(TURN);
        if (level.setBlock(link.pos, next, UPDATE)) level.updateNeighbourForOutputSignal(link.pos, next.getBlock());
    }

    /// Only the original clean furnace charge may enter the lens exchanger.
    /// It is one actual distance-one bridge; no circuit visits or fallback.
    static @Nullable Link kilnDamper(ServerLevel l,BlockPos port,Direction inlet){
        var at=port.relative(inlet);var s=PowerCableBlock.loaded(l,at);
        if(s==null||!(s.getBlock() instanceof HeatBridgeBlock)||s.getValue(FACING)!=inlet.getOpposite()||s.getValue(HEAT)!=CAPACITY)return null;
        var phase=phase(l,at,s);return phase==Phase.HOT||phase==Phase.WARM?new Link(at,s):null;
    }
    static @Nullable Link lunarHeat(ServerLevel level,BlockPos receiver,Direction inlet){
        int amount=lunarHeatLevel(level,receiver,inlet);
        if(amount!=CAPACITY)return null;
        var p=receiver.relative(inlet);
        var s=level.getBlockState(p);
        return phase(level,p,s)==Phase.HOT?new Link(p,s):null;
    }
    static int lunarHeatLevel(ServerLevel level,BlockPos receiver,Direction inlet){
        var s=PowerCableBlock.loaded(level,receiver.relative(inlet));
        if(s==null || !(s.getBlock() instanceof HeatBridgeBlock)||s.getValue(FACING)!=inlet.getOpposite()
                || s.getValue(STEAM_HEAT))return -1;
        return s.getValue(HEAT);
    }
    static @Nullable Link preheat(ServerLevel level, BlockPos receiver, Direction front) {
        return find(level, receiver, front, Phase.WARM);
    }

    /// A kiln's radial firebox accepts either grade from any horizontal socket.
    static @Nullable Link kilnHeat(ServerLevel level, BlockPos pos) {
        var across = preheat(level, pos, Direction.NORTH);
        return across != null ? across : preheat(level, pos, Direction.EAST);
    }

    static @Nullable Link reduction(ServerLevel level, BlockPos press, Direction front) {
        return find(level, press, front, Phase.HOT);
    }

    static @Nullable Link towerHeat(ServerLevel level, BlockPos press, Direction front) {
        return find(level, press, front, Phase.HOT, true);
    }

    record Link(BlockPos pos, BlockState state, boolean pairedSteam) {
        Link(BlockPos pos, BlockState state) { this(pos, state, false); }

        boolean full() { return state.getValue(HEAT) == CAPACITY; }

        boolean begin(ServerLevel level, BlockPos receiver, BlockState next) {
            if (!full()) return false;
            boolean condenser = state.getBlock() instanceof RecuperatorBlock;
            BlockState empty = condenser ? RecuperatorBlock.discharged(state)
                    : state.setValue(HEAT, 0).setValue(STEAM_HEAT, false);
            if (level.getBlockState(pos) != state || !level.setBlock(pos, empty, UPDATE)) return false;
            if (!level.setBlock(receiver, next, UPDATE)) {
                if (level.getBlockState(pos) == empty) level.setBlock(pos, state, UPDATE);
                return false;
            }
            if (condenser) RecuperatorBlock.wake(level, pos, empty);
            return true;
        }
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        boolean turn = player.isSecondaryUseActive();
        if (turn && (player.level() != level || player.isSpectator() || !player.mayBuild()
                || !player.isWithinBlockInteractionRange(pos, 0.0) || !level.mayInteract(player, pos)))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            Phase phase;
            if (turn) {
                if (!state.is(this) || !PowerCableBlock.activePosition(server, pos)
                        || PowerCableBlock.loaded(server, pos) != state) return InteractionResult.FAIL;
                Direction flow = state.getValue(FACING);
                Direction reverse = flow.getOpposite();
                phase = phase(server, pos, state);
                if (phase == Phase.PAUSED
                        && registeredFurnaceSide(server.getBlockState(pos.relative(flow)), flow)
                        && registeredFurnaceSide(server.getBlockState(pos.relative(reverse)), reverse)) {
                    if (!server.setBlock(pos, state.setValue(FACING, reverse), UPDATE)) return InteractionResult.FAIL;
                    player.sendOverlayMessage(Component.translatable(STATUS + "reversed",
                            Component.translatable("hud.veilmatics." + reverse.getSerializedName())));
                    return InteractionResult.SUCCESS;
                }
            } else phase = active(server, pos) ? phase(server, pos, state) : Phase.UNLOADED;
            String status = statusKey(server, pos, state, phase);
            String key = switch (status) {
                case "steam_charging" -> "action_steam_charging";
                case "charging" -> "action_charging";
                case "mixed" -> "action_mixed";
                default -> status;
            };
            player.sendOverlayMessage(Component.translatable(STATUS + key));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        Phase phase = active(level, pos) ? phase(level, pos, state) : Phase.UNLOADED;
        return Component.translatable(STATUS + "summary", state.getValue(HEAT),
                Component.translatable(STATUS + statusKey(level, pos, state, phase)));
    }

    private static String statusKey(ServerLevel level, BlockPos pos, BlockState state, Phase phase) {
        Direction flow = state.getValue(FACING);
        return switch (phase) {
            case WARM, HOT -> {
                BlockState receiver = level.getBlockState(pos.relative(flow));
                if (receiver.getBlock() instanceof CharcoalKilnBlock) yield "kiln_ready";
                if (receiver.is(ContentRegistry.MOON_RESONATOR.get())) yield "resonator_ready";
                yield sideOfPress(receiver, flow) ? phase == Phase.HOT ? "press_ready" : "press_warm" : "ready";
            }
            case STORED_STEAM -> level.getBlockState(pos.relative(flow)).getBlock() instanceof CharcoalKilnBlock
                    ? "kiln_ready" : "stored_steam";
            case CHARGING -> state.getValue(STEAM_HEAT) ? "mixed" : "charging";
            default -> phase.name().toLowerCase(Locale.ROOT);
        };
    }
}
