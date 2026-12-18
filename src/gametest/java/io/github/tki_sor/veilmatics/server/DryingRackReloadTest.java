package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.*;import net.minecraft.core.registries.Registries;import net.minecraft.gametest.framework.*;import net.minecraft.resources.*;import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;import net.neoforged.fml.common.EventBusSubscriber;import net.neoforged.neoforge.event.RegisterGameTestsEvent;import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class DryingRackReloadTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","paid_drying_rack_reload");
    @SubscribeEvent public static void reg(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,DryingRackReloadTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1000,0,true)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(7,6,7));var yard=new FiringTowerTest.Yard(l,p);yard.build();
        var rack=yard.a().above(2).east().north();yard.port(rack,KILN_DRYING_RACK.get(),EAST);yard.set(rack.east(),Blocks.STONE);
        VoxelPlant.refresh(l,p);var b=ProcessBuffer.get(l,rack,false);
        // Finite real stock; no receiver can empty the paid product before the save.
        b.workshop().tray(MachinePorts.Role.FEED).setItem(0,new ItemStack(Items.KELP,3));
        yard.feed(yard.a().above(3),Items.CLAY_BALL,2);yard.feed(p.north(),Items.COAL,1);
        t.startSequence().thenWaitUntil(()->t.assertTrue(yard.bricks()==2&&KilnDryingRack.held(b,MachinePorts.Role.PRODUCT,Items.DRIED_KELP)==1&&l.getBlockState(rack).getValue(KilnDryingRack.LOAD)==3,"one frond really dried; the live rack shows both loads, no container at the outlet; bricks="+yard.bricks()+" slots="+KilnDryingRack.held(b,MachinePorts.Role.PRODUCT,Items.DRIED_KELP)))
            .thenExecute(()->{
                t.assertTrue(KilnDryingRack.held(b,MachinePorts.Role.FEED,Items.KELP)==2,"two unprocessed fronds remain in the input");
                var access=l.registryAccess();var saved=b.saveWithFullMetadata(access);
                var read=BlockEntity.loadStatic(rack,l.getBlockState(rack),saved,access);t.assertTrue(read instanceof ProcessBuffer,"valid deserialized machine");
                var restored=(ProcessBuffer)read;
                t.assertTrue(KilnDryingRack.held(restored,MachinePorts.Role.FEED,Items.KELP)==2&&KilnDryingRack.held(restored,MachinePorts.Role.PRODUCT,Items.DRIED_KELP)==1,"save both physical trays, not just the four-state texture: wet="+KilnDryingRack.held(restored,MachinePorts.Role.FEED,Items.KELP)+" dry="+KilnDryingRack.held(restored,MachinePorts.Role.PRODUCT,Items.DRIED_KELP));
                l.removeBlockEntity(rack);l.setBlockEntity(restored);yard.set(rack.east(),Blocks.BARREL);
            }).thenWaitUntil(()->t.assertValueEqual(yard.count(rack.east(),Items.DRIED_KELP),1,"reopened outlet receives the saved product"))
            .thenExecuteAfter(55,()->{
                var live=ProcessBuffer.get(l,rack,false);t.assertTrue(KilnDryingRack.held(live,MachinePorts.Role.FEED,Items.KELP)==2&&KilnDryingRack.held(live,MachinePorts.Role.PRODUCT,Items.DRIED_KELP)==0&&yard.count(rack.east(),Items.DRIED_KELP)==1,"no duplicated output or heat after restore");
                System.out.println("DRYING_RELOAD_PASS realFronds=3 beforeWet=2 beforeDried=1 afterReloadWet=2 deliveredDried=1 extraDried=0");t.succeed();
            });
    }
}
