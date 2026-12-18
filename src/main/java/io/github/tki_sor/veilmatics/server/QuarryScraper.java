package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.server.WireQuarry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// The drag bucket docks against a real end sheave. Its dedicated discharge
/// keeps stripping soil out of the separate rock crusher or masonry line.
public final class QuarryScraper extends VoxelPlantBlock{
    static final String ROLE="scraper_dock";
    public QuarryScraper(Properties p){super(p,WireQuarry.FAMILY,ROLE,false);registerDefaultState(defaultBlockState().setValue(FACE,NORTH));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACE);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getHorizontalDirection().getOpposite());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
    private static final Map<Direction,VoxelShape> SHAPE=Shapes.rotateHorizontal(Shapes.or(
        box(1,0,1,3.9,8.5,15),box(12.1,0,1,15,8.5,15),box(3.9,0,5.5,12.1,2,15),box(3.7,4.85,9.4,12.3,8.75,12.8)));
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return SHAPE.get(s.getValue(FACE));}
    @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACE),text("soil_out"));}
    private static boolean serves(VoxelPlant.Part p,Span line){
        if(!p.role().equals(ROLE))return false;var d=p.state().getValue(FACE);var end=p.pos().relative(d.getOpposite());
        return (end.equals(line.owner())||end.equals(line.homeEnd()))&&!p.exposed(d.getOpposite())&&p.exposed(d);
    }
    static boolean serves(VoxelPlant.Snapshot g,BlockPos dock,Span s){var port=g.parts().get(dock);return port!=null&&serves(port,s);}
    static VoxelPlant.@Nullable Part dock(VoxelPlant.Snapshot g,Span s){
        VoxelPlant.Part best=null;for(var at:List.of(s.owner(),s.homeEnd()))for(var d:Direction.Plane.HORIZONTAL){
            var q=g.parts().get(at.relative(d));if(q!=null&&serves(q,s)&&(best==null||q.pos().compareTo(best.pos())<0))best=q;
        }return best;
    }
    static boolean open(ServerLevel l,QuarryLedger.Cut c,Span s){
        if(!s.homeEnd().equals(c.far())||c.dock().isEmpty())return false;
        for(int y=c.at().getY()+1;y<=s.start().getY()+1;y++){
            var q=new BlockPos(c.at().getX(),y,c.at().getZ());var state=PowerCableBlock.loaded(l,q);
            if(state==null||!state.isAir()||!state.getFluidState().isEmpty())return false;
        }return true;
    }
    static List<QuarryLedger.Cut> survey(ServerLevel l,Span row,BlockPos dock,int maxDepth,@Nullable ServerPlayer u){
        var list=new ArrayList<QuarryLedger.Cut>();int reach=Math.min(row.depth(),maxDepth);if(reach<=0)return List.of();
        for(int x=1;x<=row.reach();x++){
            for(int d=-1;d<=reach;d++){var q=row.stone(x,d);var state=PowerCableBlock.loaded(l,q);
                if(state==null||!l.isInWorldBounds(q)||!l.getWorldBorder().isWithinBounds(q)||state.hasBlockEntity()||!state.getFluidState().isEmpty()||u!=null&&!QuarryLedger.permitted(l,u,q))break;
                if(state.isAir())continue;if(d<1)break;
                var soil=QuarryLedger.Stone.soilOf(state);if(soil==null)break;
                list.add(new QuarryLedger.Cut(row.owner(),row.homeEnd(),q,soil,false,Optional.of(dock)));
            }
        }
        list.sort(Comparator.comparingInt((QuarryLedger.Cut c)->-c.at().getY()).thenComparing(QuarryLedger.Cut::at));return list;
    }
    static Component request(ServerLevel l,BlockPos p,ServerPlayer u,boolean start){
        var g=VoxelPlant.read(l,p);if(!g.formed()||g.core()==null||!(l.getBlockEntity(g.core()) instanceof QuarryLedger b))return text("soil_fit");
        if(!QuarryLedger.permitted(l,u,g.core())||!QuarryLedger.permitted(l,u,p))return text("protected");
        var cuts=new ArrayList<QuarryLedger.Cut>();var used=new HashSet<BlockPos>();int rows=0,joules=0;
        for(var span:WireQuarry.spans(g))if(serves(g,p,span)){rows++;
            for(var c:survey(l,span,p,span.depth(),u))if(used.add(c.at())){cuts.add(c);joules+=c.stone().joules+100*(span.start().getY()-c.at().getY()-1);}}
        if(rows==0)return text("soil_fit");if(cuts.size()>512)return text("limit",512);
        if(!start)return text("soil_quote",rows,cuts.size(),joules);
        return b.strip(l,p,cuts);
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){var g=VoxelPlant.read(l,p);
        return g.formed()&&g.core()!=null&&l.getBlockEntity(g.core()) instanceof QuarryLedger b?b.status(l):text("soil_fit");}
    @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player u,BlockHitResult hit){
        if(!MachineHints.handsEmpty(u))return InteractionResult.PASS;
        if(w instanceof ServerLevel l&&u instanceof ServerPlayer player&&MachinePorts.permitted(player,l,p))player.sendOverlayMessage(request(l,p,player,u.isSecondaryUseActive()));
        return InteractionResult.SUCCESS;
    }
}
