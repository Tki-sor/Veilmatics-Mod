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
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class ToolLoanTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","borrow_from_tool_crib");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,ToolLoanTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1250,0,true)));}
    record Bay(BlockPos p,BlockPos stock,Container in,Container out,BlockPos supply){}
    static Bay install(ServerLevel l,BlockPos p,Direction across){
        var run=across.getClockWise();var core=p.below(2);var bed=core.relative(across).relative(run);
        TraverseGameTests.put(l,core,PRECISION_WORKS.get());TwinRunwayTest.buildBridge(l,p,across,2,TOOL_EXCHANGE.get());
        for(int x:new int[]{0,2})for(int z=0;z<2;z++)SpindleTurnoutTest.rail(l,p.relative(across,x).relative(run,z).below(),Axis.Z);
        TraverseGameTests.put(l,core.relative(run),PLANT_FRAME.get());TraverseGameTests.put(l,bed,WORKHOLDING_BED.get());
        TraverseGameTests.put(l,p.relative(across,3).relative(run).below(),TOOL_EXCHANGE.get());
        var in=TraverseGameTests.box(l,bed.below());SpindleTurnoutTest.fill(in,new ItemStack(STEEL_PLATE.get()),new ItemStack(SHAFT_ITEM.get()),new ItemStack(IRON_PLATE.get(),2));
        var out=TraverseGameTests.box(l,p.above().relative(run.getOpposite()));
        var power=core.relative(across.getOpposite(),2);
        l.setBlockAndUpdate(power,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,across).setValue(SteamGeneratorBlock.CHARGE,7));
        TraverseGameTests.wire(l,core.relative(across.getOpposite()));
        var s=VoxelPlant.refresh(l,core);if(!s.formed()||FormedBoring.installed(l,core,s)!=1)throw new IllegalStateException("Unformed loaner bay: "+s.phase());
        MachiningOrder.mount(ProcessBuffer.get(l,core,false),new KitDocketItem.Bill(List.of(new KitOrder(FORMING_DIE_ITEM.get(),1))),false);
        return new Bay(p,bed,in,out,power);
    }
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(3,4,3));
        var a=install(l,p,EAST);var b=install(l,p.east(8).south(2),WEST);
        var bank=p.east(4).south().below();var shared=TraverseGameTests.box(l,bank);
        int[] stage={0},seen={0},held={0};boolean[] conserved={true},doubleCut={false};long[] when={l.getGameTime()};
        t.succeedWhen(()->{
            var h=ProcessBuffer.get(l,a.p,false);var k=ProcessBuffer.get(l,b.p,false);
            int j=56000-TraverseGameTests.remaining(l,a.supply,b.supply);
            int loans=(h.toolType==2?1:0)+(k.toolType==2?1:0);
            int out=a.out.countItem(FORMING_DIE_ITEM.get())+b.out.countItem(FORMING_DIE_ITEM.get());
            if(stage[0]>0&&shared.countItem(PROFILE_SPINDLE_ITEM.get())+loans!=1)conserved[0]=false;
            if(ProcessBuffer.get(l,a.stock,false).joules()>0&&ProcessBuffer.get(l,b.stock,false).joules()>0)doubleCut[0]=true;
            if(h.toolType==2)seen[0]|=1;if(k.toolType==2)seen[0]|=2;
            if(stage[0]==0 && l.getGameTime()-when[0]>=32){
                t.assertTrue(j==0&&out==0&&loans==0,"Empty tool store must leave both workpieces and both power supplies untouched");
                shared.setItem(0,new ItemStack(PROFILE_SPINDLE_ITEM.get()));stage[0]=1;
            }else if(stage[0]==1&&loans==1){
                var active=h.toolType==2?h:k;var pos=active.getBlockPos();
                var saved=active.saveWithFullMetadata(l.registryAccess());var restored=(ProcessBuffer)BlockEntity.loadStatic(pos,l.getBlockState(pos),saved,l.registryAccess());
                if(restored==null||restored.toolType!=2||!bank.equals(restored.toolBin))throw new IllegalStateException("Physical loan must retain return destination on load");
                for(int i=0;i<shared.getContainerSize();i++)shared.setItem(i,new ItemStack(Items.COBBLESTONE,64));
                stage[0]=2;
            }else if(stage[0]==2&&out==1){
                held[0]=j;when[0]=l.getGameTime();stage[0]=3;
            }else if(stage[0]==3&&l.getGameTime()-when[0]>=33){
                t.assertTrue(j==held[0]&&loans==1&&out==1,"No powered wandering/double cut while the physical tool has no bin slot");
                shared.setItem(0,ItemStack.EMPTY);stage[0]=4;
            }else if(stage[0]==4&&out==2&&loans==0){
                t.assertTrue(seen[0]==3&&conserved[0]&&!doubleCut[0]&&shared.countItem(PROFILE_SPINDLE_ITEM.get())==1&&a.in.isEmpty()&&b.in.isEmpty(),"Two separate machines must each borrow then give back the same single actual cutter");
                System.out.println("TOOL_CRIB_PASS cores=2 stock_mill_heads=1 borrows=2 final_heads=1 real_dies=2 blocked_return=33t missing_head=32t simultaneous_loan=false serialised_address=true joules="+j);return;
            }
            t.assertTrue(false,"Waiting for actual tool delivery: stage="+stage[0]+", draws="+seen[0]+", out="+out+", paid="+j+", loan="+h.toolType+"/"+k.toolType);
        });
    }
}
