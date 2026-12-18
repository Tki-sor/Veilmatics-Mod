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
public final class PavilionSectionTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","route_two_samples_through_connected_rail");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,PavilionSectionTest::work));}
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
        first.setItem(0,new ItemStack(SHAFT.get(),2));second.setItem(0,new ItemStack(IRON_PLATE.get(),2));
        var primary=(PavilionSupply)l.getBlockEntity(core);var satellite=(PavilionSupply)l.getBlockEntity(annex);
        var cut=core.offset(1,1,0);
        int[] firstPaid={0};
        t.startSequence().thenWaitUntil(()->t.assertTrue(!primary.parcel().isEmpty()&&!satellite.parcel().isEmpty()
                        &&cut.equals(primary.nextPosition()),"simultaneous paid cars each go toward the physically closest working bay"))
            .thenExecute(()->{
                firstPaid[0]=used(l,firstTray);
                l.setBlockAndUpdate(cut,Blocks.AIR.defaultBlockState());VoxelPlant.refresh(l,core);
            })
            .thenWaitUntil(()->t.assertValueEqual(ledger.requested(IRON_PLATE.get()),0,"the other occupied section keeps serving real samples"))
            .thenExecute(()->{
                t.assertTrue(!primary.parcel().isEmpty()&&used(l,firstTray)==firstPaid[0]
                        &&first.countItem(SHAFT.get().asItem())==1,"severed workpiece stays aboard without advancing the paid meter");
                l.setBlockAndUpdate(cut,ANALYSIS_BUS.get().defaultBlockState());VoxelPlant.refresh(l,core);
            }).thenWaitUntil(()->t.assertTrue(ResearchLedger.has(l,"handling"),"same section reopens and finishes the real project"))
            .thenExecute(()->{
                t.assertValueEqual(used(l,firstTray)+used(l,secondTray),960,"two real specimens on each disjoint three-edge path, no repeat charge");
                t.assertValueEqual(used(l,firstLab)+used(l,secondLab),16000,"four actual proofs at full price");
                t.assertTrue(first.isEmpty()&&second.isEmpty()&&primary.parcel().isEmpty()&&satellite.parcel().isEmpty()
                         &&l.getBlockState(central).is(ANALYSIS_BUS.get()),"no phantom sample or shared shortcut");
                System.out.println("RESEARCH_SECTIONS_PASS connected 5 cubed, 2 simultaneously operating cars on disjoint physical rails, 4 real specimens: 960J transport + 16000J research; removing one support retains the paid item.");
            }).thenSucceed();
    }
}
