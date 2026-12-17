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
public final class FoundryGradeTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","foundry_sample_routing");
    private static final BlockPos P=new BlockPos(4,3,4);
    @SubscribeEvent public static void functions(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,FoundryGradeTest::run));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        var env=e.registerEnvironment(ID);
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(env,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),480,0,true)));
    }
    private static void mark(GameTestHelper h,BlockPos loc,net.minecraft.world.item.Item item,int selected){
        var level=h.getLevel();var p=h.absolutePos(loc);
        var player=new net.neoforged.neoforge.common.util.FakePlayer(level,new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"metal-sort")){
            @Override public void sendOverlayMessage(net.minecraft.network.chat.Component text){}
        };
        player.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(p.south(2)));
        var stack=new net.minecraft.world.item.ItemStack(item,2);
        var hand=net.minecraft.world.InteractionHand.MAIN_HAND;player.setItemInHand(hand,stack);
        var hit=new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(p),UP,p,false);
        h.assertTrue(level.getBlockState(p).useItemOn(stack,level,player,hand,hit).consumesAction(),"Sample selects the mouth");
        h.assertValueEqual(stack.getCount(),2,"Selecting a metal doesn't spend the sample");
        h.assertValueEqual((int)level.getBlockState(p).getValue(InductionHearth.Mouth.METAL),selected,"Live mouth records the sample");
    }

    private static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(P);var steel=STEEL_PLATE.get();var plate=IRON_PLATE.get();
        var copper=net.minecraft.world.item.Items.COPPER_INGOT;var raw=CRUSHED_COPPER.get();var coal=net.minecraft.world.item.Items.CHARCOAL;
        h.setBlock(P,INDUCTION_HEARTH.get());h.setBlock(P.above(),MELT_CRUCIBLE.get());h.setBlock(P.above().west(),HEARTH_WINDING.get());
        h.setBlock(P.west(),CHARGE_HATCH.get());h.setBlock(P.north(),CHARGE_HATCH.get());
        h.setBlock(P.east(),CASTING_TAP.get());h.setBlock(P.south(),CASTING_TAP.get());
        for(var face:new net.minecraft.core.Direction[]{NORTH,SOUTH,WEST,EAST})h.setBlock(P.relative(face,2),Blocks.BARREL);
        var cuin=(net.minecraft.world.Container)l.getBlockEntity(p.west(2));var fein=(net.minecraft.world.Container)l.getBlockEntity(p.north(2));
        var cuout=(net.minecraft.world.Container)l.getBlockEntity(p.east(2));var feout=(net.minecraft.world.Container)l.getBlockEntity(p.south(2));
        var actor=ProcessBuffer.get(l,p,true);VoxelPlant.refresh(l,p);
        mark(h,P.west(),copper,2);mark(h,P.north(),steel,3);mark(h,P.east(),copper,2);mark(h,P.south(),steel,3);
        mark(h,P.east(),copper,0);mark(h,P.east(),copper,2);
        var entry=(InductionHearth.Mouth)l.getBlockState(p.west()).getBlock();
        var buf=ProcessBuffer.get(l,p.west(),true);
        h.assertValueEqual(entry.admit(l,buf,WEST,plate.getDefaultInstance(),false),WorkshopHatch.Admission.WRONG_RECIPE,"Wrong stock cannot enter the labelled belt port");
        var drawing=entry.planState(l.getBlockState(p.west()));
        h.assertValueEqual((int)drawing.getValue(InductionHearth.Mouth.METAL),2,"The drawing keeps the selected metal");
        h.assertTrue(!drawing.getValue(VoxelPlantBlock.FORMED),"The drawing never duplicates a live machine");
        // Each stock is deliberately connected to the wrong marked inlet.
        cuin.setItem(0,new net.minecraft.world.item.ItemStack(plate,4));cuin.setItem(1,coal.getDefaultInstance());
        fein.setItem(0,new net.minecraft.world.item.ItemStack(raw,4));
        actor.store(15600);fill(h,actor,750);
        h.startSequence().thenIdle(40).thenExecute(()->{
            h.assertValueEqual(actor.joules(),15600,"Swapped ore and steel charge do not consume power");
            h.assertValueEqual(actor.waterMb(),750,"Wrong stock does not cost water");
            var plates=cuin.removeItem(0,4);var fuel=cuin.removeItem(1,1);
            cuin.setItem(0,fein.removeItem(0,4));fein.setItem(0,plates);fein.setItem(1,fuel);
            for(int i=0;i<cuout.getContainerSize();i++)cuout.setItem(i,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE,64));
        }).thenWaitUntil(()->h.assertValueEqual(feout.countItem(steel),4,"Steel line keeps running while the copper dock is full"))
        .thenExecute(()->{
            h.assertValueEqual(feout.countItem(copper),0,"Copper cannot use spare room in the steel warehouse");
            h.assertValueEqual(cuin.countItem(raw),4,"Copper ore waits in its real hopper");
            h.assertValueEqual(actor.waterMb(),250,"Only the steel heat took water");
            h.assertValueEqual(actor.joules(),8400,"Only the steel heat took power");
            cuout.removeItem(0,64);
        }).thenWaitUntil(()->h.assertValueEqual(cuout.countItem(copper),5,"Five copper ingots go to their own port"))
        .thenExecute(()->{
            h.assertValueEqual(feout.countItem(steel),4,"Steel stock remains undisturbed");
            h.assertValueEqual(actor.waterMb(),0,"Two exact cooling charges");
            h.assertValueEqual(actor.joules(),0,"Two exact power charges");
            System.out.println("VEIL_FOUNDRY_GRADES: player-marked copper and steel mouths; swapped material rejected; blocked copper line doesn't stop separate steel, 4 steel/5 copper to separate outlets, 15.6kJ/750mB; sample and blueprint preserved");
        }).thenSucceed();
    }
    private static void fill(GameTestHelper h,ProcessBuffer b,int n){
        try(var tx=Transaction.openRoot()){
            h.assertValueEqual(b.handler(null,false).insert(0,FluidResource.of(Fluids.WATER),n,tx),n,"Real quench reservoir");
            tx.commit();
        }
    }
}
