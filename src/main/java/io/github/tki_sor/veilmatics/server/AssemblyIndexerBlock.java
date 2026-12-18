package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.IndexCarousel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

public final class AssemblyIndexerBlock extends Block implements EntityBlock, PowerInlet {
    @Override public boolean acceptsPower(BlockState state,net.minecraft.core.Direction face){return true;}
    public AssemblyIndexerBlock(Properties p){super(p);}
    public IndexCarrier newBlockEntity(BlockPos p,BlockState s){return new IndexCarrier(p,s);}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return box(0,0,0,16,9,16);}
    @Override protected void onPlace(BlockState s,Level l,BlockPos p,BlockState old,boolean moved){
        if(!old.is(this)&&l instanceof ServerLevel sl)sl.scheduleTick(p,this,1);
    }
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource rng){
        if(l.getBlockEntity(p) instanceof IndexCarrier c)l.scheduleTick(p,this,c.advance(l));
    }
    @Override protected InteractionResult useItemOn(ItemStack sample,BlockState s,Level l,BlockPos p,Player player,InteractionHand hand,BlockHitResult hit){
        int recipe=sample.is(MOON_CELL.get())?IndexCarousel.CELLS:sample.is(POWER_CABLE_ITEM.get())?IndexCarousel.CABLE:0;
        if(recipe==0)return super.useItemOn(sample,s,l,p,player,hand,hit);
        if(player instanceof ServerPlayer sp && sp.level().getBlockEntity(p) instanceof IndexCarrier c && sp.mayBuild() && sp.level().mayInteract(sp,p)){
            boolean ok=c.select(sp.level(),recipe);
            sp.sendOverlayMessage(Component.translatable("status.veilmatics.assembly_indexer."+(ok?"selected":"occupied"),sample.getHoverName()));
        }
        return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player player,BlockHitResult hit){
        if(player instanceof ServerPlayer sp && sp.level().getBlockEntity(p) instanceof IndexCarrier c)sp.sendOverlayMessage(c.describe());
        return InteractionResult.SUCCESS;
    }
}
