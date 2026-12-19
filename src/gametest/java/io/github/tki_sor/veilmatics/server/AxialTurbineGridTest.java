package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static io.github.tki_sor.veilmatics.server.SteamTrainProductionTest.*;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Both outlets are real 200 V terminals. Probing, rotating a section or
/// disconnecting the second line cannot create another boiler stroke.
@EventBusSubscriber(modid="veilmatics")
public final class AxialTurbineGridTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","axial_turbine_two_feeders");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,AxialTurbineGridTest::run));}
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),450,0,true)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(8,7,8)).above(9);
        var pins=new ArrayList<ChunkPos>();for(int x=(p.getX()-9)>>4;x<=(p.getX()+11)>>4;x++)for(int z=(p.getZ()-8)>>4;z<=(p.getZ()+9)>>4;z++){
            if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
        Works[] w={null};var second=p.west();var secondLoad=second.above(2);var firstLoad=second.west(2);
        var shaftX=net.minecraft.core.Direction.Axis.X;
        var field=TRAIN_FIELD_END.get().defaultBlockState().setValue(SteamTrainBlock.Axial.AXIS,shaftX);
        final long[] after={0,0};
        t.startSequence().thenWaitUntil(()->t.assertTrue(PowerCableBlock.activePosition(l,p.east(6))&&PowerCableBlock.activePosition(l,p.west(5))&&PowerCableBlock.activePosition(l,p.south(6).east(5))&&PowerCableBlock.activePosition(l,p.south(6).west(2)),"warm plant districts"))
          .thenExecute(()->{
            var simple=SteamTrainDrawings.build(SteamTrainDrawings.Arrangement.STARTER);
            var small=p.south(6);simple.raw().forEach((pos,state)->set(l,small.offset(pos),state));
            var rawPlan=SteamTrainLayout.read(VoxelPlant.refresh(l,small));
            t.assertTrue(simple.raw().size()==3&&rawPlan!=null&&rawPlan.stages().size()==1&&rawPlan.exhaust()==null,"three purchased parts give the starter train a real inline front journal");
            var twin=small.south();simple.raw().forEach((pos,state)->set(l,twin.offset(pos),state));
            var twinShape=VoxelPlant.refresh(l,twin);var original=VoxelPlant.refresh(l,small);
            t.assertTrue(twinShape.formed()&&original.formed()&&original.parts().size()==3&&twinShape.parts().size()==3&&
                !original.core().equals(twinShape.core()),"parallel neighbouring shaft trains have independent bearings and controllers");
            var nozzle=rawPlan.inlet().pos();var boiler=nozzle.east(2);
            set(l,boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,WEST));
            feed(cargo(l,boiler.above()),Items.COAL,1);feed(cargo(l,boiler.east()),Items.WATER_BUCKET,1);
            put(l,nozzle.east(),STEAM_DUCT.get());SteamDuctBlock.renew(l,boiler,l.getBlockState(boiler));SteamDuctBlock.renew(l,nozzle,l.getBlockState(nozzle));
            put(l,small.west(),POWER_CABLE.get());var rawLoad=small.west(2);put(l,rawLoad,ELECTROLYSIS_CELL.get());
            var consumer=l.getBlockState(rawLoad);MachinePorts.resolve(l,rawLoad,consumer).with(MachinePorts.Role.POWER,EAST).write(l,rawLoad,consumer);
            t.assertTrue(SteamMain.select(l,nozzle,EAST).take(l,false)>0,"inline steam inlet is connected to the finite wet boiler: "+SteamMain.select(l,nozzle,EAST).phase()+" "+l.getBlockState(nozzle.east()));
          }).thenIdle(12).thenExecute(()->{
            var small=p.south(6);var rawLoad=small.west(2);
            int rawWatts=PowerCableBlock.transfer(l,rawLoad,EAST,1000,4000,true);
            var rawCore=SteamTrainRotor.at(l,VoxelPlant.read(l,small));
            t.assertTrue(rawWatts==1000&&rawCore.strokes()==1&&rawCore.recoveredMb()==0,"starter drives a live cable and vents without a connected condenser: "+rawWatts+" J, admissions="+rawCore.strokes()+", returned="+rawCore.recoveredMb()+" mB; inlet="+SteamMain.select(l,small.east(2),EAST).phase()+" gen="+l.getBlockState(small)+" cable="+l.getBlockState(small.west())+" directPreview="+rawCore.draw(l,1000,false,false));
            w[0]=build(l,p,SteamTrainDrawings.Arrangement.FLOOR,t::assertTrue);
            var rotorCell=p.east(2);var shoe=rotorCell.south();var roof=rotorCell.above();var alley=shoe.south();
            var oldAlley=l.getBlockState(alley);
            set(l,shoe,TRAIN_THRUST_BEARING.get().defaultBlockState().setValue(SteamTrainBlock.Axial.AXIS,Axis.Z));
            set(l,roof,TRAIN_THRUST_BEARING.get().defaultBlockState().setValue(SteamTrainBlock.Axial.AXIS,Axis.Y));
            var width=SteamTrainLayout.read(VoxelPlant.refresh(l,p));
            t.assertTrue(width!=null&&width.assembled().contains(shoe)&&width.assembled().contains(roof)
                &&width.watts()==8000&&l.getBlockState(alley)==oldAlley,"paid side casting does not occupy alley or increase shaft rating");
            t.assertTrue(l.getBlockState(shoe).getCollisionShape(l,shoe).bounds().maxZ<.61&&l.getBlockState(roof).getCollisionShape(l,roof).bounds().maxY<.27,
                "walkable area behind the shoe and headroom above the bonnet");
            // Existing crystal works remains idle with no stock. Remove its two cables to fit a second field.
            put(l,p.west(),Blocks.AIR);put(l,p.west(2),Blocks.AIR);
            var s=VoxelPlant.refresh(l,p);t.assertValueEqual(SteamTrainLayout.read(s).watts(),8000,"one field limits even a three-cylinder train");
            t.assertValueEqual(w[0].wheel().strokes(),0L,"no demand does not open the main valve");
            var far=p.east(4);var straight=l.getBlockState(far);
            set(l,far,straight.setValue(SteamTrainBlock.Axial.AXIS,net.minecraft.core.Direction.Axis.Z));
            var broken=VoxelPlant.refresh(l,p);
            t.assertTrue(!broken.formed()&&SteamTrainLayout.problem(broken).getString().contains(Integer.toString(far.getX())),"guide identifies the actual turned bearing coordinates");
            set(l,far,straight);VoxelPlant.refresh(l,p);
            set(l,second,field);var longer=SteamTrainLayout.read(VoxelPlant.refresh(l,p));
            t.assertTrue(longer!=null&&longer.fields().size()==1&&longer.watts()==16000&&l.getBlockState(second).getValue(SteamTrainBlock.IN_MODEL),"coaxial wired field raises installed capacity, not boiler credit");
            put(l,second.west(),POWER_CABLE.get());put(l,firstLoad,ELECTROLYSIS_CELL.get());
            put(l,second.above(),POWER_CABLE.get());put(l,secondLoad,ELECTROLYSIS_CELL.get());
            // Physically connect each independent load to its own cable.
            var m=MachinePorts.Role.POWER;
            for(var a:new BlockPos[]{firstLoad,secondLoad}){var state=l.getBlockState(a);
                MachinePorts.resolve(l,a,state).with(m,a.equals(firstLoad)?EAST:DOWN).write(l,a,state);}
            // Attach a second actual boiler to the existing header on the inlet side.
            var stem=w[0].boiler().south();var extra=stem.east();
            set(l,extra,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,WEST));
            feed(cargo(l,extra.above()),Items.COAL,1);feed(cargo(l,extra.east()),Items.WATER_BUCKET,1);
            SteamDuctBlock.renew(l,extra,l.getBlockState(extra));
            t.assertValueEqual(w[0].wheel().admittedJ(),0L,"all assembly steps are free of fuel side effects");
          }).thenIdle(20).thenExecute(()->{
            var rotor=w[0].wheel();
            int a=PowerCableBlock.transfer(l,firstLoad,EAST,1000,4000,false);
            int b=PowerCableBlock.transfer(l,secondLoad,DOWN,1000,4000,false);
            t.assertTrue(a==1000&&b==1000&&rotor.strokes()==0,"both independent feeder probes see steam without burning it: "+a+"/"+b);
            int paidA=PowerCableBlock.transfer(l,firstLoad,EAST,1000,4000,true);
            int paidB=PowerCableBlock.transfer(l,secondLoad,DOWN,1000,4000,true);
            t.assertTrue(paidA==1000&&paidB==1000&&rotor.deliveredJ()==2000&&rotor.strokes()==1&&rotor.recoveredMb()==125,"one wet stroke charges the common rotor once");
            t.assertTrue(rotor.deliveredJ()+rotor.joules()+rotor.exhaustWorkJ()<=rotor.admittedJ(),"primary + exhaust + unspent work is bounded by paid steam");
            var nozzle=SteamTrainLayout.read(VoxelPlant.read(l,p)).exhaust();
            var hub=nozzle.pos().relative(nozzle.outside());
            put(l,hub,EXHAUST_TURBINE.get());
            set(l,hub.above(),FIN_BANK.get().defaultBlockState().setValue(FinBankBlock.FACING,DOWN));
            var bank=ExhaustBank.inspect(l,hub);
            t.assertTrue(bank.stage.vents()>0,"the side-facing nozzle is an actual low pressure head");
          }).thenIdle(14).thenExecute(()->{
            var rotor=w[0].wheel();var nozzle=SteamTrainLayout.read(VoxelPlant.read(l,p)).exhaust();
            var hub=nozzle.pos().relative(nozzle.outside());var secondary=ProcessBuffer.get(l,hub,false);
            int a=PowerCableBlock.transfer(l,firstLoad,EAST,4000,4000,true);
            int b=PowerCableBlock.transfer(l,secondLoad,DOWN,4000,4000,true);
            t.assertTrue(a>0&&b>0&&rotor.strokes()>1&&rotor.exhaustWorkJ()>0&&secondary.joules()==rotor.exhaustWorkJ(),
                "new paid admissions alone fill the actual side recovery wheel: "+a+"/"+b+" J; "+rotor.exhaustWorkJ()+" recovered");
            t.assertTrue(rotor.deliveredJ()+rotor.joules()+secondary.joules()<=rotor.admittedJ(),
                "two windings, common shaft and exhaust remain in the same energy balance");
            after[0]=rotor.strokes();after[1]=rotor.deliveredJ();
            put(l,second.west(),Blocks.AIR);put(l,second.above(),Blocks.AIR);
          }).thenIdle(22).thenExecute(()->{
            var rotor=w[0].wheel();
            t.assertTrue(rotor.strokes()==after[0]&&rotor.deliveredJ()==after[1]&&rotor.lift(l.getGameTime(),0)==0,"opened feeder breakers stop all power and shut the admission valve");
            System.out.println("AXIAL_TWO_FEEDERS stages=3 field=1->2 8000->16000 W delivered="+rotor.deliveredJ()+" J admitted="+rotor.admittedJ()+" J strokes="+rotor.strokes()+" returned="+rotor.recoveredMb()+" mB exhaust="+rotor.exhaustWorkJ()+" J; open cables 22 ticks no consumption; skew diagnosis checked");
            for(var pin:pins)l.setChunkForced(pin.x(),pin.z(),false);
          }).thenSucceed();
    }
}
