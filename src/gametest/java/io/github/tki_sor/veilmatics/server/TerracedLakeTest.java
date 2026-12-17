package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid="veilmatics")
public final class TerracedLakeTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","terrain_dam");
    static final Identifier SECOND=Identifier.fromNamespaceAndPath("veilmatics","dam_cascade");
    static final Identifier REACH=Identifier.fromNamespaceAndPath("veilmatics","shared_river_works");
    static final Identifier PUMPED=Identifier.fromNamespaceAndPath("veilmatics","pumped_river_storage");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->{r.register(ID,TerracedLakeTest::works);r.register(SECOND,TerracedLakeTest::cascade);r.register(REACH,TerracedLakeTest::river);r.register(PUMPED,TerracedLakeTest::storage);});}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),140,0,true,Rotation.NONE,false,1,1,true,2)));}
    @SubscribeEvent public static void more(RegisterGameTestsEvent e){e.registerTest(SECOND,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,SECOND),new TestData<>(e.registerEnvironment(SECOND),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),380,0,true,Rotation.NONE,false,1,1,true,2)));}
    @SubscribeEvent public static void storeTest(RegisterGameTestsEvent e){e.registerTest(PUMPED,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,PUMPED),new TestData<>(e.registerEnvironment(PUMPED),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),160,0,true,Rotation.NONE,false,1,1,true,2)));}
    static void storage(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(7,4,7));var u=p.above(8);
        var low=build(l,p);var high=build(l,u);var wet=FluidResource.of(Fluids.WATER);
        var socket=p.west().above();var service=DAM_INTAKE.get().defaultBlockState().setValue(DamPlant.Intake.FACING,WEST).setValue(DamPlant.Intake.DRAW,true);
        set(l,socket,service);VoxelPlant.refresh(l,p);
        var fill=ReservoirEntity.intake(l,p.west(),WEST);try(var tx=Transaction.openRoot()){t.assertValueEqual(fill.insert(0,wet,5000,tx),5000,"five buckets into lower basin");tx.commit();}
        var draw=ReservoirEntity.intake(l,socket,WEST);t.assertValueEqual(draw.available(),1000,"high strainer leaves lower bench in place");
        try(var tx=Transaction.openRoot()){t.assertValueEqual(draw.extract(0,wet,5000,tx),1000,"simulate the wet part above the strainer");}
        t.assertValueEqual(low.volume(),5000,"aborted draw keeps the five buckets");t.assertValueEqual(low.sent(),0,"a preview is not a delivered litre");
        var input=FluidLine.intake(l,socket,WEST);var self=FluidLine.fromPump(l,p.west(),WEST);t.assertTrue(input.sharesCircuit(self),"two ports on one reservoir cannot be a pumped-storage loop");
        var relay=socket.west();var rs=RELAY_PUMP.get().defaultBlockState().setValue(RelayPumpBlock.FACING,WEST);
        set(l,relay,rs);MachinePorts.resolve(l,relay,rs).with(MachinePorts.Role.WATER,EAST).with(MachinePorts.Role.PRODUCT,WEST).write(l,relay,rs);
        var pipes=new ArrayList<BlockPos>();for(int i=1;i<=8;i++)pipes.add(p.west(3).above(i));pipes.add(u.west(2));
        for(var q:pipes)set(l,q,FLUID_PIPE.get().defaultBlockState());for(var q:pipes)set(l,q,FluidPipeBlock.connections(l,q,l.getBlockState(q),Set.of()));
        var delivery=FluidLine.makeup(l,relay.west(),EAST);int unit=input.relayPrice(delivery,relay,250);
        t.assertTrue(unit>io.github.tki_sor.veilmatics.simulation.RelayGear.J_PER_MB,"eight-block rise has a real extra energy cost; price="+unit+" room="+delivery.room());
        t.assertTrue(RelayPumpBlock.cycle(l,relay,rs,true)!=RelayPumpBlock.Phase.FLOW,"no grid supply, no transfer");t.assertValueEqual(high.volume(),0,"upper reservoir is still empty");
        int paid=1000*unit;t.assertTrue(EnergyBuffer.storeJ(l,relay,rs,paid),"finite electrical charge for the fixture");
        for(int i=0;i<5;i++){var phase=RelayPumpBlock.cycle(l,relay,rs,true);HydraulicDrive.publishRelay(l,relay,rs,phase);}
        t.assertValueEqual(((HydraulicDrive)l.getBlockEntity(relay)).recent(l.getGameTime()),1000,"meter counts actual water, not the higher electrical bill");
        t.assertValueEqual(high.volume(),1000,"one bucket actually reaches the upper reservoir");t.assertValueEqual(low.volume(),4000,"below-strainer water cannot be pumped");
        t.assertValueEqual(EnergyBuffer.storedJ(l,relay,rs),0,"charged electrical work consumed exactly once");t.assertValueEqual(low.sent(),1000,"verified withdrawal, not a prediction");
        System.out.println("PUMPED_STORAGE_PASS 8-block rise, power="+paid+"J upper="+high.volume()+" lower="+low.volume()+" reserved="+(low.volume()-draw.available()));t.succeed();
    }

    @SubscribeEvent public static void riverTest(RegisterGameTestsEvent e){e.registerTest(REACH,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,REACH),new TestData<>(e.registerEnvironment(REACH),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),180,0,true,Rotation.NONE,false,1,1,true,2)));}
    static void river(GameTestHelper t){
        var l=t.getLevel();var origin=t.absolutePos(new BlockPos(6,1,7));var wet=origin.atY(l.getSeaLevel()-1);
        // In a normal river the low socket admits natural flow. Vanilla's dedicated
        // GameTest flat world instead sets its river surface to the actual build
        // minimum: a closed pond cannot have a bottom there. A real river pump
        // must lift its supply to the second, higher piece of ground in that world.
        boolean elevated=wet.getY()<=l.getMinY();
        var p=elevated?wet.east(3).above(3):wet.east(2);
        net.minecraft.server.commands.FillBiomeCommand.fill(l,wet.offset(-6,0,-5),wet.offset(6,6,5),l.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(net.minecraft.world.level.biome.Biomes.RIVER));
        var dam=build(l,p);set(l,wet,Blocks.WATER.defaultBlockState());
        t.assertTrue(RiverReach.source(l,wet),"actual river source at its natural surface");
        var tap=wet.south();var pump=RIVER_PUMP.get().defaultBlockState().setValue(RiverPumpBlock.FACING,EAST);
        set(l,tap,pump);MachinePorts.resolve(l,tap,pump).with(MachinePorts.Role.MEDIUM,NORTH).with(MachinePorts.Role.FEED,WEST).with(MachinePorts.Role.PRODUCT,EAST).write(l,tap,pump);
        set(l,tap.west(),Blocks.BARREL.defaultBlockState());set(l,tap.east(),Blocks.BARREL.defaultBlockState());
        var rear=(net.minecraft.world.Container)l.getBlockEntity(tap.west());var out=(net.minecraft.world.Container)l.getBlockEntity(tap.east());
        var bucket=net.minecraft.world.item.Items.BUCKET;var waterBucket=net.minecraft.world.item.Items.WATER_BUCKET;
        rear.setItem(0,new net.minecraft.world.item.ItemStack(bucket,12));
        var gate=l.getBlockState(p);int before=RiverReach.available(l,wet);
        t.assertValueEqual(before,RiverReach.DEPTH_MB,"undrawn reach");dam.step(l,gate);dam.step(l,gate);
        if(elevated){
            t.assertValueEqual(dam.volume(),0,"water cannot reach the raised basin on its own");
            var fill=wet.above();var head=RIVER_PUMP.get().defaultBlockState().setValue(RiverPumpBlock.FACING,NORTH);
            set(l,fill,head);MachinePorts.resolve(l,fill,head).with(MachinePorts.Role.MEDIUM,DOWN).with(MachinePorts.Role.PRODUCT,UP).write(l,fill,head);
            var pipes=java.util.List.of(fill.above(),fill.above(2),p.west(2));
            for(var q:pipes)set(l,q,FLUID_PIPE.get().defaultBlockState());for(var q:pipes)set(l,q,FluidPipeBlock.connections(l,q,l.getBlockState(q),Set.of()));
            int paid=125*io.github.tki_sor.veilmatics.simulation.Electrical.PUMP_J_PER_MB;EnergyBuffer.storeJ(l,fill,head,paid);
            RIVER_PUMP.get().tick(head,l,fill,net.minecraft.util.RandomSource.create(1));
            t.assertValueEqual(EnergyBuffer.storedJ(l,fill,head),0,"real pump paid for the water lifted to the basin");
        }
        t.assertValueEqual(dam.volume(),125,"first river delivery reaches the actual dam");
        int j=io.github.tki_sor.veilmatics.simulation.Electrical.PUMP_J;
        for(int i=0;i<12;i++){t.assertTrue(EnergyBuffer.storeJ(l,tap,pump,j),"test supplies one finite electrical stroke"); RIVER_PUMP.get().tick(pump,l,tap,net.minecraft.util.RandomSource.create(4));}
        int buckets=0;for(int i=0;i<out.getContainerSize();i++)if(out.getItem(i).is(waterBucket))buckets+=out.getItem(i).getCount();
        int left=RiverReach.available(l,wet);t.assertValueEqual(buckets,11,"only eleven buckets can be taken beside the dam");
        t.assertValueEqual(left,875,"pump and dam draw from same local supply");t.assertValueEqual(rear.getItem(0).getCount(),1,"the rejected bucket is not consumed");
        t.assertTrue(EnergyBuffer.storedJ(l,tap,pump)==j,"no energy spent on rejected bucket");
        t.assertTrue(dam.volume()+1000*buckets+left==before,"source + two actual deliveries conserve water");
        var meter=l.getGameTime();set(l,tap.above(),Blocks.REDSTONE_BLOCK.defaultBlockState());set(l,p.west().above(),Blocks.REDSTONE_BLOCK.defaultBlockState());
        t.startSequence().thenExecuteAfter(12,()->{int refilled=RiverReach.available(l,wet);
            t.assertValueEqual(refilled,left+(int)(l.getGameTime()-meter)*RiverReach.RECOVERY_MB,"unused river flow recovers with elapsed ticks, not with number of machines");
            t.assertValueEqual(dam.volume(),125,"blocked natural intake consumes no further inflow");t.assertTrue(RiverReach.source(l,wet),"natural source is not removed");
            System.out.println("SHARED_RIVER_PASS dam=125 pumpBuckets=11 left=875 refreshed="+refilled);
        }).thenSucceed();
    }
    static void cascade(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(6,9,7));var lower=p.offset(2,-5,12);
        var high=build(l,p);var low=build(l,lower);
        var in=ReservoirEntity.intake(l,p.west(),WEST);
        try(var tx=Transaction.openRoot()){t.assertValueEqual(in.insert(0,FluidResource.of(Fluids.WATER),10000,tx),10000,"upstream fill");tx.commit();}
        var shaft=p.south();for(int d=0;d<=3;d++)set(l,shaft.below(d),PENSTOCK.get().defaultBlockState());
        var closed=shaft.below();set(l,closed,l.getBlockState(closed).setValue(PenstockBlock.SHUT,true));
        var rp=shaft.below(3).south();var rs=HEAD_RUNNER.get().defaultBlockState().setValue(HeadRunnerBlock.FACING,SOUTH);set(l,rp,rs);
        MachinePorts.resolve(l,rp,rs).with(MachinePorts.Role.WATER,NORTH).with(MachinePorts.Role.PRODUCT,SOUTH).write(l,rp,rs);
        // A real tail descends to the separate downhill inlet west of the lower dam.
        var start=rp.south();var pipes=new ArrayList<BlockPos>();pipes.add(start);pipes.add(start.below());
        for(int z=3;z<=12;z++)pipes.add(p.offset(0,-5,z));
        for(var q:pipes)set(l,q,FLUID_PIPE.get().defaultBlockState());
        for(var q:pipes)set(l,q,FluidPipeBlock.connections(l,q,l.getBlockState(q),Set.of()));
        set(l,p,l.getBlockState(p).setValue(DamPlant.Gate.OPENING,3));var spindle=(HeadRunnerBlock.Spindle)l.getBlockEntity(rp);
        t.startSequence().thenExecuteAfter(30,()->{
            t.assertValueEqual(high.volume(),10000,"shut downcomer does not consume reservoir water");t.assertValueEqual(spindle.joules(),0,"shut pressure pipe cannot mint work");
            set(l,closed,l.getBlockState(closed).setValue(PenstockBlock.SHUT,false));
        }).thenWaitUntil(()->{t.assertTrue(low.volume()>=288,"lower reservoir actually receives upper discharge; in "+high.volume()+" low "+low.volume()+" power "+spindle.joules());})
        .thenExecute(()->{
            t.assertTrue(high.volume()+low.volume()==10000,"two reservoirs conserve the paid water");
            t.assertTrue(spindle.joules()>0&&spindle.joules()<=low.volume(),"shaft paid only for final delivery");
            t.assertValueEqual(high.sent(),low.volume(),"upstream release equals downstream inventory");
            System.out.println("TERRAIN_CASCADE_PASS 4 real penstocks; upper="+high.volume()+" lower="+low.volume()+" paidJ="+spindle.joules()+" total=10000");
        }).thenSucceed();
    }
    public static void set(ServerLevel l,BlockPos p,BlockState s){l.setBlockAndUpdate(p,s);}
    public static ReservoirEntity build(ServerLevel l,BlockPos p){
        // Precisely seven accessible high cells and four low cells, not the
        // rectangular bounding volume (the northern ledge narrows by two).
        var rock=Blocks.STONE.defaultBlockState();var air=Blocks.AIR.defaultBlockState();
        for(int y=-1;y<=1;y++)for(int x=-3;x<=3;x++)for(int z=-4;z<=0;z++)set(l,p.offset(x,y,z),rock);
        for(int x=-1;x<=0;x++)for(int z=-2;z<=-1;z++)set(l,p.offset(x,0,z),air);
        for(int x=-1;x<=1;x++)for(int z=-2;z<=-1;z++)set(l,p.offset(x,1,z),air);
        set(l,p.offset(0,1,-3),air);
        set(l,p,RESERVOIR_GATE.get().defaultBlockState().setValue(DamPlant.Gate.FACING,SOUTH));
        set(l,p.above(),DAM_CREST.get().defaultBlockState());set(l,p.east(),DAM_WALL.get().defaultBlockState());
        set(l,p.west(),DAM_INTAKE.get().defaultBlockState().setValue(DamPlant.Intake.FACING,WEST));VoxelPlant.refresh(l,p);
        return (ReservoirEntity)l.getBlockEntity(p);
    }
    public static void works(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(6,6,7));var e=build(l,p);var shape=VoxelPlant.read(l,p);var c=e.chart(l,shape);
        t.assertTrue(shape.formed(),"real masonry holds one gate and crest");
        t.assertValueEqual(c.capacity(),11000,"four low cells and seven high cells");
        set(l,p.offset(-1,1,-3),Blocks.AIR.defaultBlockState());set(l,p.offset(1,1,-3),Blocks.AIR.defaultBlockState());
        ReservoirWatch.changed(l,p.offset(1,1,-3));c=e.chart(l,shape);t.assertValueEqual(c.capacity(),13000,"dig two real cells");
        t.assertValueEqual(e.volume(),0,"digging does not conjure water");
        var port=ReservoirEntity.intake(l,p.west(),WEST);var water=FluidResource.of(Fluids.WATER);
        try(var tx=Transaction.openRoot()){t.assertValueEqual(port.insert(0,water,10000,tx),10000,"uncommitted intake simulates actual room");}
        t.assertValueEqual(e.volume(),0,"aborted intake leaves no water");
        try(var tx=Transaction.openRoot()){t.assertValueEqual(port.insert(0,water,10000,tx),10000,"receive ten paid buckets");tx.commit();}
        var tank=p.south(2);var ts=SURGE_TANK.get().defaultBlockState();set(l,tank,ts);
        MachinePorts.resolve(l,tank,ts).with(MachinePorts.Role.WATER,NORTH).write(l,tank,ts);
        set(l,p.south(),FluidPipeBlock.connections(l,p.south(),FLUID_PIPE.get().defaultBlockState(),Set.of()));
        var gate=l.getBlockState(p).setValue(DamPlant.Gate.OPENING,3);set(l,p,gate);e.step(l,gate);
        t.assertValueEqual(ProcessBuffer.water(l,tank),288,"one actual gravity stroke into ordinary tank");
        var closed=gate.setValue(DamPlant.Gate.OPENING,0);set(l,p,closed);
        // Cut a real rim slot connecting upper pool to the valve's tail
        // square. The lower stone wall remains: no all-or-nothing reset.
        for(int z=-2;z<=1;z++)set(l,p.offset(2,1,z),Blocks.AIR.defaultBlockState());
        set(l,p.offset(1,1,1),Blocks.AIR.defaultBlockState());set(l,p.offset(0,1,1),Blocks.AIR.defaultBlockState());
        ReservoirWatch.changed(l,p.offset(2,1,0));e.step(l,closed);
        t.assertValueEqual(e.volume(),4000,"breach drains upper bench only");
        t.assertValueEqual(e.overflow(),5712L,"escaped water accounted once");
        t.assertTrue(e.sent()+e.volume()+e.overflow()==10000,"source = bank + destination + spill");
        System.out.println("TERRACED_LAKE_PASS 11000->13000 paid=10000 retained="+e.volume()+" actual_pipe="+e.sent()+" overflow="+e.overflow());
        t.succeed();
    }
}
