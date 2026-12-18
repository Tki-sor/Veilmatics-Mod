package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// Installed mechanical elbows choose their own actual faces. Physical mounting
/// to another component is independent from opening a wet path into it.
public final class EtchManifoldBlock extends EtchingPart {
    static final String ROLE="rinse_manifold";
    public static final IntegerProperty CHANNELS=IntegerProperty.create("channels",0,63);
    private static final VoxelShape[] SHAPES=shapes();

    public EtchManifoldBlock(Properties properties){
        super(properties,ROLE,false);
        registerDefaultState(defaultBlockState().setValue(CHANNELS,bit(Direction.WEST)|bit(Direction.EAST)));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
        super.createBlockStateDefinition(b); b.add(CHANNELS);
    }

    private static int bit(Direction side) { return 1<<side.get3DDataValue(); }

    public static boolean open(BlockState state,Direction side) {
        return state.getBlock() instanceof EtchManifoldBlock && (state.getValue(CHANNELS)&bit(side))!=0;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext c){
        var f=c.getClickedFace();return defaultBlockState().setValue(CHANNELS,bit(f)|bit(f.getOpposite()));
    }

    private static int turn(BlockState s,java.util.function.UnaryOperator<Direction> transform) {
        int out=0;for(var side:Direction.values())if(open(s,side))out|=bit(transform.apply(side));return out;
    }

    @Override protected BlockState rotate(BlockState state,Rotation r){
        return super.rotate(state,r).setValue(CHANNELS,turn(state,r::rotate));
    }

    @Override protected BlockState mirror(BlockState state,Mirror r){
        return super.mirror(state,r).setValue(CHANNELS,turn(state,r::mirror));
    }

    @Override public BlockState formSurface(BlockState s,BlockPos at,java.util.function.Function<BlockPos,@Nullable BlockState> neighbor){
        if(!s.getValue(FORMED))return s;
        int wet=0;for(var side:Direction.values()){
            if(!joined(s,side)||!open(s,side))continue;
            var peer=neighbor.apply(at.relative(side));
            if(peer!=null&&mayJoin(peer,side))wet|=bit(side);
        }
        return VoxelPlantBlock.shell(s,true,wet);
    }

    static boolean mayJoin(BlockState peer,Direction out){
        if(peer.getBlock() instanceof EtchManifoldBlock)return open(peer,out.getOpposite());
        if(peer.getBlock() instanceof Bath)return true;
        return peer.getBlock() instanceof Port port && (port.role().equals(WATER)||peer.getBlock() instanceof Settler)
                && peer.getValue(Port.FACING)==out;
    }

    @Override protected InteractionResult useWithoutItem(BlockState s,Level world,BlockPos p,Player player,BlockHitResult hit){
        if(!MachineHints.handsEmpty(player))return InteractionResult.PASS;
        if(!(world instanceof ServerLevel l)||!(player instanceof net.minecraft.server.level.ServerPlayer actor))
            return InteractionResult.SUCCESS;
        if(!MachinePorts.permitted(actor,l,p)||!PortReadout.allowedSight(actor,p))return InteractionResult.FAIL;
        if(player.isSecondaryUseActive()){
            var side=hit.getDirection();int next=s.getValue(CHANNELS)^bit(side);
            l.setBlock(p,s.setValue(CHANNELS,next),Block.UPDATE_ALL);
            actor.sendOverlayMessage(Component.translatable(STATUS+((next&bit(side))!=0?"header_face_open":"header_face_shut")));
        }else actor.sendOverlayMessage(readStatus(l,p,s));
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var plant=VoxelPlant.read(l,p);var routes=EtchManifoldRoutes.read(plant);var run=routes.ducts().get(p);
        if(run==null)return Component.translatable(STATUS+"header_unbound");
        int useful=routes.usableTaps(run);
        if(useful==0&&!run.taps().isEmpty()&&(run.kind()==EtchManifoldRoutes.Kind.SUPPLY||run.kind()==EtchManifoldRoutes.Kind.DRAIN))
            return Component.translatable(STATUS+"header_above_head");
        return Component.translatable(STATUS+"header_"+run.kind().name().toLowerCase(java.util.Locale.ROOT),useful);
    }

    @Override protected VoxelShape getShape(BlockState s,BlockGetter level,BlockPos p,CollisionContext c){
        return SHAPES[s.getValue(CHANNELS)];
    }

    private static VoxelShape[] shapes(){
        var out=new VoxelShape[64];var collar=box(4.4,4.4,4.4,11.6,11.6,11.6);
        var arms=Shapes.rotateAll(Shapes.or(box(5.65,5.65,0,10.35,10.35,5.25),box(4.8,4.8,.68,11.2,11.2,2.0)));
        for(int bits=0;bits<64;bits++){
            var hull=collar;for(var f:Direction.values())if((bits&bit(f))!=0)hull=Shapes.or(hull,arms.get(f));
            out[bits]=hull.optimize();
        }return out;
    }
}
