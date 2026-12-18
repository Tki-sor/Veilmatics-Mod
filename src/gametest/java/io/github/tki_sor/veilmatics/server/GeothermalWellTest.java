package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.Expansion;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class GeothermalWellTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"geothermal_doublet");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,GeothermalWellTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),4000,0,true)));}
    record Yard(ServerLevel l,BlockPos p,Map<BlockPos,BlockState> initial){
        void set(BlockPos q,BlockState s){initial.putIfAbsent(q,l.getBlockState(q));l.setBlockAndUpdate(q,s);}
        void set(BlockPos q,Block b){set(q,b.defaultBlockState());}
        void tube(int x,int y,int z){set(p.offset(x,y,z),GEOTHERMAL_CASING.get());}
        void pipe(int x,int z){set(p.offset(x,0,z),STEAM_DUCT.get().defaultBlockState().setValue(SteamDuctBlock.PROPERTY_BY_DIRECTION.get(WEST),true).setValue(SteamDuctBlock.PROPERTY_BY_DIRECTION.get(EAST),true));}
        void bed(BlockPos q){set(q.below(),Blocks.STONE);set(q.south(),Blocks.STONE);}
        void plumb(){set(p,GEOTHERMAL_WELLHEAD.get().defaultBlockState().setValue(GeothermalWell.FEED,NORTH));
            set(p.east(),PLANT_FRAME.get());set(p.east(2),WELL_STEAM_VALVE.get().defaultBlockState().setValue(GeothermalWell.OUT,EAST));
            for(int x=0;x<=2;x+=2){tube(x,-1,0);for(int z=0;z<=2;z++)tube(x,-2,z);}
            var q=p.offset(1,-2,2);set(q,BORE_EXCHANGER.get());for(var d:new Direction[]{UP,DOWN,NORTH,SOUTH})set(q.relative(d),Blocks.AIR);
            pipe(3,0);set(p.east(4),STEAM_ENGINE.get().defaultBlockState().setValue(SteamEngineBlock.FACING,EAST));
        }
        void extend(){for(int x=0;x<=2;x+=2){for(int z=3;z<=4;z++)tube(x,-2,z);tube(x,-3,4);tube(x,-4,4);}
            var q=p.offset(1,-4,4);set(q,BORE_EXCHANGER.get());bed(q);
            tube(3,-4,4);for(int y=-4;y<0;y++)tube(4,y,4);
            set(p.offset(4,0,4),WELL_STEAM_VALVE.get().defaultBlockState().setValue(GeothermalWell.OUT,EAST));
        }
        void restore(){for(var e:new ArrayList<>(initial.entrySet()).reversed())l.setBlockAndUpdate(e.getKey(),e.getValue());}
    }
    static BlockPos site(ServerLevel l,BlockPos center){
        int cx=Math.floorDiv(center.getX(),64)+7,cz=Math.floorDiv(center.getZ(),64)+18;
        for(int i=0;i<96;i++){
            var p=new BlockPos((cx+i%12)*64+5,0,(cz+i/12)*64+4);var f=FormationHeat.at(l.getSeed(),p);
            if(f.quality()==3)return p.atY(f.top()+2);
        }throw new IllegalStateException("No hot district found locally");
    }
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=site(l,t.absolutePos(BlockPos.ZERO));var y=new Yard(l,p,new LinkedHashMap<>());
        var field=FormationHeat.at(l.getSeed(),p);var v=p.east(2);var v2=p.offset(4,0,4);var rock=p.offset(1,-2,2);
        var press=p.east(6);var src=press.south();var sink=press.north();
        var tickets=new ArrayList<ChunkPos>();int cx=p.getX()>>4,cz=p.getZ()>>4;
        for(int x=cx-1;x<=cx+1;x++)for(int z=cz-1;z<=cz+1;z++){if(l.setChunkForced(x,z,true))tickets.add(new ChunkPos(x,z));l.getChunk(x,z);}
        t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,p),"geothermal field ticks"))
        .thenExecute(()->{
            y.plumb();var shape=VoxelPlant.refresh(l,p);t.assertTrue(shape.formed()&&shape.bounds().x()==3&&shape.bounds().z()==3&&shape.bounds().y()==3,"actual three-dimensional doublet");
            var water=l.getCapability(Capabilities.Fluid.BLOCK,p,NORTH);t.assertTrue(water!=null,"physical front feed");
            try(var tx=Transaction.openRoot()){t.assertValueEqual(water.insert(0,FluidResource.of(Fluids.WATER),1000,tx),1000,"one bucket through external water face");tx.commit();}
            t.assertTrue(SteamMain.select(l,p.east(4),WEST).take(l,true)==0,"bare shoe in air not a heat source");
            t.assertValueEqual(ProcessBuffer.water(l,p),1000,"no work, no water charged");y.bed(rock);
            var main=SteamMain.select(l,p.east(4),WEST);t.assertTrue(main.take(l,false)==Expansion.EXPANDED_J,"legal two-leg circuit through real steam pipe");
            try(var held=ProcessBuffer.reserveWater(l,p,125)){t.assertTrue(held!=null&&main.take(l,false)==0&&main.take(l,true)==0,"a reserved water tank cannot offer a second steam stroke");}
            y.set(v.above(),Blocks.REDSTONE_BLOCK);t.assertValueEqual(main.take(l,false),0,"valve emergency stop reports no available steam");y.set(v.above(),Blocks.AIR);
            t.assertValueEqual(FormationHeat.available(l,field),field.capacity(),"a preview neither pays heat nor primes credit");
            y.tube(1,-2,0);VoxelPlant.refresh(l,p);
            t.assertTrue(main.take(l,true)==0,"shorted casing cannot feed a cached steam request");
            t.assertValueEqual(ProcessBuffer.water(l,p),1000,"badly plumbed well does not consume water");
            y.set(p.offset(1,-2,0),Blocks.AIR);VoxelPlant.refresh(l,p);
            y.set(src,Blocks.BARREL);y.set(sink,Blocks.BARREL);((Container)l.getBlockEntity(src)).setItem(0,new ItemStack(Items.IRON_INGOT));
            y.set(p.east(5),SHAFT.get().defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS,Direction.Axis.X));
            y.set(press,MECHANICAL_PRESS.get().defaultBlockState().setValue(MechanicalPressBlock.FACING,NORTH));
        }).thenWaitUntil(()->{var c=MechanicalPressBlock.inventory(l,sink);t.assertTrue(c!=null&&c.countItem(IRON_PLATE.get())==1,"real geothermal steam drives existing press");})
        .thenExecute(()->{
            t.assertValueEqual(ProcessBuffer.water(l,p),875,"one ordinary plate used one 125 mB stroke");
            t.assertValueEqual(ProcessBuffer.get(l,p.east(4),false).joules(),1400,"5000 J supplied minus 3600 J mechanical work");
            t.assertTrue(((Container)l.getBlockEntity(src)).isEmpty(),"no synthetic ingot return");
            y.extend();var enlarged=VoxelPlant.refresh(l,p);t.assertTrue(enlarged.formed()&&enlarged.bounds().x()==5&&enlarged.bounds().y()==5&&enlarged.bounds().z()==5&&enlarged.parts().size()<55,"existing player core, asymmetric 5x5x5 underground field, no solid cuboid");
        }).thenExecuteAfter(110,()->{
            var h=FormationHeat.available(l,field);var first=SteamMain.select(l,v.east(),WEST);
            // Directly demand from separate physical valves in the same tick. Both
            // use the same reservoir; two mouths cannot spend one shoe twice.
            t.assertTrue(first.take(l,true)==5000,"first rock pocket paid");
            int n=SteamMain.select(l,v2.east(),WEST).take(l,true);
            t.assertValueEqual(n,5000,"new physically distinct rock pocket supplies simultaneous second valve");
            t.assertValueEqual(first.take(l,true),0,"third request cannot consume a spent pocket");
            t.assertValueEqual(h-FormationHeat.available(l,field),10000,"different bores draw on one real district heat bank");
            t.assertValueEqual(ProcessBuffer.water(l,p),625,"three total strokes, exactly 375 mB");
            System.out.println("VEIL_GEOWELL: natural thermal district, 3x3x3 U-well to original steam main/crank/press: one ingot -> one iron plate, 125 mB and 5000 J (1400 J left after pressing). A broken rock contact or shortcut supplied nothing. Rebuilt same core as irregular 5x5x5 with a second subsurface pocket; two simultaneous paid outlets used 250 mB / 10000 J, third refused.");
            y.restore();for(var c:tickets)l.setChunkForced(c.x(),c.z(),false);
        }).thenSucceed();
    }
}
