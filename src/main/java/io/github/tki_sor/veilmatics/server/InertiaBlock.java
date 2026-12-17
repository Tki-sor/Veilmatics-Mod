package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.CrankTravel;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.InertiaRotor;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jspecify.annotations.Nullable;

/// A vertical, freely stacked mechanical reserve. A load takes work from the
/// physical output clutch; the rotors never pretend to generate electricity.
public class InertiaBlock extends VoxelPlantBlock {
    private static final String TEXT="status.veilmatics.inertia.";
    protected InertiaBlock(Properties p,String role,boolean core){super(p,"flywheel",role,core);}
    public static InertiaBlock axle(Properties p){return new InertiaBlock(p,"axle",false);}
    public static InertiaBlock spoke(Properties p){return new InertiaBlock(p,"spoke",false);}
    public static InertiaBlock rim(Properties p){return new InertiaBlock(p,"rim",false);}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState state){
        var s=VoxelPlant.read(l,p);
        if(!s.formed()){if(s.phase()==VoxelPlant.Phase.INCOMPLETE&&"flywheel".equals(s.family()))return fault(s);return s.message();}
        var store=InertiaPlant.get(l,p);if(store==null)return s.message();
        if(!store.clear(l))return Component.translatable(TEXT+"sweep");
        return Component.translatable(TEXT+"live",store.rotor().decks(),EngineeringUnits.energy(store.reserve()),EngineeringUnits.energy(store.rotor().capacity()));
    }
    private static Component fault(VoxelPlant.Snapshot s){
        return Component.translatable(TEXT+switch(InertiaPlant.survey(s).fault()){
            case InertiaRotor.AXLE -> "axle";case InertiaRotor.DETACHED -> "detached";case InertiaRotor.BALANCE -> "balance";
            case InertiaRotor.OVERSIZE -> "limits";default -> "rim";});
    }
    public static final class Spindle extends InertiaBlock implements EnergyBuffer.Host, PowerInlet {
        static final int INTAKE_J=1_000; // 2 kW on each real half-second window
        public Spindle(Properties p){super(p,"motor",true);}
        @Override public KineticStore newBlockEntity(BlockPos p,BlockState s){return new KineticStore(p,s);}
        @Override protected boolean accepts(VoxelPlant.Snapshot s){return InertiaPlant.survey(s).operating();}
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return s.formed()?null:fault(s);}
        @Override public boolean acceptsPower(BlockState s,Direction d){return d==Direction.DOWN;}
        @Override protected LayoutPort layoutPort(ServerLevel l,BlockPos p,BlockState s){
            return new LayoutPort(MachinePorts.resolved(l,p,MachinePorts.Role.POWER,Direction.DOWN),Component.translatable("machine_ports.veilmatics.role.power"));
        }
        @Override protected net.minecraft.world.InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,net.minecraft.world.entity.player.Player actor,net.minecraft.world.phys.BlockHitResult hit){
            if(MachineHints.handsEmpty(actor)&&!actor.isSecondaryUseActive()&&actor instanceof net.minecraft.server.level.ServerPlayer user&&MachinePortsMenu.open(user,p))return net.minecraft.world.InteractionResult.SUCCESS;
            return super.useWithoutItem(s,l,p,actor,hit);
        }
        @Override protected boolean hasAnalogOutputSignal(BlockState s){return true;}
        @Override protected int getAnalogOutputSignal(BlockState s,Level l,BlockPos p,Direction f){
            return l instanceof ServerLevel sl && TransportBlockEntity.present(sl,p) instanceof KineticStore b ? b.signal() : 0;
        }
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){
            if(TransportBlockEntity.present(l,p) instanceof KineticStore b)b.formed(l,s);
            if(s.formed())l.scheduleTick(p,this,PowerWindow.TICKS);
        }
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource rng){
            var b=InertiaPlant.get(l,p);if(b==null)return;
            l.scheduleTick(p,this,PowerWindow.TICKS);
            if(!b.clear(l))return;
            // Bearing drag is paid, even when the shaft is turning under no load.
            if(b.reserve()>0)b.change(l,-Math.max(1,b.rotor().decks()));
            if(SignalLanes.held(l,p))return;
            for(var port:b.intakes()){
                if(b.rotor().capacity()-b.reserve()<CrankTravel.TOOTH_J)break;
                var drive=PowerCableBlock.loaded(l,port);
                if(drive==null||!(drive.getBlock() instanceof Clutch)||!drive.getValue(Clutch.WINDING)||SignalLanes.held(l,port)||l.hasNeighborSignal(port))continue;
                if(MechanicalPressBlock.windingStroke(l,port,drive.getValue(Clutch.FACING)))b.change(l,CrankTravel.TOOTH_J);
            }
            int want=Math.min(INTAKE_J,b.rotor().capacity()-b.reserve());if(want<=0)return;
            var dir=MachinePorts.resolved(l,p,MachinePorts.Role.POWER,Direction.DOWN);
            int paid=PowerCableBlock.transfer(l,p,dir,want,INTAKE_J,true);
            if(paid>0&&b==TransportBlockEntity.present(l,p)&&!b.isRemoved())b.change(l,paid);
        }
        @Override protected void affectNeighborsAfterRemoval(BlockState s,ServerLevel l,BlockPos p,boolean m){super.affectNeighborsAfterRemoval(s,l,p,m);MachinePorts.removed(l,p);}
    }
    public static final class Clutch extends InertiaBlock {
        public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
        public static final net.minecraft.world.level.block.state.properties.BooleanProperty WINDING=net.minecraft.world.level.block.state.properties.BooleanProperty.create("winding");
        public Clutch(Properties p){super(p,"clutch",false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(WINDING,false));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING,WINDING);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getNearestLookingDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),Component.translatable(TEXT+"shaft"));}
        @Override protected net.minecraft.world.InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,net.minecraft.world.entity.player.Player who,net.minecraft.world.phys.BlockHitResult hit){
            if(who.isSecondaryUseActive()&&MachineHints.handsEmpty(who)){
                if(l instanceof ServerLevel server&&who instanceof net.minecraft.server.level.ServerPlayer player&&MachinePorts.permitted(player,server,p)){
                    server.setBlockAndUpdate(p,s.cycle(WINDING));
                    player.sendOverlayMessage(Component.translatable(TEXT+(s.getValue(WINDING)?"clutch_out":"clutch_in")));
                }
                return net.minecraft.world.InteractionResult.SUCCESS;
            }
            return super.useWithoutItem(s,l,p,who,hit);
        }
        static boolean charged(ServerLevel l,BlockPos p,int teeth){
            var s=PowerCableBlock.loaded(l,p);if(s==null||!(s.getBlock() instanceof Clutch)||s.getValue(WINDING))return false;
            var b=InertiaPlant.get(l,p);return b!=null&&b.clear(l)&&b.canTurn(l,p,teeth*CrankTravel.TOOTH_J,false);
        }
        static MechanicalPressBlock.Drive turn(ServerLevel l,BlockPos p,Direction face,int teeth,MechanicalPressBlock.DriveIntent mode){
            var s=PowerCableBlock.loaded(l,p);if(s==null||!PowerCableBlock.activePosition(l,p))return MechanicalPressBlock.Drive.UNLOADED;
            if(!(s.getBlock() instanceof Clutch)||s.getValue(FACING)!=face)return MechanicalPressBlock.Drive.CRANK_AXIS;
            if(s.getValue(WINDING)||SignalLanes.held(l,p)||l.hasNeighborSignal(p))return MechanicalPressBlock.Drive.MOTOR_PAUSED;
            var b=InertiaPlant.get(l,p);if(b==null||!b.clear(l))return MechanicalPressBlock.Drive.CRANK_STANDBY;
            int cost=teeth*CrankTravel.TOOTH_J;
            boolean commit=mode==MechanicalPressBlock.DriveIntent.RUN||mode==MechanicalPressBlock.DriveIntent.RUN_STORED;
            if(!b.canTurn(l,p,cost,commit))return mode==MechanicalPressBlock.DriveIntent.LOCAL||mode==MechanicalPressBlock.DriveIntent.RUN_STORED
                    ?MechanicalPressBlock.Drive.CRANK_STANDBY:MechanicalPressBlock.Drive.CRANK_DRY;
            return MechanicalPressBlock.Drive.CRANK_READY;
        }
    }
}
