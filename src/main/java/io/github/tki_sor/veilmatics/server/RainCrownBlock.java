package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.RainDeck;
import io.github.tki_sor.veilmatics.simulation.TowerHead;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// The crown drains through the actual tower port. No private bucket, chunk
/// ticket, elapsed-time catch-up or ticking entity is attached to the roof.
public final class RainCrownBlock extends Block implements PowerProbeItem.LocalReadout {
    public enum Phase implements StringRepresentable {
        DRY, RAIN, FULL, FROST, PAUSE, SHUT;
        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }
    public static final EnumProperty<Phase> PHASE = EnumProperty.create("phase", Phase.class);
    public static final IntegerProperty FLOW = IntegerProperty.create("flow", 0, 15);
    static final String KEY = "status.veilmatics.rain.";
    private static final VoxelShape SHAPE = Shapes.or(box(4, 0, 4, 12, 4, 12), box(0, 3, 0, 16, 8, 16));

    public RainCrownBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(PHASE, Phase.DRY).setValue(FLOW, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PHASE, FLOW);
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        var level = context.getLevel();
        var at = context.getClickedPos();
        if (!level.hasChunkAt(at)) return null;
        for (int n = 0; n <= TowerHead.COURSES; n++) {
            at = at.below();
            if (level.isOutsideBuildHeight(at)) break;
            var live=level.getBlockState(at);
            if(n==0 && live.getBlock() instanceof WaterworksBlock.Port && live.getValue(WaterworksBlock.Port.FACING)==Direction.UP
                    && !live.getValue(WaterworksBlock.Port.OUTLET))return defaultBlockState();
            var below = live.getBlock();
            if (below instanceof SurgeTankBlock) return defaultBlockState();
            if (!(below instanceof RiserGlassBlock)) break;
        }
        return null;
    }

    static @Nullable ProcessBuffer footing(ServerLevel level, BlockPos pos) {
        var at = pos.below();
        var state = PowerCableBlock.loaded(level, at);
        if (state == null) return null;
        if (state.getBlock() instanceof RiserGlassBlock) return RiserGlassBlock.base(level, at);
        if (state.getBlock() instanceof SurgeTankBlock) return ProcessBuffer.get(level, at, false);
        return null;
    }

    /// The canopy is supported by the physical controller it drains into, even
    /// while a waterworks inlet is temporarily held closed by redstone.
    static @Nullable BlockEntity roofOwner(ServerLevel level,BlockPos crown){
        var below=crown.below(); var state=PowerCableBlock.loaded(level,below);
        if(state!=null && state.getBlock() instanceof WaterworksBlock.Port){
            if(state.getValue(WaterworksBlock.Port.FACING)!=Direction.UP || state.getValue(WaterworksBlock.Port.OUTLET))return null;
            var shape=VoxelPlant.read(level,below); var role=shape.parts().get(below);
            return shape.formed() && role!=null && role.exposed(Direction.UP)? WaterworksEntity.at(level,shape):null;
        }
        return footing(level,crown);
    }
    private static @Nullable ResourceHandler<FluidResource> drain(ServerLevel l,BlockPos crown){
        var owner=roofOwner(l,crown);
        if(owner instanceof ProcessBuffer tank)return tank.handler(null,false);
        if(owner instanceof WaterworksEntity vessel){
            var tap=WaterworksEntity.tap(l,crown.below(),Direction.UP);
            if(tap!=null && !tap.out() && tap.owner()==vessel)return tap;
        }
        return null;
    }

    static BlockPos tile(BlockPos pos, int cell) {
        return pos.offset(RainDeck.x(cell), 0, RainDeck.z(cell));
    }

    static boolean openSky(ServerLevel level, BlockPos at) {
        return !level.isOutsideBuildHeight(at)
                && level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()) <= at.getY();
    }

    /// Each route must end at this drain while staying inside its own footprint.
    /// A missing chunk cuts the route; never ask the weather service about it.
    private record Survey(RainDeck deck, int connected, int exposed, int rain, int frost, boolean thunder) {
        static Survey sample(ServerLevel level, BlockPos pos) {
            var deck = new RainDeck();
            for (int i = 0; i < RainDeck.AREA; i++) {
                if (i == RainDeck.CENTER) continue;
                var state = PowerCableBlock.loaded(level, tile(pos, i));
                if (state == null || !(state.getBlock() instanceof RainTroughBlock)) continue;
                var dir = state.getValue(RainTroughBlock.FACING);
                deck.aim(i, dir.getStepX(), dir.getStepZ());
            }
            int connected = deck.connected();
            int exposed = 0, rain = 0, frost = 0;
            for (int bits = connected; bits != 0; bits &= bits - 1) {
                int i = Integer.numberOfTrailingZeros(bits);
                var at = tile(pos, i).above();
                if (!openSky(level, at)) continue;
                exposed |= 1 << i;
                if (level.isRainingAt(at)) rain |= 1 << i;
                else if (level.isRaining() && level.precipitationAt(at) == Biome.Precipitation.SNOW) frost |= 1 << i;
            }
            return new Survey(deck, connected, exposed, rain, frost, level.isThundering());
        }
        int offer() { return Integer.bitCount(rain) * RainDeck.drops(thunder); }
        void show(ServerLevel level, BlockPos pos, int received) {
            var run = deck.runoff(rain, thunder, received);
            for (int bits = connected & ~RainDeck.HUB; bits != 0; bits &= bits - 1) {
                int i = Integer.numberOfTrailingZeros(bits), bit = 1 << i;
                int route = (run.washed() & bit) != 0 ? 2 : (run.pouring() & bit) != 0 ? 1 : 0;
                RainTroughBlock.film(level, tile(pos, i), route, deck.inlets(i, run.pouring()));
            }
        }
    }

    static boolean held(ServerLevel level, BlockPos pos) {
        return !level.isAreaLoaded(pos, 1) || level.hasNeighborSignal(pos);
    }
    private static int feed(@Nullable ResourceHandler<FluidResource> inlet, int available) {
        if (inlet == null || available <= 0 || Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return 0;
        try (var tx = Transaction.openRoot()) {
            int received = inlet.insert(0, FluidResource.of(Fluids.WATER), available, tx);
            if (received > 0) tx.commit();
            return received;
        }
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!old.is(this) && level instanceof ServerLevel server)
            server.scheduleTick(pos, this, RainDeck.PERIOD);
    }

    private void indicate(ServerLevel level, BlockPos pos, BlockState before, Phase phase, int collected) {
        if (PowerCableBlock.loaded(level, pos) != before) return; // A redstone listener replaced us.
        var after = before.setValue(PHASE, phase).setValue(FLOW, RainDeck.strength(collected));
        if (before != after) {
            level.setBlock(pos, after, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            if (before.getValue(FLOW) != after.getValue(FLOW)) level.updateNeighbourForOutputSignal(pos, this);
        }
    }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.scheduleTick(pos, this, RainDeck.PERIOD);
        Phase prior = state.getValue(PHASE);
        Phase rest = prior == Phase.SHUT ? Phase.SHUT : held(level, pos) ? Phase.PAUSE : Phase.DRY;
        if (rest != Phase.DRY || !level.isRaining()) {
            if (prior == Phase.RAIN) Survey.sample(level, pos).show(level, pos, 0);
            indicate(level, pos, state, rest, 0);
            return;
        }
        var roof = Survey.sample(level, pos);
        var inlet = drain(level, pos);
        int received = feed(inlet, roof.offer());
        if (received > 0 || prior == Phase.RAIN) roof.show(level, pos, received);
        Phase phase = received > 0 ? Phase.RAIN : roof.rain == 0 && roof.frost != 0 ? Phase.FROST
                : roof.rain != 0 && inlet != null ? Phase.FULL : Phase.DRY;
        indicate(level, pos, state, phase, received);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return state.getValue(FLOW);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                          Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            if (actor.isSecondaryUseActive()) {
                if (!MachinePorts.permitted(actor, server, pos)) return InteractionResult.FAIL;
                Phase prior = state.getValue(PHASE);
                if (prior == Phase.RAIN) Survey.sample(server, pos).show(server, pos, 0);
                indicate(server, pos, state, prior == Phase.SHUT ? Phase.DRY : Phase.SHUT, 0);
                state = server.getBlockState(pos);
                if (!state.is(this)) return InteractionResult.SUCCESS;
            }
            actor.sendOverlayMessage(readStatus(server, pos, state));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (roofOwner(level, pos) == null) return Component.translatable(KEY + "detached");
        if (state.getValue(PHASE) == Phase.SHUT) return Component.translatable(KEY + "shut");
        if (held(level, pos)) return Component.translatable(KEY + "pause");
        var roof = Survey.sample(level, pos);
        int connected = Integer.bitCount(roof.connected);
        if (roof.exposed == 0) return Component.translatable(KEY + "covered", connected);
        var inlet = drain(level,pos);
        if (inlet == null) return Component.translatable(KEY + "pause");
        long room = inlet.getCapacityAsLong(0, FluidResource.of(Fluids.WATER)) - inlet.getAmountAsLong(0);
        if (room <= 0) return Component.translatable(KEY + "full", connected);
        if (roof.rain == 0) {
            if (roof.frost != 0) return Component.translatable(KEY + "snow", Integer.bitCount(roof.frost));
            return Component.translatable(KEY + "waiting", Integer.bitCount(roof.exposed), connected);
        }
        return Component.translatable(KEY + (roof.thunder ? "storm" : "reading"),
                Integer.bitCount(roof.rain), connected, EngineeringUnits.flow(roof.offer()),
                EngineeringUnits.volume((int) room));
    }
}
