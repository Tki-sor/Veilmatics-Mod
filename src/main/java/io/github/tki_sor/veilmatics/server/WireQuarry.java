package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// An open stone-cutting frame, not a quarry that mines its entire bounding box.
/// Opposed wheels define an actual line in space; paired slide rails give depth.
public final class WireQuarry extends VoxelPlantBlock implements EntityBlock,PowerInlet {
    public static final String FAMILY="stonewire",DRIVE="saw",WHEEL="sheave",SLIDE="slide",RUNWAY="cross_slide";
    public static final EnumProperty<Direction> FACE=BlockStateProperties.HORIZONTAL_FACING;
    public static final int MAX_SPAN=12,MAX_DROP=8,MAX_TRAVEL=8;
    private static final Direction[] ALONG={Direction.SOUTH,Direction.EAST};
    static Component text(String k,Object... a){return Component.translatable("status.veilmatics.stonewire."+k,a);}
    public WireQuarry(Properties p){super(p,FAMILY,DRIVE,true);registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));}
    @Override public QuarryLedger newBlockEntity(BlockPos p,BlockState s){return new QuarryLedger(p,s);}
    @Override public boolean acceptsPower(BlockState s,Direction d){return d==null||!joined(s,d)&&d!=s.getValue(FACE);}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACE);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getHorizontalDirection().getOpposite());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
    @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACE),text("out"));}
    static boolean part(VoxelPlant.Snapshot s,BlockPos p,String role){var x=s.parts().get(p);return x!=null&&x.role().equals(role);}
    public record Span(BlockPos owner,Direction along,int reach,int depth,int offset){
        Direction travelAxis(){return along.getAxis()==Direction.Axis.X?Direction.SOUTH:Direction.EAST;}
        BlockPos start(){return owner.relative(travelAxis(),offset);}
        BlockPos homeEnd(){return owner.relative(along,reach+1);}
        BlockPos end(){return start().relative(along,reach+1);}
        BlockPos stone(int across,int down){return start().relative(along,across).below(down);}
        int offsetOf(BlockPos p){return (p.getX()-owner.getX())*travelAxis().getStepX()+(p.getZ()-owner.getZ())*travelAxis().getStepZ();}
    }
    private static Span track(VoxelPlant.Snapshot s,BlockPos home,Direction d,int width,int offset){
        Direction run=d.getAxis()==Direction.Axis.X?Direction.SOUTH:Direction.EAST;
        var a=home.relative(run,offset);var b=a.relative(d,width+1);
        if(offset!=0){
            for(var at:List.of(a,b)){var p=s.parts().get(at);
                if(p==null||!p.role().equals(RUNWAY)||p.state().getValue(CrossSlide.AXIS)!=run.getAxis())return null;}
            for(int x=1;x<=width;x++)if(s.parts().containsKey(a.relative(d,x)))return null;
        }
        int depth=1;while(depth<MAX_DROP&&part(s,a.below(depth),SLIDE)&&part(s,b.below(depth),SLIDE))depth++;
        return new Span(home,d,width,depth,offset);
    }
    static List<Span> spans(VoxelPlant.Snapshot s){
        var values=new ArrayList<Span>();
        for(var p:s.parts().values()){
            if(!p.role().equals(WHEEL))continue;var d=p.state().getValue(FACE);
            if(d!=ALONG[0]&&d!=ALONG[1]||!p.exposed(d))continue;
            for(int i=1;i<=MAX_SPAN+1;i++){
                var end=p.pos().relative(d,i);var far=s.parts().get(end);if(far==null)continue;
                if(i>=2&&far.role().equals(WHEEL)&&far.state().getValue(FACE)==d.getOpposite()&&far.exposed(d.getOpposite())){
                    values.add(track(s,p.pos(),d,i-1,0));
                    for(int sign:new int[]{-1,1})for(int j=1;j<=MAX_TRAVEL;j++){
                        var line=track(s,p.pos(),d,i-1,sign*j);if(line==null)break;values.add(line);
                    }
                }break;
            }
        }
        // Do not let two home carriages claim a shared track. A marked
        // line must always be identifiable by its real pair of pulleys.
        var count=new HashMap<BlockPos,Integer>();for(var v:values)count.merge(v.start(),1,Integer::sum);
        values.removeIf(v->v.offset()!=0&&count.get(v.start())>1);
        values.sort(Comparator.comparing(Span::owner).thenComparingInt(Span::offset));return List.copyOf(values);
    }
    public static final class CrossSlide extends VoxelPlantBlock{
        public static final EnumProperty<Direction.Axis> AXIS=BlockStateProperties.HORIZONTAL_AXIS;
        private static final VoxelShape Z=Shapes.or(box(2.9,1,0,5.1,5.2,16),box(10.9,1,0,13.1,5.2,16),box(1.3,0,2,14.7,2.7,5),box(1.3,0,11,14.7,2.7,14));
        private static final VoxelShape X=Shapes.rotateHorizontal(Z).get(Direction.EAST);
        @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player u,BlockHitResult h){return interact(w,p,u,p);}
        public CrossSlide(Properties p){super(p,FAMILY,RUNWAY,false);registerDefaultState(defaultBlockState().setValue(AXIS,Direction.Axis.Z));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(AXIS);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){var d=c.getClickedFace();return defaultBlockState().setValue(AXIS,d.getAxis().isHorizontal()?d.getAxis():c.getHorizontalDirection().getAxis());}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a,b)||a.getValue(AXIS)!=b.getValue(AXIS);}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(AXIS,r.rotate(Direction.fromAxisAndDirection(s.getValue(AXIS),Direction.AxisDirection.POSITIVE)).getAxis());}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return s.getValue(AXIS)==Direction.Axis.X?X:Z;}
    }
    @Override protected boolean accepts(VoxelPlant.Snapshot s){return !spans(s).isEmpty();}
    @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return text("shape");}
    @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){
        if(l.getBlockEntity(p) instanceof QuarryLedger b){b.reshape(l,s);l.scheduleTick(p,this,1);}
    }
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){
        if(l.getBlockEntity(p) instanceof QuarryLedger b){int next=b.drive(l);if(next>0&&!b.isRemoved())l.scheduleTick(p,this,next);}
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){return l.getBlockEntity(p) instanceof QuarryLedger b?b.status(l):text("shape");}
    @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player u,BlockHitResult h){return interact(w,p,u,null);}
    static InteractionResult interact(Level w,BlockPos p,Player u,@Nullable BlockPos select){
        if(!MachineHints.handsEmpty(u))return InteractionResult.PASS;
        if(w instanceof ServerLevel l&&u instanceof ServerPlayer player&&MachinePorts.permitted(player,l,p)){
            var g=VoxelPlant.read(l,p);if(g.core()==null||!(l.getBlockEntity(g.core()) instanceof QuarryLedger b)){player.sendOverlayMessage(text("shape"));return InteractionResult.SUCCESS;}
            player.sendOverlayMessage(u.isSecondaryUseActive()?b.toggle(l,player,select):b.status(l));
        }return InteractionResult.SUCCESS;
    }
    public static final class Sheave extends VoxelPlantBlock implements EntityBlock{
        public Sheave(Properties p){super(p,FAMILY,WHEEL,false);registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));}
        @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s){return new QuarrySheave(p,s);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACE);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getHorizontalDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
        @Override protected boolean observesPlant(){return true;}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){
            if(!s.formed()&&l.getBlockEntity(p) instanceof QuarrySheave b)b.show(0,0,0);
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player u,BlockHitResult h){return interact(w,p,u,p);}
    }
    public static final class Slide extends VoxelPlantBlock{
        public Slide(Properties p){super(p,FAMILY,SLIDE,false);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return box(4.4,0,4.4,11.6,16,11.6);}
    }
}
