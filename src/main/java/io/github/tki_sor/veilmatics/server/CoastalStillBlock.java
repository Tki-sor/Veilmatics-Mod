package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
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

public class CoastalStillBlock extends VoxelPlantBlock {
    static final String FAMILY="coastal_still", VESSEL="flash_vessel",BUNDLE="distiller_bundle", K="status.veilmatics.coastal_still.";
    CoastalStillBlock(Properties p,String role,boolean core){super(p,FAMILY,role,core);}
    public static final class Core extends CoastalStillBlock implements EntityBlock {
        public Core(Properties p){super(p,FAMILY,true);}
        @Override public DistillationBody newBlockEntity(BlockPos p,BlockState s){return new DistillationBody(p,s);}
        @Override protected boolean accepts(VoxelPlant.Snapshot s){
            var b=DistillationStages.survey(s);return !b.trains().isEmpty()&&!b.intake().isEmpty()&&!b.fresh().isEmpty()&&!b.outfall().isEmpty();
        }
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return accepts(s)?null:Component.translatable(K+"form");}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){if(s.formed())wake(l,p,2);}
        @Override protected void shellChanged(ServerLevel l,BlockPos p,BlockState s){SteamDuctBlock.renew(l,p,s);}
        static void wake(ServerLevel l,BlockPos p,int delay){
            var b=ContentRegistry.COASTAL_STILL.get();
            if(!l.getBlockTicks().hasScheduledTick(p,b))l.scheduleTick(p,b,delay);
        }
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){
            var snap=VoxelPlant.read(l,p);if(!snap.formed())return;
            if(l.getBlockEntity(p) instanceof DistillationBody body)wake(l,p,body.cycle(l,snap)?10:40);
        }
    }
    public static final class Vessel extends CoastalStillBlock{
        public static final IntegerProperty CHARGE=IntegerProperty.create("charge",0,3);
        public Vessel(Properties p){super(p,VESSEL,false);registerDefaultState(defaultBlockState().setValue(CHARGE,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(CHARGE);}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(CHARGE,0),b.setValue(CHARGE,0));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(CHARGE,0);}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){if(s.getValue(CHARGE)>0)l.setBlock(p,s.setValue(CHARGE,0),UPDATE_CLIENTS);}
    }
    public static final class Bundle extends CoastalStillBlock{
        public static final BooleanProperty ACTIVE=BooleanProperty.create("active");
        public Bundle(Properties p){super(p,BUNDLE,false);registerDefaultState(defaultBlockState().setValue(ACTIVE,false));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(ACTIVE);}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(ACTIVE,false),b.setValue(ACTIVE,false));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(ACTIVE,false);}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){if(s.getValue(ACTIVE))l.setBlock(p,s.setValue(ACTIVE,false),UPDATE_CLIENTS);}
    }
    public static final class Port extends CoastalStillBlock{
        public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
        public static final IntegerProperty MODE=IntegerProperty.create("mode",0,2);
        public Port(Properties p){super(p,"desal_port",false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(MODE,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING,MODE);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getClickedFace());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),Component.translatable(K+"mode"+s.getValue(MODE)));}
        @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player player,BlockHitResult hit){
            if(!player.isSecondaryUseActive()||!MachineHints.handsEmpty(player))return super.useWithoutItem(s,w,p,player,hit);
            if(w instanceof ServerLevel l&&player instanceof ServerPlayer a&&MachinePorts.permitted(a,l,p)&&l.getBlockState(p)==s){
                var next=s.cycle(MODE);l.setBlockAndUpdate(p,next);FluidPipeBlock.refreshMachinePorts(l,p,next);
                a.sendOverlayMessage(Component.translatable(K+"mode"+next.getValue(MODE)));
            }return InteractionResult.SUCCESS;
        }
        @Override protected InteractionResult useItemOn(ItemStack st,BlockState s,Level w,BlockPos p,Player player,InteractionHand h,BlockHitResult hit){
            if(!ProcessBuffer.bucket(st)||!st.isComponentsPatchEmpty()||s.getValue(MODE)!=1)return InteractionResult.PASS;
            if(!(w instanceof ServerLevel l)||!(player instanceof ServerPlayer actor))return InteractionResult.SUCCESS;
            var tap=DistillationBody.tap(l,p,hit.getDirection());
            if(tap==null||!MachinePorts.permitted(actor,l,p)||!MachinePorts.permitted(actor,l,tap.body().getBlockPos()))return InteractionResult.FAIL;
            return FluidUtil.interactWithFluidHandler(actor,h,p,tap,null)?InteractionResult.SUCCESS:InteractionResult.PASS;
        }
        @Override protected void shellChanged(ServerLevel l,BlockPos p,BlockState s){FluidPipeBlock.refreshMachinePorts(l,p,s);}
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var shape=VoxelPlant.read(l,p);var body=DistillationBody.find(l,shape);
        return !shape.formed()||body==null?Component.translatable(K+"form"):body.read();
    }
}
