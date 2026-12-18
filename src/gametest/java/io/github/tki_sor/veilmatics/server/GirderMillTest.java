package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Machine its own longer span. No spare structural girder or paid product in inventory.
@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class GirderMillTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"machine_its_own_girders");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,GirderMillTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1150,0,true)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(4,4,4));var core=p.below(2);var bed=core.east();var tail=bed.south(3);
        TraverseGameTests.put(l,core,PRECISION_WORKS.get());TwinRunwayTest.buildBridge(l,p,EAST,2,PROFILE_SPINDLE.get());
        for(int z=0;z<=3;z++)for(int x:new int[]{0,2})TravellingPortalTest.row(l,p,x,z);
        TraverseGameTests.put(l,core.south(3),PLANT_FRAME.get());TraverseGameTests.put(l,bed,WORKHOLDING_BED.get());
        var rest=BEAM_STEADY.get().defaultBlockState().setValue(BeamSteadyBlock.FACING,NORTH);
        l.setBlockAndUpdate(tail,rest);var stock=TraverseGameTests.box(l,bed.below());var out=TraverseGameTests.box(l,tail.south());
        SpindleTurnoutTest.fill(stock,new ItemStack(STEEL_PLATE.get(),6),new ItemStack(SHAFT_ITEM.get(),3));
        var a=core.west(2);
        l.setBlockAndUpdate(a,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        TraverseGameTests.wire(l,core.west());var s=VoxelPlant.refresh(l,core);var run=FormedBoring.spanFor(l,tail,s);
        t.assertTrue(s.formed()&&FormedBoring.installed(l,core,s)==1&&run!=null&&run.capacity()==3,"A second actual rest should support the length across the two empty stations");
        var actor=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"beam-miller"));actor.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        var paper=new ItemStack(SITE_DOCKET.get());paper.set(EQUIPMENT_BILL.get(),new KitDocketItem.Bill(List.of(new KitOrder(PORTAL_SPAR_ITEM.get(),3))));
        actor.setItemInHand(MAIN_HAND,paper);MachiningDocketTest.file(t,actor,core,false);
        var obstruction=bed.south();TraverseGameTests.put(l,obstruction,Blocks.STONE);
        int[] phase={-1},frozen={0},visited={0};long[] now={l.getGameTime()};
        t.succeedWhen(()->{
            var b=ProcessBuffer.get(l,bed,false);var head=ProcessBuffer.get(l,p,false);var g=head.portal();
            int j=28000-EnergyBuffer.storedJ(l,a,l.getBlockState(a));
            if(g!=null&&g.z()>0)visited[0]|=1<<g.z();
            if(phase[0]==-1){
                t.assertTrue(j==0&&b.beamCount==0&&stock.countItem(STEEL_PLATE.get())==6,"A wall between the actual clamps must prevent loading a ghost beam");
                if(l.getGameTime()-now[0]>=32){TraverseGameTests.put(l,obstruction,Blocks.AIR);phase[0]=0;}
            }else if(phase[0]==0 && b.joules()>=5000){
                t.assertTrue(stock.isEmpty()&&out.isEmpty()&&b.beamCount==3&&tail.equals(b.beamTail()),"Actual plates and shafts must already be held between the supports");
                var saved=b.saveWithFullMetadata(l.registryAccess());var back=(ProcessBuffer)BlockEntity.loadStatic(bed,l.getBlockState(bed),saved,l.registryAccess());
                t.assertTrue(back!=null&&back.beamCount==3&&back.joules()==b.joules()&&tail.equals(back.beamTail()),"An interrupted billet must retain its length and paid cuts");
                TraverseGameTests.put(l,tail,Blocks.AIR);VoxelPlant.refresh(l,core);frozen[0]=j;now[0]=l.getGameTime();phase[0]=1;
            }else if(phase[0]==1){
                t.assertTrue(stock.isEmpty()&&out.isEmpty()&&j==frozen[0]&&b.beamCount==3,"Work cannot run without the tail support or reissue the stock");
                if(l.getGameTime()-now[0]>=32){l.setBlockAndUpdate(tail,rest);VoxelPlant.refresh(l,core);phase[0]=2;}
            }else if(phase[0]==2&&out.countItem(PORTAL_SPAR_ITEM.get())==3){
                t.assertTrue(visited[0]==14&&j==13740&&stock.isEmpty()&&b.joules()==0&&b.beamCount==0&&ProcessBuffer.get(l,core,false).machiningOrder.complete(),"Every successive mark is cut on the actual gantry; paid "+j+" stations "+visited[0]);
                // The two outer rail strips are reusable. Lay the wider outside
                // runway first, then use exactly one of the three freshly cut spars.
                for(int z=0;z<=3;z++)TravellingPortalTest.row(l,p,3,z);
                var oldTip=p.east(2);var tip=oldTip.east();var newBeam=out.removeItem(0,1);
                actor.setItemInHand(MAIN_HAND,newBeam);actor.teleportTo(tip.getX()+2.5,tip.getY()+1,tip.getZ()+.5);
                actor.setYRot(90);actor.gameMode.useItemOn(actor,l,newBeam,MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(oldTip).add(.5,0,0),EAST,oldTip,false));
                var st=VoxelPlant.refresh(l,core);FormedBoring.installed(l,core,st);
                t.assertTrue(l.getBlockState(tip).is(PORTAL_SPAR.get())&&newBeam.isEmpty()&&out.countItem(PORTAL_SPAR_ITEM.get())==2&&head.portal().width()==3,"One survival-placed finished beam must actually expand the live working width");
                System.out.println("GIRDER_MILL_PASS shaft=3 steel_plate=6 clamped=3 blocked_span=32t support_missing=32t actual_passes=3 setup_j=4000 cutting_j=9000 motion_j=740 total_j="+j+" beams=3 placed=1 warehouse=2 width_before=2 width_after=3");return;
            }
            t.assertTrue(false,"Waiting for beam mill: phase="+phase[0]+" paid="+j+" fixture="+b.joules()+"/"+b.beamCount+" stock="+stock.countItem(STEEL_PLATE.get())+" rear="+out.countItem(PORTAL_SPAR_ITEM.get())+" head="+g);
        });
    }
}
