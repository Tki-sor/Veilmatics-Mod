package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;
/// A real axial infeed. A disconnected length is just a storage stand, never a
/// remote consumable warehouse. Empty cradles have no ticker.
public class BarFeedCradle extends VoxelPlantBlock implements EntityBlock{
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty STOCK=IntegerProperty.create("stock",0,3);
    private static final String K="status.veilmatics.bar_feed.";
    private static final VoxelShape Z=Shapes.or(box(0,0,0,16,2,16),box(1,2,1,4,12,15),box(12,2,1,15,12,15),box(4,3,2,12,8,5),box(4,3,11,12,8,14));
    private static final VoxelShape X=Shapes.or(box(0,0,0,16,2,16),box(1,2,1,15,12,4),box(1,2,12,15,12,15),box(2,3,4,5,8,12),box(11,3,4,14,8,12));
    public BarFeedCradle(Properties p){this(p,"bar_feed_cradle");}
    protected BarFeedCradle(Properties p,String role){super(p,"precision",role,false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(STOCK,0));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING,STOCK);}
    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext c){var s=super.getStateForPlacement(c);return s==null?null:s.setValue(FACING,c.getHorizontalDirection());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(STOCK,0),b.setValue(STOCK,0));}
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(STOCK,0);}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return s.getValue(FACING).getAxis()==Direction.Axis.X?X:Z;}
    @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s){return new BarFeedTray(p,s);}
    @Override protected boolean hasAnalogOutputSignal(BlockState s){return true;}
    @Override protected int getAnalogOutputSignal(BlockState s,Level level,BlockPos pos,Direction face){return s.getValue(STOCK)==0?0:15;}
    static int shape(ItemStack stock){return stock.is(SHAFT_ITEM.get())?1:stock.is(BENDING_ROLL_ITEM.get())?2:stock.is(ROLLED_STEEL_SLEEVE.get())?3:0;}
    static List<BlockPos> line(VoxelPlant.Snapshot v,BlockPos head,Direction front){
        var prev=v.parts().get(head);var list=new ArrayList<BlockPos>();var back=front.getOpposite();
        for(int n=1;prev!=null&&n<=CenterLathe.MAX;n++){var p=head.relative(back,n);var part=v.parts().get(p);
            if(part==null||prev.exposed(back)||part.exposed(front)||!part.state().is(BAR_FEED_CRADLE.get())||part.state().getValue(FACING)!=front)break;
            list.add(p);prev=part;
        }return List.copyOf(list);
    }
    static int natural(ServerLevel level,CenterLathe.Run fit){
        if(fit.feed().isEmpty()||!(TransportBlockEntity.present(level,fit.feed().getFirst()) instanceof BarFeedTray b))return -1;
        var s=b.getItem(0);
        if(s.is(SHAFT_ITEM.get()))return fit.feed().size()>=3&&fit.fits(CenterLathe.HEAVY)?CenterLathe.HEAVY:fit.fits(CenterLathe.LIGHT)?CenterLathe.LIGHT:-1;
        if(s.is(BENDING_ROLL_ITEM.get())){int job=CenterLathe.profile(fit.marks());return job>=0&&fit.fits(job)?job:-1;}
        return s.is(ROLLED_STEEL_SLEEVE.get())&&fit.fits(CenterLathe.CYLINDER)?CenterLathe.CYLINDER:-1;
    }
    static boolean reserve(ElectricWorkshopBlock.Batch batch,CenterLathe.Run fit,Item item,int n){
        if(n<=0||fit.feed().size()<n)return false;
        var probe=new ElectricWorkshopBlock.Batch(batch.level(),new ArrayList<>(batch.changes()));
        for(int i=0;i<n;i++){var p=fit.feed().get(i);if(!(TransportBlockEntity.present(probe.level(),p) instanceof BarFeedTray tray)||!probe.sharedReserve(tray,p,item,-1))return false;}
        batch.changes().clear();batch.changes().addAll(probe.changes());return true;
    }
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource random){super.tick(s,l,p,random);if(TransportBlockEntity.present(l,p) instanceof BarFeedTray tray)tray.advance(l);}
    @Override protected void neighborChanged(BlockState st,Level w,BlockPos p,Block b,net.minecraft.world.level.redstone.@Nullable Orientation source,boolean moved){
        super.neighborChanged(st,w,p,b,source,moved);
        if(w instanceof ServerLevel l && !(this instanceof BarDropSlide)){
            var chute=p.below();var behind=p.relative(st.getValue(FACING).getOpposite());
            if(l.isLoaded(chute)&&l.getBlockState(chute).is(BAR_FEED_SLIDE.get()))l.scheduleTick(chute,BAR_FEED_SLIDE.get(),3);
            if(l.isLoaded(behind)&&l.getBlockState(behind).is(BAR_FEED_SLIDE.get()))l.scheduleTick(behind,BAR_FEED_SLIDE.get(),3);
        }
    }
    @Override protected boolean observesPlant(){return true;}
    @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot v){if(v.formed()&&TransportBlockEntity.present(l,p) instanceof BarFeedTray t&&!t.isEmpty())l.scheduleTick(p,this,4);}
    @Override protected InteractionResult useItemOn(ItemStack held,BlockState s,Level w,BlockPos p,Player u,InteractionHand hand,BlockHitResult h){
        if(held.isEmpty())return InteractionResult.TRY_WITH_EMPTY_HAND;if(shape(held)==0)return InteractionResult.PASS;
        if(w instanceof ServerLevel l&&u instanceof ServerPlayer actor&&MachinePorts.permitted(actor,l,p)&&TransportBlockEntity.present(l,p) instanceof BarFeedTray tray){
            if(!tray.canPlaceItem(0,held))return InteractionResult.FAIL;tray.setItem(0,held.split(1));actor.sendOverlayMessage(readStatus(l,p,s));}return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player u,BlockHitResult h){
        if(u.isShiftKeyDown()&&MachineHints.handsEmpty(u)&&w instanceof ServerLevel l&&u instanceof ServerPlayer actor&&MachinePorts.permitted(actor,l,p)&&TransportBlockEntity.present(l,p) instanceof BarFeedTray tray&&!tray.isEmpty()){
            var stack=tray.removeItem(0,1);if(!actor.getInventory().add(stack))Containers.dropItemStack(l,p.getX()+.5,p.getY()+.5,p.getZ()+.5,stack);return InteractionResult.SUCCESS;}
        return super.useWithoutItem(s,w,p,u,h);
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState st){return TransportBlockEntity.present(l,p) instanceof BarFeedTray t&&!t.isEmpty()?Component.translatable(K+"loaded",t.getItem(0).getHoverName()):Component.translatable(K+"empty");}
}
