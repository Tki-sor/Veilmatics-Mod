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
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->{r.register(ID,TerracedLakeTest::works);r.register(SECOND,TerracedLakeTest::cascade);});}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),140,0,true,Rotation.NONE,false,1,1,true,2)));}
    @SubscribeEvent public static void more(RegisterGameTestsEvent e){e.registerTest(SECOND,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,SECOND),new TestData<>(e.registerEnvironment(SECOND),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),380,0,true,Rotation.NONE,false,1,1,true,2)));}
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
