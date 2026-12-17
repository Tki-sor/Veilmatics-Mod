package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/// A four-part switchyard. Frames can turn corners and bridge service aisles; a
/// breaker at the opposite side is a genuine, independently wired circuit.
public class SwitchyardBlock extends VoxelPlantBlock {
    static final EnumProperty<Direction> FRONT=BlockStateProperties.HORIZONTAL_FACING;
    private SwitchyardBlock(Properties p,String role,boolean core){super(p,"switchyard",role,core);}
    public static SwitchyardBlock winding(Properties p){return new SwitchyardBlock(p,"winding",false);}

    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState state) {
        var r=Switchyard.rack(l,p);
        if(r==null)return Component.translatable("status.veilmatics.switchyard.open");
        var core=r.shape().core();
        var meter=core==null?null:TransportBlockEntity.present(l,core);
        var live=meter instanceof Switchyard.Meter m?m:null;
        return Component.translatable("status.veilmatics.switchyard.live",EngineeringUnits.energy(r.stored(l)),
                EngineeringUnits.energy(r.cells().size()*Switchyard.CELL_J),EngineeringUnits.power(r.maxJ()*2),
                r.shape().count("outlet"),EngineeringUnits.power(live==null?0:2*live.spent(l.getGameTime(),false)),
                EngineeringUnits.power(live==null?0:2*live.spent(l.getGameTime(),true)));
    }
    public static final class Cell extends SwitchyardBlock implements EnergyBuffer.Host {
        static final IntegerProperty BAND=IntegerProperty.create("band",0,4);
        public Cell(Properties p){super(p,"cell",false);registerDefaultState(defaultBlockState().setValue(BAND,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(BAND);}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(BAND,0),b.setValue(BAND,0));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(BAND,0);}
        @Override protected boolean hasAnalogOutputSignal(BlockState s){return true;}
        @Override protected int getAnalogOutputSignal(BlockState s,Level l,BlockPos p,Direction d){return s.getValue(BAND)*15/4;}
    }
    public abstract static class Terminal extends SwitchyardBlock {
        Terminal(Properties p,String role,boolean core){super(p,role,core);registerDefaultState(defaultBlockState().setValue(FRONT,Direction.NORTH));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FRONT);}
        @Override protected LayoutPort layoutPort(ServerLevel l,BlockPos p,BlockState s){
            var role=this instanceof Feeder?MachinePorts.Role.POWER_OUT:MachinePorts.Role.POWER;
            return new LayoutPort(MachinePorts.resolved(l,p,role,s.getValue(FRONT)),Component.translatable("machine_ports.veilmatics.role."+(this instanceof Feeder?"power_out":"power")));
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FRONT,c.getHorizontalDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FRONT,r.rotate(s.getValue(FRONT)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FRONT,m.mirror(s.getValue(FRONT)));}
        @Override protected void affectNeighborsAfterRemoval(BlockState s,ServerLevel l,BlockPos p,boolean moved){super.affectNeighborsAfterRemoval(s,l,p,moved);MachinePorts.removed(l,p);}
        @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player user,BlockHitResult hit){
            if(user instanceof ServerPlayer u&&MachinePortsMenu.open(u,p))return InteractionResult.SUCCESS;
            return super.useWithoutItem(s,l,p,user,hit);
        }
    }
    public static class Incoming extends Terminal implements PowerInlet {
        public Incoming(Properties p){this(p,false);}
        protected Incoming(Properties p,boolean core){super(p,core?"intake":"extra_inlet",core);}
        @Override public boolean acceptsPower(BlockState s,Direction side){return side==s.getValue(FRONT);}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot shape){if(shape.formed())l.scheduleTick(p,this,PowerWindow.TICKS);}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource rng){
            if(s.getValue(FORMED))l.scheduleTick(p,this,Switchyard.charge(l,p,s)?PowerWindow.TICKS:40);
        }
    }
    public static final class Core extends Incoming implements EnergyBuffer.Host {
        public Core(Properties p){super(p,true);}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot shape){
            if(!shape.formed())return;
            for(var part:shape.parts().values())if(part.state().getBlock() instanceof Incoming in)l.scheduleTick(part.pos(),in,PowerWindow.TICKS);
        }
        @Override public EnergyBuffer newBlockEntity(BlockPos p,BlockState state){return new Switchyard.Meter(p,state);}
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot shape){
            for(String role:new String[]{"cell","winding","outlet"})if(shape.count(role)==0){
                String name=switch(role){case "cell"->"storage_bay";case "winding"->"bus_winding";default->"outgoing_feeder";};
                return Component.translatable("status.veilmatics.switchyard.missing",Component.translatable("block.veilmatics."+name));
            }
            return null;
        }
        @Override protected boolean accepts(VoxelPlant.Snapshot s){return s.count("cell")>0&&s.count("outlet")>0&&s.count("winding")>0;}

    }
    public static final class Feeder extends Terminal implements PowerPlant {
        static final IntegerProperty RESERVE=IntegerProperty.create("reserve",0,2);
        public Feeder(Properties p){super(p,"outlet",false);registerDefaultState(defaultBlockState().setValue(RESERVE,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(RESERVE);}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(RESERVE,0),b.setValue(RESERVE,0));}
        @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player user,BlockHitResult hit){
            if(!user.isSecondaryUseActive()||!MachineHints.handsEmpty(user))return super.useWithoutItem(s,l,p,user,hit);
            if(user instanceof ServerPlayer u&&l instanceof ServerLevel server){
                if(!MachinePorts.permitted(u,server,p)||server.getBlockState(p)!=s)return InteractionResult.FAIL;
                var next=s.cycle(RESERVE);server.setBlock(p,next,UPDATE_CLIENTS|UPDATE_KNOWN_SHAPE);
                u.sendOverlayMessage(Component.translatable("status.veilmatics.switchyard.reserve",25*next.getValue(RESERVE)));
            }
            return InteractionResult.SUCCESS;
        }
        @Override public int ratedW(){return Electrical.CABLE_W;}
        @Override public int installedW(ServerLevel l,BlockPos p,BlockState s){var r=Switchyard.rack(l,p);return r==null?0:Math.min(ratedW(),r.maxJ()*2);}
        @Override public int generate(ServerLevel l,BlockPos p,BlockState state,Direction out,int j,boolean exact,boolean commit){
            return Switchyard.send(l,p,state,out,j,exact,commit,0);
        }
    }
}
