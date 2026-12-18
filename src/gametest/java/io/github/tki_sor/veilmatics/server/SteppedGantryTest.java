package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// One bridge spans two floors in the same actual machine. Raising a loaded
/// spindle costs more than lowering it; each table consumes its own raw stock.
@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class SteppedGantryTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"double_deck_gantry");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,SteppedGantryTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1450,0,true)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var top=t.absolutePos(new BlockPos(4,7,4));var core=top.below(2);var shallow=core.east().south();var deep=core.east().south(3).below(2);
        TraverseGameTests.put(l,core,PRECISION_WORKS.get());TwinRunwayTest.buildBridge(l,top,EAST,2,BORING_SLIDE.get());
        for(int z=0;z<=3;z++)for(int x:new int[]{0,2})TravellingPortalTest.row(l,top,x,z);
        TraverseGameTests.put(l,core.south(),PLANT_FRAME.get());TraverseGameTests.put(l,shallow,WORKHOLDING_BED.get());
        for(int i=0;i<=2;i++)TraverseGameTests.put(l,core.south(3).below(i),PLANT_FRAME.get());
        TraverseGameTests.put(l,deep,WORKHOLDING_BED.get());var in0=TraverseGameTests.box(l,shallow.below());var in1=TraverseGameTests.box(l,deep.below());var out=TraverseGameTests.box(l,top.above().north());
        var s=VoxelPlant.refresh(l,core);
        t.assertTrue(s.formed()&&FormedBoring.installed(l,core,s)==1,"The standard spindle cannot reach the basement");
        var stage=top.above(2);TraverseGameTests.put(l,stage,QUILL_STAGE.get());s=VoxelPlant.refresh(l,core);
        t.assertTrue(FormedBoring.installed(l,core,s)==1,"One extension cannot reach a two-block-deep bed");
        TraverseGameTests.put(l,stage.above(),QUILL_STAGE.get());s=VoxelPlant.refresh(l,core);
        t.assertTrue(FormedBoring.installed(l,core,s)==2,"Two physically fitted sleeves must add the second actual bed");
        SpindleTurnoutTest.fill(in0,new ItemStack(IRON_BLANK.get()),new ItemStack(COPPER_STRIP.get()));
        var a=core.west(2);var b=core.west().north(2);
        l.setBlockAndUpdate(a,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        l.setBlockAndUpdate(b,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,7));
        TraverseGameTests.wire(l,core.west());TraverseGameTests.wire(l,core.west().north());TraverseGameTests.wire(l,core.west());
        var h=ProcessBuffer.get(l,top,false);int[] step={0},frozen={0};long[] time={0};boolean[] low={false},loaded={false};
        t.succeedWhen(()->{
            int j=56000-TraverseGameTests.remaining(l,a,b);var g=h.portal();var table=ProcessBuffer.get(l,deep,false);
            if(table.joules()>0&&h.quillDrop()==2)low[0]=true;
            if(h.portalProduct()!=null&&h.quillDrop()>0)loaded[0]=true;
            if(step[0]==0&&out.countItem(PRECISION_BEARING.get())==1){
                t.assertTrue(in0.isEmpty()&&j==13000,"The upper bed uses no lowering motor; spent="+j);
                // A pipe crossing the actual downward stroke must stop the carriage
                // at that station, not let it bore two storeys through the pipe.
                TraverseGameTests.put(l,deep.above(2),Blocks.STONE);
                SpindleTurnoutTest.fill(in1,new ItemStack(IRON_BLANK.get()),new ItemStack(COPPER_STRIP.get()));step[0]=1;
            }else if(step[0]==1&&g.x()==1&&g.z()==3){
                frozen[0]=j;time[0]=l.getGameTime();step[0]=2;
            }else if(step[0]==2){
                t.assertTrue(!in1.isEmpty()&&j==frozen[0]&&h.quillDrop()==0&&table.joules()==0,"The blocked downstroke must draw no power");
                if(l.getGameTime()-time[0]>=32){TraverseGameTests.put(l,deep.above(2),Blocks.AIR);step[0]=3;}
            }else if(step[0]==3&&h.quillDrop()==1){
                var saved=h.saveWithFullMetadata(l.registryAccess());var reload=(ProcessBuffer)BlockEntity.loadStatic(top,l.getBlockState(top),saved,l.registryAccess());
                t.assertTrue(reload!=null&&reload.quillDrop()==1,"The paid physical depth must survive unloading");
                step[0]=4;
            }else if(step[0]==4&&out.countItem(PRECISION_BEARING.get())==2){
                t.assertTrue(low[0]&&loaded[0]&&in1.isEmpty()&&h.quillDrop()==0&&g.x()==0&&g.z()==0&&j==27920,
                    "Lower, cut and lift with the real finished bearing before returning: "+j+" lower="+low[0]+" freight="+loaded[0]);
                System.out.println("STEPPED_GANTRY_PASS physical_sleeves=2 basement_depth=2 rigid_obstruction=32t saved_drop=1 fixtures=2 real_bearings=2 total_j="+j+" lowering_j=360 loaded_lift_j=600");return;
            }
            t.assertTrue(false,"Waiting on depth axis: stage="+step[0]+" head="+g+" quill="+h.quillDrop()+" lower="+table.joules()+" paid="+j);
        });
    }
}
