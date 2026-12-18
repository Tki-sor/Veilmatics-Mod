package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;

/// Uses the same track height and player permission as a normal minecart.
public final class RailTankItem extends Item {
    public RailTankItem(Properties props) { super(props); }
    @Override public InteractionResult useOn(UseOnContext use) {
        var p=use.getClickedPos();
        var l=use.getLevel();
        var s=l.getBlockState(p);
        if(!s.is(BlockTags.RAILS)||!(s.getBlock() instanceof BaseRailBlock))return InteractionResult.PASS;
        var actor=use.getPlayer();
        if(actor==null||!l.mayInteract(actor,p)||!actor.mayUseItemAt(p,use.getClickedFace(),use.getItemInHand()))
            return InteractionResult.FAIL;
        if(l instanceof ServerLevel level){
            if(!level.getEntitiesOfClass(AbstractMinecart.class,new AABB(p).inflate(.08)).isEmpty())
                return InteractionResult.FAIL;
            var cart=ContentRegistry.RAIL_TANK_CART.get().create(level,EntitySpawnReason.SPAWN_ITEM_USE);
            if(cart==null)return InteractionResult.FAIL;
            cart.restore(use.getItemInHand());
            cart.setInitialPos(p.getX()+.5,p.getY()+railHeight(s),p.getZ()+.5);
            if(!level.noCollision(cart,cart.getBoundingBox())||!level.addFreshEntity(cart))return InteractionResult.FAIL;
            use.getItemInHand().consume(1,actor);
        }
        return InteractionResult.SUCCESS;
    }
    static double railHeight(BlockState s){
        return .0625 + (s.getBlock() instanceof BaseRailBlock b && s.getValue(b.getShapeProperty()).isSlope()?.5:0);
    }
    @Override public void appendHoverText(ItemStack stack,TooltipContext context,TooltipDisplay display,
                                          Consumer<Component> consumer,TooltipFlag flags){
        super.appendHoverText(stack,context,display,consumer,flags);
        consumer.accept(RailTankCart.reading(RailTankCart.retained(stack)));
        consumer.accept(Component.translatable("tooltip.veilmatics.rail_tank_cart"));
    }
}
