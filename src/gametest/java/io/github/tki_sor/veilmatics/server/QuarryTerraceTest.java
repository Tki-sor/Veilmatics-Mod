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
public final class QuarryTerraceTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"graded_quarry_yard");
    @SubscribeEvent public static void reg(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,QuarryTerraceTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(
        e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),1500,0,true)));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(4,8,4));var a=p.south();var z=a.east(5);
        for(int x=1;x<=5;x++)set(l,p.east(x),PLANT_FRAME.get());aim(l,p,WIRE_SAW_DRIVE.get(),WEST);
        aim(l,a,QUARRY_SHEAVE.get(),EAST);aim(l,z,QUARRY_SHEAVE.get(),WEST);
        for(int row=0;row<=3;row++){
            var a0=a.south(row);var b0=z.south(row);
            for(var rail:java.util.List.of(a0,b0)){if(row>0)set(l,rail,QUARRY_CROSS_SLIDE.get());
                for(int down=1;down<=2;down++)set(l,rail.below(down),QUARRY_SLIDE.get());}
            int grade=3-2*row/3;
            for(int x=1;x<=4;x++){var q=a0.east(x);for(int y=0;y<=4;y++)set(l,q.below(y),y>=grade?Blocks.STONE:Blocks.AIR);}
            if(row!=3){set(l,a0.east().below(grade-1),Blocks.STONE);set(l,a0.east(2).below(grade),Blocks.AIR);}
        }
        var protectedCell=a.south(2).east(4).below(2);set(l,protectedCell,Blocks.BARREL);((Container)l.getBlockEntity(protectedCell)).setItem(0,new ItemStack(Items.AMETHYST_SHARD));
        var out=p.west();set(l,out,Blocks.BARREL);aim(l,a.west(),QUARRY_BACKFILL_CHUTE.get(),NORTH);
        var first=a.west().below(2);var first2=z.east().below(2);var last=a.south(3).west();var last2=z.south(3).east();
        aim(l,first,QUARRY_GRADE_POST.get(),EAST);aim(l,first2,QUARRY_GRADE_POST.get(),WEST);aim(l,last,QUARRY_GRADE_POST.get(),EAST);aim(l,last2,QUARRY_GRADE_POST.get(),WEST);
        var boiler=p.north(2);l.setBlockAndUpdate(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,4));set(l,p.north(),POWER_CABLE.get());
        var outside=a.south(4).east(2).below(2);set(l,outside,Blocks.DIAMOND_ORE);
        var u=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"terraceowner"));u.setGameMode(GameType.SURVIVAL);u.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.PAPER));
        java.util.function.Consumer<BlockPos> click=at->{u.setPos(Vec3.atCenterOf(at.above()));var hit=new BlockHitResult(Vec3.atCenterOf(at).add(0,.4,0),UP,at,false);u.gameMode.useItemOn(u,l,u.getMainHandItem(),InteractionHand.MAIN_HAND,hit);};
        var g=VoxelPlant.refresh(l,p);var m=(QuarryLedger)l.getBlockEntity(p);var permit=QuarryTerraces.between(m.fill.pair(g,first),m.fill.pair(g,last));var plan=QuarryTerraces.plan(l,g,m,permit,u);
        java.util.function.IntSupplier charge=()->EnergyBuffer.storedJ(l,boiler,l.getBlockState(boiler));
        t.startSequence().thenExecute(()->{
            t.assertTrue(plan!=null&&plan.bills().size()==4&&plan.cuts().size()==3&&plan.bank().size()==3&&plan.untouched()==1,"four actual rows and two different endpoint levels; buried loaded barrel is not treated as fill");
            t.assertValueEqual(plan.joules(),5800,"actual route forecast includes the four real paid carrying traversals");
            click.accept(first);click.accept(last);var paper=u.getMainHandItem();
            t.assertTrue(paper.is(Items.PAPER)&&paper.get(DataComponents.CUSTOM_DATA).copyTag().getLong(QuarryTerraces.END).isPresent()&&m.remaining()==0&&charge.getAsInt()==16000,"one paper extends to the second physical pair; no automatic terrain edit");
            var q=a.south(1).east().below(2);set(l,q,Blocks.GRANITE);click.accept(last);t.assertTrue(m.earthArea==null&&m.remaining()==0,"changed rock in the intermediate row invalidates the entire survey");
            set(l,q,Blocks.STONE);click.accept(last);t.assertTrue(m.earthArea!=null&&m.remaining()==3&&m.fill.active(),"a second use of the measured area permits only those cuts and fills");
            var shadow=(QuarryLedger)BlockEntity.loadStatic(p,l.getBlockState(p),m.saveWithFullMetadata(l.registryAccess()),l.registryAccess());
            t.assertTrue(shadow!=null&&shadow.earthArea!=null&&shadow.earthArea.corners.size()==4&&shadow.fill.active(),"all four physical endpoints and the real cut/fill queues survive save and reload");
            set(l,last2,Blocks.AIR);VoxelPlant.refresh(l,p);
        }).thenExecuteAfter(75,()->{
            t.assertValueEqual(charge.getAsInt(),16000,"removing the opposite high corner holds the entire permit, even at the low corner");
            aim(l,last2,QUARRY_GRADE_POST.get(),WEST);VoxelPlant.refresh(l,p);
        }).thenWaitUntil(()->t.assertTrue(m.earthArea==null&&!m.fill.active()&&m.remaining()==0,"four-row survey consumed no external material and completed on the return pass"))
          .thenExecute(()->{
            for(int row=0;row<3;row++){int grade=3-2*row/3;var q=a.south(row);t.assertTrue(l.isEmptyBlock(q.east().below(grade-1))&&l.getBlockState(q.east(2).below(grade)).is(Blocks.COBBLESTONE),"finished grade physically rises toward the far boundary");}
            t.assertTrue(((Container)l.getBlockEntity(out)).isEmpty()&&((Container)l.getBlockEntity(protectedCell)).countItem(Items.AMETHYST_SHARD)==1&&l.getBlockState(outside).is(Blocks.DIAMOND_ORE),"no offsite stone, no utility loss, no edits outside signed rails");
            t.assertValueEqual(charge.getAsInt(),10200,"three stone cuts, three filled sites and four traversals exactly match the paper");
            System.out.println("VEIL_TERRACE: one survival survey sheet, four physical corners, a 4x4 site with three finished elevations. 3 real ridge stones built 3 low spots, no imports; real rail motion and cut/fill 5800 J. A changed interior rock rejected signing; missing far stake paused all work. Utility barrel, contents and outside ore preserved.");
        }).thenSucceed();
    }
}
