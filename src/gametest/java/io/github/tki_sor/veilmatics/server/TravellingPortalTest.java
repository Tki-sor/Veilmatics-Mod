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

/// Resize the existing overhead machining floor with the old piece already made.
/// The second fixture is under open air, not adjacent to the spindle or its rails.
@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class TravellingPortalTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","travelling_mill_floor");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,TravellingPortalTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1200,0,true)));}
    static void fit(ServerLevel l,BlockPos p,boolean head){l.setBlockAndUpdate(p,(head?PORTAL_HEADSTOCK.get().defaultBlockState():PORTAL_SPAR.get().defaultBlockState()).setValue(PortalMillBlock.FACING,EAST));}
    static void put(ServerLevel l,BlockPos p,Block b){TraverseGameTests.put(l,p,b);}
    static void row(ServerLevel l,BlockPos p,int col,int z){SpindleTurnoutTest.rail(l,p.east(col).south(z).below(),Axis.Z);}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(3,4,3));var drive=p.below(2);
        var one=drive.east().south();var two=drive.east(3).south(2);var obstacle=p.east(2).south();
        // Two nested U-shaped runways with a genuine air-filled machining floor.
        put(l,drive,PRECISION_WORKS.get());put(l,p.above(),PROFILE_SPINDLE.get());fit(l,p,true);fit(l,p.east(),false);fit(l,p.east(2),false);
        for(int i=0;i<2;i++){row(l,p,0,i);row(l,p,2,i);}
        put(l,drive.south(),PLANT_FRAME.get());put(l,one,WORKHOLDING_BED.get());
        var material=TraverseGameTests.box(l,one.below());var out=TraverseGameTests.box(l,p.above().north());
        SpindleTurnoutTest.fill(material,new ItemStack(STEEL_PLATE.get()),new ItemStack(IRON_PLATE.get(),2),new ItemStack(SHAFT_ITEM.get()));
        var a=drive.west(2);var b=drive.west().north(2);
        l.setBlockAndUpdate(a,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        l.setBlockAndUpdate(b,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,7));
        TraverseGameTests.wire(l,drive.west());TraverseGameTests.wire(l,drive.west().north());TraverseGameTests.wire(l,drive.west());
        var small=VoxelPlant.refresh(l,drive);t.assertTrue(small.formed()&&FormedBoring.installed(l,drive,small)==1,"Two rails and a fitted span must address a floor fixture");
        int[] phase={0};long[] when={0};int[] first={0},stoppedWithPart={0};int[] carried={0};long[] insideSince={0};
        t.succeedWhen(()->{
            var h=ProcessBuffer.get(l,p,false);var pos=h.portal();int spent=56000-TraverseGameTests.remaining(l,a,b);
            var payload=h.portalProduct();
            if(payload==FORMING_DIE_ITEM.get()){
                carried[0]|=1;
                if(stoppedWithPart[0]==0){put(l,p.east().below(),Blocks.COBBLESTONE);stoppedWithPart[0]=spent;insideSince[0]=l.getGameTime();}
                else if(stoppedWithPart[0]>0){
                    t.assertTrue(out.countItem(FORMING_DIE_ITEM.get())==0&&spent==stoppedWithPart[0]&&pos.x()==1&&pos.z()==1,"The actual die stays on its stopped carriage without draining or appearing in a warehouse");
                    if(l.getGameTime()-insideSince[0]>=30){put(l,p.east().below(),Blocks.AIR);stoppedWithPart[0]=-1;}
                }
            }else if(payload==VESSEL_IMPELLER_ITEM.get()){carried[0]|=2;}
            if(phase[0]==0&&out.countItem(FORMING_DIE_ITEM.get())==1){
                t.assertTrue(pos!=null&&pos.width()==2&&pos.x()==0&&pos.z()==0 &&spent==17000&&material.isEmpty(),"Real 2-block traverse and 16kJ die should use 17,000J with the real loaded return (got "+spent+")");
                first[0]=spent;fit(l,p.east(3),false);fit(l,p.east(4),false);
                for(int i=0;i<3;i++){row(l,p,0,i);row(l,p,4,i);}
                for(int i=0;i<2;i++)put(l,p.east(2).south(i).below(),Blocks.AIR);
                put(l,drive.east(4).south(2),PLANT_FRAME.get());put(l,two,ROTARY_FIXTURE.get());
                var stock=TraverseGameTests.box(l,two.below());SpindleTurnoutTest.fill(stock,new ItemStack(Items.COPPER_INGOT,2),new ItemStack(SHAFT_ITEM.get()),new ItemStack(FLUID_PIPE_ITEM.get()),new ItemStack(CONTROL_CIRCUIT.get()));
                put(l,obstacle,Blocks.COBBLESTONE);var big=VoxelPlant.refresh(l,drive);
                t.assertTrue(big.formed()&&FormedBoring.installed(l,drive,big)==2&&FormedBoring.baysOn(l,drive,big)==1,"Four-block bridge over two workstations must still have precisely one real head");
                when[0]=l.getGameTime();phase[0]=1;
            }else if(phase[0]==1&&l.getGameTime()-when[0]>=35){
                t.assertTrue(spent==first[0]&&pos.width()==4&&pos.x()==0&&pos.z()==0&&out.countItem(VESSEL_IMPELLER_ITEM.get())==0,"An occupied bridge lane cannot be driven through");
                put(l,obstacle,Blocks.AIR);put(l,p.east(4).below().south(),Blocks.AIR);VoxelPlant.refresh(l,drive);when[0]=l.getGameTime();phase[0]=2;
            }else if(phase[0]==2&&l.getGameTime()-when[0]>=35){
                t.assertTrue(spent==first[0]&&pos.x()==0&&pos.z()==0,"With a rail missing, the paid head must not teleport to another bay");
                row(l,p,4,1);VoxelPlant.refresh(l,drive);phase[0]=3;
            }else if(phase[0]==3&&out.countItem(VESSEL_IMPELLER_ITEM.get())==1){
                t.assertTrue(spent==39840 &&carried[0]==3&&pos.width()==4&&pos.x()==0&&pos.z()==0&&out.countItem(FORMING_DIE_ITEM.get())==1,"2D movement plus two paid cuts must balance exactly: "+spent+"J; "+pos);
                System.out.printf("PORTAL_MILL_PASS span=2->4 rows=2->3 spindle=1 fixtures=2 loaded_return=2 obstruction_and_gap_no_debit=true dies=1 pumps=1 travel_j=%d total_j=%d%n",spent-36000,spent);phase[0]=4;
            }
            t.assertTrue(phase[0]==4,"Waiting for a real portal: stage="+phase[0]+", pose="+pos+", inputJ="+spent);
        });
    }
}
