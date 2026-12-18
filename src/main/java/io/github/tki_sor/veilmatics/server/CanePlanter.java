package io.github.tki_sor.veilmatics.server;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// The feed shoe sits on the reel's real spindle. It neither owns an inventory
/// nor grows cane: a single cutting comes from its selected side each stroke.
public final class CanePlanter extends ReedTerrace {
    public static final EnumProperty<Direction> MOUTH=EnumProperty.create("facing",Direction.class,List.of(
            Direction.UP,Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST));
    public static final BooleanProperty WORK=BooleanProperty.create("planting");
    private static final VoxelShape BODY=Shapes.or(box(1,0,3,15,2.3,13),box(2.25,2.3,3,13.75,9.5,13));
    public CanePlanter(Properties p){super(p,"seed_shoe",false);registerDefaultState(defaultBlockState().setValue(MOUTH,Direction.UP).setValue(WORK,false));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(MOUTH,WORK);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){
        var side=c.getClickedFace();return defaultBlockState().setValue(MOUTH,side==Direction.DOWN?c.getHorizontalDirection().getOpposite():side);
    }
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(MOUTH,r.rotate(s.getValue(MOUTH)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(MOUTH,m.mirror(s.getValue(MOUTH)));}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(WORK,false),b.setValue(WORK,false));}
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(WORK,false);}
    @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(MOUTH),Component.translatable(K+"seed_in"));}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return BODY;}
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){if(s.getValue(WORK))l.setBlock(p,s.setValue(WORK,false),UPDATE_CLIENTS);}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        if(!(l.getBlockState(p.below()).getBlock() instanceof Reel))return Component.translatable(K+"seed_mount");
        var shape=VoxelPlant.read(l,p);if(!shape.formed())return shape.message();
        if(feed(l,p,s)==null)return Component.translatable(K+"seed_input");
        return Component.translatable(K+"seed_row");
    }
    private static @Nullable ResourceHandler<ItemResource> feed(ServerLevel l,BlockPos shoe,BlockState s){
        var face=s.getValue(MOUTH);var at=shoe.relative(face);if(!PowerCableBlock.activePosition(l,at))return null;
        var h=l.getCapability(Capabilities.Item.BLOCK,at,face.getOpposite());
        return h!=null?h:BeltPortTransfer.at(l,at,face.getOpposite(),false);
    }
    static boolean stroke(ServerLevel l,BlockPos reel,Direction front,List<BlockPos> row){
        var shoe=reel.above();var s=PowerCableBlock.loaded(l,shoe);
        if(s==null||!(s.getBlock() instanceof CanePlanter b)||!s.getValue(FORMED)||SignalLanes.held(l,shoe))return false;
        var next=emptyBed(l,row);if(next==null)return false;
        var h=feed(l,shoe,s);if(h==null)return false;var stem=ItemResource.of(Items.SUGAR_CANE);
        int slot=-1;for(int i=0;i<h.size();i++)if(stem.equals(h.getResource(i))&&h.getAmountAsLong(i)>0){slot=i;break;}
        if(slot<0)return false;
        Direction shaft=ReedField.inputDrive(l,reel,front);
        if(shaft==null)return false;
        try(var tx=Transaction.openRoot()){
            if(h.extract(slot,stem,1,tx)!=1)return false;
            var bed=PowerCableBlock.loaded(l,next);
            if(bed==null||!(bed.getBlock() instanceof Bed)||bed.getValue(GROWTH)!=0||!ReedField.drive(l,reel,shaft,true))return false;
            if(!l.setBlock(next,bed.setValue(GROWTH,1),UPDATE_CLIENTS))return false;
            tx.commit();
        }
        if(l.getBlockState(shoe)==s)l.setBlock(shoe,s.setValue(WORK,true),UPDATE_CLIENTS);
        l.scheduleTick(shoe,b,10);return true;
    }
    private static @Nullable BlockPos emptyBed(ServerLevel l,List<BlockPos> row){
        for(var p:row){var bed=PowerCableBlock.loaded(l,p);if(bed==null||!(bed.getBlock() instanceof Bed)||bed.getValue(GROWTH)!=0)continue;
            var air=PowerCableBlock.loaded(l,p.above());if(air!=null&&air.isAir())return p;}
        return null;
    }
}
