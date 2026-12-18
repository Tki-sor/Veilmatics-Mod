package io.github.tki_sor.veilmatics.server;

import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;

/// Called from the same paid lift trial while the source holds one real piece.
/// The site arguments are real surveyed positions in that trial, not a second
/// copy of the operation or another authored layout.
public final class PressTowerDrawingReceipt {
    private PressTowerDrawingReceipt() {}

    public static void prove(GameTestHelper h, BlockPos source, BlockPos surveyFoot, BlockPos targetPin,
                             BlockPos buildFoot, BlockPos emptyCornerWithBarrel) {
        var level = h.getLevel();
        var command = new GameProfile(UUID.randomUUID(), "press_draw_test");
        var actor = new FakePlayer(level,command);
        // Isolate this assembly check from the supported-deck reach rule.
        actor.getAttribute(Attributes.BLOCK_INTERACTION_RANGE).setBaseValue(32);
        actor.setPos(Vec3.atBottomCenterOf(surveyFoot));

        var control = (PressHallCabinet) level.getBlockEntity(source);
        var held = cargo(control);
        h.assertTrue(held.size() == 1 && held.getFirst().getCount()==1, "one real piece is in transit in the original tower");
        var live = VoxelPlant.read(level,source);
        var drawing = ModuleDrawing.capturePlant(actor,source);
        h.assertValueEqual(drawing.drawing().parts.size(),live.parts().size(),"single machine draft includes only its real members");
        var generic = drawing.drawing().parts.stream().filter(part -> part.shape().getBlock() instanceof PressLiftFitting).toList();
        h.assertTrue(!generic.isEmpty() && generic.stream().allMatch(p -> !p.shape().getValue(VoxelPlantBlock.FORMED)
                && p.note().ids().isEmpty()),"draft has fittings but none of their runtime fields");
        int slot = 0;
        int due = 0;
        for (var cost : drawing.drawing().bill) {
            int balance = cost.count();
            while (balance > 0) {
                var stack = new ItemStack(cost.item(),balance);
                int amount = Math.min(balance,stack.getMaxStackSize());
                actor.getInventory().setItem(slot++,stack.copyWithCount(amount));
                balance -= amount;
                due += amount;
            }
        }

        actor.setPos(Vec3.atBottomCenterOf(buildFoot));
        var retainedBarrel = (BarrelBlockEntity) level.getBlockEntity(emptyCornerWithBarrel);
        h.assertTrue(retainedBarrel!=null && retainedBarrel.countItem(Items.GOLD_INGOT)==3, "test holds three unrelated items in the open corner");
        var turn = Rotation.CLOCKWISE_90;
        var quote = new ModulePlacement(actor,drawing.drawing(),targetPin,turn);
        h.assertValueEqual(quote.issue,ModuleIssue.CLEAR,"the genuine open corner is available to its existing cargo");
        h.assertValueEqual(quote.purchase.stream().mapToInt(c -> c.count()).sum(),due,"every new physical fitting is priced exactly once");
        var lowest = PressTowerLiftPlan.read(live).flights().getFirst().base();
        var shyOfTheGuide = targetPin.offset(lowest.below().subtract(drawing.base()).rotate(turn));
        h.assertTrue(!live.parts().containsKey(lowest.below()) && level.isEmptyBlock(shyOfTheGuide),
                "lowest guide has a clean cell immediately below it, outside the construction bill");
        // A real wall extends above its block coordinate. A block-grid-only
        // obstruction check cannot see it touching the paid press carrier.
        level.setBlockAndUpdate(shyOfTheGuide,Blocks.COBBLESTONE_WALL.defaultBlockState());
        var blocked = new ModulePlacement(actor,drawing.drawing(),targetPin,turn);
        h.assertTrue(blocked.issue==ModuleIssue.OBSTRUCTED && blocked.problem.equals(shyOfTheGuide),
                "quote names the real lower shape intruding into the original guide path");
        boolean rejected = false;
        try {
            quote.build();
        } catch (ModuleDrawing.Refused e) {
            rejected = e.issue==ModuleIssue.OBSTRUCTED && e.where.equals(shyOfTheGuide);
        }
        var at = targetPin.offset(source.subtract(drawing.base()).rotate(turn));
        h.assertTrue(rejected && level.isEmptyBlock(at),"no old ticket can build or pay after the true sweep becomes obstructed");
        level.setBlockAndUpdate(shyOfTheGuide,Blocks.AIR.defaultBlockState());
        new ModulePlacement(actor,drawing.drawing(),targetPin,turn).build();


        var next = VoxelPlant.refresh(level,at);
        h.assertTrue(next.formed() && next.parts().size()==live.parts().size(),"paid plan builds the entire real press");
        for (var row : generic) {
            var pos = targetPin.offset(row.offset().rotate(turn));
            var rotated = level.getBlockState(pos);
            h.assertTrue(rotated.is(row.shape().getBlock()),"each paid lift fitting was installed");
            h.assertTrue(rotated.getValue(PressLiftFitting.FACING)==turn.rotate(row.shape().getValue(PressLiftFitting.FACING)),
                    "real fitting follows the ninety degree turn");
            if (row.shape().getBlock() instanceof PressLiftFitting.Dock)
                h.assertTrue(rotated.getValue(PressLiftFitting.INBOUND)==row.shape().getValue(PressLiftFitting.INBOUND),
                        "intake and output roles are configuration, not inventory");
        }
        var newCabinet = (PressHallCabinet) level.getBlockEntity(at);
        h.assertTrue(actor.getInventory().isEmpty() && cargo(newCabinet).isEmpty(),"construction charged parts but copied no in-flight parcel");
        var stillThere = cargo(control);
        h.assertTrue(stillThere.size()==1 && ItemStack.matches(held.getFirst(),stillThere.getFirst()),"source retained the only real piece");
        h.assertTrue(level.getBlockEntity(emptyCornerWithBarrel)==retainedBarrel
                && retainedBarrel.countItem(Items.GOLD_INGOT)==3,"unused space and its physical inventory survived");
        System.out.println("PRESS_LIFT_DRAWING_PASS exactParts="+due+" turn=90 roles=true sourceHeld=1 copied=0 openCornerGold=3 staleSweepRejected=true");
    }

    private static List<ItemStack> cargo(PressHallCabinet control) {
        return control.lifts().stream().filter(PressLiftCarriage::occupied).map(PressLiftCarriage::cargo).toList();
    }
}
