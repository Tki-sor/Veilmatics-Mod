package io.github.tki_sor.veilmatics.server;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

/// Keep the ordinary sample-teaching gesture available for the gripper
/// itself. Only a crouched main-hand use is a request to alter the arm.
public final class RotaryGripperItem extends Item {
    public RotaryGripperItem(Properties properties) { super(properties); }

    @Override public InteractionResult useOn(UseOnContext context) {
        var actor = context.getPlayer();
        var pos = context.getClickedPos();
        if (actor == null || !actor.isSecondaryUseActive() || context.getHand() != InteractionHand.MAIN_HAND
                || !(context.getLevel().getBlockState(pos).getBlock() instanceof PickerArmBlock))
            return InteractionResult.PASS;
        if (context.getLevel() instanceof ServerLevel server && actor instanceof ServerPlayer viewer)
            return PickerArmBlock.refit(server, viewer, pos, true);
        return InteractionResult.SUCCESS;
    }
}
