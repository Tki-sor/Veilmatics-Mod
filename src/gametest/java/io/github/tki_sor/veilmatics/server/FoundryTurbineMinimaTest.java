package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.SteamTrainProductionTest.*;
import static net.minecraft.core.Direction.*;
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

/// The installed footings provide the dimensions. External attachments do
/// not repair a missing axial section; a one-stage machine can still be legal.
@EventBusSubscriber(modid="veilmatics")
public final class FoundryTurbineMinimaTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","foundry_turbine_minima");
    @SubscribeEvent static void functions(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,FoundryTurbineMinimaTest::run));}
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),500,0,true)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(8,7,8)).above(10);
        var standard=p.south(10);var compact=p.south(5);
        var position=new ArrayList<ChunkPos>();
        for(int x=(p.getX()-8)>>4;x<=(p.getX()+18)>>4;x++)for(int z=(p.getZ()-9)>>4;z<=(p.getZ()+22)>>4;z++){
            if(l.setChunkForced(x,z,true))position.add(new ChunkPos(x,z));l.getChunk(x,z);
        }
        final SteamTrainRotor[] live={null};
        t.startSequence().thenWaitUntil(()->t.assertTrue(PowerCableBlock.loaded(l,p)!=null&&
                PowerCableBlock.loaded(l,compact)!=null&&PowerCableBlock.loaded(l,standard)!=null,"turbine assembly chunks loaded"))
        .thenExecute(()->{
            set(l,compact,TRAIN_ALTERNATOR.get().defaultBlockState().setValue(SteamTrainBlock.Port.FACE,WEST));
            put(l,compact.east(),TRAIN_IMPULSE_WHEEL.get());
            set(l,compact.east(2),TRAIN_INLET.get().defaultBlockState().setValue(SteamTrainBlock.Port.FACE,EAST));
            var old=VoxelPlant.refresh(l,compact);
            t.assertTrue(!old.formed()&&old.obstruction()!=null,"old three purchased components neither form nor advertise output");
            t.assertValueEqual(old.obstruction().pos(),compact.west(),"compact fault highlights the first available generator-end slot");

            var extended=SteamTrainDrawings.expanded(NORTH);
            t.assertTrue(extended.plan().sections().size()==8&&extended.plan().fields().size()==3&&
                    extended.raw().size()==70&&extended.raw().containsKey(new BlockPos(0,3,-3)),
                "the illustrated 13-cell side-return design is produced from its actual tall cap and field parts");
            var min=SteamTrainDrawings.build(SteamTrainDrawings.Arrangement.STARTER);
            min.raw().forEach((place,state)->set(l,p.offset(place),state));
            var plan=SteamTrainLayout.read(VoxelPlant.refresh(l,p));
            t.assertTrue(plan!=null&&plan.stages().size()==1&&plan.sections().size()==4&&plan.fields().size()==1&&plan.watts()==8000,
                "seven-cell installed profile forms with only one paid blade, without counting passive journals as output");
            var end=p.west();var field=l.getBlockState(end);
            put(l,end,Blocks.AIR);put(l,end.west(),STEAM_DUCT.get());put(l,end.west(2),SURGE_TANK.get());
            var shortBody=VoxelPlant.refresh(l,p);
            t.assertTrue(!shortBody.formed()&&shortBody.obstruction()!=null&&shortBody.obstruction().pos().equals(end),
                "six supported cells plus an exterior tube and tank cannot make seven");
            put(l,end.west(),Blocks.AIR);put(l,end.west(2),Blocks.AIR);set(l,end,field);
            min.raw().forEach((place,state)->set(l,p.offset(place),state));

            var big=SteamTrainDrawings.foundry(SOUTH);
            big.raw().forEach((place,state)->set(l,standard.offset(place),state));
            var clean=VoxelPlant.refresh(l,standard);
            t.assertTrue(clean.formed()&&SteamTrainLayout.read(clean).sections().size()==5,"rotated cast bed forms independently of axis direction");
            var obstruction=standard.south(2).east().above(2);
            put(l,obstruction,Blocks.STONE);
            var blocked=VoxelPlant.refresh(l,standard);
            t.assertTrue(!blocked.formed()&&blocked.obstruction()!=null&&blocked.obstruction().pos().equals(obstruction),
                "only the particular cover obstruction invalidates the cast profile");
            put(l,obstruction,Blocks.AIR);
            t.assertTrue(VoxelPlant.refresh(l,standard).formed(),"same castings fit again after clearing the cover");
            put(l,p.south(3),Blocks.STONE);
            t.assertTrue(VoxelPlant.refresh(l,p).formed(),"a non-overlapping maintenance alley still supports independent construction");

            var nozzle=plan.inlet().pos();var outside=plan.inlet().outside();
            var duct=nozzle.relative(outside);var boiler=duct.relative(outside);
            set(l,boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,outside.getOpposite()));
            feed(cargo(l,boiler.above()),Items.COAL,1);feed(cargo(l,boiler.relative(outside)),Items.WATER_BUCKET,1);
            put(l,duct,STEAM_DUCT.get());SteamDuctBlock.renew(l,boiler,l.getBlockState(boiler));
            SteamDuctBlock.renew(l,nozzle,l.getBlockState(nozzle));
            var tip=p.west();
            put(l,tip.above(),POWER_CABLE.get());
            put(l,tip.above(2),POWER_CABLE.get());
            var load=tip.above(3);
            put(l,load,ELECTROLYSIS_CELL.get());
            var cs=l.getBlockState(load);
            MachinePorts.resolve(l,load,cs).with(MachinePorts.Role.POWER,DOWN).write(l,load,cs);
            var finalShape=VoxelPlant.refresh(l,p);
            live[0]=SteamTrainRotor.at(l,finalShape);
            t.assertTrue(live[0]!=null&&SteamMain.select(l,nozzle,outside).take(l,false)>0,"real supply is seated on minimum train with a wired top terminal");
            var wall=l.getBlockState(p.east(2));
            var foot=p.east(2).south();
            var windingState=l.getBlockState(tip);
            t.assertTrue(wall.getCollisionShape(l,p.east(2)).bounds().maxY>1&&
                    !l.getBlockState(foot).getCollisionShape(l,foot).isEmpty()&&
                    windingState.getCollisionShape(l,tip).bounds().maxY>1,
                    "new local collision follows the raised core, side seating and upper alternator, instead of the old one-cell prism");
        }).thenIdle(15).thenExecute(()->{
            var wheel=live[0];int a=PowerCableBlock.transfer(l,p.west().above(3),DOWN,1000,4000,true);
            t.assertTrue(a==1000&&wheel.admittedJ()>0&&wheel.admittedJ()>=wheel.deliveredJ()+wheel.joules(),
                "working minimum size consumes real boiler steam and supplies a paid load");
            var foot=p.east(2).south();var state=l.getBlockState(foot);
            put(l,foot,Blocks.AIR);
            t.assertTrue(!VoxelPlant.refresh(l,p).formed()&&wheel.draw(l,1000,false,true)==0,
                "a critical missing side seat stops both model and paid work");
            set(l,foot,state);
            t.assertTrue(VoxelPlant.refresh(l,p).formed()&&SteamTrainRotor.at(l,VoxelPlant.read(l,p))==wheel,
                "replacement joins the original rotor, not a second inventory");
            System.out.println("FOUNDRY_MINIMUM one_blade=1 pressure_cells=4 valid_axis=7 delivered="+wheel.deliveredJ()+
                "J windings=top-cable-fed admitted="+wheel.admittedJ()+"J refused=compact,short-axis,obstructed-cover,missing-seat");
            for(var q:position)l.setChunkForced(q.x(),q.z(),false);
        }).thenSucceed();
    }
}
