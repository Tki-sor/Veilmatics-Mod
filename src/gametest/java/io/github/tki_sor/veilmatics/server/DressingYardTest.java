package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.UUID;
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
import net.neoforged.neoforge.registries.RegisterEvent;

/// One drive, perpendicular bays on two floors. The upper belt waits with
/// real stock when its head is crosswise; no parallel job borrows its item.
@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class DressingYardTest{
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"architectural_stone_yard");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,DressingYardTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(
        e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),650,0,true)));}
    static void place(ServerLevel l,BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
    static void head(ServerLevel l,BlockPos p,Direction d){l.setBlockAndUpdate(p,DRESSING_SAW.get().defaultBlockState().setValue(DressingMill.FACE,d));}
    static void bed(ServerLevel l,BlockPos p,Direction d){l.setBlockAndUpdate(p,DRESSING_BED.get().defaultBlockState().setValue(DressingMill.FACE,d));}
    static void belt(ServerLevel l,BlockPos p,Direction d){l.setBlockAndUpdate(p,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,d));}
    static void select(ServerLevel l,BlockPos p,FakePlayer u,Item item){u.setPos(Vec3.atCenterOf(p.above()));u.setShiftKeyDown(false);u.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(item));
        l.getBlockState(p).useItemOn(u.getMainHandItem(),l,u,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(p),UP,p,false));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(5,2,5));var a=p.east();var b=p.west(2).above(2).south(2);
        place(l,p,DRESSING_MOTOR.get());for(var f:new BlockPos[]{p.west(),p.west(2),p.west(2).above(),p.west(2).above(2),p.west(2).above(2).south()})place(l,f,PLANT_FRAME.get());
        bed(l,a,NORTH);head(l,a.above(),NORTH);bed(l,b,WEST);head(l,b.above(),SOUTH);
        place(l,a.south(),Blocks.BARREL);var raw=(Container)l.getBlockEntity(a.south());raw.setItem(0,new ItemStack(Items.STONE,2));raw.setChanged();
        place(l,b.west(),Blocks.BARREL);var outB=(Container)l.getBlockEntity(b.west());
        belt(l,b.east(),WEST);var loader=(TransportBlockEntity)l.getBlockEntity(b.east());
        var plant=VoxelPlant.refresh(l,p);t.assertTrue(plant.formed()&&DressingMill.stations(plant).equals(java.util.List.of(a)),"only one verified tool station; cross-set saw is not a bay");
        var user=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"mason"));select(l,a,user,Items.STONE_SLAB);
        place(l,p.north(),POWER_CABLE.get());var charge=p.north(2);
        l.setBlockAndUpdate(charge,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,4));
        t.assertTrue(loader.receivePick(l,b.east(2),WEST,new ItemStack(Items.ANDESITE),true),"real stock loaded onto upper conveyor");
        t.startSequence().thenExecuteAfter(45,()->{
            t.assertTrue(raw.countItem(Items.STONE)==2&&loader.cargo().is(Items.ANDESITE),"closed lower outlet does not take stone; misaligned top tool leaves upper belt loaded");
            t.assertValueEqual(EnergyBuffer.storedJ(l,charge,l.getBlockState(charge)),16000,"two ineligible bays use no energy");
            place(l,a.north(),Blocks.BARREL);head(l,b.above(),WEST);var g=VoxelPlant.refresh(l,p);t.assertValueEqual(DressingMill.stations(g).size(),2,"a second floor and orientation add real simultaneous capacity");
            select(l,b,user,Items.POLISHED_ANDESITE);
        }).thenWaitUntil(()->{
            var out=(Container)l.getBlockEntity(a.north());
            t.assertTrue(out.countItem(Items.STONE_SLAB)==4&&outB.countItem(Items.POLISHED_ANDESITE)==1,"two real stonecutting recipe outputs reach separate destinations");
        }).thenExecute(()->{
            t.assertTrue(raw.isEmpty()&&loader.cargo().isEmpty()&&outB.countItem(Items.STONE_SLAB)==0,"input receipts and product routing match");
            t.assertValueEqual(EnergyBuffer.storedJ(l,charge,l.getBlockState(charge)),12400,"exactly three paid cuts, 1.2 kJ each");
            System.out.println("VEIL_DRESSING: one shared motor, open two-floor L-shaped frame and perpendicular physical worktables; absent outlet and crossed head drew 0 J; actual upper conveyor handed in 1 andesite, lower bin supplied 2 stone; vanilla/datapack stonecutting returned 4 stone slabs + 1 polished andesite to separate bins for 3600 J. No free template or reclaimed unsupported job.");
        }).thenSucceed();
    }
}
