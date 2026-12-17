package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import org.jspecify.annotations.Nullable;

/// The exterior follows the fitted parts; no cooling a full sealed box
/// just because an air block exists inside the bounding rectangle.
public class SteamCondenserBlock extends VoxelPlantBlock {
    static final String KEY = "status.veilmatics.steam_condenser.";
    static final String IN = "vapor_in", OUT = "liquid_out", FIN = "condenser_fin";
    static final int PERIOD = 10;

    private SteamCondenserBlock(Properties p, String role, boolean core) { super(p,"condenser",role,core); }

    public static final class Core extends SteamCondenserBlock implements EntityBlock {
        public Core(Properties p) { super(p,"condenser_core",true); }
        @Override protected boolean accepts(VoxelPlant.Snapshot s) {
            return s.count(IN) != 0 && s.count(OUT) != 0 && s.count(FIN) != 0;
        }
        @Override public CondenserBody newBlockEntity(BlockPos pos, BlockState state) {
            return new CondenserBody(pos,state);
        }
        @Override protected void plantChanged(ServerLevel level, BlockPos pos, VoxelPlant.Snapshot shape) {
            var ledger = CondenserBody.find(level,shape);
            if (ledger != null && ledger.stored() > 0) wake(level,pos);
        }
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot shape) {
            if (shape.count(IN)==0) return Component.translatable(KEY+"need_intake");
            if (shape.count(FIN)==0) return Component.translatable(KEY+"need_bank");
            if (shape.count(OUT)==0) return Component.translatable(KEY+"need_drain");
            return null;
        }
        @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            var body = VoxelPlant.read(level,pos);
            var ledger = CondenserBody.find(level,body);
            if (ledger != null && body.formed() && ledger.stored() > 0) {
                ledger.run(level,body);
                if (ledger.stored() > 0 && !ledger.isRemoved()) wake(level,pos);
            }
        }
        static void wake(ServerLevel level, BlockPos pos) {
            var block = ContentRegistry.CONDENSER_CORE.get();
            if (!level.getBlockTicks().hasScheduledTick(pos,block)) level.scheduleTick(pos,block,PERIOD);
        }
    }

    public abstract static class Neck extends SteamCondenserBlock {
        public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
        Neck(Properties p,String role) {
            super(p,role,false);
            registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
            super.createBlockStateDefinition(b);
            b.add(FACING);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
            return defaultBlockState().setValue(FACING,c.getClickedFace());
        }
        @Override protected BlockState rotate(BlockState state, Rotation r) {
            return super.rotate(state,r).setValue(FACING,r.rotate(state.getValue(FACING)));
        }
        @Override protected BlockState mirror(BlockState state, Mirror m) {
            return super.mirror(state,m).setValue(FACING,m.mirror(state.getValue(FACING)));
        }
        @Override protected LayoutPort layoutPort(BlockState state) {
            return new LayoutPort(state.getValue(FACING),Component.translatable(KEY+role()));
        }
    }

    public static final class Receiver extends Neck {
        public Receiver(Properties p) { super(p,IN); }
    }

    public static final class Drain extends Neck {
        public Drain(Properties p) { super(p,OUT); }
        @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                         Player player, InteractionHand hand, BlockHitResult hit) {
            if (!ProcessBuffer.bucket(stack) || !stack.isComponentsPatchEmpty()) return InteractionResult.PASS;
            if (!(player instanceof net.minecraft.server.level.ServerPlayer actor) || !(level instanceof ServerLevel server))
                return InteractionResult.SUCCESS;
            var port = CondenserBody.drain(server,pos,hit.getDirection());
            if (port == null || !MachinePorts.permitted(actor,server,pos)
                    || !MachinePorts.permitted(actor,server,port.owner().getBlockPos())) return InteractionResult.FAIL;
            return FluidUtil.interactWithFluidHandler(actor,hand,pos,port,null) ? InteractionResult.SUCCESS : InteractionResult.PASS;
        }
    }

    public static final class Radiator extends SteamCondenserBlock {
        public static final BooleanProperty WARM = BooleanProperty.create("warm");
        public Radiator(Properties p) { super(p,FIN,false); registerDefaultState(defaultBlockState().setValue(WARM,false)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
            super.createBlockStateDefinition(b);
            b.add(WARM);
        }
        @Override protected boolean shapeChanged(BlockState old, BlockState next) {
            return super.shapeChanged(old.setValue(WARM,false),next.setValue(WARM,false));
        }
        @Override protected BlockState planState(BlockState state) { return super.planState(state).setValue(WARM,false); }
        @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            if (state.getValue(WARM)) level.setBlock(pos,state.setValue(WARM,false),Block.UPDATE_CLIENTS);
        }
        @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
            if (state.getValue(WARM) && level.isEmptyBlock(pos.above()) && random.nextInt(7)==0)
                level.addParticle(ParticleTypes.CLOUD,pos.getX()+.4+random.nextFloat()*.2,pos.getY()+1.02,
                        pos.getZ()+.4+random.nextFloat()*.2,0,.025,0);
        }
        static void warm(ServerLevel level, BlockPos pos) {
            var state = PowerCableBlock.loaded(level,pos);
            if (state == null || !(state.getBlock() instanceof Radiator panel)) return;
            if (!state.getValue(WARM)) level.setBlock(pos,state.setValue(WARM,true),Block.UPDATE_CLIENTS);
            if (!level.getBlockTicks().hasScheduledTick(pos,panel)) level.scheduleTick(pos,panel,4*PERIOD);
        }
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var shape = VoxelPlant.read(level,pos);
        if (!shape.formed()) return shape.message();
        var ledger = CondenserBody.find(level,shape);
        if (ledger == null) return shape.message();
        return Component.translatable(KEY+"stock",EngineeringUnits.volume(ledger.hot()),EngineeringUnits.volume(ledger.clean()),
                EngineeringUnits.volume(CondenserBody.capacity(shape)),CondenserBody.cooling(level,shape)*2);
    }
}
