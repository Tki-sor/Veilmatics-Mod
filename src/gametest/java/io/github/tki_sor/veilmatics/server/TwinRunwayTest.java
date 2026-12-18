package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Two independently sized bays in one asymmetrical machine. The only common
/// running support is the three-cell centre spine; there is no second rail behind it.
@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class TwinRunwayTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"adjacent_twin_gantries");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,TwinRunwayTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1100,0,true)));}
    static void twin(ServerLevel l,BlockPos cell){l.setBlockAndUpdate(cell,TWIN_RUNWAY.get().defaultBlockState().setValue(TwinRunwayBlock.AXIS,Axis.Z));}
    static void buildBridge(ServerLevel l,BlockPos p,Direction across,int width,Block tool){
        l.setBlockAndUpdate(p,PORTAL_HEADSTOCK.get().defaultBlockState().setValue(PortalMillBlock.FACING,across));
        TraverseGameTests.put(l,p.above(),tool);
        for(int n=1;n<=width;n++)l.setBlockAndUpdate(p.relative(across,n),PORTAL_SPAR.get().defaultBlockState().setValue(PortalMillBlock.FACING,across));
    }
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(3,4,3));var core=p.below(2);var other=p.east(6).south(2);var shared=p.east(2).below();
        var left=core.east().south();var right=core.east(4).south();
        TraverseGameTests.put(l,core,PRECISION_WORKS.get());
        buildBridge(l,p,EAST,2,BORING_SLIDE.get());buildBridge(l,other,WEST,4,PROFILE_SPINDLE.get());
        for(int z=0;z<=2;z++){
            TravellingPortalTest.row(l,p,0,z);TravellingPortalTest.row(l,p,2,z);
        }
        // The east bay reaches one row farther than its neighbour. Only the
        // overlapping run needs two physical lanes; the spur may use one.
        for(int z=0;z<=3;z++)TravellingPortalTest.row(l,p,6,z);
        TravellingPortalTest.row(l,p,2,3);
        for(int x=0;x<=5;x++)if(x!=1&&x!=4)TraverseGameTests.put(l,core.east(x).south(),PLANT_FRAME.get());
        TraverseGameTests.put(l,left,WORKHOLDING_BED.get());TraverseGameTests.put(l,right,ROTARY_FIXTURE.get());
        var in1=TraverseGameTests.box(l,left.below());var in2=TraverseGameTests.box(l,right.below());
        var out1=TraverseGameTests.box(l,p.above().north());var out2=TraverseGameTests.box(l,other.above().east());
        var shape=VoxelPlant.refresh(l,core);
        t.assertTrue(shape.formed()&&FormedBoring.installed(l,core,shape)==1,"Two bridge decks cannot run their opposing wheels on a shared single line");
        twin(l,shared);twin(l,shared.south(2));shape=VoxelPlant.refresh(l,core);
        t.assertTrue(FormedBoring.installed(l,core,shape)==1,"One missed shared row cannot borrow the neighbouring truck's lane");
        twin(l,shared.south());shape=VoxelPlant.refresh(l,core);
        t.assertTrue(FormedBoring.installed(l,core,shape)==2&&FormedBoring.baysOn(l,core,shape)==2,"With three real common plates there must be two independent machining bays");
        SpindleTurnoutTest.fill(in1,new ItemStack(IRON_BLANK.get()),new ItemStack(COPPER_STRIP.get()));
        SpindleTurnoutTest.fill(in2,new ItemStack(Items.COPPER_INGOT,2),new ItemStack(SHAFT_ITEM.get()),new ItemStack(FLUID_PIPE_ITEM.get()),new ItemStack(CONTROL_CIRCUIT.get()));
        var a=core.west(2);var b=core.west().north(2);
        l.setBlockAndUpdate(a,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        l.setBlockAndUpdate(b,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,7));
        TraverseGameTests.wire(l,core.west());TraverseGameTests.wire(l,core.west().north());TraverseGameTests.wire(l,core.west());
        boolean[] concurrent={false};
        t.succeedWhen(()->{
            var g0=ProcessBuffer.get(l,p,false).portal();var g1=ProcessBuffer.get(l,other,false).portal();
            int q0=ProcessBuffer.get(l,left,false).joules(),q1=ProcessBuffer.get(l,right,false).joules();
            if(q0>0&&q1>0)concurrent[0]=true;
            if(out1.countItem(PRECISION_BEARING.get())==1 && out2.countItem(VESSEL_IMPELLER_ITEM.get())==1){
                int paid=56000-TraverseGameTests.remaining(l,a,b);
                // Left: 180+200 out, 300+320 home. Right: 260+2*200 out,
                // 380+2*320 home. Two separate materials and actual strokes.
                t.assertTrue(concurrent[0]&&g0.width()==2&&g1.width()==4&&g0.after()==2&&g1.before()==-1&&g1.after()==2&&paid==34680&&in1.isEmpty()&&in2.isEmpty(),"Both cuts must consume the two independent bills and settle at home; spent="+paid);
                System.out.println("TWIN_RUNWAY_PASS widths=2,4 layout=stepped common_rail=3 ordinary_middle_rejected=true parallel_cuts=true bearing=1 pump=1 total_j="+paid);return;
            }
            t.assertTrue(false,"Waiting on the real twin bridge bays; progress "+q0+"/"+q1+", positions "+g0+"/"+g1);
        });
    }
}
