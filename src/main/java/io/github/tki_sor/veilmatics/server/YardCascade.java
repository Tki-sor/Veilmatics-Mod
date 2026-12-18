package io.github.tki_sor.veilmatics.server;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// A real spill slot over a player-shaped second bench. Its mounting height,
/// measured against the uphill bed, sets how much stock remains after the crest
/// flows. The outlet must open into air; this never excavates terrain.
public final class YardCascade extends VoxelPlantBlock{
    static final String ROLE="terrace_spill";public static final BooleanProperty CLOSED=BooleanProperty.create("closed");
    public static final int STEP_TICKS=5;
    public static int kept(int retainingCourses){return Math.clamp(retainingCourses,0,2)*Stockyard.COURSE+Stockyard.ANGLE;}
    record Run(BlockPos lip,Direction dir,BlockPos upper,BlockPos lower,int keep){}
    public YardCascade(Properties p){super(p,Stockyard.FAMILY,ROLE,false);registerDefaultState(defaultBlockState().setValue(Stockyard.FACE,Direction.NORTH).setValue(CLOSED,false));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(Stockyard.FACE,CLOSED);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(Stockyard.FACE,c.getHorizontalDirection().getOpposite());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(Stockyard.FACE,r.rotate(s.getValue(Stockyard.FACE)));}
    @Override protected BlockState mirror(BlockState s,Mirror r){return super.mirror(s,r).setValue(Stockyard.FACE,r.mirror(s.getValue(Stockyard.FACE)));}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(CLOSED,false),b.setValue(CLOSED,false));}
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(CLOSED,false);}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){
        var axis=s.getValue(Stockyard.FACE).getAxis();return axis==Direction.Axis.Z?Z:X;}
    private static final VoxelShape Z=Shapes.or(box(1,0,0,3,12,16),box(13,0,0,15,12,16),box(3,3,0,13,5,16));
    private static final VoxelShape X=Shapes.or(box(0,0,1,16,12,3),box(0,0,13,16,12,15),box(0,3,3,16,5,13));
    @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(Stockyard.FACE),Stockyard.text("lower_bench"));}
    static @Nullable BlockPos bed(VoxelPlant.Snapshot g,BlockPos air,int min,int max){
        for(int i=min;i<=max;i++){var p=air.below(i);var part=g.parts().get(p);if(part!=null&&part.role().equals(Stockyard.FLOOR))return p;}return null;}
    static List<Run> survey(VoxelPlant.Snapshot g){
        var list=new ArrayList<Run>();for(var part:g.parts().values()){
            if(!(part.state().getBlock() instanceof YardCascade))continue;var p=part.pos();var d=part.state().getValue(Stockyard.FACE);
            if(!part.exposed(d))continue;var high=bed(g,p.relative(d.getOpposite()),1,3);if(high==null)continue;
            int mount=p.getY()-high.getY();var low=bed(g,p.relative(d),mount+1,mount+4);if(low==null)continue;
            // A raised lip needs a real retaining wall below it. An unsupported
            // high mouth must not act as a remote pump.
            boolean supported=true;for(int i=1;i<mount;i++){var support=g.parts().get(p.below(i));if(support==null||!support.role().equals(Stockyard.WALL)){supported=false;break;}}
            if(supported)list.add(new Run(p,d,high,low,kept(mount-1)));
        }list.sort(Comparator.comparingLong(x->x.lip.asLong()));return List.copyOf(list);
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState st){
        var g=VoxelPlant.read(l,p);if(!g.formed()||g.core()==null||!(l.getBlockEntity(g.core()) instanceof Stockyard.Ledger a))return g.message();
        var shape=a.shape(g);
        for(var r:shape.spills())if(r.lip.equals(p)){
            int cap=shape.cap().getOrDefault(r.upper,0);
            if(!st.getValue(CLOSED)&&cap<=r.keep)return Stockyard.text("spill_low_bank",cap,r.keep);
            return Stockyard.text(st.getValue(CLOSED)?"spill_closed":"spill_open",r.upper.getY()-r.lower.getY(),r.keep);
        }
        return Stockyard.text("spill_alignment");
    }
    static boolean step(ServerLevel l,Stockyard.Ledger ledger,Stockyard.Shape sh,int start){
        var list=sh.spills();for(int i=0;i<list.size();i++){
            var r=list.get(Math.floorMod(start+i,list.size()));var state=l.getBlockState(r.lip);if(!(state.getBlock() instanceof YardCascade))continue;
            boolean stop=SignalLanes.held(l,r.lip);if(state.getValue(CLOSED)!=stop)l.setBlock(r.lip,state.setValue(CLOSED,stop),Block.UPDATE_CLIENTS);
            if(stop)continue;var src=Stockyard.column(l,r.upper);if(src.grain()==null||src.units()<=r.keep)continue;
            var throat=r.lip.relative(r.dir.getOpposite());var open=l.getBlockState(throat);if(!open.isAir()&&!(open.getBlock() instanceof Stockyard.Heap))continue;
            var loc=ledger.lowerSite(l,sh,r,src.grain());if(loc==null||!Stockyard.take(l,r.upper,src,src.grain()))continue;
            if(!Stockyard.add(l,loc.p(),loc.c(),src.grain())){StockyardSlump.refund(l,r.upper,src.grain());return false;}
            return true;
        }return false;
    }
}
