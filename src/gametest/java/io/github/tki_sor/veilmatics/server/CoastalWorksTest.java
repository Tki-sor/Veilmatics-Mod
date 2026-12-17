package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class CoastalWorksTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","coastal_steam_effects");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,CoastalWorksTest::works));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),820,0,true,Rotation.NONE,false,1,1,true,2)));}
    static void set(ServerLevel l,BlockPos p,BlockState s){l.setBlockAndUpdate(p,s);}
    static void port(ServerLevel l,BlockPos p,Direction d,int mode){set(l,p,DESAL_PORT.get().defaultBlockState().setValue(CoastalStillBlock.Port.FACING,d).setValue(CoastalStillBlock.Port.MODE,mode));}
    private static void works(GameTestHelper t){
        var l=t.getLevel();var origin=t.absolutePos(new BlockPos(6,1,6));
        var p=new BlockPos(origin.getX(),l.getSeaLevel(),origin.getZ());var reg=l.registryAccess().lookupOrThrow(Registries.BIOME);
        FillBiomeCommand.fill(l,p.offset(-3,-3,-4),p.offset(5,2,4),reg.getOrThrow(Biomes.OCEAN));
        set(l,p,COASTAL_STILL.get().defaultBlockState());
        set(l,p.east(),FLASH_VESSEL.get().defaultBlockState());set(l,p.east(2),DISTILLER_BUNDLE.get().defaultBlockState());
        var intake=p.east().south();var out=p.east(2).south();port(l,intake,DOWN,0);port(l,out,DOWN,2);
        var fresh=p.north();port(l,fresh,NORTH,1);
        var a=intake.below();var b=out.below();set(l,a.below(),Blocks.STONE.defaultBlockState());set(l,b.below(),Blocks.STONE.defaultBlockState());
        set(l,a,Blocks.WATER.defaultBlockState());set(l,b,Blocks.WATER.defaultBlockState());
        var tube=p.north(2);var sink=p.north(3);var shell=SURGE_TANK.get().defaultBlockState();set(l,sink,shell);
        MachinePorts.resolve(l,sink,shell).with(MachinePorts.Role.WATER,SOUTH).write(l,sink,shell);
        set(l,tube,FluidPipeBlock.connections(l,tube,FLUID_PIPE.get().defaultBlockState(),java.util.Set.of()));
        var boiler=p.west();set(l,boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST));
        set(l,boiler.above(),Blocks.BARREL.defaultBlockState());set(l,boiler.west(),Blocks.BARREL.defaultBlockState());
        var coal=(BarrelBlockEntity)l.getBlockEntity(boiler.above());var water=(BarrelBlockEntity)l.getBlockEntity(boiler.west());
        var body=(DistillationBody)l.getBlockEntity(p);VoxelPlant.refresh(l,p);
        var snap=VoxelPlant.read(l,p);
        t.assertTrue(snap.formed()&&DistillationStages.survey(snap).depths()==1,"single installed effect");
        t.assertTrue(DistillationBody.marine(l,a)&&DistillationBody.marine(l,b),"both independent ocean metres exist");
        var high=p.east(2).above();set(l,high,FLASH_VESSEL.get().defaultBlockState());set(l,high.south(),DISTILLER_BUNDLE.get().defaultBlockState());
        // Reach a shell size of 5 × 3 × 3 using an offset upper walkway: no
        // solid footprint, no hidden bonus from unpaired tanks or steel frames.
        set(l,high.above(),PLANT_FRAME.get().defaultBlockState());set(l,high.above().east(),PLANT_FRAME.get().defaultBlockState());
        set(l,high.above().east(2),PLANT_FRAME.get().defaultBlockState());VoxelPlant.refresh(l,p);
        var plant=VoxelPlant.read(l,p);var bank=DistillationStages.survey(plant);
        t.assertTrue(plant.formed()&&plant.bounds().x()==5&&plant.bounds().y()==3&&plant.bounds().z()==3&&bank.depths()==2&&bank.trains().size()==1,"two distinct condenser pairs around the upper turn");
        t.startSequence().thenWaitUntil(()->{
            t.assertTrue(body.raw()>=250,"shore intake admits feed");t.assertValueEqual(body.fresh(),0,"cold salt water is not industrial freshwater");
        }).thenExecute(()->{
            coal.setItem(0,new ItemStack(Items.COAL));water.setItem(0,new ItemStack(Items.WATER_BUCKET));
        }).thenWaitUntil(()->{
            t.assertTrue(body.freshMeter()>=2000,"steam reaches both installed effects");t.assertTrue(body.returnMeter()>0,"distinct marine outfall takes real reject");
            var delivered=ProcessBuffer.get(l,sink,false);t.assertTrue(delivered!=null&&ProcessBuffer.water(l,sink)>0,"actual tank receives freshwater; coast holds "+body.fresh()+" of "+body.freshMeter());
        }).thenExecute(()->{
            var tank=ProcessBuffer.get(l,sink,false);
            t.assertTrue(coal.getItem(0).isEmpty()&&water.getItem(0).is(Items.BUCKET),"one real coal and one boiler water bucket");
            t.assertTrue(body.intakeMeter()==body.raw()+body.freshMeter()+body.brine()+body.returnMeter(),"all sea water is still held, delivered or discharged");
            t.assertTrue(body.heatMeter()-body.heat()==body.freshMeter()/200*3000,"multi-effect heat bill");
            t.assertTrue(body.freshMeter()==body.fresh()+ProcessBuffer.water(l,sink),"freshwater not duplicated");
            System.out.println("COASTAL_STILL_PASS size=5x3x3 effects="+bank.depths()+" heatJ="+body.heatMeter()+" sea="+body.intakeMeter()+" raw="+body.raw()+" delivered="+ProcessBuffer.water(l,sink)+" freshHeld="+body.fresh()+" brineHeld="+body.brine()+" outfall="+body.returnMeter());
        }).thenSucceed();
    }
}
