package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.List;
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

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class NeighbourIndexTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","turntables_share_the_aisle");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,NeighbourIndexTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),900,0,true)));}
    static void place(ServerLevel world,BlockPos bed,Direction back,int arm){
        var core=bed.below();TurnTableTest.put(world,core,PRECISION_WORKS.get());TurnTableTest.put(world,bed,ROTARY_FIXTURE.get());
        TurnTableTest.put(world,core.relative(back),PROFILE_SPINDLE.get());for(int i=1;i<=arm;i++)for(var d:List.of(EAST,WEST))TurnTableTest.put(world,bed.relative(d,i),INDEX_BEARING.get());
        VoxelPlant.refresh(world,core);
    }
    static void run(GameTestHelper t){
        var l=t.getLevel();var a=t.absolutePos(new BlockPos(4,2,3));var b=a.offset(2,0,2);var core=a.below();var power=core.west(2);
        place(l,a,NORTH,2);place(l,b,SOUTH,1);
        var feed=TraverseGameTests.box(l,a.south());var out=TraverseGameTests.box(l,core.north(2));
        SpindleTurnoutTest.fill(feed,new ItemStack(STEEL_PLATE.get(),2),new ItemStack(SHAFT_ITEM.get(),2),new ItemStack(PRECISION_BEARING.get()));
        l.setBlockAndUpdate(power,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        TraverseGameTests.wire(l,core.west());
        var shapeA=VoxelPlant.refresh(l,core);var shapeB=VoxelPlant.refresh(l,b.below());
        t.assertTrue(shapeA.formed()&&shapeB.formed()&&!shapeA.core().equals(shapeB.core()),"Two separate factories on either side of a real service aisle");
        MachiningOrder.mount(ProcessBuffer.get(l,core,false),new KitDocketItem.Bill(List.of(new KitOrder(ENGINE_CRANK_THROW_ITEM.get(),1))),false);
        int[] stage={0},paid={0};long[] when={0};
        t.succeedWhen(()->{
            var work=ProcessBuffer.get(l,a,false);var peer=ProcessBuffer.get(l,b,false);
            var turn=work.turn;int used=28000-EnergyBuffer.storedJ(l,power,l.getBlockState(power));
            if(stage[0]==0&&turn!=null&&turn.blocked()!=null){
                t.assertTrue(turn.step==1&&peer.turn!=null&&peer.turn.step==0&&l.getBlockState(turn.blocked()).isAir(),"The tool stopped at 45 degrees for the neighbouring **moving mesh**, not a block or a shared factory");
                paid[0]=used;when[0]=l.getGameTime();stage[0]=1;
            }else if(stage[0]==1&&l.getGameTime()-when[0]>30){
                t.assertTrue(paid[0]==used&&work.joules()==6000&&out.isEmpty(),"The obstructed tool cannot take current or pass its neighbour");
                TurnTableTest.put(l,b.west(),Blocks.AIR);VoxelPlant.refresh(l,b.below());stage[0]=2;
            }else if(stage[0]==2&&out.countItem(ENGINE_CRANK_THROW_ITEM.get())==1){
                t.assertTrue(used==14400&&turn.step==0&&feed.isEmpty(),"Removing the interfering jaw frees the aisle without respawning a workpiece");
                System.out.println("TURNTABLE_AISLE_PASS independent_machines=2 service_gap=true blocked_by_parked_jaw_in_air=true stopped_at_deg=45 halt_extra_j=0 paid_before_stop="+paid[0]+" long_radius=2 crank=1 total_J="+used);return;
            }
            t.assertTrue(false,"Waiting stage="+stage[0]+" work="+work.joules()+" step="+(turn==null?"-":turn.step)+" obstruction="+(turn==null?"-":turn.blocked())+" paid="+used);
        });
    }
}
