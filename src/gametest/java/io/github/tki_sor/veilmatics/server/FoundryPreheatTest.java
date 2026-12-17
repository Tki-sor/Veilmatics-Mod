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
public final class FoundryPreheatTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","foundry_paid_preheat");
    private static final BlockPos P=new BlockPos(4,3,4);
    @SubscribeEvent public static void functions(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,FoundryPreheatTest::run));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        var env=e.registerEnvironment(ID);
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(env,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),500,0,true)));
    }
    private static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(P);var raw=CRUSHED_COPPER.get();
        var coal=net.minecraft.world.item.Items.CHARCOAL;var copper=net.minecraft.world.item.Items.COPPER_INGOT;
        h.setBlock(P,INDUCTION_HEARTH.get());h.setBlock(P.west(),CHARGE_HATCH.get());h.setBlock(P.east(),CASTING_TAP.get());
        h.setBlock(P.above(),MELT_CRUCIBLE.get());h.setBlock(P.above().west(),HEARTH_WINDING.get());
        // A roof-mounted stove, not a prescribed side or a filled cube.
        h.setBlock(P.above(2),CHARGE_REGENERATOR.get());h.setBlock(P.above(3),Blocks.BARREL);
        h.setBlock(P.west(2),Blocks.BARREL);h.setBlock(P.east(2),Blocks.BARREL);
        var feed=(net.minecraft.world.Container)l.getBlockEntity(p.west(2));var charge=(net.minecraft.world.Container)l.getBlockEntity(p.above(3));
        var finish=(net.minecraft.world.Container)l.getBlockEntity(p.east(2));var core=ProcessBuffer.get(l,p,true);
        var brick=ProcessBuffer.get(l,p.above(2),true);var roof=p.above(2);
        feed.setItem(0,new net.minecraft.world.item.ItemStack(raw,12));charge.setItem(0,coal.getDefaultInstance());
        for(int i=0;i<finish.getContainerSize();i++)finish.setItem(i,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE,64));
        fill(h,core,750);core.store(9200);VoxelPlant.refresh(l,p);
        h.startSequence().thenIdle(30).thenExecute(()->{
            h.assertTrue(VoxelPlant.read(l,p).formed(),"Folded furnace with overhead checker chamber forms");
            h.assertValueEqual(charge.countItem(coal),1,"Blocked tap lights no coal");
            h.assertValueEqual(core.joules(),9200,"Blocked tap charges no coil");finish.removeItem(0,64);
        }).thenWaitUntil(()->h.assertValueEqual(finish.countItem(copper),5,"First preheated cast"))
        .thenExecute(()->{
            h.assertValueEqual(charge.countItem(coal),0,"First heat burns one real charcoal");
            h.assertValueEqual(brick.blastCredit,5,"Eight heat shares minus first three");
            h.assertTrue(brick.getBlockState().getValue(FoundryRegenerator.BANKED),"Glow follows real stored heat");
            h.assertValueEqual(core.joules(),6800,"First heat uses 2.4 kJ");
            var reg=l.registryAccess();var saved=brick.saveWithoutMetadata(reg);brick.blastCredit=0;
            brick.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,reg,saved));
            h.assertValueEqual(brick.blastCredit,5,"World save restores the band of stored heat");
            var part=(FoundryRegenerator)brick.getBlockState().getBlock();
            h.assertTrue(!part.planState(brick.getBlockState()).getValue(FoundryRegenerator.BANKED),"Blueprint doesn't copy burned heat");
        }).thenWaitUntil(()->h.assertValueEqual(finish.countItem(copper),10,"Second heat uses stored warmth"))
        .thenExecute(()->{
            h.assertValueEqual(brick.blastCredit,2,"Only two shares left for the last heat");
            h.assertValueEqual(core.joules(),4400,"Second heat uses 2.4 kJ; no second charcoal");
        }).thenWaitUntil(()->h.assertValueEqual(finish.countItem(copper),15,"The coil can make up the missing third share"))
        .thenExecute(()->{
            h.assertValueEqual(brick.blastCredit,0,"One charcoal cannot preheat all nine shares");
            h.assertTrue(!brick.getBlockState().getValue(FoundryRegenerator.BANKED),"Cold brickwork stops glowing");
            h.assertValueEqual(core.joules(),0,"Last heat paid 4.4 kJ");h.assertValueEqual(core.waterMb(),0,"Three real coolant charges");
            h.assertValueEqual(feed.countItem(raw),0,"All twelve real crushed copper were used");
            System.out.println("VEIL_FOUNDRY_PREHEAT: roof chamber, blocked discharge no fuel or electricity; 12 crushed copper + 1 real charcoal + 9.2 kJ + 750mB = 15 copper, vs 25.2kJ pure induction. 5/2/0 physical heat credits; save restored, schematic cleared.");
        }).thenSucceed();
    }
    private static void fill(GameTestHelper h,ProcessBuffer b,int n){
        try(var tx=Transaction.openRoot()){
            h.assertValueEqual(b.handler(null,false).insert(0,FluidResource.of(Fluids.WATER),n,tx),n,"Real quench reservoir");
            tx.commit();
        }
    }
}
