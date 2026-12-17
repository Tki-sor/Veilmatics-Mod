package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class MachiningDocketTest {
    static final Identifier KEY=Identifier.fromNamespaceAndPath("veilmatics","metered_machine_docket");
    @SubscribeEvent public static void forms(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(KEY,MachiningDocketTest::run));}
    @SubscribeEvent public static void plan(RegisterGameTestsEvent e){e.registerTest(KEY,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,KEY),
        new TestData<>(e.registerEnvironment(KEY),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),850,0,true)));}
    static void stock(Container c){c.setItem(0,new ItemStack(IRON_BLANK.get(),3));c.setItem(1,new ItemStack(COPPER_STRIP.get(),3));c.setChanged();}
    static void file(GameTestHelper t,FakePlayer actor,BlockPos at,boolean repeat){
        actor.setPos(Vec3.atCenterOf(at.above(2)));actor.setShiftKeyDown(repeat);
        var hit=new BlockHitResult(Vec3.atCenterOf(at).add(0,.5,0),UP,at,false);
        var result=actor.gameMode.useItemOn(actor,t.getLevel(),actor.getMainHandItem(),MAIN_HAND,hit);
        t.assertTrue(result.consumesAction(),"Signed paper was not accepted");
    }
    static void run(GameTestHelper t){
        var l=t.getLevel();var core=t.absolutePos(new BlockPos(6,2,6));var left=core.west();var right=core.east();
        var leftBed=left.south();var rightBed=right.south();
        TraverseGameTests.put(l,core,PRECISION_WORKS.get());TraverseGameTests.put(l,core.above(),PLANT_FRAME.get());
        for(var head:List.of(left,right)){TraverseGameTests.put(l,head,BORING_SLIDE.get());TraverseGameTests.put(l,head.south(),WORKHOLDING_BED.get());}
        var leftStock=TraverseGameTests.box(l,leftBed.south());var rightStock=TraverseGameTests.box(l,rightBed.south());
        var leftOut=TraverseGameTests.box(l,left.north());var rightOut=TraverseGameTests.box(l,right.north());stock(leftStock);stock(rightStock);
        var source=core.north(2);l.setBlockAndUpdate(source,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,7));
        TraverseGameTests.wire(l,core.north());var shape=VoxelPlant.refresh(l,core);
        t.assertTrue(FormedBoring.installed(l,core,shape)==2 && FormedBoring.baysOn(l,core,shape)==2,"Two real tooling bays");
        var actor=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"shop-ticket"));
        actor.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        var paper=new ItemStack(SITE_DOCKET.get());var bill=new KitDocketItem.Bill(List.of(new KitOrder(PRECISION_BEARING.get(),1)));
        paper.set(EQUIPMENT_BILL.get(),bill);actor.setItemInHand(MAIN_HAND,paper);file(t,actor,core,false);
        t.assertTrue(ProcessBuffer.get(l,core,false).machiningOrder!=null&&paper.getCount()==1&&l.getBlockState(core).getAnalogOutputSignal(l,core,NORTH)==1,"Reads the player's real bill, without consuming the signature");
        int[] phase={0};long[] since={0};var zone=leftBed.west();var zs=zone.west();
        t.succeedWhen(()->{
            int out=leftOut.countItem(PRECISION_BEARING.get())+rightOut.countItem(PRECISION_BEARING.get());
            int used=28000-EnergyBuffer.storedJ(l,source,l.getBlockState(source));
            var hub=ProcessBuffer.get(l,core,false);
            if(phase[0]==0 && out==1){
                t.assertTrue(used==12000&&hub.machiningOrder.complete()&&l.getBlockState(core).getAnalogOutputSignal(l,core,NORTH)==15,"One installed docket, two potential cuts, but only one actual paid output");
                var saved=hub.saveWithFullMetadata(l.registryAccess());
                var restored=(ProcessBuffer)BlockEntity.loadStatic(core,l.getBlockState(core),saved,l.registryAccess());
                t.assertTrue(restored!=null&&restored.machiningOrder.complete(),"The finished sheet and counters deserialize");
                l.setBlockEntity(restored);file(t,actor,core,false);since[0]=l.getGameTime();phase[0]=1;
            }
            if(phase[0]==1&&l.getGameTime()-since[0]>=35){
                t.assertTrue(out==1&&used==12000,"Reload and showing the same paper did not replay a completed batch");file(t,actor,core,true);phase[0]=2;
            }
            if(phase[0]==2&&out==2){
                t.assertTrue(used==24000&&hub.machiningOrder.complete(),"Deliberate second batch debited one more bearing");
                TraverseGameTests.put(l,zone,MACHINING_DRIVE.get());l.setBlockAndUpdate(zs,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,3));
                var changed=VoxelPlant.refresh(l,core);t.assertTrue(FormedBoring.baysOn(l,zone,changed)==1,"New local drive controls only its neighbouring bay");
                file(t,actor,zone,false);phase[0]=3;
            }
            if(phase[0]==3&&out==3){
                t.assertTrue(used==24000&&EnergyBuffer.storedJ(l,zs,l.getBlockState(zs))==0&&hub.machiningOrder.complete()&&ProcessBuffer.get(l,zone,false).machiningOrder.complete(),
                    "Regional order bought exactly one extra cut; the finished central order didn't take its receipt");
                t.assertTrue(leftStock.countItem(IRON_BLANK.get())+rightStock.countItem(IRON_BLANK.get())==3&&leftStock.countItem(COPPER_STRIP.get())+rightStock.countItem(COPPER_STRIP.get())==3,"Exactly three of six real kits remain");
                System.out.println("MACHINE_DOCKET_PASS physical_bays=2 signed_units=1 duplicate_replay=0 restored=true repeat=1 zone=1 bearings=3 actual_j=36000");phase[0]=4;
            }
            t.assertTrue(phase[0]==4,"Waiting for work order: stage="+phase[0]+" made="+out+" paid="+used);
        });
    }
    private MachiningDocketTest(){}
}
