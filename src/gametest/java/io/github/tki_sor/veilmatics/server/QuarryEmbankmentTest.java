package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.QuarryFieldTest.*;
import static net.minecraft.core.Direction.*;
import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class QuarryEmbankmentTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"quarry_staked_embankment");
    @SubscribeEvent public static void reg(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,QuarryEmbankmentTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(
        e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),1200,0,true)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(3,6,4));var a=p.south();var end=a.east(7);var bank=a.south();
        var postA=bank.west();var postB=end.south().east();var inlet=a.west();var near=p.west();var imported=inlet.above();
        for(int i=1;i<=7;i++)set(l,p.east(i),PLANT_FRAME.get());aim(l,p,WIRE_SAW_DRIVE.get(),WEST);aim(l,a,QUARRY_SHEAVE.get(),EAST);aim(l,end,QUARRY_SHEAVE.get(),WEST);
        for(var base:java.util.List.of(a,end)){set(l,base.below(),QUARRY_SLIDE.get());set(l,base.south(),QUARRY_CROSS_SLIDE.get());set(l,base.south().below(),QUARRY_SLIDE.get());}
        aim(l,inlet,QUARRY_BACKFILL_CHUTE.get(),NORTH);aim(l,postA,QUARRY_GRADE_POST.get(),EAST);aim(l,postB,QUARRY_GRADE_POST.get(),EAST);
        for(int i=1;i<=6;i++){
            set(l,a.east(i),Blocks.AIR);set(l,a.east(i).below(),i<=4?Blocks.STONE:Blocks.AIR);set(l,a.east(i).below(2),Blocks.IRON_ORE);
            for(int d=0;d<=3;d++)set(l,bank.east(i).below(d),Blocks.AIR);
            if(i!=5)set(l,bank.east(i).below(i==1?2:3),Blocks.STONE);
        }
        // A cellar, a full cauldron and an unsupported sunk shaft cross the proposed factory bank.
        var cellar=bank.east(3).below();set(l,cellar,Blocks.BARREL);((Container)l.getBlockEntity(cellar)).setItem(0,new ItemStack(Items.GOLD_INGOT));
        var water=bank.east(4).below();set(l,water,Blocks.WATER_CAULDRON);
        set(l,near,Blocks.BARREL);set(l,imported,Blocks.BARREL);var cutBin=(Container)l.getBlockEntity(near);var soil=(Container)l.getBlockEntity(imported);
        soil.setItem(0,new ItemStack(Items.DIRT,2));soil.setChanged();
        var boiler=p.north(2);l.setBlockAndUpdate(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,4));set(l,p.north(),POWER_CABLE.get());
        var user=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"earthworks"));user.setPos(Vec3.atCenterOf(p.above(2)));var core=(QuarryLedger)l.getBlockEntity(p);
        java.util.function.BiConsumer<BlockPos,Boolean> use=(at,sign)->{user.setShiftKeyDown(sign);l.getBlockState(at).useWithoutItem(l,user,new BlockHitResult(Vec3.atCenterOf(at),UP,at,false));};
        java.util.function.IntSupplier power=()->EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler));
        VoxelPlant.refresh(l,p);
        t.startSequence().thenExecute(()->{use.accept(p,true);t.assertValueEqual(core.remaining(),4,"four signed stones on the ridge, none mined from the bank");})
         .thenWaitUntil(()->t.assertTrue(cutBin.countItem(Items.COBBLESTONE)==4&&core.carried()==0,"ridge spoil discharged directly into the chute's ordinary return barrel"))
         .thenExecute(()->{
            t.assertValueEqual(power.getAsInt(),11200,"four full in-world cuts");use.accept(postA,true);t.assertTrue(!core.fill.active(),"misaligned pair is not a permission");
            aim(l,postB,QUARRY_GRADE_POST.get(),WEST);var g=VoxelPlant.refresh(l,p);var pair=QuarryGradePost.markers(g).get(postA);
            t.assertTrue(pair!=null&&pair.has(postB)&&pair.line().offset()==1,"two facing staffs on opposite sides of the real cross-slide");
            var measured=QuarryGradePost.measure(l,pair,user);t.assertValueEqual(measured.cells().size(),5,"six station widths, five fill cells across three safe columns");
            t.assertValueEqual(measured.omitted(),3,"cellar, cauldron and bottomless shaft excluded");use.accept(postB,false);
         }).thenExecuteAfter(40,()->{
            t.assertTrue(!core.fill.active()&&cutBin.countItem(Items.COBBLESTONE)==4&&power.getAsInt()==11200,"a survey is not an order");
            use.accept(postA,true);t.assertTrue(core.fill.active(),"signed the independent new bank");set(l,postB,Blocks.AIR);VoxelPlant.refresh(l,p);
         }).thenExecuteAfter(60,()->{
            t.assertTrue(core.fill.active()&&cutBin.countItem(Items.COBBLESTONE)==4&&power.getAsInt()==11200,"missing marker suspends the actual order without using earth or energy");
            aim(l,postB,QUARRY_GRADE_POST.get(),WEST);VoxelPlant.refresh(l,p);
         }).thenWaitUntil(()->t.assertTrue(!core.fill.active()&&cutBin.countItem(Items.COBBLESTONE)==0,"after marker repair the carriage finishes the bank using actual local spoil first"))
         .thenExecute(()->{
            int cobble=0,dirt=0;for(int i:new int[]{1,2,6})for(int y=1;y<=(i==1?1:2);y++){var s=l.getBlockState(bank.east(i).below(y));if(s.is(Blocks.COBBLESTONE))cobble++;if(s.is(Blocks.DIRT))dirt++;}
            t.assertTrue(cobble==4&&dirt==1&&soil.countItem(Items.DIRT)==1,"received all four locally mined blocks and exactly one imported block at real finished levels");
            t.assertTrue(((Container)l.getBlockEntity(cellar)).countItem(Items.GOLD_INGOT)==1&&l.getBlockState(water).is(Blocks.WATER_CAULDRON)&&l.isEmptyBlock(bank.east(5).below(2)),"unrelated factory infrastructure and deep natural hole untouched");
            t.assertTrue(core.fill.surveyed()==4&&l.isEmptyBlock(a.east().below()),"distinct cut-bank receipts retained for later reclamation");
            t.assertValueEqual(power.getAsInt(),9000,"4.8 kJ mining, 0.2 kJ real paired lateral shift, 2.0 kJ for five fills");
            System.out.println("VEIL_EMBANKMENT: marked separate factory bay, two physical staffs on a 6-wide paired runway. Four actual quarry stones became fill, one real dirt imported; cellar, cauldron and unsupported shaft spared. Removed staff paused without payment. 7.0 kJ total, including 200 J lateral travel.");
         }).thenSucceed();
    }
}
