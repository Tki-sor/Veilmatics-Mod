package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class FoundryValveTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","foundry_mould_overflow");
    private static final BlockPos P=new BlockPos(4,3,4);
    @SubscribeEvent public static void functions(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,FoundryValveTest::run));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        var env=e.registerEnvironment(ID);
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(env,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),260,0,true)));
    }
    private static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(P);BlockPos T=P.east(),V=P.east(2),C=V.east(),B=V.south(),S=B.south();
        h.setBlock(P,INDUCTION_HEARTH.get());h.setBlock(P.west(),CHARGE_HATCH.get());h.setBlock(T,CASTING_TAP.get());
        h.setBlock(P.above(),MELT_CRUCIBLE.get());h.setBlock(P.above().west(),HEARTH_WINDING.get());
        h.setBlock(P.west(2),Blocks.BARREL);h.setBlock(V,CASTING_DIVERTER.get().defaultBlockState().setValue(CastingTroughBlock.FACING,EAST));
        h.setBlock(B.below(),Blocks.STONE);h.setBlock(B,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,SOUTH));
        var raw=CRUSHED_COPPER.get();var copper=net.minecraft.world.item.Items.COPPER_INGOT;
        var feed=(net.minecraft.world.Container)l.getBlockEntity(p.west(2));
        var core=ProcessBuffer.get(l,p,true);
        var mouth=ProcessBuffer.get(l,h.absolutePos(T),true);
        feed.setItem(0,new net.minecraft.world.item.ItemStack(raw,8));core.store(16800);fill(h,core,500);VoxelPlant.refresh(l,p);
        h.startSequence().thenIdle(30).thenExecute(()->{
            h.assertValueEqual(feed.countItem(raw),8,"An unfinished hot run is not cold overflow");
            h.assertValueEqual(core.joules(),16800,"No power paid for broken hot run");
            h.setBlock(C,CONTINUOUS_CASTER.get());var mill=ProcessBuffer.get(l,h.absolutePos(C),true);
            var cs=mill.getBlockState();var ports=MachinePorts.resolve(l,h.absolutePos(C),cs).with(MachinePorts.Role.FEED,WEST);
            h.assertTrue(ports.holds(l,h.absolutePos(C),cs)||ports.write(l,h.absolutePos(C),cs),"Caster aligns to the selector");
            mill.workshop().tray(MachinePorts.Role.FEED).setItem(0,new net.minecraft.world.item.ItemStack(copper,13));
        }).thenWaitUntil(()->{
            h.assertValueEqual(mouth.workshop().tray(MachinePorts.Role.PRODUCT).countItem(copper),4,"First ingot on blocked belt, four solid ingots held");
        }).thenExecute(()->{
            var mill=ProcessBuffer.get(l,h.absolutePos(C),true);
            h.assertValueEqual(feed.countItem(raw),4,"Only one batch went into the overflow mould");
            h.assertValueEqual(mill.workshop().tray(MachinePorts.Role.FEED).countItem(copper),13,"No metal appeared in the full basin");
            h.assertValueEqual(mill.casting,0L,"No heat appeared in the full basin");
            var reg=l.registryAccess();var tag=mouth.saveWithoutMetadata(reg);
            mouth.casting=0;mouth.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,reg,tag));
            h.assertValueEqual(mouth.casting,(long)EAST.get3DDataValue()+1,"Reload preserved the committed ingot arm");
            mill.workshop().tray(MachinePorts.Role.FEED).clearContent();
        }).thenWaitUntil(()->{
            var mill=ProcessBuffer.get(l,h.absolutePos(C),true);
            h.assertValueEqual(mill.workshop().tray(MachinePorts.Role.FEED).countItem(copper),5,"Once the caster has room only fresh metal can take the hot leg");
        }).thenExecute(()->{
            h.assertValueEqual(mouth.workshop().tray(MachinePorts.Role.PRODUCT).countItem(copper),4,"Cooled remainder did not turn hot again");
            h.setBlock(S,Blocks.BARREL);
        }).thenWaitUntil(()->{
            h.assertValueEqual(((net.minecraft.world.Container)l.getBlockEntity(h.absolutePos(S))).countItem(copper),5,"All solid mould ingots reached their actual warehouse");
        }).thenExecute(()->{
            h.assertValueEqual(feed.countItem(raw),0,"Exactly eight crushed copper paid");h.assertValueEqual(core.waterMb(),0,"Two cooling bills");
            h.assertValueEqual(core.joules(),0,"Two heat bills");
            System.out.println("VEIL_CAST_VALVE: broken hot run blocks; full basin sends 5 solids through actual belt; reset restores five new hot ingots and preserves four cold in flight on reload; 8 ore→10 discrete products");
        }).thenSucceed();
    }
    private static void fill(GameTestHelper h,ProcessBuffer b,int n){
        try(var tx=Transaction.openRoot()){
            h.assertValueEqual(b.handler(null,false).insert(0,FluidResource.of(Fluids.WATER),n,tx),n,"Real quench reservoir");
            tx.commit();
        }
    }
}
