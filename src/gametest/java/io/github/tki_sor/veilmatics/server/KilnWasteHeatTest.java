package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class KilnWasteHeatTest{
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"kiln_waste_heat");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,KilnWasteHeatTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),1600,0,true)));}
    private static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(5,2,4));var y=new FiringTowerTest.Yard(l,p);
        var kiln=y.a();var damper=p.west();var bridge=p.west(2);var forge=p.west(3);
        y.port(p,CALCINING_FIREBOX.get(),NORTH);y.shaft(kiln,NORTH);y.set(p.north(),Blocks.BARREL);
        y.port(damper,KILN_RECUPERATOR.get(),WEST);y.port(bridge,HEAT_BRIDGE.get(),EAST);y.port(forge,ALLOY_FURNACE.get(),NORTH);
        y.set(forge.north(),Blocks.BARREL);y.set(forge.south(),Blocks.BARREL);y.set(forge.above(),Blocks.BARREL);
        y.feed(forge.south(),IRON_PLATE.get(),4);y.feed(forge.above(),Items.COAL,1);
        y.feed(kiln.above(3),Items.CLAY_BALL,9);
        var g=VoxelPlant.refresh(l,p);t.assertTrue(g.formed()&&FiringTower.geometry(g).dampers().contains(damper),"an exposed inlet pointing to a true firebed");
        HeatBridgeBlock.Link[] before={null};
        t.startSequence().thenWaitUntil(()->{
            t.assertValueEqual(y.count(forge.north(),STEEL_PLATE.get()),4,"four metallurgical cycles paid upstream");
            t.assertValueEqual(l.getBlockState(bridge).getValue(HeatBridgeBlock.HEAT),HeatBridgeBlock.CAPACITY,"actual hot bridge fills");
        }).thenExecuteAfter(75,()->{
            before[0]=HeatBridgeBlock.kilnDamper(l,damper,WEST);
            t.assertTrue(before[0]!=null&&y.count(kiln.above(3),Items.CLAY_BALL)==9&&y.count(kiln.north(),Items.BRICK)==0,"without kiln fuel, no raw material and no bridge debit");
            y.feed(p.north(),Items.CHARCOAL,1);
        }).thenWaitUntil(()->t.assertValueEqual(y.count(kiln.north(),Items.BRICK),9,"9 fired bricks from one charcoal plus one genuine bridge"))
        .thenExecuteAfter(30,()->{
            t.assertValueEqual(l.getBlockState(bridge).getValue(HeatBridgeBlock.HEAT),0,"unique bridge emptied once");
            t.assertTrue(!before[0].begin(l,damper,l.getBlockState(damper).setValue(KilnRecuperator.OPEN,true)),"old quote cannot release the same bank twice");
            t.assertTrue(!l.getBlockState(damper).getValue(KilnRecuperator.OPEN),"physical blade returns to its cold position");
            t.assertValueEqual(ProcessBuffer.get(l,p,false).firingFuel,0,"all eight charcoal units were actually spent");
            t.assertValueEqual(y.count(p.north(),Items.CHARCOAL),0,"one charcoal paid by the kiln");
            t.assertValueEqual(y.count(kiln.above(3),Items.CLAY_BALL),0,"9 real clay balls consumed");
            t.assertValueEqual(y.count(forge.south(),IRON_PLATE.get()),0,"upstream paid 4 raw plates");
            System.out.println("VEIL_KILN_DAMPER: four real iron plates and one coal made four steel plates, filling one existing heat bridge; no kiln fuel retained all nine clay and the full charge; one charcoal plus the same bridge fired nine bricks, no duplicated heat, empty bank and cold damper.");
        }).thenSucceed();
    }
}
