package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.WireQuarry.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// Marks the *top* of a reclaimed bench. Side stock is returned stone;
/// the overhead reserve supplies shortages only. The body is not storage.
public final class QuarrySpreader extends VoxelPlantBlock {
    static final String ROLE="spoil_chute";
    public QuarrySpreader(Properties p){super(p,FAMILY,ROLE,false);registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACE);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getHorizontalDirection().getOpposite());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
    private static final Map<Direction,VoxelShape> SHAPE=Shapes.rotateHorizontal(Shapes.or(
        box(1,0,1,3,10,14.5),box(13,0,1,15,10,14.5),box(2.5,2,4,13.5,4,13),
        box(1,7,1,3.2,14.5,15),box(12.8,7,1,15,14.5,15),box(3,8,13,13,14.5,15),
        box(3,5,2,13,6.5,5),box(3,3.5,5,13,5,8)));
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return SHAPE.get(s.getValue(FACE));}
    @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACE),text("return_stock"));}
    @Override protected InteractionResult useItemOn(net.minecraft.world.item.ItemStack tool,BlockState s,Level w,BlockPos p,Player u,InteractionHand hand,BlockHitResult hit){
        if(!u.isSecondaryUseActive()||!tool.is(net.minecraft.tags.ItemTags.SHOVELS))return super.useItemOn(tool,s,w,p,u,hand,hit);
        if(w instanceof ServerLevel l&&u instanceof ServerPlayer who&&MachinePorts.permitted(who,l,p)){
            var g=VoxelPlant.read(l,p);if(g.formed()&&g.core()!=null&&l.getBlockEntity(g.core()) instanceof QuarryLedger b)who.sendOverlayMessage(b.fill.discard(b));
        }return InteractionResult.SUCCESS;
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var g=VoxelPlant.read(l,p);return g.formed()&&g.core()!=null&&l.getBlockEntity(g.core()) instanceof QuarryLedger ledger
            ?ledger.fill.status(l,ledger,p):text("shape");
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,Player u,BlockHitResult hit){
        if(!MachineHints.handsEmpty(u))return InteractionResult.PASS;
        if(w instanceof ServerLevel l&&u instanceof ServerPlayer who&&MachinePorts.permitted(who,l,p)){
            var g=VoxelPlant.read(l,p);
            if(!g.formed()||g.core()==null||!(l.getBlockEntity(g.core()) instanceof QuarryLedger ledger))who.sendOverlayMessage(text("shape"));
            else who.sendOverlayMessage(u.isSecondaryUseActive()?ledger.fill.toggle(l,ledger,p,who):ledger.fill.status(l,ledger,p));
        }
        return InteractionResult.SUCCESS;
    }
}
