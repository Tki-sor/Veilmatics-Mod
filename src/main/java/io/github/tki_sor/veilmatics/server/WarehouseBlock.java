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
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/// A physical stock system: the core owns paid motion, the bays own the inventory,
/// and each independently mounted gate owns only its one parcel in transit.
public class WarehouseBlock extends VoxelPlantBlock {
    static final String FAMILY="warehouse", CORE="dispatcher", STORAGE="storage", GATE="gate", DRIVE="shuttle";
    static final String STATUS="status.veilmatics.warehouse.";
    public WarehouseBlock(Properties p,String role,boolean core){super(p,FAMILY,role,core);}

    public static final class Controller extends WarehouseBlock implements EnergyBuffer.Host,PowerInlet {
        public static final BooleanProperty ACTIVE=BlockStateProperties.LIT;
        public Controller(Properties p){super(p,CORE,true);registerDefaultState(defaultBlockState().setValue(ACTIVE,false));}
        @Override protected boolean accepts(VoxelPlant.Snapshot s){
            if(s.count(STORAGE)<1)return false;
            boolean inlet=false,outlet=false;
            for(var p:s.parts().values())if(p.role().equals(GATE)&&p.exposed(p.state().getValue(Port.FACING))){
                if(p.state().getValue(Port.OUTLET))outlet=true;else inlet=true;
            }
            return inlet&&outlet;
        }
        @Override public boolean acceptsPower(BlockState s,Direction d){return s.getValue(FORMED)&&!joined(s,d);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(ACTIVE);}
        @Override protected boolean shapeChanged(BlockState old,BlockState next){return super.shapeChanged(old.setValue(ACTIVE,false),next.setValue(ACTIVE,false));}
        @Override protected BlockState planState(BlockState live){return super.planState(live).setValue(ACTIVE,false);}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot snapshot){
            WarehouseDispatch.expire(l,p);
            if(snapshot.formed())l.scheduleTick(p,this,1);
            else if(l.getBlockState(p).is(this)&&l.getBlockState(p).getValue(ACTIVE))
                l.setBlock(p,l.getBlockState(p).setValue(ACTIVE,false),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
        }
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource random){
            super.tick(s,l,p,random);
            WarehouseDispatch.run(l,p,this);
        }
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
            return WarehouseDispatch.status(l,p);
        }
    }

    public static final class Bay extends WarehouseBlock implements net.minecraft.world.level.block.EntityBlock {
        public static final IntegerProperty BAND=IntegerProperty.create("band",0,4);
        public Bay(Properties p){super(p,STORAGE,false);registerDefaultState(defaultBlockState().setValue(BAND,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(BAND);}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(BAND,0),b.setValue(BAND,0));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(BAND,0);}
        @Override public WarehouseStock newBlockEntity(BlockPos p,BlockState s){return new WarehouseStock(p,s);}
        @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player who,BlockHitResult hit){
            if(who instanceof ServerPlayer actor&&l instanceof ServerLevel level&&MachinePorts.permitted(actor,level,p)
                    &&TransportBlockEntity.present(level,p) instanceof WarehouseStock stock)actor.openMenu(stock);
            return InteractionResult.SUCCESS;
        }
        @Override protected boolean hasAnalogOutputSignal(BlockState state){return true;}
        @Override protected int getAnalogOutputSignal(BlockState state,Level level,BlockPos p,Direction side){
            return level.getBlockEntity(p) instanceof WarehouseStock stock?stock.signal():0;
        }
    }

    public static final class Port extends WarehouseBlock implements net.minecraft.world.level.block.EntityBlock {
        public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
        public static final BooleanProperty OUTLET=BooleanProperty.create("outlet");
        public Port(Properties p){super(p,GATE,false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(OUTLET,false));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING,OUTLET);}
        @Override public WarehouseGate newBlockEntity(BlockPos p,BlockState s){return new WarehouseGate(p,s);}
        @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext c){
            var s=super.getStateForPlacement(c);return s==null?null:s.setValue(FACING,c.getClickedFace());
        }
        @Override protected BlockState rotate(BlockState s,Rotation turn){
            return super.rotate(s,turn).setValue(FACING,turn.rotate(s.getValue(FACING)));
        }
        @Override protected BlockState mirror(BlockState s,Mirror mirror){
            return super.mirror(s,mirror).setValue(FACING,mirror.mirror(s.getValue(FACING)));
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player who,BlockHitResult hit){
            if(!MachineHints.handsEmpty(who))return InteractionResult.PASS;
            if(who instanceof ServerPlayer actor&&l instanceof ServerLevel world&&MachinePorts.permitted(actor,world,p)){
                var gate=TransportBlockEntity.present(world,p) instanceof WarehouseGate tab?tab:null;
                if(who.isSecondaryUseActive()&&gate!=null){
                    // Pick up a stopped parcel before reversing the receiving head.
                    if(!gate.empty())gate.recover(actor);
                    else world.setBlockAndUpdate(p,s.cycle(OUTLET));
                }
                actor.sendOverlayMessage(readStatus(world,p,world.getBlockState(p)));
            }
            return InteractionResult.SUCCESS;
        }
        @Override protected InteractionResult useItemOn(ItemStack in,BlockState s,Level w,BlockPos p,
                                                         Player who,InteractionHand hand,BlockHitResult hit){
            if(!who.isSecondaryUseActive()||in.is(ContentRegistry.POWER_PROBE.get()))
                return super.useItemOn(in,s,w,p,who,hand,hit);
            if(w instanceof ServerLevel level&&who instanceof ServerPlayer actor&&MachinePorts.permitted(actor,level,p)
                    &&TransportBlockEntity.present(level,p) instanceof WarehouseGate gate){
                gate.sample(gate.sample()==in.getItem()?Items.AIR:in.getItem());
                actor.sendOverlayMessage(readStatus(level,p,s));
            }
            return InteractionResult.SUCCESS;
        }
        @Override protected LayoutPort layoutPort(BlockState s){
            return new LayoutPort(s.getValue(FACING),Component.translatable(STATUS+(s.getValue(OUTLET)?"port_out":"port_in")));
        }
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
            var tab=TransportBlockEntity.present(l,p) instanceof WarehouseGate gate?gate:null;
            var sample=tab==null||tab.sample()==Items.AIR?Component.translatable(STATUS+"any"):tab.sample().getDefaultInstance().getHoverName();
            var phase=s.getValue(OUTLET)?"output":"input";
            if(!s.getValue(FORMED)||joined(s,s.getValue(FACING)))phase="buried";
            return Component.translatable(STATUS+phase,sample,tab==null||tab.empty()?Component.translatable(STATUS+"empty"):tab.offer().getHoverName());
        }
    }
}
