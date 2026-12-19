package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.simulation.BucketCircuit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/// One circulating inventory at the boot survives replacement of the head or guides.
public final class BucketPlant {
    static @Nullable BucketFlight boot(ServerLevel l,BlockPos p){
        for(int d=0;d<=BucketCircuit.MAX_HEIGHT;d++){
            var q=p.below(d);var st=PowerCableBlock.loaded(l,q);
            if(st==null)return null;
            if(st.is(BUCKET_BOOT.get()))return l.getBlockEntity(q) instanceof BucketFlight f?f:null;
            if(d!=0&&!st.is(BUCKET_CHAIN_SECTION.get()))break;
        }return null;
    }
    private static boolean swivel(BlockState s,Level world,BlockPos pos,Player player){
        if(!player.isSecondaryUseActive()||!player.getMainHandItem().isEmpty()||!player.getOffhandItem().isEmpty())return false;
        if(world instanceof ServerLevel l&&player.mayBuild()&&!player.isSpectator()&&player.isWithinBlockInteractionRange(pos,0)
                &&l.mayInteract(player,pos)&&l.getBlockState(pos)==s){
            var face=s.getValue(PalletFrameBlock.FACE).getClockWise();
            if(l.setBlockAndUpdate(pos,s.setValue(PalletFrameBlock.FACE,face))){
                var flight=boot(l,pos);if(flight!=null)flight.invalidate(l);
                l.playSound(null,pos,net.minecraft.sounds.SoundEvents.LEVER_CLICK,net.minecraft.sounds.SoundSource.BLOCKS,.35f,1.05f);
                player.sendOverlayMessage(Component.translatable(s.is(BUCKET_BOOT.get())?"status.veilmatics.bucket_elevator.in_face":"status.veilmatics.bucket_elevator.out_face",
                    Component.translatable("status.veilmatics.voxel_probe.direction."+face.getSerializedName())));
            }
        }
        return true;
    }
    public static final class Boot extends PalletFrameBlock implements PowerProbeItem.LocalReadout {
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
            var check=survey(l,p);
            return !check.complete()?check.hint():l.getBlockEntity(p) instanceof BucketFlight f?f.status():check.hint();
        }
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return BucketShapes.BOOTS.get(s.getValue(FACE));}
        public Boot(Properties p){super(p);}
        @Override public BucketFlight newBlockEntity(BlockPos p,BlockState s){return new BucketFlight(p,s);}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){
            if(l.getBlockEntity(p) instanceof BucketFlight f)f.step(l);
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player who,BlockHitResult hit){
            if(!swivel(s,l,p,who)&&l instanceof ServerLevel server)who.sendOverlayMessage(readStatus(server,p,s));
            return InteractionResult.SUCCESS;
        }
    }
    public static class Guide extends Block implements PowerProbeItem.LocalReadout {
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
            var check=survey(l,p);
            var f=boot(l,p);
            return !check.complete()||f==null?check.hint():f.status();
        }
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return this instanceof Head?BucketShapes.HEADS.get(s.getValue(BlockStateProperties.HORIZONTAL_FACING)):BucketShapes.GUIDE;}
        public Guide(Properties p){super(p);registerDefaultState(defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(BlockStateProperties.HORIZONTAL_FACING);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,c.getHorizontalDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return s.setValue(BlockStateProperties.HORIZONTAL_FACING,r.rotate(s.getValue(BlockStateProperties.HORIZONTAL_FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return rotate(s,m.getRotation(s.getValue(BlockStateProperties.HORIZONTAL_FACING)));}
        @Override protected void onPlace(BlockState s,Level l,BlockPos p,BlockState prev,boolean moved){if(l instanceof ServerLevel server&&(!prev.is(this)||this instanceof Head&&s.getValue(PalletFrameBlock.FACE)!=prev.getValue(PalletFrameBlock.FACE))){var f=boot(server,p);if(f!=null)f.invalidate(server);}}
        @Override protected void affectNeighborsAfterRemoval(BlockState s,ServerLevel l,BlockPos p,boolean moved){var f=boot(l,p);if(f!=null)f.invalidate(l);}
        @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player who,BlockHitResult hit){
            if((!(this instanceof Head)||!swivel(s,l,p,who))&&l instanceof ServerLevel server){who.sendOverlayMessage(readStatus(server,p,s));}
            return InteractionResult.SUCCESS;
        }
    }
    public static final class Head extends Guide implements PowerInlet {
        public Head(Properties p){super(p);}
        @Override public boolean acceptsPower(BlockState s,Direction f){return f!=Direction.DOWN&&f!=s.getValue(BlockStateProperties.HORIZONTAL_FACING);}
    }
    private static BucketAssembly survey(ServerLevel l,BlockPos p){
        var measured=BucketAssembly.fromPart(p,q->l.isOutsideBuildHeight(q)
                ?net.minecraft.world.level.block.Blocks.AIR.defaultBlockState():PowerCableBlock.loaded(l,q));
        if(!measured.complete())return measured;
        return BucketAssembly.withClearance(measured,l,measured.boot(),PowerCableBlock.loaded(l,measured.boot().below()));
    }
    private BucketPlant(){}
}
