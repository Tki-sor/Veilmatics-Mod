package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// Occupied courses form a gravity flume; the player's shelf, bend, pier and
/// actual weir determine its support and flow, rather than a rectangular recipe.
public final class AqueductBlock extends Block implements EntityBlock, PowerProbeItem.LocalReadout {
    static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty WATER=IntegerProperty.create("water",0,4);
    static final BooleanProperty DROP=BooleanProperty.create("fall"),SPILL=BooleanProperty.create("spill");
    private static final java.util.WeakHashMap<ServerLevel,Long> REVISIONS=new java.util.WeakHashMap<>();
    static long revision(ServerLevel l){return REVISIONS.getOrDefault(l,0L);}
    static void disturb(Level w){if(w instanceof ServerLevel l)REVISIONS.put(l,revision(l)+1);}
    static final int CAP=1000,STEP=4,SPAN=3;
    static final VoxelShape[] SURFACES=new VoxelShape[16];
    static {for(int m=0;m<16;m++){
        var f=Block.box(0,1,0,16,4,16);
        if((m&1)==0)f=Shapes.or(f,Block.box(0,4,0,16,13,2));
        if((m&2)==0)f=Shapes.or(f,Block.box(14,4,0,16,13,16));
        if((m&4)==0)f=Shapes.or(f,Block.box(0,4,14,16,13,16));
        if((m&8)==0)f=Shapes.or(f,Block.box(0,4,0,2,13,16));SURFACES[m]=f;
    }}
    public AqueductBlock(Properties p){super(p);var s=defaultBlockState().setValue(FACING,Direction.NORTH);
        registerDefaultState(plan(s));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(FACING,WATER,DROP,SPILL,PipeBlock.NORTH,PipeBlock.EAST,PipeBlock.SOUTH,PipeBlock.WEST);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return topology(c.getLevel(),c.getClickedPos(),defaultBlockState().setValue(FACING,c.getHorizontalDirection()));}
    @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s){return new AqueductCell(p,s);}
    static BlockState plan(BlockState s){s=s.setValue(WATER,0).setValue(DROP,false).setValue(SPILL,false);for(var d:Direction.Plane.HORIZONTAL)s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),false);return s;}
    @Override protected BlockState rotate(BlockState s,Rotation r){var n=s.setValue(FACING,r.rotate(s.getValue(FACING)));for(var d:Direction.Plane.HORIZONTAL)n=n.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(r.rotate(d)),s.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d)));return n;}
    @Override protected BlockState mirror(BlockState s,Mirror m){var n=s.setValue(FACING,m.mirror(s.getValue(FACING)));for(var d:Direction.Plane.HORIZONTAL)n=n.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(m.mirror(d)),s.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d)));return n;}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){
        return SURFACES[(s.getValue(PipeBlock.NORTH)?1:0)|(s.getValue(PipeBlock.EAST)?2:0)|(s.getValue(PipeBlock.SOUTH)?4:0)|(s.getValue(PipeBlock.WEST)?8:0)];}
    static @Nullable BlockState state(Level w,BlockPos p){return PowerCableBlock.loaded(w,p);}
    static boolean trough(@Nullable BlockState s){return s!=null&&s.getBlock() instanceof AqueductBlock;}
    static boolean empty(@Nullable BlockState s){return s!=null&&s.isAir();}
    static @Nullable Direction branch(Level w,BlockPos p,Direction main){
        var u=state(w,p.above());if(u==null||!(u.getBlock() instanceof Divider))return null;var d=u.getValue(FACING);return d.getAxis()==main.getAxis()?null:d;}
    static boolean points(Level w,BlockPos p,BlockState s,Direction d){return trough(s)&&(s.getValue(FACING)==d||branch(w,p,s.getValue(FACING))==d);}
    static BlockState topology(Level w,BlockPos p,BlockState s){
        if(!trough(s))return s;var main=s.getValue(FACING);var branch=branch(w,p,main);boolean fall=false;
        for(var d:Direction.Plane.HORIZONTAL){
            var q=p.relative(d);var near=state(w,q);var above=state(w,q.above());
            boolean port=near!=null&&!trough(near)&&FluidPipeBlock.inlet(w,q,near,d.getOpposite());
            boolean toward=trough(near)&&points(w,q,near,d.getOpposite())||trough(above)&&points(w,q.above(),above,d.getOpposite())&&empty(state(w,p.above()));
            s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),d==main||d==branch||toward||port);
            if(d==main&&empty(near)&&trough(state(w,q.below())))fall=true;
        }return s.setValue(DROP,fall);
    }
    static boolean footing(Level w,BlockPos p){
        for(int i=0;i<=16;i++){p=p.below();var s=state(w,p);if(s==null)return false;if(s.getBlock() instanceof Pier)continue;return !trough(s)&&!(s.getBlock() instanceof Divider)&&s.isFaceSturdy(w,p,Direction.UP);}
        return false;}
    record Step(BlockPos p,int n){}
    static boolean supported(Level w,BlockPos p){
        if(footing(w,p))return true;var seen=new HashSet<BlockPos>();var todo=new ArrayDeque<Step>();todo.add(new Step(p,0));seen.add(p);
        while(!todo.isEmpty()){var a=todo.remove();if(a.n==SPAN)continue;var old=state(w,a.p);if(!trough(old))continue;
            for(var d:Direction.Plane.HORIZONTAL){var k=a.p.relative(d);var s=state(w,k);
                if(!trough(s)||!points(w,a.p,old,d)&&!points(w,k,s,d.getOpposite())||!seen.add(k))continue;if(footing(w,k))return true;todo.add(new Step(k,a.n+1));}}
        return false;
    }
    static void wake(Level w,BlockPos p,int delay){if(w instanceof ServerLevel l&&trough(state(w,p)))l.scheduleTick(p,ContentRegistry.AQUEDUCT.get(),delay);}
    static void around(Level w,BlockPos p){disturb(w);wake(w,p,1);for(var d:Direction.Plane.HORIZONTAL){var q=p.relative(d);wake(w,q,1);wake(w,q.above(),1);wake(w,q.below(),1);}wake(w,p.below(),1);wake(w,p.above(),1);}
    @Override protected void onPlace(BlockState s,Level w,BlockPos p,BlockState o,boolean moved){if(!o.is(this))around(w,p);}
    @Override protected void affectNeighborsAfterRemoval(BlockState s,ServerLevel w,BlockPos p,boolean moved){around(w,p);}
    @Override protected void neighborChanged(BlockState s,Level w,BlockPos p,Block b,@Nullable Orientation o,boolean m){disturb(w);wake(w,p,1);}
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){if(l.getBlockEntity(p) instanceof AqueductCell c)c.flow(l);}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        if(!supported(l,p))return Component.translatable("status.veilmatics.aqueduct.span",SPAN);
        if(!(l.getBlockEntity(p) instanceof AqueductCell c))return Component.empty();return Component.translatable("status.veilmatics.aqueduct.water",c.stored(),CAP);}
    public static final class Divider extends Block{
        public Divider(Properties p){super(p);registerDefaultState(defaultBlockState().setValue(FACING,Direction.EAST));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){b.add(FACING);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return s.setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return s.setValue(FACING,m.mirror(s.getValue(FACING)));}
        @Override protected void onPlace(BlockState s,Level w,BlockPos p,BlockState o,boolean moved){if(!o.is(this))around(w,p.below());}
        @Override protected void affectNeighborsAfterRemoval(BlockState s,ServerLevel w,BlockPos p,boolean moved){around(w,p.below());}
        @Override protected void neighborChanged(BlockState s,Level w,BlockPos p,Block b,@Nullable Orientation o,boolean m){wake(w,p.below(),1);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return s.getValue(FACING).getAxis()==Direction.Axis.X?Block.box(2,0,6,14,7,10):Block.box(6,0,2,10,7,14);}
    }
    public static final class Pier extends Block{
        public Pier(Properties p){super(p);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return Shapes.or(Block.box(4,0,4,12,15,12),Block.box(1,13,1,15,16,15));}
        static void tower(Level w,BlockPos p){for(int i=0;i<17;i++){p=p.above();var s=state(w,p);if(s==null)return;if(s.getBlock() instanceof Pier)continue;
            if(trough(s)){around(w,p);for(var d:Direction.Plane.HORIZONTAL)for(int n=2;n<=SPAN;n++)wake(w,p.relative(d,n),2);}return;}}
        @Override protected void onPlace(BlockState s,Level w,BlockPos p,BlockState o,boolean m){if(!o.is(this))tower(w,p);}
        @Override protected void affectNeighborsAfterRemoval(BlockState s,ServerLevel w,BlockPos p,boolean m){tower(w,p);}
        @Override protected void neighborChanged(BlockState s,Level w,BlockPos p,Block b,@Nullable Orientation o,boolean m){tower(w,p);}
    }
}
