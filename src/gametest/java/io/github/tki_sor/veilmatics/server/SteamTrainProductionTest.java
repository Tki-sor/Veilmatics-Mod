package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;

import io.github.tki_sor.veilmatics.simulation.Expansion;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.ChunkPos;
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
public final class SteamTrainProductionTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","compound_turbine_three_works");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,SteamTrainProductionTest::run));}
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1000,0,true)));
    }

    record Works(SteamTrainDrawings.Arrangement arrangement, BlockPos origin, BlockPos cell,
                 BlockPos hull, BlockPos drain, BlockPos boiler, SteamTrainRotor wheel, Container copper, Container coal,
                 Container water, Container product, Container filings, ProcessBuffer returnWater){}
    static void set(ServerLevel l,BlockPos p,BlockState s){l.setBlock(p,s,Block.UPDATE_ALL);}
    static void put(ServerLevel l,BlockPos p,Block b){set(l,p,b.defaultBlockState());}
    static Container cargo(ServerLevel l,BlockPos p){
        put(l,p,Blocks.BARREL);return (Container)l.getBlockEntity(p);
    }
    static void feed(Container c,ItemLike i,int n){c.setItem(0,new ItemStack(i,n));c.setChanged();}
    static void supplyWater(ServerLevel l,BlockPos p,int water){
        var buf=ProcessBuffer.get(l,p,false);
        try(var tx=Transaction.openRoot()){
            if (buf==null||buf.handler(null,true).insert(0,FluidResource.of(Fluids.WATER),water,tx)!=water)
                throw new IllegalStateException("initial reagent water "+p);
            tx.commit();
        }
    }

    interface Check { void test(boolean ok,String expected); }
    static Works build(ServerLevel l,BlockPos root,SteamTrainDrawings.Arrangement a,Check check) {
        var drafting=SteamTrainDrawings.build(a);var plan=drafting.plan();
        var cap=root.offset(plan.farBearing());
        drafting.raw().forEach((p,s)->{if(!root.offset(p).equals(cap))set(l,root.offset(p),s);});
        check.test(!VoxelPlant.refresh(l,root).formed()&&!l.getBlockState(root).getValue(SteamTrainBlock.IN_MODEL),
                "before assembly, actual parts are recognisable and no casing is substituted");
        // A real independent item path remains in the open side of the offset body.
        var clear=root.offset(0,0,2);
        if(a==SteamTrainDrawings.Arrangement.OFFSET)put(l,clear,BELT.get());
        set(l,cap,drafting.raw().get(plan.farBearing()));
        var product=VoxelPlant.refresh(l,root);
        check.test(product.formed()&&l.getBlockState(root).getValue(SteamTrainBlock.IN_MODEL),
                "the live assembled mechanism hides only the represented construction parts");
        var real=SteamTrainLayout.read(product);
        check.test(real!=null&&real.blades().equals(plan.blades())&&real.steamChest().size()==plan.steamChest().size(),
                "support and galleries are derived from the placed structure");
        if(a==SteamTrainDrawings.Arrangement.OFFSET)
            check.test(l.getBlockState(clear).is(BELT.get())&&!product.parts().containsKey(clear),"empty space remains independently buildable");

        var supply=plan.inlet().outside();
        var nozzle=root.offset(plan.inlet().pos());
        var pipe=nozzle.relative(supply);var burner=pipe.relative(supply);
        set(l,burner,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,supply.getOpposite()));
        var coal=cargo(l,burner.above()); var water=cargo(l,burner.relative(supply));
        feed(coal,Items.COAL,1);feed(water,Items.WATER_BUCKET,1);
        put(l,pipe,STEAM_DUCT.get());
        SteamDuctBlock.renew(l,burner,l.getBlockState(burner));
        SteamDuctBlock.renew(l,nozzle,l.getBlockState(nozzle));
        check.test(SteamMain.select(l,nozzle,supply).take(l,false)>0,"real steam duct has both seats and a finite available boiler");

        var exhaust=plan.exhaust();
        var con=root.offset(exhaust.pos()).relative(exhaust.outside(),2);
        var roofRotation=switch(exhaust.outside().getOpposite()){
            case WEST -> Rotation.NONE;
            case NORTH -> Rotation.CLOCKWISE_90;
            case EAST -> Rotation.CLOCKWISE_180;
            case SOUTH -> Rotation.COUNTERCLOCKWISE_90;
            default -> throw new IllegalStateException("horizontal exhaust fitting required");
        };
        for(var pair:CondenserLayouts.cells(false).entrySet())
            set(l,con.offset(pair.getKey().rotate(roofRotation)),pair.getValue().rotate(roofRotation));
        VoxelPlant.refresh(l,con);
        var spur=roofRotation.rotate(SOUTH);
        var drain=con.relative(spur);
        var returned=drain.relative(spur,2);
        set(l,returned,SURGE_TANK.get().defaultBlockState());
        MachinePorts.resolve(l,returned,l.getBlockState(returned)).with(WATER,spur.getOpposite()).write(l,returned,l.getBlockState(returned));
        var returnPipe=drain.relative(spur);
        set(l,returnPipe,FluidPipeBlock.connections(l,returnPipe,FLUID_PIPE.get().defaultBlockState(),java.util.Set.of()));

        var out=plan.toInlet().getOpposite();
        var tip=plan.fields().isEmpty()?root:root.offset(plan.fields().getLast());
        var cell=tip.relative(out,3);
        for(int i=1;i<=2;i++)put(l,tip.relative(out,i),POWER_CABLE.get());
        put(l,cell,ELECTROLYSIS_CELL.get());
        var cs=l.getBlockState(cell);
        var end=out.getOpposite();
        var feedFace=end.getCounterClockWise();var reagentFace=end.getClockWise();
        var slots=MachinePorts.resolve(l,cell,cs).with(POWER,end).with(MEDIUM,UP)
                .with(FEED,feedFace).with(REAGENT,reagentFace).with(PRODUCT,DOWN).with(BYPRODUCT,out);
        check.test(slots.write(l,cell,cs),"cell's six physical port bindings");
        var copper=cargo(l,cell.relative(feedFace));var chip=cargo(l,cell.relative(reagentFace));
        feed(chip,Items.AMETHYST_SHARD,1);
        var output=cargo(l,cell.below());var filings=cargo(l,cell.relative(out));
        supplyWater(l,cell,600);
        return new Works(a,root,cell,con,drain,burner,(SteamTrainRotor)l.getBlockEntity(root),copper,coal,water,output,filings,ProcessBuffer.get(l,returned,false));
    }

    private static void run(GameTestHelper t) {
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(8,5,8)).above(8);
        var works=new ArrayList<Works>();var pins=new ArrayList<ChunkPos>();
        for(int x=(p.getX()-8)>>4;x<=(p.getX()+12)>>4;x++)for(int z=(p.getZ()-9)>>4;z<=(p.getZ()+44)>>4;z++){
            if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);
        }
        t.startSequence().thenWaitUntil(()->t.assertTrue(PowerCableBlock.activePosition(l,p)&&PowerCableBlock.activePosition(l,p.south(36)),"all real plant chunks ready")).thenExecute(()->{
            int z=0;
            for(var a:java.util.List.of(SteamTrainDrawings.Arrangement.FLOOR,SteamTrainDrawings.Arrangement.TOWER,SteamTrainDrawings.Arrangement.OFFSET)){works.add(build(l,p.south(z),a,t::assertTrue));z+=14;}
        }).thenIdle(20).thenExecute(()->{
            for(var w:works){
                t.assertTrue(w.wheel.joules()==0&&w.wheel.strokes()==0&&w.coal.countItem(Items.COAL)==1&&w.water.countItem(Items.WATER_BUCKET)==1,
                        "a dry load buys no steam in "+w.arrangement);
                feed(w.copper,Items.COPPER_INGOT,1);
            }
        }).thenExecuteAfter(52,()->{
            for(var w:works){
                var pstate=l.getBlockState(w.cell());
                var cell=ELECTROLYSIS_CELL.get();
                System.out.println("STEAM_TRAIN_ROUTE "+w.arrangement()+" "+cell.readStatus(l,w.cell(),pstate).getString()
                        +" rotor="+w.wheel.deliveredJ()+"J input="+w.wheel.admittedJ()+"J return="+w.wheel.recoveredMb()+"mB");
            }
        }).thenWaitUntil(()->{
            for(var w:works){
                t.assertValueEqual(w.product.countItem(ETCHED_CRYSTAL.get()),1,"paid production "+w.arrangement);
                t.assertValueEqual(w.filings.countItem(Items.COPPER_NUGGET),1,"physical second product "+w.arrangement);
                t.assertValueEqual(w.returnWater.waterMb(),(int)w.wheel.recoveredMb(),"actual chilled water reaches its tank "+w.arrangement);
                t.assertTrue(w.wheel.recoveredMb()==w.wheel.strokes()*Expansion.FEED_MB&&w.wheel.recoveredMb()>0
                          &&w.wheel.admittedJ()>=w.wheel.deliveredJ()+w.wheel.joules()
                          &&w.coal.isEmpty()&&w.water.countItem(Items.BUCKET)==1,"finite real bill and closed water account "+w.arrangement);
            }
        }).thenExecute(()->{
            for(var w:works)System.out.println("COMPOUND_TURBINE_PASS "+w.arrangement+": "+w.wheel.deliveredJ()+" J fed the crystal cell, "
                    +w.wheel.admittedJ()+" J of real steam, "+w.wheel.recoveredMb()+" mB cooled return.");
            for(var q:pins)l.setChunkForced(q.x(),q.z(),false);
        }).thenSucceed();
    }
}
