package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.BucketCircuit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Container;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class AssemblyMinimumTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"lunar_hoist_formation");
    @SubscribeEvent public static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,AssemblyMinimumTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),1000,0,true)));
    }
    private static void run(GameTestHelper t){
        var core=new BlockPos(4,4,4);
        var base=new BlockPos(8,4,5);
        var roof=core.above();
        var bank=core.east();
        var top=base.above(BucketCircuit.MIN_HEIGHT);
        var bad=base.above(BucketCircuit.MIN_HEIGHT-1);
        var feed=core.west();
        var out=core.north();
        var supply=feed.west();
        var charged=out.north();
        var ore=base.north();
        var receiver=top.east();
        var l=t.getLevel();
        var baseAt=t.absolutePos(base);
        var coreAt=t.absolutePos(core);
        var clock=l.getOverworldClockTime();
        java.util.function.Supplier<BucketAssembly> survey=()->BucketAssembly.scan(baseAt,p->PowerCableBlock.loaded(l,p));
        t.setTime(15000);
        t.setBlock(core,LUNARIUM.get());
        t.setBlock(roof,LUNAR_APERTURE.get());
        for(int n=1;n<=8;n++)t.setBlock(roof.above(n),Blocks.AIR);
        t.setBlock(feed,LUNAR_FEED.get().defaultBlockState().setValue(LunariumPart.Socket.FACING,WEST));
        t.setBlock(out,LUNAR_DISCHARGE.get().defaultBlockState().setValue(LunariumPart.Socket.FACING,NORTH));
        t.setBlock(bank,LUNAR_BANK.get());
        t.setBlock(supply,Blocks.BARREL);t.setBlock(charged,Blocks.BARREL);
        var hall=(LunariumStore)l.getBlockEntity(coreAt);
        var shape=VoxelPlant.refresh(l,coreAt);
        t.assertTrue(shape.formed()&&LunarAssembly.of(shape).roofs().contains(t.absolutePos(roof)),"low single window on solid core");
        t.setBlock(roof.above(),Blocks.STONE);
        t.assertTrue(LunarCrownFit.low(l,t.absolutePos(roof)),"stone reaches the swept hinge tip only in the next cell");
        var tipBeam=net.minecraft.world.phys.shapes.Shapes.box(.48,0,.70,.52,.02,.72);
        var adjacentBeam=net.minecraft.world.phys.shapes.Shapes.box(.84,0,.70,.88,.08,.72);
        var slitAtCenter=net.minecraft.world.phys.shapes.Shapes.box(.49,0,.49,.51,.8,.51);
        t.assertTrue(LunarCrownFit.intersects(tipBeam),"passing half-open mirror kisses the short beam");
        t.assertTrue(!LunarCrownFit.intersects(adjacentBeam)&&!LunarCrownFit.intersects(slitAtCenter),
                "neighbouring rib and overhead optical centre are not a hinge obstruction");
        t.setBlock(roof.above(),Blocks.AIR);
        t.assertTrue(!LunarCrownFit.low(l,t.absolutePos(roof)),"clear optical roof uses high hinge");
        t.setBlock(base,BUCKET_BOOT.get().defaultBlockState().setValue(PalletFrameBlock.FACE,NORTH));
        t.setBlock(bad,BUCKET_ELEVATOR_HEAD.get().defaultBlockState().setValue(PalletFrameBlock.FACE,EAST));
        t.setBlock(ore,Blocks.BARREL);
        ((Container)l.getBlockEntity(t.absolutePos(ore))).setItem(0,new ItemStack(Items.RAW_IRON,1));
        t.assertTrue(survey.get().cause()==BucketAssembly.Cause.SHORT&&survey.get().marker().equals(t.absolutePos(bad)),
                "short shaft identifies actual mispositioned head");
        t.assertTrue(BucketCircuit.WHEEL_RADIUS+Math.hypot(BucketCircuit.SCOOP_LIP, BucketCircuit.SCOOP_HIGH)<.5,
                "the complete tipped cup remains inside the endcasting cell");
        t.startSequence().thenWaitUntil(()->{
            t.assertTrue(hall.reserve()>=8,"one supported aperture has captured a real payment");
        }).thenExecute(()->{
            var flight=(BucketFlight)l.getBlockEntity(baseAt);
            t.assertTrue(flight.visibleHeight()==0&&flight.carried()==0,"rejected frame neither forms nor takes ore");
            t.setTime(6000);
            t.setBlock(roof,Blocks.AIR);
            var storageOnly=VoxelPlant.refresh(l,coreAt);
            t.assertTrue(storageOnly.formed()&&LunarAssembly.of(storageOnly).roofs().isEmpty()
                    &&LunarAssembly.of(storageOnly).banks().size()==1,"bank and dock preserve retained light without a local roof");
            ((Container)l.getBlockEntity(t.absolutePos(supply))).setItem(0,new ItemStack(MOON_CELL.get(),1));
            t.setBlock(bad,BUCKET_CHAIN_SECTION.get());t.setBlock(top,BUCKET_ELEVATOR_HEAD.get().defaultBlockState().setValue(PalletFrameBlock.FACE,EAST));
            t.setBlock(receiver,Blocks.BARREL);
            t.setBlock(top.west(),POWER_CABLE.get());
            var driver=POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,EAST);
            t.setBlock(top.west(2),driver);EnergyBuffer.storeJ(l,t.absolutePos(top.west(2)),driver,32_000);
            t.assertTrue(survey.get().complete(),"adding one real guide clears both wheel castings and one bucket");
            t.setBlock(base.below(),Blocks.OAK_FENCE);
            var parked=BucketAssembly.withClearance(survey.get(),l,baseAt,l.getBlockState(baseAt.below()));
            t.assertTrue(parked.cause()==BucketAssembly.Cause.SWEEP&&parked.marker().equals(baseAt.below()),
                    "a fence extending out of its own voxel obstructs the lower arc");
        }).thenExecuteAfter(14,()->{
            var flight=(BucketFlight)l.getBlockEntity(baseAt);
            t.assertTrue(flight.visibleHeight()==0&&flight.carried()==0,"obstructed new machine never takes ore");
            t.setBlock(base.below(),Blocks.STONE);
        }).thenWaitUntil(()->{
            t.assertValueEqual(((Container)l.getBlockEntity(t.absolutePos(receiver))).countItem(Items.RAW_IRON),1,"short legal lift delivers the lone tail");
            t.assertValueEqual(((Container)l.getBlockEntity(t.absolutePos(charged))).countItem(CHARGED_MOON_CELL.get()),1,"daytime dock spends a real stored dose");
        }).thenExecute(()->{
            t.assertValueEqual(((BucketFlight)l.getBlockEntity(baseAt)).carried(),0,"no in-flight duplicate");
            t.setBlock(roof,LUNAR_APERTURE.get());
            var falseBank=feed.above();
            t.setBlock(falseBank,LUNAR_BANK.get()); // held up by a socket only.
            var fit=VoxelPlant.refresh(l,coreAt);
            t.assertTrue(fit.formed()&&!LunarAssembly.of(fit).banks().contains(t.absolutePos(falseBank))
                    &&LunarAssembly.of(fit).banks().contains(t.absolutePos(bank)),"socket does not become a bank support");
            t.setTime(clock);
            System.out.println("LUNAR_HOIST_FORMATION_PASS supported roof, restricted hinge, daylight stored cell, unsupported bank excluded, short head precise, fence clearance/resume, actual lowest 2-high ore output");
        }).thenSucceed();
    }
}
