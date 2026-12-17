package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import org.jspecify.annotations.Nullable;

/// All parts occupy the actual built body; a port can be in any exposed skin face.
/// There is exactly one liquid inventory. A frame, pump or window has no copied stock.
public class WaterworksBlock extends VoxelPlantBlock implements PowerProbeItem.LocalReadout {
    public WaterworksBlock(Properties p,String role,boolean core){super(p,"water",role,core);}
    public static final class Core extends WaterworksBlock implements EntityBlock {
        public Core(Properties p){super(p,"core",true);}
        @Override protected boolean accepts(VoxelPlant.Snapshot s) { return s.count("chamber")>0 && s.count("water_port")>0; }
        @Override public WaterworksEntity newBlockEntity(BlockPos p,BlockState state){return new WaterworksEntity(p,state);}
        @Override public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level world,BlockState state,BlockEntityType<T> type){
            if (!(world instanceof ServerLevel server) || type!=ContentRegistry.WATERWORKS_STORE.get())return null;
            return (l,p,s,e)->((WaterworksEntity)e).step(server);
        }
        @Override protected void plantChanged(ServerLevel level,BlockPos pos,VoxelPlant.Snapshot snapshot){
            if(TransportBlockEntity.present(level,pos) instanceof WaterworksEntity store)store.refresh(snapshot);
        }
    }
    public static final class Glass extends WaterworksBlock {
        public static final IntegerProperty LEVEL=IntegerProperty.create("wet_band",0,4);
        public Glass(Properties p){super(p,"sight",false);registerDefaultState(defaultBlockState().setValue(LEVEL,0));}
        @Override protected boolean shapeChanged(BlockState old,BlockState next){return super.shapeChanged(old.setValue(LEVEL,0),next.setValue(LEVEL,0));}
        @Override protected BlockState planState(BlockState live){return super.planState(live).setValue(LEVEL,0);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(LEVEL);}
    }
    public static final class Impeller extends WaterworksBlock implements PowerInlet {
        public static final IntegerProperty STROKE=IntegerProperty.create("stroke",0,3);
        public Impeller(Properties p){super(p,"pump",false);registerDefaultState(defaultBlockState().setValue(STROKE,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(STROKE);}
        @Override protected boolean shapeChanged(BlockState old,BlockState next){return super.shapeChanged(old.setValue(STROKE,0),next.setValue(STROKE,0));}
        @Override protected BlockState planState(BlockState live){return super.planState(live).setValue(STROKE,0);}
        @Override public boolean acceptsPower(BlockState s,Direction face){return true;}
    }
    public static final class Port extends WaterworksBlock {
        public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
        public static final BooleanProperty OUTLET=BooleanProperty.create("outlet");
        public Port(Properties p){super(p,"water_port",false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(OUTLET,false));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING,OUTLET);}
        @Override protected void onPlace(BlockState s,Level level,BlockPos p,BlockState old,boolean moved){
            super.onPlace(s,level,p,old,moved);
            if(level instanceof ServerLevel l && (!old.is(this) || s.getValue(FACING)!=old.getValue(FACING)))
                l.invalidateCapabilities(p);
        }
        @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext c){
            var state=super.getStateForPlacement(c);
            return state==null?null:state.setValue(FACING,c.getClickedFace());
        }
        @Override protected BlockState rotate(BlockState state,Rotation r){return super.rotate(state,r).setValue(FACING,r.rotate(state.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState state,Mirror m){return super.mirror(state,m).setValue(FACING,m.mirror(state.getValue(FACING)));}
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level world,BlockPos p,Player player,BlockHitResult hit){
        if (!MachineHints.handsEmpty(player))return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && world instanceof ServerLevel l && MachinePorts.permitted(actor,l,p)){
            if (this instanceof Port && player.isSecondaryUseActive()){
                var next=s.cycle(Port.OUTLET);l.setBlockAndUpdate(p,next);
                actor.sendOverlayMessage(Component.translatable("status.veilmatics.vessel."+ (next.getValue(Port.OUTLET)?"out":"in")));
            }else actor.sendOverlayMessage(readStatus(l,p,s));
        }
        return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useItemOn(ItemStack stack,BlockState s,Level world,BlockPos p,Player player,InteractionHand hand,BlockHitResult hit){
        if (!(this instanceof Port)||!ProcessBuffer.bucket(stack))return super.useItemOn(stack,s,world,p,player,hand,hit);
        if (!(world instanceof ServerLevel server))return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer actor)||!MachinePorts.permitted(actor,server,p)||!stack.isComponentsPatchEmpty())return InteractionResult.FAIL;
        var tap=WaterworksEntity.tap(server,p,s.getValue(Port.FACING));
        return tap!=null && MachinePorts.permitted(actor,server,tap.owner().getBlockPos()) &&
                FluidUtil.interactWithFluidHandler(actor,hand,p,tap,null)?InteractionResult.SUCCESS:InteractionResult.FAIL;
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState state){
        var snapshot=VoxelPlant.read(l,p);
        var store=WaterworksEntity.at(l,snapshot);
        if (store==null || !snapshot.formed())return Component.translatable("status.veilmatics.vessel.open");
        store.refresh(snapshot);
        return Component.translatable("status.veilmatics.vessel.stats", EngineeringUnits.volume(store.volume()),
                EngineeringUnits.volume(store.rack.courses().capacity()),store.rack.motors().size(),store.rack.ports().size());
    }
}
