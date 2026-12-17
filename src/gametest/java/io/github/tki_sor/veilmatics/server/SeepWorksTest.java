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
public final class SeepWorksTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","groundwater_works");
    @SubscribeEvent public static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,SeepWorksTest::works));}
    @SubscribeEvent public static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1800,0,true,Rotation.NONE,false,1,1,true,2)));}
    static void set(ServerLevel l,BlockPos p,BlockState s){l.setBlock(p,s,Block.UPDATE_ALL);}
    static void gravel(ServerLevel l,BlockPos p){
        if(l.getBlockState(p.below()).isAir())set(l,p.below(),Blocks.STONE.defaultBlockState());
        set(l,p,Blocks.GRAVEL.defaultBlockState());
    }
    static void host(ServerLevel l,BlockPos p,boolean crooked){
        var head=WELL_HEAD.get().defaultBlockState().setValue(WellGalleryBlock.FACING,EAST);set(l,p,head);
        if(!crooked)set(l,p.below(),WELL_SCREEN.get().defaultBlockState());
        else{
            for(int i=1;i<=3;i++)set(l,p.below(i),PLANT_FRAME.get().defaultBlockState());
            var low=p.below(4);set(l,low,WELL_SCREEN.get().defaultBlockState());set(l,low.east(),WELL_SCREEN.get().defaultBlockState());
            set(l,low.east().north(),WELL_SCREEN.get().defaultBlockState());
            for(var q:List.of(low,low.east(),low.east().north()))for(var f:Direction.values()){
                var n=q.relative(f);if(!(l.getBlockState(n).getBlock() instanceof VoxelPlantBlock))gravel(l,n);
            }
        }
        var tank=p.east(2);var ts=SURGE_TANK.get().defaultBlockState();set(l,tank,ts);
        MachinePorts.resolve(l,tank,ts).with(MachinePorts.Role.WATER,WEST).write(l,tank,ts);
        set(l,p.east(),FluidPipeBlock.connections(l,p.east(),FLUID_PIPE.get().defaultBlockState(),Set.of()));VoxelPlant.refresh(l,p);
    }
    static void drive(ServerLevel l,BlockPos p){
        var shaft=p.west();var wheel=p.west(2);
        set(l,shaft,SHAFT.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS,Direction.Axis.X));
        set(l,wheel,WATER_WHEEL.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS,Direction.Axis.X));
        set(l,wheel.north(3),Blocks.STONE.defaultBlockState());
        for(int n=1;n<3;n++){var ch=wheel.north(n);set(l,ch.below(),Blocks.STONE.defaultBlockState());set(l,ch.east(),Blocks.STONE.defaultBlockState());set(l,ch.west(),Blocks.STONE.defaultBlockState());set(l,ch,Blocks.AIR.defaultBlockState());}
        set(l,wheel.north(2),Blocks.WATER.defaultBlockState());
    }
    static void works(GameTestHelper t){
        var l=t.getLevel();var origin=t.absolutePos(new BlockPos(7,2,8));
        if(SeepAquifer.field(l,origin).capacity()==0){
            int x=(Math.floorDiv(origin.getX(),128)*128)+32,z=(Math.floorDiv(origin.getZ(),128)*128)+32;
            origin=new BlockPos(x,origin.getY(),z);l.getChunkAt(origin);
        }
        var field=SeepAquifer.field(l,origin);var hub=new BlockPos(field.x()*64+32,field.top(),field.z()*64+32);
        l.getChunkAt(hub);net.minecraft.server.commands.FillBiomeCommand.fill(l,hub.offset(-3,-3,-3),hub.offset(3,3,3),
                l.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS));
        var p=new BlockPos(field.x()*64+Math.clamp(Math.floorMod(origin.getX(),64),8,54),field.top()+1,field.z()*64+Math.clamp(Math.floorMod(origin.getZ(),64),8,54));var d=Math.floorMod(p.getZ(),64)<32?p.south(8):p.north(8);
        var forced=new java.util.ArrayList<net.minecraft.world.level.ChunkPos>();
        for(int x=(p.getX()-7)>>4;x<=(p.getX()+8)>>4;x++)for(int z=(p.getZ()-12)>>4;z<=(p.getZ()+12)>>4;z++){
            if(l.setChunkForced(x,z,true))forced.add(new net.minecraft.world.level.ChunkPos(x,z));l.getChunk(x,z);
        }
        l.getWeatherData().setClearWeatherTime(6000);
        l.getWeatherData().setRaining(false);l.setRainLevel(0);host(l,p,false);host(l,d,true);
        for(var side:Direction.values())if(side!=UP)set(l,p.below().relative(side),Blocks.CLAY.defaultBlockState());
        var sh=(WellGalleryEntity)l.getBlockEntity(p);var deep=(WellGalleryEntity)l.getBlockEntity(d);
        t.assertTrue(VoxelPlant.read(l,p).formed()&&VoxelPlant.read(l,d).formed(),"a point well and L-shaped gallery form independently");
        t.assertValueEqual(sh.stroke(l,true),0,"impermeable clay around the shallow screen cannot yield groundwater");
        for(var side:Direction.values())if(side!=UP)gravel(l,p.below().relative(side));
        int initial=SeepAquifer.stock(l,field),floor=field.reserve(field.top());
        t.assertValueEqual(sh.stroke(l,true),180,"five open gravel faces at twelve mB per conductivity unit");
        t.assertValueEqual(sh.stroke(l,true),0,"holding use cannot double-stroke one handle in a tick");
        var nozzle=l.getCapability(Capabilities.Fluid.BLOCK,p,EAST);t.assertTrue(nozzle!=null,"formed spout has real water");
        try(var tx=Transaction.openRoot()){t.assertValueEqual(nozzle.extract(0,FluidResource.of(Fluids.WATER),180,tx),180,"simulate emptying the paid sump");}
        t.assertValueEqual(sh.sump,180,"an aborted bucket/pipe read neither grants nor loses water");
        int[] prior={0},natural={0},returned={0};long[] stamp={0};
        t.startSequence().thenWaitUntil(()->{
            sh.stroke(l,true);sh.tick(l,l.getBlockState(p));
            t.assertTrue(SeepAquifer.stock(l,field)==floor&&sh.sump==0,"shallow drawdown: physical="+ProcessBuffer.water(l,p.east(2))+" sump="+sh.sump+" left="+SeepAquifer.stock(l,field)+" floor="+floor+" initial="+initial+" report="+sh.report(l).getString());
        }).thenExecute(()->{
            t.assertValueEqual(ProcessBuffer.water(l,p.east(2)),initial-floor,"shallow water reached the actual factory tank");
            t.assertValueEqual(sh.stroke(l,true),0,"dry shallow screen cannot keep extracting");
            t.assertValueEqual(SeepAquifer.stock(l,SeepAquifer.field(l,d)),floor,"the second well sees the same remaining aquifer");
            drive(l,d);
        }).thenWaitUntil(()->{t.assertTrue(ProcessBuffer.water(l,d.east(2))>=500,"gravity waterwheel drives the lower gallery through an actual shaft");})
        .thenExecute(()->{
            set(l,d.above(),Blocks.REDSTONE_BLOCK.defaultBlockState());set(l,p.above(),Blocks.REDSTONE_BLOCK.defaultBlockState());
            int shallow=ProcessBuffer.water(l,p.east(2)),low=ProcessBuffer.water(l,d.east(2));
            int left=SeepAquifer.stock(l,field);t.assertTrue(shallow+low+sh.sump+deep.sump+left==initial,"sum of real outlet/sump stocks and remaining deposit is conserved");
            prior[0]=left;
        }).thenExecuteAfter(32,()->{
            t.assertValueEqual(SeepAquifer.stock(l,field),prior[0],"clear weather and paused wells don't refill a zone");
            l.getWeatherData().setClearWeatherTime(0);l.getWeatherData().setRainTime(1200);l.getWeatherData().setRaining(true);l.setRainLevel(1);stamp[0]=l.getGameTime();
        }).thenExecuteAfter(48,()->{
            int now=SeepAquifer.stock(l,field),gain=now-prior[0];
            t.assertTrue(gain>=field.recharge()*2&&gain<=field.recharge()*3,"rain replenishes one shared deposit, not once per shaft: "+gain+" weather="+l.isRaining()+" climate="+l.getChunkAt(hub).getBiome(hub.getX(),hub.getY(),hub.getZ()).value().hasPrecipitation());
            System.out.println("GROUNDWATER_PASS shared="+initial+" shallow="+ProcessBuffer.water(l,p.east(2))+" mechanical="+ProcessBuffer.water(l,d.east(2))+" reserve="+prior[0]+" rainGain="+gain+" rainTicks="+(l.getGameTime()-stamp[0]));
            natural[0]=gain;
            l.getWeatherData().setClearWeatherTime(6000);l.getWeatherData().setRaining(false);l.setRainLevel(0);
            var r=p.east(4);set(l,r,WELL_RECHARGE.get().defaultBlockState().setValue(WellGalleryBlock.FACING,WEST));
            set(l,r.below(),WELL_SCREEN.get().defaultBlockState());
            for(var side:Direction.values())if(side!=UP)gravel(l,r.below().relative(side));
            VoxelPlant.refresh(l,r);
            var tank=p.east(2);var ts=l.getBlockState(tank);MachinePorts.resolve(l,tank,ts).with(MachinePorts.Role.WATER,EAST).write(l,tank,ts);
            set(l,p.east(3),FluidPipeBlock.connections(l,p.east(3),FLUID_PIPE.get().defaultBlockState(),Set.of()));
            var inlet=(WellGalleryEntity)l.getBlockEntity(r);
            var pipe=FluidLine.fromPump(l,p.east(3),WEST);var old=ProcessBuffer.get(l,tank,true);
            t.assertTrue(inlet.handle(l,EAST)==null&&inlet.handle(l,WEST)!=null&&pipe.room()==1000,"real outdoor recharge mouth faces tank; side casing does not accept water");
            int baseline=SeepAquifer.stock(l,field);int oldTank=old.waterMb();
            for(int pass=0;pass<2;pass++){
                try(var tx=Transaction.openRoot()){
                   int injected=pipe.supply(1000,tx);t.assertValueEqual(injected,1000,"one real bucket moved through a glass line");
                   t.assertValueEqual(old.handler(EAST,false).extract(0,FluidResource.of(Fluids.WATER),injected,tx),1000,"the same water left the hand pump's output tank");
                   if(pass==1)tx.commit();
                }
                if(pass==0)t.assertTrue(old.waterMb()==oldTank&&inlet.sump==0&&SeepAquifer.stock(l,field)==baseline,"aborting the transfer leaves both storage and the aquifer untouched");
            }
            // Close the source tank connection. No other supply is available for the test.
            set(l,p.east(3),Blocks.AIR.defaultBlockState());returned[0]=oldTank-old.waterMb();
            prior[0]=baseline;
        }).thenWaitUntil(()->{
            var inlet=(WellGalleryEntity)l.getBlockEntity(p.east(4));t.assertTrue(inlet.sump==0&&SeepAquifer.stock(l,field)==prior[0]+1000,"the gravel gallery restores exactly the water released by the working well's tank");
        }).thenExecute(()->{
            var tank=p.east(2);var ts=l.getBlockState(tank);MachinePorts.resolve(l,tank,ts).with(MachinePorts.Role.WATER,WEST).write(l,tank,ts);
            var old=ProcessBuffer.water(l,tank);set(l,p.above(),Blocks.AIR.defaultBlockState());
            t.assertTrue(sh.stroke(l,true)>0,"recharged water table lets the dry shallow hand pump work again");sh.tick(l,l.getBlockState(p));
            t.assertTrue(ProcessBuffer.water(l,tank)>old,"the original formerly dry well delivered recovered water into a real tank");
            System.out.println("RECHARGE_GALLERY_PASS returned="+returned[0]+" rainy="+natural[0]+" recoveredAtOldWell="+(ProcessBuffer.water(l,p.east(2))-old)+" lens="+SeepAquifer.stock(l,field));
            for(var c:forced)l.setChunkForced(c.x(),c.z(),false);
        }).thenSucceed();
    }
}
