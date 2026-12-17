package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/// A sliding dog collar. Both gear trains can remain in mesh; the output is
/// physically engaged with just one of the arbors above and below the fork.
public final class GearShiftBlock extends GearCaseBlock.Port {
    public static final BooleanProperty UPPER=BooleanProperty.create("upper");
    public static final BooleanProperty REST_UPPER=BooleanProperty.create("rest_upper");

    public GearShiftBlock(Properties p){super(p,GearTrain.SHIFT,false);
        registerDefaultState(defaultBlockState().setValue(UPPER,false).setValue(REST_UPPER,false));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(UPPER,REST_UPPER);}
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(UPPER,s.getValue(REST_UPPER));}
    static boolean connected(BlockState s,Direction face){return !(s.getBlock() instanceof GearShiftBlock)||face==(s.getValue(UPPER)?Direction.UP:Direction.DOWN);}
    private void update(ServerLevel l,BlockPos p,BlockState s,boolean rest){
        if(l.getBlockState(p)!=s)return;
        boolean upper=rest!=SignalLanes.held(l,p);
        var n=s.setValue(UPPER,upper).setValue(REST_UPPER,rest);
        if(s==n)return;
        l.setBlock(p,n,UPDATE_CLIENTS|UPDATE_KNOWN_SHAPE);
        if(s.getValue(UPPER)!=upper)VoxelPlant.changed(l,p);
    }
    @Override protected void onPlace(BlockState s,Level l,BlockPos p,BlockState prev,boolean moved){
        super.onPlace(s,l,p,prev,moved);
        if(!prev.is(this)&&l instanceof ServerLevel world)update(world,p,s,s.getValue(REST_UPPER));
    }
    @Override protected void neighborChanged(BlockState s,Level l,BlockPos p,Block changed,@Nullable Orientation o,boolean moved){
        if(l instanceof ServerLevel w)update(w,p,s,s.getValue(REST_UPPER));
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player who,BlockHitResult hit){
        if(!who.isSecondaryUseActive()||!MachineHints.handsEmpty(who))return super.useWithoutItem(s,l,p,who,hit);
        if(l instanceof ServerLevel w&&who instanceof ServerPlayer user&&MachinePorts.permitted(user,w,p)){
            update(w,p,s,!s.getValue(REST_UPPER));
            var after=w.getBlockState(p);if(after.is(this))user.sendOverlayMessage(readStatus(w,p,after));
        }
        return InteractionResult.SUCCESS;
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        return Component.translatable("status.veilmatics.gear_train."+(s.getValue(UPPER)?"upper":"lower"),super.readStatus(l,p,s));
    }
}
