package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.QuarryFieldTest.*;
import static net.minecraft.core.Direction.*;
import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class EarthworkSurveyTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"survey_cut_and_fill");
    @SubscribeEvent public static void reg(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,EarthworkSurveyTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(
        e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),1500,0,true)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(4,7,4));var a=p.south();var b=a.east(5);var left=a.west().below();var right=b.east().below();
        for(int i=1;i<=5;i++)set(l,p.east(i),PLANT_FRAME.get());aim(l,p,WIRE_SAW_DRIVE.get(),WEST);aim(l,a,QUARRY_SHEAVE.get(),EAST);aim(l,b,QUARRY_SHEAVE.get(),WEST);
        for(var rail:java.util.List.of(a,b))for(int y=1;y<=2;y++)set(l,rail.below(y),QUARRY_SLIDE.get());
        aim(l,a.west(),QUARRY_BACKFILL_CHUTE.get(),NORTH);aim(l,left,QUARRY_GRADE_POST.get(),EAST);aim(l,right,QUARRY_GRADE_POST.get(),WEST);
        for(int x=1;x<=4;x++){set(l,a.east(x),Blocks.AIR);set(l,a.east(x).below(),x==1?Blocks.STONE:x==2?Blocks.ANDESITE:Blocks.AIR);
            set(l,a.east(x).below(2),x<=2?Blocks.STONE:Blocks.AIR);set(l,a.east(x).below(3),Blocks.STONE);}
        var stock=p.west();set(l,stock,Blocks.BARREL);var output=(Container)l.getBlockEntity(stock);
        var boiler=p.north(2);l.setBlockAndUpdate(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,4));set(l,p.north(),POWER_CABLE.get());
        var u=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"siteengineer"));u.setGameMode(GameType.SURVIVAL);u.setPos(Vec3.atCenterOf(left.north().above()));u.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.PAPER));
        java.util.function.Consumer<BlockPos> click=at->{var hit=new BlockHitResult(Vec3.atCenterOf(at).add(0,.4,0),UP,at,false);u.gameMode.useItemOn(u,l,u.getMainHandItem(),InteractionHand.MAIN_HAND,hit);};
        var m=(QuarryLedger)l.getBlockEntity(p);var g=VoxelPlant.refresh(l,p);var field=QuarryGradePost.markers(g).get(left);
        var bill=QuarryEarthwork.bill(l,g,field,u);var high=new QuarryGradePost.Bay(field.first().above(),field.second().above(),field.line());
        var best=QuarryEarthwork.recommend(l,g,QuarryEarthwork.bill(l,g,high,u),u);
        java.util.function.IntSupplier energy=()->EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler));
        t.startSequence().thenExecute(()->{
            t.assertTrue(bill.cuts().size()==2&&bill.bank().cells().size()==2&&bill.difference()==0&&bill.joules()==3400,"survey forecasts two real local blocks, zero imports and true cutting plus placement costs");
            t.assertValueEqual(best.bay().grade(),field.grade(),"moving both stakes down from the higher estimate balances the same terrain with no imported material");
            click.accept(left);var sheet=u.getMainHandItem();t.assertTrue(sheet.is(Items.PAPER)&&sheet.has(DataComponents.LORE)&&sheet.getCount()==1,"ordinary vanilla paper exchanged for a readable estimate via real player interaction");
            set(l,a.east(2).below(),Blocks.GRANITE);click.accept(left);t.assertTrue(m.remaining()==0&&!m.fill.active(),"stale printed geology cannot authorize a more expensive cut");
            set(l,a.east(2).below(),Blocks.ANDESITE);click.accept(left);t.assertTrue(m.remaining()==2&&m.fill.active(),"same measured site explicitly approved for cut first and fill second");
            var copy=(QuarryLedger)BlockEntity.loadStatic(p,l.getBlockState(p),m.saveWithFullMetadata(l.registryAccess()),l.registryAccess());
            t.assertTrue(copy!=null&&copy.mixedAt(left)&&copy.remaining()==2&&copy.fill.active(),"both original stakes and both phases survive the real block-entity save format");
            set(l,right,Blocks.AIR);VoxelPlant.refresh(l,p);
        }).thenExecuteAfter(70,()->{
            t.assertTrue(m.remaining()==2&&l.getBlockState(a.east().below()).is(Blocks.STONE)&&energy.getAsInt()==16000,"without the second marker the quarry cannot cut or pay");
            aim(l,right,QUARRY_GRADE_POST.get(),WEST);VoxelPlant.refresh(l,p);
        }).thenWaitUntil(()->t.assertTrue(m.remaining()==0&&!m.fill.active()&&m.carried()==0,"the landfill receives both actual rock products through the ordinary return barrel"))
         .thenExecute(()->{
            var q=a.east(3).below(2);var r=a.east(4).below(2);int stone=(l.getBlockState(q).is(Blocks.COBBLESTONE)?1:0)+(l.getBlockState(r).is(Blocks.COBBLESTONE)?1:0);
            int andesite=(l.getBlockState(q).is(Blocks.ANDESITE)?1:0)+(l.getBlockState(r).is(Blocks.ANDESITE)?1:0);
            t.assertTrue(stone==1&&andesite==1&&output.isEmpty()&&l.isEmptyBlock(a.east().below())&&l.isEmptyBlock(a.east(2).below()),"one actual stone and one andesite cut away; no stock prefilled and no material created to build the new bank");
            t.assertValueEqual(energy.getAsInt(),12600,"3.4 kJ actual cost matches the printed estimate exactly");
            System.out.println("VEIL_BILL: physical paired stakes surveyed a 4-wide hill; lower grade balances two cuts/two fills. Stale paper refused, removed leg stopped work, both phases serialized. Survival paper approved, 1 stone and 1 andesite moved from ridge to bank via actual empty return barrel, zero imports, 3400 J.");
         }).thenSucceed();
    }
}
