package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.world.level.block.Rotation.CLOCKWISE_90;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class KelpDrawingTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","kelp_longline_drawing");
    @SubscribeEvent public static void funcs(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,KelpDrawingTest::works));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),80,0,true)));}
    static void works(GameTestHelper t){
        var l=t.getLevel();var src=t.absolutePos(new BlockPos(3,2,3));var dst=src.east(2);
        var worker=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"ropemaker"));worker.setPos(Vec3.atBottomCenterOf(src.south(2)));
        WorkshopReach.update(worker.getAttribute(Attributes.BLOCK_INTERACTION_RANGE),true);
        var stock=worker.getInventory();var rope=KELP_DROPPER.get();
        l.setBlockAndUpdate(src,rope.defaultBlockState().setValue(KelpFarm.WET,true).setValue(KelpFarm.GROWTH,3));
        var drawing=ModuleDrawing.capture(worker,src,src);
        t.assertValueEqual(drawing.bill.size(),1,"drawing buys only the real rope");
        t.assertValueEqual(drawing.bill.getFirst().item(),rope.asItem(),"no kelp, carried water or extra seed in the bill");
        stock.setItem(9,new ItemStack(rope,2));l.setBlockAndUpdate(dst,Blocks.WATER.defaultBlockState());
        var wet=new ModulePlacement(worker,drawing,dst,CLOCKWISE_90);
        t.assertValueEqual(wet.issue,ModuleIssue.CLEAR,"a source permits a survival waterlogged rope");
        t.assertTrue(wet.marks.getFirst().state().getValue(KelpFarm.WET),"wet construction preview reflects actual target");
        l.setBlockAndUpdate(dst,Blocks.AIR.defaultBlockState());
        try {wet.build();t.fail("a drained target cannot turn into free water");}catch(ModuleDrawing.Refused exc){t.assertValueEqual(exc.issue,ModuleIssue.CHANGED,"real fluid must survive to commit");}
        t.assertValueEqual(stock.getItem(9).getCount(),2,"stale survey was not paid");
        for(var barrier:new net.minecraft.world.level.block.state.BlockState[]{Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL,4),Blocks.LAVA.defaultBlockState(),Blocks.OAK_STAIRS.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED,true)}){
            l.setBlockAndUpdate(dst,barrier);
            t.assertValueEqual(new ModulePlacement(worker,drawing,dst,CLOCKWISE_90).issue,ModuleIssue.OBSTRUCTED,"flowing water, lava and another waterlogged block forbid conversion");}
        l.setBlockAndUpdate(dst,Blocks.WATER.defaultBlockState());
        new ModulePlacement(worker,drawing,dst,CLOCKWISE_90).build();
        var actual=l.getBlockState(dst);t.assertTrue(actual.is(rope)&&actual.getValue(KelpFarm.WET)&&actual.getValue(KelpFarm.GROWTH)==0&&l.getFluidState(dst).isSource(),"wet installation pays for bare rope, not a copied crop");
        var dry=dst.south(2);l.setBlockAndUpdate(dry,Blocks.AIR.defaultBlockState());new ModulePlacement(worker,drawing,dry,CLOCKWISE_90).build();
        t.assertTrue(l.getBlockState(dry).is(rope)&&!l.getBlockState(dry).getValue(KelpFarm.WET)&&l.getFluidState(dry).isEmpty()&&stock.getItem(9).isEmpty(),"same blueprint in air pays for dry rope and creates neither seed nor water");
        System.out.println("PAID_KELP_DRAWING wetRope=1 dryRope=1 liveRootsCopied=0 sourceCreated=0 declinedTargets=3 staleSourcePaid=0");
        t.succeed();
    }
}
