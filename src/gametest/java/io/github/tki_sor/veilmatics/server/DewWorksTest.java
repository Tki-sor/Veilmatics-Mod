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
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid="veilmatics")
public final class DewWorksTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","atmospheric_waterworks");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,DewWorksTest::works));}
    @SubscribeEvent public static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),180,0,true,Rotation.NONE,false,1,1,true,2)));}
    record Yard(BlockPos core,BlockPos port,BlockPos ch,BlockPos fin,BlockPos spare,BlockPos bank,BlockPos tank){
        WaterworksEntity store(ServerLevel l){return (WaterworksEntity)l.getBlockEntity(core);}
        int energy(ServerLevel l){return EnergyBuffer.storedJ(l,bank,l.getBlockState(bank));}
        int delivered(ServerLevel l){return ProcessBuffer.water(l,tank);}
        int water(ServerLevel l){return store(l).volume()+delivered(l);}
        void battery(ServerLevel l){if(!EnergyBuffer.storeJ(l,bank,l.getBlockState(bank),16000))throw new AssertionError("empty battery must accept 16 kJ");}
    }
    static void set(ServerLevel l,BlockPos p,BlockState s){l.setBlock(p,s,Block.UPDATE_ALL);}
    static Yard install(ServerLevel l,BlockPos core,ResourceKey<net.minecraft.world.level.biome.Biome> biome){
        net.minecraft.server.commands.FillBiomeCommand.fill(l,core.offset(-6,-6,-6),core.offset(6,6,6),l.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(biome));
        var ch=core.west();var fin=ch.north();var spare=core.east().north();var bank=ch.west(2);var port=core.below();var tank=port.east(2);
        set(l,core,WATERWORKS_CORE.get().defaultBlockState());set(l,core.east(),VESSEL_CHAMBER.get().defaultBlockState());
        set(l,port,VESSEL_PORT.get().defaultBlockState().setValue(WaterworksBlock.Port.FACING,EAST).setValue(WaterworksBlock.Port.OUTLET,true));
        set(l,fin,DEW_COIL.get().defaultBlockState());set(l,ch,DEW_CHILLER.get().defaultBlockState());set(l,spare,DEW_COIL.get().defaultBlockState());
        set(l,bank,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,EAST));set(l,ch.west(),POWER_CABLE.get().defaultBlockState());
        var ts=SURGE_TANK.get().defaultBlockState();set(l,tank,ts);MachinePorts.resolve(l,tank,ts).with(MachinePorts.Role.WATER,WEST).write(l,tank,ts);
        set(l,port.east(),FluidPipeBlock.connections(l,port.east(),FLUID_PIPE.get().defaultBlockState(),Set.of()));VoxelPlant.refresh(l,core);
        return new Yard(core,port,ch,fin,spare,bank,tank);
    }
    static void works(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(6,16,6));var q=p.east(24);
        var forced=new ArrayList<net.minecraft.world.level.ChunkPos>();
        for(int x=(p.getX()-8)>>4;x<=(q.getX()+8)>>4;x++)for(int z=(p.getZ()-8)>>4;z<=(p.getZ()+8)>>4;z++){
            if(l.setChunkForced(x,z,true))forced.add(new net.minecraft.world.level.ChunkPos(x,z));l.getChunk(x,z);}
        var dry=install(l,p,net.minecraft.world.level.biome.Biomes.DESERT);var wet=install(l,q,net.minecraft.world.level.biome.Biomes.JUNGLE);
        t.assertTrue(VoxelPlant.read(l,p).formed()&&VoxelPlant.read(l,q).formed(),"two independent waterworks, each with one coupled and one isolated fin");
        int[] climate=new int[2];
        int[] old={0,0,0};BlockPos[] cover={wet.fin.north(),wet.fin.east(),wet.fin.west()};
        t.startSequence().thenExecuteAfter(16,()->{
            l.getWeatherData().setClearWeatherTime(0);l.getWeatherData().setRainTime(1200);l.getWeatherData().setRaining(true);l.getWeatherData().setThundering(false);l.setRainLevel(1);
            climate[0]=DewRecovery.moisture(l,dry.fin);climate[1]=DewRecovery.moisture(l,wet.fin);
            t.assertTrue(climate[0]==1&&climate[1]==io.github.tki_sor.veilmatics.simulation.DewCycle.WET,"native desert and rainy jungle yield different intake moisture");
            t.assertValueEqual(dry.water(l)+wet.water(l),0,"empty tanks and dead power lines cannot produce water");dry.battery(l);wet.battery(l);
        }).thenExecuteAfter(42,()->{
            int a=dry.water(l),b=wet.water(l);
            System.out.println("DEW_INSPECT start="+climate[0]+"/"+climate[1]+" end="+DewRecovery.moisture(l,dry.fin)+"/"+DewRecovery.moisture(l,wet.fin)+" rain="+l.isRaining()+" mB="+a+"/"+b+" pipe="+dry.delivered(l)+"/"+wet.delivered(l)+" balances="+dry.energy(l)+"/"+wet.energy(l)+" prepay="+dry.store(l).dewCredit()+"/"+wet.store(l).dewCredit()+" active="+wet.store(l).dewReport(wet.ch).getString());
            t.assertTrue(a>0&&b>a*2,"wetter climate should collect more in same time: dry="+a+" humid="+b);
            t.assertValueEqual(16000-dry.energy(l),a*DewRecovery.cost(climate[0])+dry.store(l).dewCredit(),"desert physical water matches actual energy consumed");
            t.assertValueEqual(16000-wet.energy(l),b*DewRecovery.cost(climate[1])+wet.store(l).dewCredit(),"humid physical water matches actual energy consumed");
            t.assertTrue(wet.delivered(l)>0&&dry.delivered(l)>0,"accepted through the original low wall outlet, glass pipe and factory tank");
            t.assertTrue(!l.getBlockState(wet.spare).getValue(DewParts.Coil.WET)&&l.getBlockState(wet.fin).getValue(DewParts.Coil.WET),"the fin attached only through the shell remains dry");
            for(var n:cover)set(l,n,Blocks.STONE.defaultBlockState());old[0]=wet.water(l);old[1]=wet.energy(l);old[2]=a;
        }).thenExecuteAfter(30,()->{
            t.assertValueEqual(wet.water(l),old[0],"boxing in the three air faces stops condensate");t.assertValueEqual(wet.energy(l),old[1],"blocked fins don't draw power");
            t.assertTrue(!l.getBlockState(wet.fin).getValue(DewParts.Coil.WET),"coil dries after condensation stops");
            for(var n:cover)set(l,n,Blocks.AIR.defaultBlockState());
            // A fitted shaft selects mechanical drive even if electrical power remains available.
            set(l,wet.ch.above(),SHAFT.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS,Direction.Axis.Y));
        }).thenExecuteAfter(15,()->{
            t.assertValueEqual(wet.energy(l),old[1],"stalled physical shaft does not secretly use grid power");t.assertValueEqual(wet.water(l),old[0],"bare dead shaft never manufactures water");
            set(l,wet.ch.above(),Blocks.AIR.defaultBlockState());
        }).thenExecuteAfter(20,()->{
            t.assertTrue(wet.water(l)>old[0]&&wet.energy(l)<old[1],"removing dead shaft restores real grid intake");
            System.out.println("DEW_WORKS_PASS desertGrade="+climate[0]+" humidGrade="+climate[1]+" firstDry="+old[2]+" firstHumid="+old[0]+" storedPlusPiped="+wet.water(l)+" delivered="+wet.delivered(l)+" remainingJ="+wet.energy(l)+" dryCost="+DewRecovery.cost(climate[0])+" wetCost="+DewRecovery.cost(climate[1]));
            l.getWeatherData().setRaining(false);l.setRainLevel(0);for(var f:forced)l.setChunkForced(f.x(),f.z(),false);
        }).thenSucceed();
    }
}
