package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;
/// A physical change of grade between two collinear stock racks. The workpiece
/// lives on the slide during its descent; there is no remote inventory lookup.
public final class BarDropSlide extends BarFeedCradle {
    public static final BooleanProperty DEPLOYED=BooleanProperty.create("deployed");
    public BarDropSlide(Properties p){super(p,"bar_drop");registerDefaultState(defaultBlockState().setValue(DEPLOYED,false));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(DEPLOYED);}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(DEPLOYED,false),b.setValue(DEPLOYED,false));}
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(DEPLOYED,false);}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return box(1,0,1,15,14,15);}
    static boolean fit(ServerLevel l,BlockPos p,BlockState st,VoxelPlant.Snapshot v){
        if(!v.formed())return false;Direction d=st.getValue(FACING);var a=v.parts().get(p);var up=v.parts().get(p.above());var out=v.parts().get(p.relative(d));var empty=p.relative(d).above();
        if(a==null||up==null||out==null||a.exposed(Direction.UP)||a.exposed(d)||up.exposed(Direction.DOWN)||out.exposed(d.getOpposite()))return false;
        if(!up.state().is(BAR_FEED_CRADLE.get())||!out.state().is(BAR_FEED_CRADLE.get())||up.state().getValue(FACING)!=d||out.state().getValue(FACING)!=d||!l.isLoaded(empty))return false;
        // Do not swing a heavy billet through a roof beam, crate or other working rack.
        var s=l.getBlockState(empty);return l.getFluidState(empty).isEmpty()&&s.getCollisionShape(l,empty).isEmpty();
    }
    static boolean sync(ServerLevel l,BlockPos p,VoxelPlant.Snapshot v){
        if(!l.isLoaded(p))return false;var st=l.getBlockState(p);if(!st.is(BAR_FEED_SLIDE.get()))return false;
        boolean open=fit(l,p,st,v);if(st.getValue(DEPLOYED)!=open)l.setBlock(p,st.setValue(DEPLOYED,open),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);return open;
    }
    @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot v){
        sync(l,p,v);if(!v.formed())return;BarFeedTray.wake(l,p,3);BarFeedTray.wake(l,p.above(),3);
    }
    @Override protected void neighborChanged(BlockState st,Level w,BlockPos p,Block b,@Nullable Orientation source,boolean moved){
        super.neighborChanged(st,w,p,b,source,moved);if(w instanceof ServerLevel l)l.scheduleTick(p,this,3);
    }
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){
        // A changed obstruction may be diagonal to this block. Both real adjacent
        // racks signal this local tick; no background sweep is necessary.
        var v=VoxelPlant.read(l,p);if(sync(l,p,v))BarFeedTray.wake(l,p.above(),3);super.tick(s,l,p,r);
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        if(TransportBlockEntity.present(l,p) instanceof BarFeedTray b&&!b.isEmpty())return Component.translatable("status.veilmatics.bar_slide.held",b.getItem(0).getHoverName());
        return Component.translatable(s.getValue(DEPLOYED)?"status.veilmatics.bar_slide.open":"status.veilmatics.bar_slide.folded");
    }
}
