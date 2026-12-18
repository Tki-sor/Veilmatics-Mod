package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.ArrayList;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Dispatch two different loaded wagons through the same real rail inlet.
/// The first parked wagon must physically switch the turnout for the second.
@EventBusSubscriber(modid="veilmatics")
public final class OreExchangeTwoWagonsTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","ore_exchange_two_wagons");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,OreExchangeTwoWagonsTest::run));}
    @SubscribeEvent public static void setup(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(
        ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),
        Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),9200,0,true)));}

    private static Container bin(ServerLevel l,BlockPos p){return (Container)l.getBlockEntity(p);}
    private static int joules(ServerLevel l,BlockPos p){return EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    private static void run(GameTestHelper t){
        ServerLevel l=t.getLevel();
        BlockPos dock=t.absolutePos(new BlockPos(7,0,7)).atY(216);
        var held=new ArrayList<ChunkPos>();
        for(int x=(dock.getX()-5)>>4;x<=(dock.getX()+15)>>4;x++)for(int z=(dock.getZ()-8)>>4;z<=(dock.getZ()+6)>>4;z++){
            if(l.setChunkForced(x,z,true))held.add(new ChunkPos(x,z));l.getChunk(x,z);
        }
        var line=new OreYardFlightLine.Line[1];
        var cars=new MinecartChest[2];var bins=new BlockPos[4];
        t.startSequence().thenWaitUntil(()->{
            for(var c:held)t.assertTrue(MechanicalPressBlock.active(l,new BlockPos(c.x()*16+8,216,c.z()*16+8)),"both yard approaches loaded");
        }).thenExecute(()->{
            var y=OreYardFlightLine.attach(l,dock,true,false,16,true);line[0]=y;
            var motor=y.motorCable().south();bins[0]=motor;
            // Two finite, real connected accumulators. 32 ore require 64 kJ,
            // so a depleted first pack cannot magically run the copper batch.
            var tap=y.rollCable();var a=tap.west();var b=tap.north();bins[1]=a;bins[2]=b;
            l.setBlockAndUpdate(tap,POWER_CABLE.get().defaultBlockState());
            OreReceivingYardTest.power(l,a,EAST);OreReceivingYardTest.power(l,b,SOUTH);
            t.assertValueEqual(joules(l,a)+joules(l,b),64_000,"two real crusher supplies");
            // Genuine bottom-output automation gives the blast furnace a free
            // product slot when it changes metal. No item is moved by the test.
            var out=y.productTakeoff();var goods=out.east();bins[3]=goods;
            l.setBlockAndUpdate(goods,Blocks.BARREL.defaultBlockState());
            l.setBlockAndUpdate(out,Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING,EAST));
            t.assertTrue(TipplerClearance.open(l,dock.east(),dock,EAST),"both actual flanges clear");
            t.assertTrue(bin(l,y.pit()).isEmpty()&&bin(l,y.ore()).isEmpty()&&bin(l,y.sand()).isEmpty()
                    &&bin(l,goods).isEmpty(),"no intermediates or ingots preloaded");
            cars[0]=y.send(Items.RAW_IRON,16);
            t.assertValueEqual(cars[0].countItem(Items.RAW_IRON),16,"first real wagon manifest");
        }).thenWaitUntil(()->{
            var y=line[0];t.assertTrue(y.parked(cars[0])&&y.inboundClear(),"first empty original is in a return pocket, inbound viaduct free");
        }).thenExecute(()->{
            cars[1]=line[0].send(Items.RAW_COPPER,16);
            t.assertTrue(!cars[0].getUUID().equals(cars[1].getUUID()),"different original railway entities, no reused chest");
            t.assertValueEqual(cars[1].countItem(Items.RAW_COPPER),16,"second real wagon manifest");
        }).thenWaitUntil(()->{
            var y=line[0];
            t.assertTrue(y.parked(cars[0])&&y.parked(cars[1]),"both empty original wagons are physically parked");
            t.assertTrue(Math.abs(cars[0].getZ()-cars[1].getZ())>1.6,"the detector sent each wagon into a different return pocket");
            t.assertTrue(!y.inboundClear(),"exact capacity is two parked empties; next entry must wait");
            var finalGoods=bin(l,bins[3]);
            t.assertValueEqual(finalGoods.countItem(Items.IRON_INGOT),16,"16 iron ingots via real blast furnace and hopper");
            t.assertValueEqual(finalGoods.countItem(Items.COPPER_INGOT),16,"16 copper ingots via the same furnace and hopper");
        }).thenExecute(()->{
            var y=line[0];
            t.assertValueEqual(bin(l,y.sand()).countItem(Items.SAND),32,"both raw ore batches conserved 32 separate tailings");
            t.assertTrue(bin(l,y.pit()).isEmpty()&&bin(l,y.ore()).isEmpty()&&bin(l,y.productTakeoff()).isEmpty()
                &&bin(l,y.furnace()).getItem(0).isEmpty()&&bin(l,y.furnace()).getItem(2).isEmpty(),
                "no spare raw stock, intermediates or completed metal hidden downstream");
            var observed=l.getEntitiesOfClass(MinecartChest.class,new AABB(dock.getX()-4,dock.getY()-4,dock.getZ()-5,
                dock.getX()+16,dock.getY()+7,dock.getZ()+6));
            var ids=Set.of(cars[0].getUUID(),cars[1].getUUID());
            t.assertValueEqual(observed.size(),2,"neither original wagon lost, respawned or copied");
            t.assertTrue(observed.stream().allMatch(cart->ids.contains(cart.getUUID())&&cart.isEmpty()),"actual original UUIDs are the only chest wagons");
            t.assertValueEqual(32_000-joules(l,bins[0]),18_000,"two paid 9 kJ tippler cycles");
            t.assertValueEqual(64_000-joules(l,bins[1])-joules(l,bins[2]),64_000,"32 paid two-kJ crushing strokes");
            System.out.println("ORE_EXCHANGE_TWO_WAGONS_PASS same original UUIDs in separate pockets "+ids
                +" -> 16 iron, 16 copper, 32 sand, 18 kJ tippler and 64 kJ crushing");
            for(var c:held)l.setChunkForced(c.x(),c.z(),false);
        }).thenSucceed();
    }
}
