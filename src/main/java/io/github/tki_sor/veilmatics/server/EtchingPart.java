package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.jspecify.annotations.Nullable;

/// A wet stage physically shares its intake but never multiplies electricity.
/// Every paying anode and its neighboring bath form one processing station.
public class EtchingPart extends VoxelPlantBlock {
    static final String FAMILY="etching_hall";
    static final String STATUS="status.veilmatics.etching_hall.";
    public static final String BATH="bath", POWER="electrode", STOCK="stock", CRYSTAL="crystal", GRAINS="grains", WATER="rinse",
            PLATEN="board_platen", PRESS="board_press", CIRCUIT="boards";

    EtchingPart(Properties p,String role,boolean core){super(p,FAMILY,role,core);}

    public static final class Head extends EtchingPart implements EntityBlock {
        public Head(Properties p){super(p,"head",true);}
        @Override public EtchingGallery newBlockEntity(BlockPos pos,BlockState s){return new EtchingGallery(pos,s);}
        @Override protected boolean accepts(VoxelPlant.Snapshot body){return deficiency(body).isEmpty();}
        static boolean fitted(VoxelPlant.Snapshot body,String... ports){
            for(var role:ports)if(body.parts().values().stream().noneMatch(p->p.role().equals(role)&&reaches(p)))return false;
            return true;
        }
        private static String deficiency(VoxelPlant.Snapshot body){
            var stations=EtchingGallery.stations(body);
            boolean wet=stations.stream().anyMatch(s->!s.press());
            boolean dry=stations.stream().anyMatch(EtchingGallery.Station::press);
            if(!wet&&!dry)return "missing_pair";
            if(!fitted(body,STOCK))return "missing_"+STOCK;
            // A plain tank or a stand-alone laminator keeps its own process. As soon as
            // overhead guide pieces are fitted, a bridge must reach at least one entire route.
            if(wet && body.parts().values().stream().anyMatch(p->EtchGantryPlan.GUIDE.equals(p.role()))
                    && EtchingGallery.formationGuide(body).routes().isEmpty())return "bridge_incomplete";
            if(dry&&fitted(body,CIRCUIT))return "";
            if(wet){
                for(var wanted:new String[]{WATER,CRYSTAL,GRAINS})if(!fitted(body,wanted))return "missing_"+wanted;
                return "";
            }
            return "missing_"+CIRCUIT;
        }
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot body){
            var need=deficiency(body);return need.isEmpty()?null:Component.translatable(STATUS+need);
        }
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){
            if(TransportBlockEntity.present(l,p) instanceof EtchingGallery g)g.shapeUpdated(s);
            if(s.formed())wake(l,p,2);
        }
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource ignored){
            var body=VoxelPlant.read(l,p);
            if(body.formed()&&TransportBlockEntity.present(l,p) instanceof EtchingGallery g)wake(l,p,g.cycle(l,body));
        }
        static void wake(ServerLevel l,BlockPos p,int delay){
            var b=ContentRegistry.ETCHING_HALL.get();
            if(!l.getBlockTicks().hasScheduledTick(p,b))l.scheduleTick(p,b,delay);
        }
    }
    public static final class Bath extends EtchingPart {
        public static final IntegerProperty FILLED=IntegerProperty.create("filled",0,4);
        private static final Direction[] SIDES={Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};
        private static final VoxelShape[] BOWLS=new VoxelShape[16];
        static {
            VoxelShape foundation=box(0,0,0,16,3.1,16);
            var rim=new VoxelShape[]{box(0,2.25,0,16,8.8,2.4),box(13.6,2.25,0,16,8.8,16),
                    box(0,2.25,13.6,16,8.8,16),box(0,2.25,0,2.4,8.8,16)};
            for(int i=0;i<16;i++){
                VoxelShape hull=foundation;
                for(int side=0;side<4;side++)if((i&(1<<side))==0)hull=Shapes.or(hull,rim[side]);
                BOWLS[i]=hull;
            }
        }
        public Bath(Properties p){super(p,BATH,false);registerDefaultState(defaultBlockState().setValue(FILLED,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FILLED);}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(FILLED,0),b.setValue(FILLED,0));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(FILLED,0);}
        @Override public BlockState formSurface(BlockState s,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> adjacent){
            int joins=0;
            if(s.getValue(FORMED))for(int i=0;i<SIDES.length;i++){
                var peer=adjacent.apply(p.relative(SIDES[i]));
                if(peer!=null&&VoxelPlantBlock.joined(s,SIDES[i])&&(peer.getBlock() instanceof Bath
                        ||EtchLinkBlock.input(peer)==SIDES[i].getOpposite()))
                    joins|=1<<i;
            }
            if(!s.getValue(FORMED))return s;
            int skin=(VoxelPlantBlock.joined(s,Direction.DOWN)?1<<Direction.DOWN.get3DDataValue():0)
                    |(VoxelPlantBlock.joined(s,Direction.UP)?1<<Direction.UP.get3DDataValue():0);
            for(int i=0;i<SIDES.length;i++)if((joins&(1<<i))!=0)skin|=1<<SIDES[i].get3DDataValue();
            return VoxelPlantBlock.shell(s,true,skin);
        }
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){
            int shape=0;
            for(int i=0;i<SIDES.length;i++)if(VoxelPlantBlock.joined(s,SIDES[i]))shape|=1<<i;
            return BOWLS[shape];}
        static void show(ServerLevel l,BlockPos p,int value){
            var s=PowerCableBlock.loaded(l,p);
            if(s!=null&&s.getBlock() instanceof Bath&&s.getValue(FILLED)!=value)l.setBlock(p,s.setValue(FILLED,value),UPDATE_CLIENTS);
        }
    }
    /// Open, inspectable rails are authored separately from vats and steel posts.
    /// On assembly a contact only joins another actual rail; pipe or wall is not a fake track.
    public static final class GantryRail extends EtchingPart {
        private static final VoxelShape[] STEEL=sections();
        public GantryRail(Properties p){super(p,EtchGantryPlan.GUIDE,false);}
        private static VoxelShape[] sections(){
            var out=new VoxelShape[64];
            var plate=box(2.7,10,2.7,13.3,12.2,13.3);
            var rafter=Shapes.or(plate,box(5,12.2,5,11,16,11));
            var shape=new VoxelShape[]{
                Shapes.empty(),Shapes.empty(),
                box(3,9.6,0,13,12.6,8),box(3,9.6,8,13,12.6,16),
                box(0,9.6,3,8,12.6,13),box(8,9.6,3,16,12.6,13)};
            for(int mask=0;mask<64;mask++){
                boolean vertical=(mask&((1<<Direction.UP.get3DDataValue())|(1<<Direction.DOWN.get3DDataValue())))!=0;
                // A centered roof pin is useful in straight horizontal bays.
                // At a vertical landing even its drilled rim will catch a
                // low-hung clamp as the part exits through the cell above.
                var rail=vertical?plate:rafter;
                for(var dir:Direction.values())if((mask&(1<<dir.get3DDataValue()))!=0){
                    if(dir.getAxis().isVertical()) {
                        double low=dir==Direction.DOWN?0:10,high=dir==Direction.DOWN?11:16;
                        for(double x:new double[]{2.7,10.9})for(double z:new double[]{2.7,10.9})
                            rail=Shapes.or(rail,box(x,low,z,x+2.4,high,z+2.4));
                    }else rail=Shapes.or(rail,shape[dir.get3DDataValue()]);
                }
                // A vertical guide must have a physically open central shaft.
                // Its two jambs support the track; a horizontal rail runs up to
                // the landing without dropping a beam across the moving sleeve.
                if(vertical){
                    var opening=box(5.36,0,5.36,10.64,16,10.64);
                    rail=Shapes.join(rail,opening,net.minecraft.world.phys.shapes.BooleanOp.ONLY_FIRST);
                }
                out[mask]=rail.optimize();
            }
            return out;
        }
        @Override public BlockState formSurface(BlockState s,BlockPos pos,java.util.function.Function<BlockPos,@Nullable BlockState> adjacent){
            if(!s.getValue(FORMED))return s;
            int mask=0;
            for(var side:Direction.values()){
                var mate=adjacent.apply(pos.relative(side));
                if(mate!=null&&mate.getBlock() instanceof GantryRail&&VoxelPlantBlock.joined(s,side))mask|=1<<side.get3DDataValue();
            }
            return VoxelPlantBlock.shell(s,true,mask);
        }
        @Override protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state,net.minecraft.world.level.Level world,
                BlockPos pos,net.minecraft.world.entity.player.Player player,net.minecraft.world.phys.BlockHitResult hit){
            if(player.isSecondaryUseActive()&&MachineHints.handsEmpty(player)
                    &&world instanceof ServerLevel l&&player instanceof net.minecraft.server.level.ServerPlayer actor
                    &&MachinePorts.permitted(actor,l,pos)){
                var s=VoxelPlant.read(l,pos);
                if(s.core()!=null&&TransportBlockEntity.present(l,s.core()) instanceof EtchingGallery g&&g.recoverClamp(l,pos)){
                    actor.sendOverlayMessage(Component.translatable(STATUS+"clamp_serviced"));
                    return net.minecraft.world.InteractionResult.SUCCESS;
                }
            }
            return super.useWithoutItem(state,world,pos,player,hit);
        }

        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){
            int mask=0;
            if(s.getValue(FORMED))for(var side:Direction.values())if(VoxelPlantBlock.joined(s,side))mask|=1<<side.get3DDataValue();
            return STEEL[mask];
        }
    }

    public static class Port extends EtchingPart {
        public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
        public Port(Properties p,String role){super(p,role,false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getClickedFace());}
        @Override protected BlockState rotate(BlockState s,Rotation turn){return super.rotate(s,turn).setValue(FACING,turn.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror mirror){return super.mirror(s,mirror).setValue(FACING,mirror.mirror(s.getValue(FACING)));}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),Component.translatable(STATUS+"port_"+role()));}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){
            var facing=s.getValue(FACING);
            var fitted=EtchPortGeometry.at(role(),facing,s.getValue(FORMED)&&VoxelPlantBlock.joined(s,facing));
            return fitted==null?super.getShape(s,l,p,c):fitted;
        }
        boolean acceptsWater(BlockState s,Direction face){return role().equals(WATER)&&s.getValue(FACING)==face;}
        @Override protected void shellChanged(ServerLevel l,BlockPos p,BlockState s){
            if(role().equals(WATER))FluidPipeBlock.refreshMachinePorts(l,p,s);
            if(this instanceof Electrode)PowerCableBlock.refreshMachinePorts(l,p,s);
            LoomContact.refresh(l,p);
        }
    }
    public static final class BoardGate extends Port implements EntityBlock {
        public BoardGate(Properties p){super(p,CIRCUIT);}
        @Override public EtchBoardSpool newBlockEntity(BlockPos p,BlockState s){return new EtchBoardSpool(p,s);}
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
            boolean local=EtchingGallery.ownsBoardGate(VoxelPlant.read(l,p),p);
            if(!local)return super.readStatus(l,p,s);
            int boards=TransportBlockEntity.present(l,p) instanceof EtchBoardSpool buffer?(int)buffer.getAmountAsLong(0):0;
            return Component.translatable(STATUS+"local_boards",boards);
        }
    }
    public static class Electrode extends Port implements PowerInlet, ProcessBuffer.Host {
        public static final IntegerProperty STROKE=IntegerProperty.create("stroke",0,4);
        public Electrode(Properties p){this(p,POWER);}
        protected Electrode(Properties p,String role){super(p,role);registerDefaultState(defaultBlockState().setValue(STROKE,0));}
        int batchJ(){return io.github.tki_sor.veilmatics.simulation.Electrical.ELECTROLYSIS_J;}
        @Override public int tankCapacity(){return 0;}
        @Override public boolean acceptsPower(BlockState s,Direction face){return s.getValue(FORMED)&&s.getValue(FACING)==face&&!VoxelPlantBlock.joined(s,face);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(STROKE);}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(STROKE,0),b.setValue(STROKE,0));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(STROKE,0);}
        static void show(ServerLevel l,BlockPos p,int stage){
            var s=PowerCableBlock.loaded(l,p);
            if(s!=null&&s.getBlock() instanceof Electrode&&s.getValue(STROKE)!=stage)l.setBlock(p,s.setValue(STROKE,stage),UPDATE_CLIENTS);
        }
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
            var shape=VoxelPlant.read(l,p);
            if(!shape.formed())return shape.message();
            if(!(TransportBlockEntity.present(l,p) instanceof ProcessBuffer slot))return shape.message();
            return Component.translatable(STATUS+"paid",EngineeringUnits.energy(slot.joules(),batchJ()));
        }
    }
    public static final class Settler extends Port implements EntityBlock {
        public static final IntegerProperty WATER_LEVEL=IntegerProperty.create("water_level",0,4);
        public static final String ROLE="settler";
        private static final VoxelShape BASIN=Shapes.or(box(3.5,0,3.5,12.5,4,12.5),
                box(2.5,4,2.5,13.5,7.5,13.5),box(1.4,7.5,1.4,14.6,9.6,14.6),
                box(1.4,9.6,1.4,14.6,13.3,2.7),box(1.4,9.6,13.3,14.6,13.3,14.6),
                box(1.4,9.6,2.7,2.7,13.3,13.3),box(13.3,9.6,2.7,14.6,13.3,13.3));
        public Settler(Properties p){super(p,ROLE);registerDefaultState(defaultBlockState().setValue(WATER_LEVEL,0));}
        @Override public EtchSettlingTank newBlockEntity(BlockPos p,BlockState s){return new EtchSettlingTank(p,s);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(WATER_LEVEL);}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(WATER_LEVEL,0),b.setValue(WATER_LEVEL,0));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(WATER_LEVEL,0);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return BASIN;}
        @Override protected void shellChanged(ServerLevel l,BlockPos p,BlockState s){
            FluidPipeBlock.refreshMachinePorts(l,p,s);LoomContact.refresh(l,p);
        }
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
            var body=VoxelPlant.read(l,p);if(!body.formed())return body.message();
            var up=body.parts().get(p.above());
            if(up==null||!up.role().equals(BATH)||up.exposed(Direction.DOWN))return Component.translatable(STATUS+"settler_placement");
            var stock=TransportBlockEntity.present(l,p);
            return stock instanceof EtchSettlingTank t?Component.translatable(STATUS+"settler_stock",
                    EngineeringUnits.volume(t.volume()),EngineeringUnits.volume(EtchSettlingTank.CAPACITY)):body.message();
        }
    }
    public static final class Platen extends EtchingPart implements EntityBlock {
        private static final VoxelShape TABLE=Shapes.or(box(1,0,2,15,3,14),box(2,3,3,4,7,13),
                box(12,3,3,14,7,13),box(2,7,2,14,9.4,14));
        public Platen(Properties p){super(p,PLATEN,false);}
        @Override public EtchDryBed newBlockEntity(BlockPos p,BlockState s){return new EtchDryBed(p,s);}
        @Override protected VoxelShape getShape(BlockState state,BlockGetter l,BlockPos p,CollisionContext c){return TABLE;}
    }
    public static final class Laminator extends Electrode {
        public Laminator(Properties p){super(p,PRESS);}
        @Override int batchJ(){return io.github.tki_sor.veilmatics.simulation.Electrical.ASSEMBLY_J;}
    }
    static boolean reaches(VoxelPlant.Part p){
        return p.state().getBlock() instanceof Port && p.exposed(p.state().getValue(Port.FACING));
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var shape=VoxelPlant.read(l,p);
        if(shape.formed()&&TransportBlockEntity.present(l,shape.core()) instanceof EtchingGallery g)return g.status(shape);
        if((PLATEN.equals(role())||PRESS.equals(role()))&&!shape.formed())
            return Component.translatable(STATUS+"dry_handoff_missing",p.getX(),p.getY(),p.getZ());
        return shape.message();
    }
}
