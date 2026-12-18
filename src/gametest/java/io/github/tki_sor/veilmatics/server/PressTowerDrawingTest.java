package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class PressTowerDrawingTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","press_tower_paid_drawing_rotation");

    @SubscribeEvent static void function(RegisterEvent e) {
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,PressTowerDrawingTest::run));
    }

    @SubscribeEvent static void cases(RegisterGameTestsEvent e) {
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),180,0,true)));
    }

    private static void run(GameTestHelper h) {
        var l=h.getLevel();
        var p=h.absolutePos(new BlockPos(6,6,5));
        var rig=PressTowerProof.install(l,p);
        PressTowerProof.convertB(rig);
        var body=VoxelPlant.read(l,rig.control());
        h.assertTrue(body.formed() && rig.plan().flights().size()==1,"source is the real L-shaped two-level tower");
        var target=p.east(16).south(7);
        var corner=target.offset(rig.crossover().subtract(body.bounds().min()).rotate(Rotation.CLOCKWISE_90));
        l.setBlockAndUpdate(corner,Blocks.BARREL.defaultBlockState());
        var unrelated=(BarrelBlockEntity)l.getBlockEntity(corner);
        unrelated.setItem(0,new ItemStack(Items.GOLD_INGOT,3));

        PressTowerProof.send(rig);
        h.startSequence().thenWaitUntil(()->h.assertTrue(rig.cabinet().lifts().stream().anyMatch(PressLiftCarriage::occupied),
                    "real one-piece infeed must reserve its rail carriage"))
            .thenExecute(()->PressTowerDrawingReceipt.prove(h,rig.control(),rig.control().south(2).west(2),
                target,target.west(7).north(2),corner)).thenSucceed();
    }
}
