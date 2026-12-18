package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.QuarryFieldTest.*;
import static net.minecraft.core.Direction.*;
import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class QuarryGradeTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"quarry_spoil_reclamation");
    @SubscribeEvent public static void reg(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,QuarryGradeTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(
        e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),1300,0,true)));}
    private static BlockPos veto;
    private static ServerLevel district;
    private static int declined;
    @SubscribeEvent public static void claimed(BlockEvent.EntityPlaceEvent e){if(district==e.getLevel()&&e.getPos().equals(veto)){declined++;e.setCanceled(true);}}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(4,6,4));var a=p.south();var b=a.east(6);var low=a.west().below();var high=a.west();
        for(int i=1;i<=6;i++)set(l,p.east(i),PLANT_FRAME.get());aim(l,p,WIRE_SAW_DRIVE.get(),WEST);
        aim(l,a,QUARRY_SHEAVE.get(),EAST);aim(l,b,QUARRY_SHEAVE.get(),WEST);set(l,a.below(),QUARRY_SLIDE.get());set(l,b.below(),QUARRY_SLIDE.get());
        aim(l,low,QUARRY_BACKFILL_CHUTE.get(),NORTH);aim(l,high,QUARRY_BACKFILL_CHUTE.get(),WEST);
        for(int i=1;i<=5;i++){set(l,a.east(i),Blocks.AIR);set(l,a.east(i).below(),i==2?Blocks.AIR:Blocks.STONE);
            set(l,a.east(i).below(2),i==4?Blocks.AIR:Blocks.STONE);set(l,a.east(i).below(3),Blocks.STONE);}
        var export=p.west();var returns=export.below();set(l,export,Blocks.BARREL);set(l,returns,Blocks.HOPPER);
        set(l,returns.below(),Blocks.STONE);set(l,high.west(),Blocks.BARREL);set(l,high.above(),Blocks.BARREL);
        var products=(Container)l.getBlockEntity(export);var returned=(Container)l.getBlockEntity(returns);
        var local=(Container)l.getBlockEntity(high.west());var reserve=(Container)l.getBlockEntity(high.above());
        var boiler=p.north(2);l.setBlockAndUpdate(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,4));
        set(l,p.north(),POWER_CABLE.get());var worker=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"surveyor"));
        worker.setPos(Vec3.atCenterOf(p.above(2)));worker.setShiftKeyDown(true);
        var motor=(QuarryLedger)l.getBlockEntity(p);var g=VoxelPlant.refresh(l,p);t.assertTrue(g.formed()&&g.count(QuarrySpreader.ROLE)==2,"two physical grades on one supported quarry");
        java.util.function.Consumer<BlockPos> sign=q->l.getBlockState(q).useWithoutItem(l,worker,new BlockHitResult(Vec3.atCenterOf(q),UP,q,false));
        java.util.function.IntSupplier energy=()->EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler));
        java.util.function.IntSupplier stock=()->products.countItem(Items.COBBLESTONE)+returned.countItem(Items.COBBLESTONE);
        district=l;veto=null;declined=0;
        t.startSequence().thenExecute(()->{sign.accept(p);t.assertValueEqual(motor.remaining(),8,"eight real stones and two pre-existing air cells");})
          .thenWaitUntil(()->t.assertTrue(stock.getAsInt()==8&&motor.carried()==0,"eight dry cuts discharged to the real hopper/return barrel"))
          .thenExecute(()->{
            t.assertValueEqual(motor.fill.surveyed(),8,"only the eight actual excavations were signed");
            t.assertValueEqual(energy.getAsInt(),6000,"four 1200 J surface cuts + four 1300 J deep cuts");
            set(l,a.east(3).below(2),Blocks.BARREL);var crate=(Container)l.getBlockEntity(a.east(3).below(2));crate.setItem(0,new ItemStack(Items.IRON_INGOT,1));
            // Claim deny happens on the actual NeoForge place hook. Stone for
            // the low pass flows down the real vanilla hopper, not into the
            // spreader's custody by a scripted debit.
            veto=a.east().below(2);sign.accept(low);t.assertTrue(motor.fill.active(),"signed only low grade");
          }).thenWaitUntil(()->t.assertTrue(declined>0&&l.getBlockState(a.east(2).below(2)).is(Blocks.COBBLESTONE)&&l.getBlockState(a.east(5).below(2)).is(Blocks.COBBLESTONE),"reused actual spoil on both accessible low cells despite the protected site"))
          .thenExecute(()->{
            t.assertTrue(l.isEmptyBlock(veto)&&stock.getAsInt()==6,"claim callback rolled back speculative terrain without taking another block");
            t.assertValueEqual(energy.getAsInt(),5200,"only two finished placements cost energy");veto=null;
          }).thenWaitUntil(()->t.assertTrue(!motor.fill.active()&&l.getBlockState(a.east().below(2)).is(Blocks.COBBLESTONE),"permitted third low cell finished after release"))
          .thenExecute(()->{
            t.assertTrue(l.isEmptyBlock(a.east().below())&&l.isEmptyBlock(a.east(2).below()),"low chute did not fill the surface or its pre-existing cavity");
            var donor=returned.countItem(Items.COBBLESTONE)>0?returned:products;
            for(int i=0;i<donor.getContainerSize();i++){if(donor.getItem(i).is(Items.COBBLESTONE)){local.setItem(0,donor.removeItem(i,1));donor.setChanged();break;}}
            reserve.setItem(0,new ItemStack(Items.DIRT,2));reserve.setChanged();sign.accept(high);
            // After the quote a player builds machinery in one of the cells.
            set(l,a.east(3).below(),Blocks.BARREL);var cellar=(Container)l.getBlockEntity(a.east(3).below());cellar.setItem(0,new ItemStack(Items.REDSTONE,2));
          }).thenWaitUntil(()->t.assertTrue(l.getBlockState(a.east().below()).is(Blocks.COBBLESTONE)&&l.getBlockState(a.east(5).below()).is(Blocks.DIRT),"local stone first; exactly one imported block only after that"))
          .thenExecuteAfter(75,()->{
            t.assertTrue(l.isEmptyBlock(a.east(4).below())&&l.isEmptyBlock(a.east(4).below(2))&&l.isEmptyBlock(a.east(2).below()),"cannot bridge an unmined underground void or fill the unmarked natural hollow");
            t.assertTrue(((Container)l.getBlockEntity(a.east(3).below(2))).countItem(Items.IRON_INGOT)==1&&((Container)l.getBlockEntity(a.east(3).below())).countItem(Items.REDSTONE)==2,"existing warehouses and their contents retained");
            t.assertValueEqual(energy.getAsInt(),4000,"10 kJ mining + 2 kJ for five actual compacted blocks; obstructions cannot burn the sixth");
            t.assertTrue(stock.getAsInt()==4&&local.countItem(Items.COBBLESTONE)==0&&reserve.countItem(Items.DIRT)==1,"4 of 8 mined stones remain; only 1 of 2 imported dirt spent");
            sign.accept(high);t.assertTrue(!motor.fill.active(),"player can pause unfinished, obstructed work without cancelling the excavation records");
            district=null;veto=null;System.out.println("VEIL_RECLAIM: eight actual cut world cells, two physical grades. Five filled from bottom up with 4 returned cobblestone + 1 imported dirt, 4000 J remains of 16 kJ. Two unmined voids and both installed barrels with their contents preserved. A denied NeoForge placement spent zero; other cells kept working.");
          }).thenSucceed();
    }
}
