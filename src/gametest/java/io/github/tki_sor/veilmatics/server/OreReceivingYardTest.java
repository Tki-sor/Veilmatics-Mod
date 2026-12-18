package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The receiving pit is both a real tippler destination and the bucket boot's source.
/// Nothing is seeded after the chest minecart; both products must come through the roll.
@EventBusSubscriber(modid="veilmatics")
public final class OreReceivingYardTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","rail_bucket_crusher_yard");
    @SubscribeEvent public static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,OreReceivingYardTest::run));}
    @SubscribeEvent public static void def(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(
        ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),5600,0,true)));}
    static void power(ServerLevel l,BlockPos p,Direction face){
        var s=POWER_ACCUMULATOR.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,face).setValue(PowerAccumulatorBlock.CHARGE,1);
        l.setBlockAndUpdate(p,s);EnergyBuffer.storeJ(l,p,s,32_000);
    }
    static int joules(ServerLevel l,BlockPos p){return EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    static Container bin(ServerLevel l,BlockPos p){return (Container)l.getBlockEntity(p);}
    /// This is a playable field fixture: the receiving crew can walk below the rail
    /// head to inspect the common pit, the hoist and both crusher outlets.
    static void layApron(ServerLevel l,BlockPos dock){
        var base=dock.below(4);var deck=MILL_FLOOR.get().defaultBlockState();
        for(int x=-3;x<=7;x++)for(int z=-5;z<=4;z++)l.setBlockAndUpdate(base.offset(x,0,z),deck);
        // Support the rail from below without closing the side dump or the ring sweep.
        for(int x=0;x<=6;x++){l.setBlockAndUpdate(base.offset(x,1,0),deck);l.setBlockAndUpdate(base.offset(x,2,0),deck);}
        for(int x=0;x<=3;x++)for(int z=2;z<=3;z++){l.setBlockAndUpdate(base.offset(x,1,z),deck);}
        // Real, reachable maintenance steps outside the swept cylinder.
        l.setBlockAndUpdate(base.offset(-2,1,0),deck);l.setBlockAndUpdate(base.offset(-1,1,0),deck);l.setBlockAndUpdate(base.offset(-1,2,0),deck);
        l.setBlockAndUpdate(base.offset(1,1,-2),deck); // elevating boot foot
    }
    static void run(GameTestHelper t) {
        var l=t.getLevel();var dock=t.absolutePos(new BlockPos(7,0,7)).atY(215);var rail=dock.east();var bed=rail.below();
        var drive=bed.south();var pit=bed.north().below();var boot=pit.north();var top=boot.above(4);var chute=top.east();
        var feed=chute.below();var roll=feed.below();var mill=roll.north();var product=roll.east();var sand=roll.below(); // keep the tippler end ring sweep clear
        var hopper=product.below();var furnace=hopper.below();var gate=hopper.east();
        var hold=new ArrayList<ChunkPos>();for(int x=(dock.getX()-3)>>4;x<=(dock.getX()+9)>>4;x++)for(int z=(dock.getZ()-6)>>4;z<=(dock.getZ()+4)>>4;z++)if(l.setChunkForced(x,z,true))hold.add(new ChunkPos(x,z));
        var wagon=new MinecartChest[1];var start=new int[2];var departed=new boolean[1];
        var countedRaw=new boolean[1];var frozen=new int[1];var originals=new java.util.UUID[1];
        var inspection=new AABB(dock.offset(-3,-4,-5)).expandTowards(12,10,10);
        // The same cart may already be well past the dock before the last ore is crushed.
        t.onEachTick(()->{
            var car=wagon[0];
            if(car==null||!(l.getBlockEntity(dock) instanceof ShuttleDockEntity station))return;
            if(!departed[0]&&car.isEmpty())departed[0]=!station.tippler.active()
                &&start[0]-joules(l,drive.south(2))==9000&&Math.abs(car.getX()-rail.getX()-.5)>.7;
            if(countedRaw[0])return;
            int travelling=((BucketFlight)l.getBlockEntity(boot)).carried();
            int inChute=l.getBlockEntity(chute) instanceof TransportBlockEntity transfer
                && transfer.cargo().is(Items.RAW_IRON)?transfer.cargo().getCount():0;
            int total=car.countItem(Items.RAW_IRON)+bin(l,pit).countItem(Items.RAW_IRON)
                +travelling+inChute+bin(l,feed).countItem(Items.RAW_IRON);
            t.assertValueEqual(total,16,"raw iron in original wagon, pit, buckets, chute and crusher feed");
            t.assertTrue(l.getEntitiesOfClass(ItemEntity.class,inspection).isEmpty(),"no loose or fabricated cargo");
        });
        t.startSequence().thenWaitUntil(()->{for(var c:hold)t.assertTrue(MechanicalPressBlock.active(l,new BlockPos(c.x()*16+8,215,c.z()*16+8)),"loaded receiving yard");}).thenExecute(()->{
            layApron(l,dock);
            for(var q:new BlockPos[]{dock.below(),bed.east()})l.setBlockAndUpdate(q,TIPPLER_RING.get().defaultBlockState().setValue(TipplerPart.FACE,EAST));
            l.setBlockAndUpdate(bed,TIPPLER_CRADLE.get().defaultBlockState().setValue(TipplerPart.FACE,EAST));
            l.setBlockAndUpdate(drive,TIPPLER_DRIVE.get().defaultBlockState());
            for(int i=0;i<6;i++){if(i>1)l.setBlockAndUpdate(rail.east(i).below(),Blocks.STONE.defaultBlockState());
                l.setBlockAndUpdate(rail.east(i),Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE,RailShape.EAST_WEST));}
            l.setBlockAndUpdate(pit,WORKS_CRATE.get().defaultBlockState());
            l.setBlockAndUpdate(dock,SHUTTLE_DOCK.get().defaultBlockState().setValue(ShuttleDockBlock.FACING,EAST));
            t.assertTrue(((ShuttleDockEntity)l.getBlockEntity(dock)).prime(0,false,null),"unfiltered unload order");
            l.setBlockAndUpdate(drive.south(),POWER_CABLE.get().defaultBlockState());power(l,drive.south(2),NORTH);
            l.setBlockAndUpdate(dock.north(),POWER_CABLE.get().defaultBlockState());power(l,dock.north(2),SOUTH);
            l.setBlockAndUpdate(boot,BUCKET_BOOT.get().defaultBlockState().setValue(PalletFrameBlock.FACE,SOUTH));
            for(int i=1;i<4;i++)l.setBlockAndUpdate(boot.above(i),BUCKET_CHAIN_SECTION.get().defaultBlockState());
            l.setBlockAndUpdate(top,BUCKET_ELEVATOR_HEAD.get().defaultBlockState().setValue(PalletFrameBlock.FACE,EAST));
            power(l,top.west(),EAST);l.setBlockAndUpdate(chute,CHUTE.get().defaultBlockState());l.setBlockAndUpdate(feed,Blocks.BARREL.defaultBlockState());
            l.setBlockAndUpdate(mill,ORE_CRUSHER.get().defaultBlockState());
            l.setBlockAndUpdate(roll,CRUSHER_ROLL.get().defaultBlockState().setValue(CrusherRollBlock.FACING,NORTH));
            var m=l.getBlockState(mill);var mp=MachinePorts.resolve(l,mill,m).with(POWER,WEST);
            t.assertTrue(mp.holds(l,mill,m)||mp.write(l,mill,m),"physical drive");
            var r=l.getBlockState(roll);var rp=MachinePorts.resolve(l,roll,r).with(FEED,UP).with(PRODUCT,EAST).with(BYPRODUCT,DOWN);
            t.assertTrue(rp.holds(l,roll,r)||rp.write(l,roll,r),"distinct feed, crushed ore and sand mouths");
            l.setBlockAndUpdate(gate,Blocks.REDSTONE_BLOCK.defaultBlockState());
            l.setBlockAndUpdate(furnace,Blocks.BLAST_FURNACE.defaultBlockState());
            ((Container)l.getBlockEntity(furnace)).setItem(1,new ItemStack(Items.COAL,8));
            l.setBlockAndUpdate(hopper,Blocks.HOPPER.defaultBlockState());
            l.setBlockAndUpdate(product,Blocks.BARREL.defaultBlockState());l.setBlockAndUpdate(sand,Blocks.BARREL.defaultBlockState());
            wagon[0]=new MinecartChest(EntityTypes.CHEST_MINECART,l);wagon[0].setPos(Vec3.atBottomCenterOf(rail).add(0,.08,0));
            wagon[0].setItem(0,new ItemStack(Items.RAW_IRON,16));t.assertTrue(l.addFreshEntity(wagon[0]),"sixteen raw iron on the actual cart");
            originals[0]=wagon[0].getUUID();
            start[0]=joules(l,drive.south(2));
        }).thenWaitUntil(()->t.assertTrue(((ShuttleDockEntity)l.getBlockEntity(dock)).tippler.step()>=25,"real inclination"))
          .thenExecute(()->{
              frozen[0]=((ShuttleDockEntity)l.getBlockEntity(dock)).tippler.step();
              l.setBlockAndUpdate(drive.south(),Blocks.AIR.defaultBlockState());
          }).thenIdle(16).thenExecute(()->{
              var a=((ShuttleDockEntity)l.getBlockEntity(dock)).tippler;
              t.assertTrue(a.active()&&a.step()==frozen[0]&&wagon[0].countItem(Items.RAW_IRON)==16&&bin(l,pit).isEmpty(),
                      "power cut preserves the real angle and cargo; no paid motion while cut");
              l.setBlockAndUpdate(drive.south(),POWER_CABLE.get().defaultBlockState());
          }).thenWaitUntil(()->t.assertTrue(((BucketFlight)l.getBlockEntity(boot)).carried()>0,"tippler shared pit fed a loaded bucket"))
          .thenWaitUntil(()->t.assertTrue(departed[0]&&bin(l,feed).countItem(Items.RAW_IRON)==16,"all 16 checked at the real crusher feed before energizing the roll"))
          .thenExecute(()->{
              countedRaw[0]=true;
              t.assertTrue(l.getEntity(originals[0])==wagon[0]&&wagon[0].isEmpty()&&bin(l,pit).isEmpty()
                      &&((BucketFlight)l.getBlockEntity(boot)).carried()==0,"same empty released cart and no stranded ore");
              System.out.println("ORE_YARD_FEED_RECEIPT uuid="+originals[0]+" raw=16 feed=16 loose=0 tippler=9000J pauseStep="+frozen[0]);
              power(l,mill.west(),EAST);start[1]=joules(l,mill.west());
          })
          .thenWaitUntil(()->t.assertTrue(bin(l,product).countItem(CRUSHED_IRON.get())==16,"sixteen crushed iron from real rails, boot, chain, chute and roll"))
          .thenWaitUntil(()->t.assertTrue(departed[0],"empty wagon released after the cradle returns to the track"))
          .thenExecute(()->{
            t.assertValueEqual(bin(l,sand).countItem(Items.SAND),16,"sixteen separate sand tailings");
            t.assertTrue(wagon[0].isEmpty()&&bin(l,pit).isEmpty()&&bin(l,feed).isEmpty()&&((BucketFlight)l.getBlockEntity(boot)).carried()==0,"intermediate inventories reconciled");
            t.assertValueEqual(start[0]-joules(l,drive.south(2)),9000,"actual tippler work");
            t.assertValueEqual(start[1]-joules(l,mill.west()),32_000,"sixteen 2 kJ crushing cycles");
            // Sample the two crushing outlets separately before letting the stored ore
            // continue through a real hopper and the pack's actual blasting recipe.
            l.setBlockAndUpdate(gate,Blocks.AIR.defaultBlockState());
          }).thenWaitUntil(()->t.assertValueEqual(bin(l,furnace).getItem(2).getCount(),16,"sixteen real blast furnace outputs"))
          .thenExecute(()->{
            t.assertTrue(bin(l,furnace).getItem(2).is(Items.IRON_INGOT)&&bin(l,furnace).getItem(0).isEmpty()&&bin(l,hopper).isEmpty()&&bin(l,product).isEmpty(),"no unsmelted ore hidden downstream");
            t.assertValueEqual(bin(l,sand).countItem(Items.SAND),16,"the sand did not enter the smelter");
            System.out.println("ORE_RECEIVING_YARD_PASS real cart 16 raw iron => pit => 4-high hoist => chute => powered roll => 16 crushed iron + 16 separate sand => 16 real blast furnace ingots; tippler=9000 J; crusher=32000 J");
            for(var c:hold)l.setChunkForced(c.x(),c.z(),false);
          }).thenSucceed();
    }
}
