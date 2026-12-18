package io.github.tki_sor.veilmatics.server;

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
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

public class PneumaticBlock extends VoxelPlantBlock implements EnergyBuffer.Host {
    static final String FAMILY="air_works", RECEIVER="receiver", INPUT="compress", OUTPUT="expand", DOCK="bottle";
    static final String T="status.veilmatics.pneumatic.";
    PneumaticBlock(Properties p,String role,boolean core){super(p,FAMILY,role,core);}
    @Override public AirWorks newBlockEntity(BlockPos p,BlockState state){return new AirWorks(p,state);}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState state){
        var graph=VoxelPlant.read(l,p);var machine=AirWorks.hub(l,graph);
        if(machine==null){
            if(this instanceof Receiver && TransportBlockEntity.present(l,p) instanceof AirWorks tank)return Component.translatable(T+"isolated",tank.gas());
            return graph.message();
        }
        return Component.translatable(T+"state",machine.total(l),machine.capacity(),machine.compressors(),machine.motors());
    }
    public static final class Header extends PneumaticBlock{
        public Header(Properties p){super(p,"manifold",true);}
        protected boolean accepts(VoxelPlant.Snapshot s){
            boolean in=false,out=false;
            for(var v:s.parts().values()){
                if(v.state().getBlock() instanceof Port q&&v.exposed(v.state().getValue(Port.FACING))){
                    in|=q.intake;out|=!q.intake;
                }else if(v.state().getBlock() instanceof Dock&&v.exposed(v.state().getValue(Dock.FACING))&&v.exposed(Direction.UP)){
                    in|=v.state().getValue(Dock.DECANT);out|=!v.state().getValue(Dock.DECANT);
                }
            }return in&&out&&(s.count(RECEIVER)>0||s.count("vessel_manway")>0&&!PressureVessel.plan(s).rooms().isEmpty());
        }
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return s.formed()?null:Component.translatable(T+"form");}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){
            if(TransportBlockEntity.present(l,p) instanceof AirWorks hub)hub.bind(l,s);
            if(s.formed())l.scheduleTick(p,this,1);
        }
        @Override protected void tick(BlockState state,ServerLevel l,BlockPos p,RandomSource rand){
            var graph=VoxelPlant.read(l,p);var hub=AirWorks.hub(l,graph);if(hub!=null){hub.cycle(l);l.scheduleTick(p,this,10);}
        }
    }
    public static final class Receiver extends PneumaticBlock{
        public static final BooleanProperty TOP=BooleanProperty.create("tank_up"),BOTTOM=BooleanProperty.create("tank_down");
        public static final IntegerProperty BAND=IntegerProperty.create("band",0,4);
        public Receiver(Properties p){super(p,RECEIVER,false);registerDefaultState(defaultBlockState().setValue(TOP,false).setValue(BOTTOM,false).setValue(BAND,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(TOP,BOTTOM,BAND);}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(TOP,false).setValue(BOTTOM,false).setValue(BAND,0),b.setValue(TOP,false).setValue(BOTTOM,false).setValue(BAND,0));}
        @Override public BlockState formSurface(BlockState s,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> neighbors){
            var up=neighbors.apply(p.above());var dn=neighbors.apply(p.below());
            return s.setValue(TOP,s.getValue(FORMED)&&up!=null&&up.getBlock()==this).setValue(BOTTOM,s.getValue(FORMED)&&dn!=null&&dn.getBlock()==this);
        }
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(TOP,false).setValue(BOTTOM,false).setValue(BAND,0);}
    }
    public static final class Port extends PneumaticBlock{
        public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
        final boolean intake;
        private Port(Properties p,boolean intake){super(p,intake?INPUT:OUTPUT,false);this.intake=intake;registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
        public static Port compressor(Properties p){return new Port(p,true);}
        public static Port motor(Properties p){return new Port(p,false);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING);}
        @Override protected boolean admitsJoint(BlockState s,Direction d){return d!=s.getValue(FACING);}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),Component.translatable(T+(intake?"shaft_in":"shaft_out")));}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getNearestLookingDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
        static boolean outlet(BlockState s){return s.getBlock() instanceof Port p&&!p.intake;}
    }
    public static final class Dock extends PneumaticBlock{
        public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
        public static final BooleanProperty DECANT=BooleanProperty.create("decant");
        public static final IntegerProperty CARGO=IntegerProperty.create("bottle",0,2);
        public Dock(Properties p){super(p,DOCK,false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(DECANT,false).setValue(CARGO,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING,DECANT,CARGO);}
        @Override protected boolean shapeChanged(BlockState old,BlockState next){
            return super.shapeChanged(old.setValue(CARGO,0),next.setValue(CARGO,0));
        }
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(CARGO,0);}
        @Override protected boolean admitsJoint(BlockState s,Direction d){return d!=Direction.UP && d!=s.getValue(FACING);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),Component.translatable(T+(s.getValue(DECANT)?"empty":"full")));}
        @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player who,BlockHitResult hit){
            if(!who.isSecondaryUseActive()||!MachineHints.handsEmpty(who))return super.useWithoutItem(s,l,p,who,hit);
            if(l instanceof ServerLevel w && who instanceof ServerPlayer u&&MachinePorts.permitted(u,w,p)){
                var n=s.cycle(DECANT);w.setBlockAndUpdate(p,n);VoxelPlant.changed(w,p);
                u.sendOverlayMessage(Component.translatable(T+(n.getValue(DECANT)?"unload":"load")));
            }return InteractionResult.SUCCESS;
        }
    }
}
