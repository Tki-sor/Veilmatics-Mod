package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class PatternDrillTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","expand_the_drill_template");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,PatternDrillTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1600,0,true)));}
    static void put(ServerLevel l,BlockPos p,Block b){TraverseGameTests.put(l,p,b);}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(4,4,4));var core=p.below(2);var bed=core.east();var one=bed.south();var two=one.south();var elbow=two.east();
        put(l,core,PRECISION_WORKS.get());TwinRunwayTest.buildBridge(l,p,EAST,2,BORING_SLIDE.get());
        for(int z=0;z<=3;z++)for(int x:new int[]{0,2})TravellingPortalTest.row(l,p,x,z);
        put(l,bed,WORKHOLDING_BED.get());put(l,one,DRILL_JIG.get());put(l,two,DRILL_JIG.get());
        var stock=TraverseGameTests.box(l,bed.below());var out=TraverseGameTests.box(l,p.above().north());
        SpindleTurnoutTest.fill(stock,new ItemStack(STEEL_PLATE.get()),new ItemStack(FLUID_PIPE_ITEM.get(),4),
            new ItemStack(COPPER_STRIP.get(),4),new ItemStack(Items.IRON_BARS,3),new ItemStack(IRON_PLATE.get()));
        var power=core.west(2);l.setBlockAndUpdate(power,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        TraverseGameTests.wire(l,core.west());var shell=VoxelPlant.refresh(l,core);
        var grid=FormedBoring.templateAt(l,one,shell);
        t.assertTrue(shell.formed()&&grid!=null&&grid.holes().size()==2&&grid.screen()==null,"Two real collinear bushings support a tube plate, but do not define a screen");
        MachiningOrder.mount(ProcessBuffer.get(l,core,false),new KitDocketItem.Bill(List.of(new KitOrder(SHORE_INTAKE_ITEM.get(),1),new KitOrder(BORE_EXCHANGER_ITEM.get(),1))),false);
        var sawTube=new HashSet<BlockPos>();var sawScreen=new HashSet<BlockPos>();
        int[] stage={0},frozen={0},last={-1};long[] since={0};
        t.succeedWhen(()->{
            var b=ProcessBuffer.get(l,bed,false);var h=ProcessBuffer.get(l,p,false);int j=28000-EnergyBuffer.storedJ(l,power,l.getBlockState(power));
            if(b.drillPath!=null&&b.joules()!=last[0]){
                last[0]=b.joules();int at=Math.max(0,b.joules()-1);var touch=b.drillPath.target(bed,at);var actual=h.portal();
                if(!touch.equals(bed)){
                    boolean seen=actual.x()==touch.getX()-p.getX()&&actual.z()==touch.getZ()-p.getZ();
                    t.assertTrue(seen,"A charged cut happened without the machine head being physically over that particular guide");
                    (b.drillPath.job()==FormedBoring.TUBE_PLATE?sawTube:sawScreen).add(touch);
                }
            }
            if(stage[0]==0 && b.joules()>DrillGrid.SETUP){
                var saved=b.saveWithFullMetadata(l.registryAccess());var copy=(ProcessBuffer)BlockEntity.loadStatic(bed,l.getBlockState(bed),saved,l.registryAccess());
                t.assertTrue(copy!=null&&b.drillPath.equals(copy.drillPath)&&b.joules()==copy.joules(),"Reload must retain the same real hole locations and spent work");
                put(l,two,Blocks.AIR);VoxelPlant.refresh(l,core);frozen[0]=j;since[0]=l.getGameTime();stage[0]=1;
            }else if(stage[0]==1 && l.getGameTime()-since[0]>=30){
                t.assertTrue(j==frozen[0]&&stock.countItem(STEEL_PLATE.get())==1,"Removing a referenced jig cannot substitute another hole, spend more power, or take the plate");
                put(l,two,DRILL_JIG.get());VoxelPlant.refresh(l,core);stage[0]=2;
            }else if(stage[0]==2 && out.countItem(BORE_EXCHANGER_ITEM.get())==1){
                frozen[0]=j;since[0]=l.getGameTime();stage[0]=3;
            }else if(stage[0]==3 && l.getGameTime()-since[0]>=30){
                t.assertTrue(j==frozen[0]&&sawTube.equals(Set.of(one,two))&&stock.countItem(FLUID_PIPE_ITEM.get())==2&&out.countItem(SHORE_INTAKE_ITEM.get())==0,"A flat strip cannot stand in for three noncollinear screen locations");
                for(int z=0;z<=3;z++)TravellingPortalTest.row(l,p,3,z);
                l.setBlockAndUpdate(p.east(3),PORTAL_SPAR.get().defaultBlockState().setValue(PortalMillBlock.FACING,EAST));
                for(int z=0;z<=3;z++)put(l,p.east(2).south(z).below(),Blocks.AIR);
                put(l,elbow,DRILL_JIG.get());var wider=VoxelPlant.refresh(l,core);var bent=FormedBoring.templateAt(l,elbow,wider);
                t.assertTrue(bent!=null&&bent.holes().size()==3&&bent.screen()!=null,"Adding a real girder and L-shaped plate makes the screen available on the same drive");
                stage[0]=4;
            }else if(stage[0]==4 && out.countItem(SHORE_INTAKE_ITEM.get())==1){
                t.assertTrue(sawScreen.equals(Set.of(one,two,elbow))&&h.portal().width()==3&&out.countItem(BORE_EXCHANGER_ITEM.get())==1&&stock.isEmpty()&&j>19500&&ProcessBuffer.get(l,core,false).machiningOrder.complete(),"Two physical shapes, both real billed products, no phantom material or skipped movement");
                System.out.println("DRILL_DATUM_PASS one_core=true span_2_to_3=true collinear_holes=2 L_holes=3 observed_contact_at_every_hole=true exchangers=1 shore_intakes=1 saved_partial=true lost_datum_extra_J=0 unfit_screen_extra_J=0 work_J=19500 actual_J="+j);return;
            }
            t.assertTrue(false,"Waiting for drilled parts: stage="+stage[0]+" job="+b.machiningJob+" work="+b.joules()+" used="+j+" tube="+out.countItem(BORE_EXCHANGER_ITEM.get())+" screen="+out.countItem(SHORE_INTAKE_ITEM.get())+" sources="+stock.countItem(STEEL_PLATE.get())+" mode="+b.mode()+" pose="+h.portal()+" clear="+l.getBlockState(p.south())+" path="+b.drillPath+" contacted="+sawTube+"/"+sawScreen);
        });
    }
}
