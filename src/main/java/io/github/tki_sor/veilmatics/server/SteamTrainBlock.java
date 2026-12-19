package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.SteamTrainCycle.Blade;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

public class SteamTrainBlock extends VoxelPlantBlock {
    public static final String FAMILY="compound_steam_turbine";
    static final String DIFFUSER="diffuser", CHEST="steam_passage", INLET="intake", EXHAUST="wet_exhaust", BEARING="counterbearing";
    static final String FIELD="field_section";
    static final String TEXT="status.veilmatics.compound_turbine.";
    public static final BooleanProperty IN_MODEL=BooleanProperty.create("integrated");
    private SteamTrainBlock(Properties p,String role,boolean core){super(p,FAMILY,role,core);registerDefaultState(defaultBlockState().setValue(IN_MODEL,false));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(IN_MODEL);}
    @Override protected BlockState projectAssembly(BlockState s,VoxelPlant.Snapshot shape,BlockPos p){
        var plan=shape.formed()?SteamTrainLayout.read(shape):null;
        // End nozzles retain their own fixed flange and world-facing label.
        if(plan==null)return s.setValue(IN_MODEL,false);
        var returnParts=SteamTrainCondenser.layout(shape,plan).gallery();
        boolean hidden=(this instanceof Axial||this instanceof Generator||role().equals(CHEST))&&plan.assembled().contains(p);
        if(hidden&&this instanceof Diffuser){
            // A cheek has one machined seat, even if a neighbour happens to be
            // another service piece. Encode that seat in the existing baked
            // surface mask so collision, selection and blueprints share it.
            Direction.Axis axis=s.getValue(Axial.AXIS);
            int mask=0;for(var d:Direction.values())if(d.getAxis()==axis&&joined(s,d))mask|=1<<d.get3DDataValue();
            for(var stage:plan.sections())if(stage.diffusionAxis()!=null){
                var side=Direction.fromAxisAndDirection(stage.diffusionAxis(),Direction.AxisDirection.POSITIVE);
                if(p.equals(stage.pos().relative(side)))mask|=1<<side.getOpposite().get3DDataValue();
                if(p.equals(stage.pos().relative(side.getOpposite())))mask|=1<<side.get3DDataValue();
            }
            s=VoxelPlantBlock.shell(s,true,mask);
        }
        return s.setValue(IN_MODEL,hidden||returnParts.contains(p));
    }
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(IN_MODEL,false),b.setValue(IN_MODEL,false));}
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(IN_MODEL,false);}
    private static Direction.@Nullable Axis shaft(BlockState state){
        if(state.getBlock() instanceof Generator)return state.getValue(Port.FACE).getAxis();
        return state.getBlock() instanceof Axial a&&!(a instanceof Diffuser)?state.getValue(Axial.AXIS):null;
    }
    @Override protected boolean acceptsMate(BlockState state,Direction face,BlockState mate){
        if(!(mate.getBlock() instanceof SteamTrainBlock other))return false;
        var a=shaft(state);var b=shaft(mate);
        if(a!=null&&b!=null)return a==face.getAxis()||b==face.getAxis();
        if(this instanceof Port left&&other instanceof Port right&&!(left instanceof Generator)&&!(right instanceof Generator))
            return !left.role().equals(right.role());
        return true;
    }
    public static SteamTrainBlock chest(Properties p){return new SteamTrainBlock(p,CHEST,false);}
    public static SteamTrainBlock coolingBank(Properties p){return new SteamTrainBlock(p,SteamTrainCondenser.FIN,false);}
    private static final VoxelShape BODY=box(1,1,1,15,15,15);
    private static final VoxelShape[] ROUND={
        box(0,1,1,16,15,15),box(1,0,1,15,16,15),box(1,1,0,15,15,16)
    };
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){
        return fittedShape(s,l,p);
    }
    @Override protected VoxelShape getCollisionShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){
        return fittedShape(s,l,p);
    }
    private static VoxelShape fittedShape(BlockState s,BlockGetter l,BlockPos p){
        if(s.getValue(IN_MODEL)){
            if(s.getBlock() instanceof Generator){
                var axis=s.getValue(Port.FACE).getAxis();
                if(axis.isHorizontal())return SteamTrainClearance.castAlternator(axis);
            }
            if(s.getBlock() instanceof Axial own){
                var across=s.getValue(Axial.AXIS);
                if(own instanceof FieldEnd&&across.isHorizontal())return SteamTrainClearance.castAlternator(across);
                if(pressure(s)&&across.isHorizontal())return SteamTrainClearance.castCore(across);
                if(BEARING.equals(own.role()))for(var d:Direction.values())if(d.getAxis()==across&&joined(s,d)){
                    var n=l.getBlockState(p.relative(d));
                    if(pressure(n)&&n.getValue(Axial.AXIS)!=across)
                        return SteamTrainClearance.castFoot(n.getValue(Axial.AXIS),d,false);
                    if(n.getBlock() instanceof Axial other&&BEARING.equals(other.role())&&
                            n.getValue(IN_MODEL)&&n.getValue(Axial.AXIS)==across){
                        var center=l.getBlockState(p.relative(d,2));
                        if(pressure(center)&&center.getValue(Axial.AXIS)!=across)
                            return SteamTrainClearance.castFoot(center.getValue(Axial.AXIS),d,true);
                    }
                }
            }
        }
        return sealedShape(s);
    }
    private static boolean pressure(BlockState s){
        if(!(s.getBlock() instanceof Axial axial)||!s.getValue(IN_MODEL))return false;
        var direction=s.getValue(Axial.AXIS);
        return axial.blade()!=null||
            BEARING.equals(axial.role())&&direction.isHorizontal()&&joined(s,Direction.UP)&&joined(s,Direction.DOWN);
    }
    private static VoxelShape sealedShape(BlockState s){
        if (s.getBlock() instanceof Axial) return ROUND[s.getValue(Axial.AXIS).ordinal()];
        if (s.getBlock() instanceof Generator) return ROUND[s.getValue(Port.FACE).getAxis().ordinal()];
        return BODY;
    }

    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var shape=VoxelPlant.read(l,p);
        var core=SteamTrainRotor.at(l,shape);
        return core==null ? SteamTrainLayout.problem(shape) : core.report(l);
    }

    public static class Axial extends SteamTrainBlock {
        public static final EnumProperty<Direction.Axis> AXIS=BlockStateProperties.AXIS;
        private final @Nullable Blade blade;
        private Axial(Properties p,String role,@Nullable Blade blade) {
            super(p,role,false);this.blade=blade; registerDefaultState(defaultBlockState().setValue(AXIS,Direction.Axis.X));
        }
        public static Axial bearing(Properties p){return new Axial(p.dynamicShape(),BEARING,null);}
        public static Axial impulse(Properties p){return new Axial(p.dynamicShape(),"impulse_stage",Blade.IMPULSE);}
        public static Axial reaction(Properties p){return new Axial(p.dynamicShape(),"expansion_stage",Blade.EXPANSION);}
        public static Diffuser diffuser(Properties p){return new Diffuser(p);}
        @Nullable Blade blade(){return blade;}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(AXIS);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(AXIS,c.getClickedFace().getAxis());}
        @Override protected BlockState rotate(BlockState s,Rotation r){
            return super.rotate(s,r).setValue(AXIS,r.rotate(Direction.fromAxisAndDirection(s.getValue(AXIS),Direction.AxisDirection.POSITIVE)).getAxis());
        }
    }

    public static final class Diffuser extends Axial {
        private Diffuser(Properties p){super(p,DIFFUSER,null);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){
            var anchor=c.getLevel().getBlockState(c.getClickedPos().relative(c.getClickedFace().getOpposite()));
            if(anchor.getBlock() instanceof Axial a&&a.blade()==Blade.EXPANSION)
                return defaultBlockState().setValue(AXIS,anchor.getValue(AXIS));
            return super.getStateForPlacement(c);
        }
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c) {
            if(!s.getValue(IN_MODEL))return super.getShape(s,l,p,c);
            var shaft=s.getValue(AXIS);
            // On the outside of the fitted expansion chamber only its cheek
            // occupies this construction cell. Do not wall off the service aisle.
            for(var inward:Direction.values())if(inward.getAxis()!=shaft&&joined(s,inward))
                return SteamTrainClearance.cheek(shaft,inward);
            return super.getShape(s,l,p,c);
        }
        @Override protected VoxelShape getCollisionShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c) {
            return getShape(s,l,p,c);
        }
    }

    public static class Port extends SteamTrainBlock {
        public static final EnumProperty<Direction> FACE=BlockStateProperties.FACING;
        private Port(Properties p,String role,boolean core){super(p,role,core);registerDefaultState(defaultBlockState().setValue(FACE,Direction.EAST));}
        public static Port inlet(Properties p){return new Port(p,INLET,false);}
        public static Port exhaust(Properties p){return new Port(p,EXHAUST,false);}
        @Override protected boolean admitsJoint(BlockState s,Direction d){return s.getValue(FACE)!=d;}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACE);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getClickedFace());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
        @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACE),Component.translatable(TEXT+role()));}
        @Override protected void shellChanged(ServerLevel l,BlockPos p,BlockState s){
            LoomContact.refresh(l,p);
            SteamDuctBlock.renew(l,p,s);
        }
    }

    static boolean steamSocket(BlockState s,Direction face){
        return s.getBlock() instanceof Port port && port.role().equals(INLET) && s.getValue(FORMED)
                && s.getValue(Port.FACE)==face && !joined(s,face);
    }

    public static final class ReturnTap extends Port {
        public ReturnTap(Properties p){super(p,SteamTrainCondenser.DRAIN,false);}
        @Override protected net.minecraft.world.InteractionResult useItemOn(net.minecraft.world.item.ItemStack held,BlockState s,
                   net.minecraft.world.level.Level world,BlockPos pos,net.minecraft.world.entity.player.Player who,
                   net.minecraft.world.InteractionHand hand,net.minecraft.world.phys.BlockHitResult hit){
            if(world instanceof ServerLevel l&&who instanceof net.minecraft.server.level.ServerPlayer actor&&MachinePorts.permitted(actor,l,pos)){
                var p=SteamTrainCondenser.port(l,pos,hit.getDirection());
                if(p!=null&&net.neoforged.neoforge.transfer.fluid.FluidUtil.interactWithFluidHandler(who,hand,pos,p,null))
                    return net.minecraft.world.InteractionResult.SUCCESS;
            }
            return net.minecraft.world.InteractionResult.PASS;
        }
    }

    /// The stators share one continuous jacket. Only its end plate has grid terminals.
    /// It is not a second source of steam or an independently billed shaft.
    public static final class FieldEnd extends Axial implements PowerPlant {
        public FieldEnd(Properties p){super(p.dynamicShape(),FIELD,null);}
        // Assembly updates deliberately skip neighbour-shape notifications.
        // A cable installed before the stator forms (or when the tip moves)
        // must gain or lose the same sleeve it would get on player placement.
        @Override protected void shellChanged(ServerLevel l,BlockPos p,BlockState s){
            PowerCableBlock.refreshMachinePorts(l,p,s);
        }
        static @Nullable Direction tip(BlockState s){
            if(!s.getValue(FORMED))return null;
            var f=Direction.fromAxisAndDirection(s.getValue(AXIS),Direction.AxisDirection.POSITIVE);
            boolean a=joined(s,f),b=joined(s,f.getOpposite());
            return a==b?null:a?f.getOpposite():f;
        }
        static boolean contact(BlockState s,Direction out){
            var end=tip(s);
            return end!=null&&(out==end||out==(end.getAxis().isVertical()?Direction.EAST:Direction.UP));
        }
        @Override public Direction defaultOutlet(BlockState s){var f=tip(s);return f==null?Direction.UP:f;}
        @Override public boolean steamDriven(){return true;}
        @Override public int ratedW(){return Electrical.STEAM_W;}
        private static @Nullable SteamTrainRotor train(ServerLevel l,BlockPos p){
            var s=VoxelPlant.read(l,p);var r=SteamTrainRotor.at(l,s);var plan=r==null?null:SteamTrainLayout.read(s);
            return plan!=null&&!plan.fields().isEmpty()&&plan.fields().getLast().equals(p)?r:null;
        }
        @Override public int installedW(ServerLevel l,BlockPos p,BlockState s){var rotor=train(l,p);return rotor==null?0:rotor.watts();}
        @Override public int installedCeilingJ(ServerLevel l,BlockPos p,BlockState s){return installedW(l,p,s)/2;}
        @Override public int generate(ServerLevel l,BlockPos p,BlockState s,Direction d,int j,boolean exact,boolean commit){
            var train=train(l,p);return train==null?0:train.draw(l,j,exact,commit);
        }
    }
    public static final class Generator extends Port implements PowerPlant,EnergyBuffer.Host {
        public Generator(Properties p){super(p.dynamicShape(),"generator",true);}
        // This face may carry the through spindle; each field has its own line terminal.
        @Override protected boolean admitsJoint(BlockState state,Direction side){return true;}
        @Override public SteamTrainRotor newBlockEntity(BlockPos p,BlockState s){return new SteamTrainRotor(p,s);}
        @Override protected boolean accepts(VoxelPlant.Snapshot s){return SteamTrainLayout.read(s)!=null;}
        @Override protected VoxelPlant.@Nullable Obstruction clearance(VoxelPlant.Snapshot s,VoxelPlant.Space available){return SteamTrainLayout.clearance(s,available);}
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return s.formed()?null:SteamTrainLayout.problem(s);}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){
            if (TransportBlockEntity.present(l,p) instanceof SteamTrainRotor t) t.bind(l,s);
        }
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,net.minecraft.util.RandomSource r){
            var formation=VoxelPlant.read(l,p);
            var e=SteamTrainRotor.at(l,formation);
            if(e==null||e.coolingLayout().capacity()==0)return;
            boolean changed=e.condenser().work(l,formation,e.coolingLayout());
            if(e.condenser().stored()>0)l.scheduleTick(p,this,changed?5:20);
        }
        @Override public Direction defaultOutlet(BlockState s){var face=s.getValue(FACE);return joined(s,face)?(face.getAxis().isVertical()?Direction.EAST:face.getCounterClockWise()):face;}
        @Override public boolean steamDriven(){return true;}
        @Override public int ratedW(){return Electrical.CABLE_W;}
        @Override public int installedW(ServerLevel l,BlockPos p,BlockState s){
            var rotor=SteamTrainRotor.at(l,VoxelPlant.read(l,p));
            return rotor==null||joined(s,s.getValue(FACE))?0:rotor.watts();
        }
        @Override public boolean canServe(ServerLevel l,BlockPos p,BlockState s,Direction out){
            return s.getValue(FORMED)&&!SignalLanes.held(l,p)&&PowerPlant.super.canServe(l,p,s,out);
        }
        @Override public int generate(ServerLevel l,BlockPos p,BlockState s,Direction out,int joules,boolean exact,boolean commit){
            var rotor=SteamTrainRotor.at(l,VoxelPlant.read(l,p));
            return rotor==null ? 0 : rotor.draw(l,joules,exact,commit);
        }
    }
}
