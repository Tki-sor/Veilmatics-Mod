package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class SpindleTurnoutTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","spindle_spring_points");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,SpindleTurnoutTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
        new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),900,0,true)));}
    static void rail(ServerLevel l,BlockPos p,Direction.Axis a){l.setBlockAndUpdate(p,TRAVERSE_WAY.get().defaultBlockState().setValue(TraverseWayBlock.AXIS,a));}
    static void fill(Container box,ItemStack... parts){for(int i=0;i<parts.length;i++)box.setItem(i,parts[i]);box.setChanged();}
    static void run(GameTestHelper t){
        var l=t.getLevel();var core=t.absolutePos(new BlockPos(3,3,5));var entry=core.east();var points=entry.east();var front=points.east();
        var lift=points.above();var top=lift.above();var tool=entry.north();var flat=front.south();var rotary=top.north();
        TraverseGameTests.put(l,core,PRECISION_WORKS.get());TraverseGameTests.put(l,core.above(),PLANT_FRAME.get());TraverseGameTests.put(l,tool,PROFILE_SPINDLE.get());
        rail(l,entry,Axis.X);rail(l,front,Axis.X);rail(l,lift,Axis.Y);rail(l,top,Axis.Y);
        l.setBlockAndUpdate(points,SPINDLE_TURNOUT.get().defaultBlockState().setValue(SpindleTurnoutBlock.FACING,EAST));
        TraverseGameTests.put(l,flat,WORKHOLDING_BED.get());TraverseGameTests.put(l,rotary,ROTARY_FIXTURE.get());
        var dies=TraverseGameTests.box(l,flat.south());var pumps=TraverseGameTests.box(l,rotary.north());var output=TraverseGameTests.box(l,tool.north());
        fill(dies,new ItemStack(STEEL_PLATE.get()),new ItemStack(IRON_PLATE.get(),2),new ItemStack(SHAFT_ITEM.get()));
        fill(pumps,new ItemStack(Items.COPPER_INGOT,2),new ItemStack(SHAFT_ITEM.get()),new ItemStack(FLUID_PIPE_ITEM.get()),new ItemStack(CONTROL_CIRCUIT.get()));
        var a=core.west(2);var b=core.west().north(2);
        l.setBlockAndUpdate(a,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        l.setBlockAndUpdate(b,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,7));
        TraverseGameTests.wire(l,core.west());TraverseGameTests.wire(l,core.west().north());TraverseGameTests.wire(l,core.west());
        var formed=VoxelPlant.refresh(l,core);t.assertTrue(formed.formed()&&FormedBoring.installed(l,core,formed)==2,"One actual spindle can reach two fitted floors");
        int[] seen={0};int[] phase={0},credit={0};var rails=List.of(entry,points,front,lift,top);
        t.succeedWhen(()->{
            var bed=ProcessBuffer.get(l,flat,false);var rotor=ProcessBuffer.get(l,rotary,false);
            int count=0;for(var p:rails)if(tool.equals(ProcessBuffer.get(l,p,false).toolCar))count++;
            t.assertTrue(count==1,"There must be one real carriage across both floors");
            if(phase[0]==0&&bed.joules()>=3000){
                t.assertTrue(rotor.joules()==0&&output.isEmpty(),"Before the signal no work was paid on the upper branch");
                TraverseGameTests.put(l,points.south(),Blocks.REDSTONE_BLOCK);phase[0]=1;
            }
            if(phase[0]==1&&l.getBlockState(points).getValue(SpindleTurnoutBlock.RAISED)){credit[0]=bed.joules();phase[0]=2;}
            if(phase[0]==2){
                if(tool.equals(ProcessBuffer.get(l,lift,false).toolCar))seen[0]|=1;
                t.assertTrue(bed.joules()==credit[0]&&output.countItem(FORMING_DIE_ITEM.get())==0,"The stopped branch keeps its exact paid cut");
                if(output.countItem(VESSEL_IMPELLER_ITEM.get())==1){
                    t.assertTrue((seen[0]&1)!=0&&tool.equals(ProcessBuffer.get(l,top,false).toolCar)&&pumps.isEmpty(),"The actual cutter climbed to the rotary fixture and delivered its pump");
                    var live=l.getBlockState(points);t.assertTrue(!((SpindleTurnoutBlock)live.getBlock()).planState(live).getValue(SpindleTurnoutBlock.RAISED),"A paid blueprint captures direction, not a remote redstone signal");
                    TraverseGameTests.put(l,points.south(),Blocks.AIR);phase[0]=3;
                }
            }
            if(phase[0]==3){
                if(!l.getBlockState(points).getValue(SpindleTurnoutBlock.RAISED)&&tool.equals(ProcessBuffer.get(l,lift,false).toolCar))seen[0]|=2;
                if(output.countItem(FORMING_DIE_ITEM.get())==1){
                    int used=56000-TraverseGameTests.remaining(l,a,b);
                    t.assertTrue(seen[0]==3&&tool.equals(ProcessBuffer.get(l,front,false).toolCar)&&dies.isEmpty()&&output.countItem(VESSEL_IMPELLER_ITEM.get())==1&&used==37600,"One actual spring return: 16kJ+20kJ and eight adjacent carriage moves, no duplicate work (paid="+used+")");
                    System.out.printf("SPINDLE_TURNOUT_PASS spindles=1 branches=2 interrupted_credit=%d dies=1 pumps=1 moves=8 paid_j=%d%n",credit[0],used);phase[0]=4;
                }
            }
            t.assertTrue(phase[0]==4,"Waiting for physical floor change: "+phase[0]+" / "+bed.joules()+" / "+rotor.joules());
        });
    }
    private SpindleTurnoutTest(){}
}
