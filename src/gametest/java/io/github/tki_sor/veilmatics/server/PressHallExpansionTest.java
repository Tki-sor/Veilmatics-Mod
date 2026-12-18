package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import com.mojang.authlib.GameProfile;
import java.util.LinkedHashMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class PressHallExpansionTest {
    static final Identifier CASE=Identifier.fromNamespaceAndPath("veilmatics","press_hall_rolls_its_own_growth");
    @SubscribeEvent public static void function(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(CASE,PressHallExpansionTest::run));}
    @SubscribeEvent public static void cases(RegisterGameTestsEvent e){e.registerTest(CASE,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,CASE),new TestData<>(e.registerEnvironment(CASE),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1200,0,true)));}
    static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(6,5,6));var a=PressHallShapeTest.draft(p,0);
        var revised=new LinkedHashMap<>(a.body());
        for(var die:a.dies())revised.put(die,HALL_PRESS_BED.get().defaultBlockState().setValue(PressHallBed.FACING,EAST));
        var rig=PressHallShapeTest.install(l,new PressHallLayouts.Draft(p,a.control(),a.dies(),revised),0);
        var sender=rig.inputs().get(0);var middle=rig.inputs().get(1);var steel=rig.outputs().get(1);var wide=rig.dies().get(1);
        var bed=(PressBayEntity)l.getBlockEntity(wide);var ram=wide.above(3);var actor=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"press_builder"));
        actor.setGameMode(GameType.SURVIVAL);actor.setPos(Vec3.atCenterOf(wide.south(2)));
        var chuck=new ItemStack(FORMING_DIE_ITEM.get());
        h.assertTrue(bed.fitTool(actor,chuck)&&chuck.isEmpty()&&bed.hasFormingDie(),"Mount a paid physical forming die, not a menu token");
        sender.setItem(0,new ItemStack(Items.IRON_INGOT));middle.setItem(0,new ItemStack(PLANT_FRAME_ITEM.get()));middle.setItem(1,new ItemStack(STEEL_PLATE.get()));
        int[] paidBefore={0};
        h.startSequence().thenWaitUntil(()->h.assertTrue(bed.stockKind()==3&&bed.paid()>0,"One real iron plate passes into the real wide die automatically"))
            .thenExecute(()->{
                paidBefore[0]=bed.paid();h.assertTrue(sender.isEmpty()&&middle.isEmpty(),"Start only after paying the three real components");
                l.setBlockAndUpdate(ram,Blocks.AIR.defaultBlockState());VoxelPlant.refresh(l,rig.control());
            }).thenExecuteAfter(40,()->{
                h.assertTrue(bed.paid()==paidBefore[0]&&bed.strokeSpan()==0&&bed.stockKind()==3&&steel.isEmpty(),
                        "Removing one ram folds its view and freezes its work without disturbing paid parts");
                l.setBlockAndUpdate(ram,HALL_PRESS_RAM.get().defaultBlockState());VoxelPlant.refresh(l,rig.control());
            }).thenWaitUntil(()->h.assertValueEqual(steel.countItem(HALL_PRESS_BEAM_ITEM.get()),2,"The original matched cylinder finishes exactly two crown pieces"))
            .thenExecute(()->{
                for(int x=4;x<=5;x++)l.setBlockAndUpdate(p.offset(x,-1,0),PLANT_FRAME.get().defaultBlockState());
                for(int y=0;y<4;y++)l.setBlockAndUpdate(p.offset(5,y,0),HALL_PRESS_COLUMN.get().defaultBlockState());
                var later=p.east(4);l.setBlockAndUpdate(later,HALL_PRESS_BED.get().defaultBlockState());l.setBlockAndUpdate(later.above(3),HALL_PRESS_RAM.get().defaultBlockState());
                l.setBlockAndUpdate(later.south(),Blocks.BARREL.defaultBlockState());
                ((Container)l.getBlockEntity(later.south())).setItem(0,new ItemStack(Items.IRON_INGOT));
                l.setBlockAndUpdate(later.north(),Blocks.BARREL.defaultBlockState());
                h.assertTrue(PressHallPlan.read(VoxelPlant.refresh(l,rig.control())).bays().size()==2,"No capacity without the actual reaction beam");
                int slot=0;while(steel.getItem(slot).isEmpty())slot++;
                var produced=steel.removeItem(slot,2);actor.setItemInHand(InteractionHand.MAIN_HAND,produced);
                actor.setPos(Vec3.atCenterOf(p.offset(4,3,2)));
                for(int x=4;x<=5;x++){
                    BlockPos prior=p.offset(x-1,4,0);
                    var hit=new BlockHitResult(Vec3.atCenterOf(prior).add(.5,0,0),EAST,prior,false);
                    var result=produced.useOn(new UseOnContext(actor,InteractionHand.MAIN_HAND,hit));
                    h.assertTrue(result.consumesAction()&&l.getBlockState(prior.east()).is(HALL_PRESS_BEAM.get()),"Survival placement uses the very piece made by the second press");
                }
                h.assertTrue(actor.getMainHandItem().isEmpty()&&steel.isEmpty()
                        &&PressHallPlan.read(VoxelPlant.refresh(l,rig.control())).bays().size()==3,
                        "Actual new crown pieces now give the machine its third station");
            }).thenWaitUntil(()->h.assertValueEqual(((Container)l.getBlockEntity(p.offset(4,0,-1))).countItem(IRON_PLATE.get()),1,"The newly supported station works from its own material and original grid"))
            .thenExecute(()->{
                int bought=32000-EnergyBuffer.storedJ(l,rig.boiler(),l.getBlockState(rig.boiler()));
                h.assertValueEqual(bought,2*PressDieWork.FLAT.workJ(3)+PressDieWork.CROWN.workJ(3),"No double debit when reattaching the genuine cylinder");
                System.out.println("PRESS_SELF_EXTENSION_PASS internal_plate=1 two_paid_crown_pieces=2 survival_built=2 installed_bays=3 partial_j_reused="+paidBefore[0]+" real_total_J="+bought);
            }).thenSucceed();
    }
}
