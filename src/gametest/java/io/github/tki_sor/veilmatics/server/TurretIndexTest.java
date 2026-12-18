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
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class TurretIndexTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"signed_gantry_turret");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,TurretIndexTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1150,0,true)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(5,4,5));var core=p.below(2);var bed=core.east().south();
        // Not a package-granted second head. The initial rig cannot cut until
        // the missing physical tool is mounted across the turret from the boring slide.
        TraverseGameTests.put(l,core,PRECISION_WORKS.get());TwinRunwayTest.buildBridge(l,p,EAST,2,SPINDLE_TURRET.get());
        var tool=p.above();TraverseGameTests.put(l,tool.north(),BORING_SLIDE.get());
        for(int z=0;z<2;z++)for(int x:new int[]{0,2})TravellingPortalTest.row(l,p,x,z);
        TraverseGameTests.put(l,core.south(),PLANT_FRAME.get());TraverseGameTests.put(l,bed,WORKHOLDING_BED.get());
        var stock=TraverseGameTests.box(l,bed.below());var out=TraverseGameTests.box(l,tool.west());
        var s=VoxelPlant.refresh(l,core);
        t.assertTrue(s.formed()&&FormedBoring.installed(l,core,s)==0,"A single loose arm on a turret is not a completed two-tool spindle");
        TraverseGameTests.put(l,tool.south(),PROFILE_SPINDLE.get());
        s=VoxelPlant.refresh(l,core);t.assertTrue(FormedBoring.installed(l,core,s)==1,"Two opposite tools serve precisely one rotary carrier and one real table");
        SpindleTurnoutTest.fill(stock,new ItemStack(IRON_BLANK.get()),new ItemStack(COPPER_STRIP.get()),new ItemStack(STEEL_PLATE.get()),new ItemStack(IRON_PLATE.get(),2),new ItemStack(SHAFT_ITEM.get()));
        var a=core.west(2);var b=core.west().north(2);
        l.setBlockAndUpdate(a,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        l.setBlockAndUpdate(b,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,7));
        TraverseGameTests.wire(l,core.west());TraverseGameTests.wire(l,core.west().north());TraverseGameTests.wire(l,core.west());
        var actor=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"turret-order"));actor.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        var paper=new ItemStack(SITE_DOCKET.get());var bill=new KitDocketItem.Bill(List.of(new KitOrder(PRECISION_BEARING.get(),1),new KitOrder(FORMING_DIE_ITEM.get(),1)));
        paper.set(EQUIPMENT_BILL.get(),bill);actor.setItemInHand(MAIN_HAND,paper);MachiningDocketTest.file(t,actor,core,false);
        int[] stage={0};int[] spentAt={0};long[] when={0};
        t.succeedWhen(()->{
            var h=ProcessBuffer.get(l,p,false);var holder=ProcessBuffer.get(l,bed,false);
            int j=56000-TraverseGameTests.remaining(l,a,b);
            if(stage[0]==0 && h.turretSteps==2){
                t.assertTrue(j==13200&&out.countItem(PRECISION_BEARING.get())==1&&holder.joules()==0,"Order must bore and physically return the bearing before indexing");
                var saved=h.saveWithFullMetadata(l.registryAccess());var back=(ProcessBuffer)BlockEntity.loadStatic(p,l.getBlockState(p),saved,l.registryAccess());
                t.assertTrue(back!=null&&back.turretSteps==2,"Paid partial tool angle survives serialization");
                TraverseGameTests.put(l,tool.south(),Blocks.AIR);VoxelPlant.refresh(l,core);spentAt[0]=j;when[0]=l.getGameTime();stage[0]=1;
            }else if(stage[0]==1){
                t.assertTrue(spentAt[0]==j&&holder.joules()==0&&out.countItem(FORMING_DIE_ITEM.get())==0,"Unfitted cutter may not finish changing or cut a phantom die");
                if(l.getGameTime()-when[0]>=32){TraverseGameTests.put(l,tool.south(),PROFILE_SPINDLE.get());VoxelPlant.refresh(l,core);stage[0]=2;}
            }else if(stage[0]==2&&out.countItem(FORMING_DIE_ITEM.get())==1){
                var hub=ProcessBuffer.get(l,core,false);
                t.assertTrue(j==30400&&h.turretSteps==4&&hub.machiningOrder.complete()&&out.countItem(PRECISION_BEARING.get())==1&&stock.isEmpty(),"Four indexing steps must be paid exactly once, with no duplicate item or extra stroke; paid="+j);
                System.out.println("GANTRY_TURRET_PASS fixtures=1 heads=2 bearing=1 die=1 missing_arm=32t half_turn_survives=true index_j=400 travel_j=2000 process_j=28000 total_j="+j);return;
            }
            t.assertTrue(false,"Waiting for real two-tool order stage="+stage[0]+" paid="+j+" index="+h.turretSteps+" bed="+holder.joules());
        });
    }
}
