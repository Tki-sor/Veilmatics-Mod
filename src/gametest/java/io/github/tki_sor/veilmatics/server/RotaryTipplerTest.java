package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class RotaryTipplerTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","rotary_wagon_tippler");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID, RotaryTipplerTest::exercise));}
    @SubscribeEvent public static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(
        ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),650,0,true)));}
    static void exercise(GameTestHelper t) {
        var l=t.getLevel();var dock=new BlockPos(3,3,5);var rail=dock.east();var bed=rail.below();var drive=bed.south();
        var pit=bed.north().below();var cable=drive.south();
        for(var p:new BlockPos[]{dock.below(),bed.east()})t.setBlock(p,TIPPLER_RING.get().defaultBlockState().setValue(TipplerPart.FACE,Direction.EAST));
        t.setBlock(bed,TIPPLER_CRADLE.get().defaultBlockState().setValue(TipplerPart.FACE,Direction.EAST));
        t.setBlock(drive,TIPPLER_DRIVE.get());
        for(int i=0;i<5;i++){
            if(i>1)t.setBlock(rail.east(i).below(),Blocks.STONE);
            t.setBlock(rail.east(i),Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE,RailShape.EAST_WEST));
        }
        t.setBlock(pit,WORKS_CRATE.get());
        var bin=t.getBlockEntity(pit,BarrelBlockEntity.class);
        t.setBlock(dock,SHUTTLE_DOCK.get().defaultBlockState().setValue(ShuttleDockBlock.FACING,Direction.EAST));
        var station=new ShuttleDockEntity[]{t.getBlockEntity(dock,ShuttleDockEntity.class)};
        t.assertTrue(station[0].prime(0,false,null),"Unfiltered unload order");
        var origin=t.absolutePos(rail);
        var car=new MinecartChest(EntityTypes.CHEST_MINECART,l);
        car.setPos(Vec3.atBottomCenterOf(origin).add(0,.08,0));
        car.setItem(0,new ItemStack(Items.RAW_IRON,16));car.setItem(1,new ItemStack(Items.STICK));
        var id=car.getUUID();t.assertTrue(l.addFreshEntity(car),"Real vanilla chest minecart");
        t.setBlock(cable.south(),STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,Direction.NORTH).setValue(SteamGeneratorBlock.CHARGE,7));
        t.setBlock(cable,POWER_CABLE.get());
        t.setBlock(dock.north(2),STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,Direction.SOUTH).setValue(SteamGeneratorBlock.CHARGE,7));
        t.setBlock(dock.north(),POWER_CABLE.get());
        int[] freeze={0}; long[] ratedAt={-1};int before=EnergyBuffer.storedJ(l,t.absolutePos(cable.south()),t.getBlockState(cable.south()));
        t.startSequence().thenIdle(30).thenExecute(()->{
            t.assertTrue(station[0].tippler.step()==0&&car.countItem(Items.STICK)==1&&car.countItem(Items.RAW_IRON)==16,"Mixed cargo stays on original cart");
            for(int i=0;i<bin.getContainerSize();i++)bin.setItem(i,new ItemStack(Items.STONE,64));
            car.removeItem(1,1);
        }).thenIdle(20).thenExecute(()->{
            t.assertTrue(station[0].tippler.step()==0 && !station[0].tippler.active(),"Do not clamp on a full pit");
            bin.clearContent();
            t.setBlock(rail.east().above(),Blocks.STONE);
        }).thenIdle(16).thenExecute(()->{
            t.assertTrue(!station[0].tippler.active() && car.countItem(Items.RAW_IRON)==16,
                    "The outboard rim crown cannot clip an obstruction one cell beyond the central carriage");
            t.setBlock(rail.east().above(),Blocks.AIR);
            var overhang=Blocks.SMOOTH_STONE_SLAB.defaultBlockState().setValue(
                    net.minecraft.world.level.block.SlabBlock.TYPE,net.minecraft.world.level.block.state.properties.SlabType.TOP);
            double underside=24; // half-way up the block over the parked wagon
            t.assertTrue(TipplerTravel.CHEST_BASE+TipplerTravel.CHEST_SCALE*14<underside
                    && TipplerTravel.CHEST_BASE+TipplerTravel.CHEST_SCALE*(9+14*Math.sin(Math.toRadians(55))+5*Math.cos(Math.toRadians(55)))>underside,
                    "Closed lid fits beneath upper slab; opening arc reaches it");
            t.setBlock(rail.above(),overhang);
        }).thenIdle(12).thenExecute(()->{
            var hit=TipplerTravel.blocked(l,origin,t.absolutePos(dock),Direction.EAST,Direction.NORTH,true,0);
            t.assertTrue(hit!=null && hit.key().equals("lid_clearance") && hit.pos().equals(origin.above())
                   && !station[0].tippler.attached() && car.countItem(Items.RAW_IRON)==16 && car.getUUID().equals(id),
                    "Stop before this same wagon opens a closed-fit lid into the ledge; show its real position");
            t.setBlock(rail.above(),Blocks.AIR);
            // A service walkway outside the sweep must not be rejected merely for
            // sharing an adjacent cell. Keep it while the real unload completes.
            t.setBlock(rail.south().above(),Blocks.SMOOTH_STONE_SLAB.defaultBlockState().setValue(
                    net.minecraft.world.level.block.SlabBlock.TYPE,net.minecraft.world.level.block.state.properties.SlabType.TOP));
            var free=TipplerTravel.blocked(l,origin,t.absolutePos(dock),Direction.EAST,Direction.NORTH,true,0);
            t.assertTrue(free==null,"Keep the drive-side service ledge (opposite the pit) beyond the swept envelope: "+free+
                    (free==null?"":" offset="+free.pos().subtract(origin)+" block="+l.getBlockState(free.pos())));
            System.out.println("[Veilmatics tippler] lid-clearance obstruction "+hit.pos()+" removed; original wagon "+id+" keeps all sixteen");

        }).thenWaitUntil(()->t.assertTrue(station[0].tippler.step()==1,"TIPPLER startup: "+station[0].readout().getString()))
          .thenExecute(()->ratedAt[0]=l.getGameTime())
          .thenWaitUntil(()->t.assertTrue(station[0].tippler.step()>=11,"The clamp lifts the upright chest lid"))
          .thenExecute(()->{
             var machine=station[0].tippler;long elapsed=l.getGameTime()-ratedAt[0];
             t.assertTrue(elapsed>=9&&elapsed<=11 && RotaryTippler.lid(machine.step())>0
                     && RotaryTippler.lid(machine.step())<62 && RotaryTippler.angle(machine.step())==0
                     && machine.visibleCargo()==16,"Paid half-open travel, lid before roll; got "+elapsed);
             t.assertTrue(Math.max(.75*(7+5*Math.sin(Math.toRadians(62))),RotaryTippler.CART_HALF_LENGTH+.5)<RotaryTippler.RING_STATION-RotaryTippler.RING_LIP,
                     "The rear lid corner clears both ring faces through its entire sweep");
             // Simulate a remote tracking client: its actual update packet has no
             // authoritative wagon lock, but must still select the same visible cart.
             var tag=station[0].getUpdateTag(l.registryAccess());
             t.assertTrue(!tag.contains("rotary_wagon") && tag.contains("rotary_view_key"),
                     "Publish only the egress render discriminator, not the server lock");
             tag.putString("id",station[0].saveWithFullMetadata(l.registryAccess()).getStringOr("id",""));
             var mirror=(ShuttleDockEntity)net.minecraft.world.level.block.entity.BlockEntity.loadStatic(
                     t.absolutePos(dock),t.getBlockState(dock),tag,l.registryAccess());
             t.assertTrue(mirror!=null && mirror.tippler.holdsClient(car),"Remote packet selects the clamped original wagon");
             t.setBlock(cable,Blocks.AIR);freeze[0]=station[0].tippler.step();
          })
          .thenIdle(20).thenExecute(()->{
            t.assertTrue(station[0].tippler.step()==freeze[0]&&station[0].tippler.active()&&car.countItem(Items.RAW_IRON)==16,"No power means no rotation or removal");
            // Serialize and replace this block entity, without changing the real cart.
            var pos=t.absolutePos(dock);
            var nbt=station[0].saveWithFullMetadata(l.registryAccess());
            var saved=(ShuttleDockEntity)net.minecraft.world.level.block.entity.BlockEntity.loadStatic(pos,l.getBlockState(pos),nbt,l.registryAccess());
            t.assertTrue(saved!=null && saved!=station[0]&&saved.tippler.step()==freeze[0] && saved.tippler.visibleCargo()==16 && RotaryTippler.lid(freeze[0])>0,"Paused travel survives save");
            l.setBlockEntity(saved);station[0]=saved;
            t.setBlock(cable,POWER_CABLE.get());
          }).thenWaitUntil(()->t.assertTrue(bin.countItem(Items.RAW_IRON)==16&&car.isEmpty(),"Deliver 16 at full angle"))
          .thenExecute(()->t.assertTrue(station[0].tippler.visibleCargo()==0 && station[0].tippler.lastBatch()==16,
                  "Only an actual 16-item receipt empties the visible load"))
          .thenWaitUntil(()->t.assertTrue(station[0].state()==ShuttleDockEntity.State.DEPART,"The original empty cart is dispatched"))
          .thenExecute(()->{int after=EnergyBuffer.storedJ(l,t.absolutePos(cable.south()),t.getBlockState(cable.south()));
            t.assertTrue(car.getUUID().equals(id) && l.getEntity(id)==car && before-after==9000,"Same cart and 9000 J on drive; paid "+(before-after));
            System.out.println("[Veilmatics tippler] original cart "+id+", pit=16, drive=9000 J, pause tick="+freeze[0]);
          }).thenIdle(20).thenExecute(()->{
             // Bring the same empty cart back to the stop; do not spawn a substitute.
             car.setPos(Vec3.atBottomCenterOf(origin).add(0,.08,0));car.setDeltaMovement(Vec3.ZERO);
             t.setBlock(rail.north().above(),Blocks.AIR);t.setBlock(drive,Blocks.AIR);t.setBlock(cable,Blocks.AIR);t.setBlock(cable.south(),Blocks.AIR);t.setBlock(pit,Blocks.AIR);
             t.setBlock(bed.north(),TIPPLER_DRIVE.get());t.setBlock(bed.south().below(),WORKS_CRATE.get());
             t.setBlock(bed.north(3),STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,Direction.SOUTH).setValue(SteamGeneratorBlock.CHARGE,7));
             t.setBlock(bed.north(2),POWER_CABLE.get());
          }).thenIdle(25).thenExecute(()->{
             t.assertTrue(station[0].tippler.sign()==-1 && station[0].tippler.step()==0 && !station[0].tippler.active(),"Mirrored unit declines an empty wagon");
             // This platform was outside the first path, but sits on the
             // new pit side after physically mirroring the drive and receiver.
             t.setBlock(rail.south().above(),Blocks.AIR);
             car.setItem(0,new ItemStack(Items.RAW_COPPER,16));
          }).thenWaitUntil(()->t.assertTrue(station[0].tippler.step()==40 && car.countItem(Items.RAW_COPPER)==16,"Opposite twist stops at the gate"))
            .thenExecute(()->t.setBlock(bed.north(2),Blocks.AIR))
            .thenIdle(10).thenExecute(()->{
             t.assertTrue(station[0].tippler.step()==40 && car.countItem(Items.RAW_COPPER)==16,"No energy, no opening the chute");
             t.setBlock(bed.north(2),POWER_CABLE.get());
          }).thenWaitUntil(()->t.assertTrue(station[0].state()==ShuttleDockEntity.State.DEPART && t.getBlockEntity(bed.south().below(),BarrelBlockEntity.class).countItem(Items.RAW_COPPER)==16 && car.isEmpty() && l.getEntity(id)==car,"Second delivery to the opposite pit with original UUID"))
            .thenSucceed();
    }
}
