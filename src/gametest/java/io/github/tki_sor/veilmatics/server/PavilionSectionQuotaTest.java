package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class PavilionSectionQuotaTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","bounded_parallel_lab_specimens");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,PavilionSectionQuotaTest::work));}
    @SubscribeEvent static void register(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1700,0,true)));
    }
    private static Container stock(ServerLevel l,BlockPos p){
        l.setBlockAndUpdate(p,Blocks.BARREL.defaultBlockState());return (Container)l.getBlockEntity(p);
    }
    private static BlockPos supply(GameTestHelper t,ServerLevel l,BlockPos consumer,Direction out){
        var cable=consumer.relative(out);var battery=consumer.relative(out,2);
        l.setBlockAndUpdate(cable,POWER_CABLE.get().defaultBlockState());
        l.setBlockAndUpdate(battery,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,out.getOpposite()));
        t.assertTrue(EnergyBuffer.storeJ(l,battery,l.getBlockState(battery),12000),"a physically placed metered power source");
        return battery;
    }
    private static int used(ServerLevel l,BlockPos p){return 12000-EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    private static void work(GameTestHelper t){
        var l=t.getLevel();var center=t.absolutePos(new BlockPos(7,6,7));
        var core=new BlockPos((center.getX()>>4)*16+6,center.getY(),(center.getZ()>>4)*16+5);
        for(int x=-2;x<=5;++x)for(int y=0;y<=5;++y)for(int z=-2;z<=6;++z)
            l.setBlockAndUpdate(core.offset(x,y,z),Blocks.AIR.defaultBlockState());
        PavilionLayouts.parallel(true).forEach((p,s)->l.setBlockAndUpdate(core.offset(p),s));
        var annex=core.south(4);
        var first=stock(l,core.west());var second=stock(l,annex.west());
        var firstTray=supply(t,l,core,NORTH);var secondTray=supply(t,l,annex,SOUTH);
        var firstLab=supply(t,l,core.offset(2,1,0),EAST);var secondLab=supply(t,l,core.offset(2,1,4),EAST);
        var joined=VoxelPlant.refresh(l,core);
        t.assertTrue(joined.formed()&&joined.bounds().x()==5&&joined.bounds().y()==5&&joined.bounds().z()==5,
                "same irregular physical research machine has one core and spans five blocks in each direction");
        var routing=PavilionDispatch.active(l,joined);
        t.assertTrue(routing.bays(core).size()==2&&routing.bays(annex).isEmpty()&&routing.sharing().contains(annex),
                "overlapping real rails allow exactly one dispatch source");
        var actor=new net.neoforged.neoforge.common.util.FakePlayer(l,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"section_operator"));
        WorkshopReach.update(actor.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE),true);
        // The connected structure can be surveyed without a cover directly
        // over the real mode switch. Stand above its reachable top, not behind the feed barrel.
        l.setBlockAndUpdate(annex.above(),Blocks.AIR.defaultBlockState());
        actor.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(annex.above()));
        var head=l.getBlockState(annex);
        var crest=net.minecraft.world.phys.Vec3.atCenterOf(annex).add(0,.5,0);
        var touch=new net.minecraft.world.phys.BlockHitResult(crest,UP,annex,false);
        var permission=((PavilionBlock.Head)head.getBlock()).useItemOn(new ItemStack(POWER_PROBE.get()),head,l,annex,actor,
                net.minecraft.world.InteractionHand.MAIN_HAND,touch);
        t.assertTrue(permission.consumesAction()&&l.getBlockState(annex).getValue(PavilionBlock.Head.SECTIONED),
                "an ordinary use of the actual probe sets the physical intake mode");
        var split=VoxelPlant.refresh(l,core);
        var sections=PavilionDispatch.active(l,split);
        var central=core.offset(1,1,2);
        t.assertTrue(split.formed()&&sections.sectioned()&&sections.bays(core).size()==1&&sections.bays(annex).size()==1
                &&l.getBlockState(central).is(ANALYSIS_BUS.get())&&!sections.sections().containsKey(central),
                "two exclusive proper sections while the connecting rails and one controller stay in place");

        var ledger=ResearchLedger.get(l);
        t.assertTrue(ledger.select(ledger.snapshot(l).revision(),ResearchNetwork.Action.PLAN,"handling"),"real four-sample request");
        var bayA=(AnalyzerEntity)l.getBlockEntity(core.offset(2,1,0));
        var bayB=(AnalyzerEntity)l.getBlockEntity(core.offset(2,1,4));
        t.assertTrue(bayA.receive(l,new ItemStack(SHAFT.get()),true)&&bayB.receive(l,new ItemStack(IRON_PLATE.get()),true)
                &&bayB.receive(l,new ItemStack(IRON_PLATE.get()),true),"three physical specimens in local analyzer trays");
        var primary=(PavilionSupply)l.getBlockEntity(core);
        var satellite=(PavilionSupply)l.getBlockEntity(annex);
        t.startSequence().thenWaitUntil(()->t.assertTrue(ledger.requested(SHAFT.get().asItem())==1
                       &&ledger.requested(IRON_PLATE.get())==0,"genuinely paid for three proofs; exactly one physical shaft requested"))
            .thenExecute(()->{first.setItem(0,new ItemStack(SHAFT.get()));second.setItem(0,new ItemStack(SHAFT.get()));})
            .thenWaitUntil(()->t.assertTrue(primary.parcel().is(SHAFT.get().asItem())||satellite.parcel().is(SHAFT.get().asItem()),
                    "one installed cart actually takes the one missing sample"))
            .thenExecuteAfter(15,()->{
                t.assertValueEqual(first.countItem(SHAFT.get().asItem())+second.countItem(SHAFT.get().asItem()),1,
                        "the other real source keeps its part even while that last workpiece is moving");
            }).thenWaitUntil(()->t.assertTrue(ResearchLedger.has(l,"handling"),"all four specimens identified"))
            .thenExecute(()->{
                t.assertValueEqual(used(l,firstTray)+used(l,secondTray),240,"only one physical three-edge delivery was bought");
                t.assertValueEqual(used(l,firstLab)+used(l,secondLab),16000,"normal live research bill remains intact");
                t.assertTrue(first.countItem(SHAFT.get().asItem())+second.countItem(SHAFT.get().asItem())==1
                        &&primary.parcel().isEmpty()&&satellite.parcel().isEmpty(),"the spare is never withdrawn or duplicated");
                System.out.println("LAB_SHARED_NEED_PASS: 2 live lane heads compete for the last actual specimen, 1 shaft stays in its original bin, 240J transport + 16kJ study.");
            }).thenSucceed();
    }
}
