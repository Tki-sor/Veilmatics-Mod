package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import org.jspecify.annotations.Nullable;

public class DamPlant extends VoxelPlantBlock{
    static final String K="status.veilmatics.terrain_dam.";
    public DamPlant(Properties p,String role){super(p,"terrain_dam",role,false);}
    private DamPlant(Properties p){super(p,"terrain_dam","reservoir_gate",true);}
    public static final class Gate extends DamPlant implements EntityBlock{
        public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
        public static final IntegerProperty OPENING=IntegerProperty.create("opening",0,3);
        public Gate(Properties p){super(p);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(OPENING,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACING,OPENING);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(OPENING,0),b.setValue(OPENING,0));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(OPENING,0);}
        @Override protected boolean accepts(VoxelPlant.Snapshot s){return s.count("dam_wall")>=1&&s.count("dam_crest")>=1;}
        @Override public ReservoirEntity newBlockEntity(BlockPos p,BlockState s){return new ReservoirEntity(p,s);}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){if(l.getBlockEntity(p) instanceof ReservoirEntity e)e.dirty();wake(l,p,2);}
        static void wake(ServerLevel l,BlockPos p,int n){var gate=ContentRegistry.RESERVOIR_GATE.get();if(!l.getBlockTicks().hasScheduledTick(p,gate))l.scheduleTick(p,gate,n);}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){
            if(l.getBlockEntity(p) instanceof ReservoirEntity e&&VoxelPlant.read(l,p).formed()){e.step(l,s);wake(l,p,e.volume()>0?10:100);}
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player user,BlockHitResult hit){
            if(!MachineHints.handsEmpty(user))return InteractionResult.PASS;
            if(w instanceof ServerLevel l&&user instanceof ServerPlayer player&&MachinePorts.permitted(player,l,p)){
                if(user.isSecondaryUseActive()){var n=s.cycle(OPENING);l.setBlockAndUpdate(p,n);wake(l,p,2);player.sendOverlayMessage(Component.translatable(K+"lift",n.getValue(OPENING)));}
                else player.sendOverlayMessage(readStatus(l,p,s));
            }return InteractionResult.SUCCESS;
        }
    }
    public static final class Intake extends DamPlant{
        public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
        public static final BooleanProperty DRAW=BooleanProperty.create("draw");
        public Intake(Properties p){super(p,"dam_intake");registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(DRAW,false));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACING,DRAW);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getClickedFace());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
        @Override protected void shellChanged(ServerLevel l,BlockPos p,BlockState s){FluidPipeBlock.refreshMachinePorts(l,p,s);}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),Component.translatable(K+(s.getValue(DRAW)?"takeoff":"intake")));}
        @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player user,BlockHitResult hit){
            if(!user.isSecondaryUseActive()||!MachineHints.handsEmpty(user))return super.useWithoutItem(s,w,p,user,hit);
            if(w instanceof ServerLevel l&&user instanceof ServerPlayer who&&MachinePorts.permitted(who,l,p)){
                var next=s.cycle(DRAW);l.setBlockAndUpdate(p,next);l.invalidateCapabilities(p);
                FluidPipeBlock.refreshMachinePorts(l,p,next);
                who.sendOverlayMessage(Component.translatable(K+(next.getValue(DRAW)?"drawing":"filling")));
            }
            return InteractionResult.SUCCESS;
        }
        @Override protected InteractionResult useItemOn(ItemStack st,BlockState s,Level w,BlockPos p,Player player,InteractionHand h,BlockHitResult hit){
            if(!ProcessBuffer.bucket(st)||!st.isComponentsPatchEmpty())return InteractionResult.PASS;
            if(!(w instanceof ServerLevel l)||!(player instanceof ServerPlayer a))return InteractionResult.SUCCESS;
            var handle=ReservoirEntity.intake(l,p,hit.getDirection());
            if(handle==null||!MachinePorts.permitted(a,l,p)||!MachinePorts.permitted(a,l,handle.body().getBlockPos()))return InteractionResult.FAIL;
            return FluidUtil.interactWithFluidHandler(a,h,p,handle,null)?InteractionResult.SUCCESS:InteractionResult.PASS;
        }
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var snap=VoxelPlant.read(l,p);
        if(!snap.formed()||snap.core()==null||!(l.getBlockEntity(snap.core()) instanceof ReservoirEntity e))return Component.translatable(K+"form");
        return e.report(l,snap);
    }
}
