package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class ResonanceRelayTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","fold_real_resonant_light");
    private static final BlockPos CORE=new BlockPos(5,4,5);
    private static final BlockPos TABLE=CORE.offset(LunariumLayouts.ENGRAVE_LOWER);
    private static final BlockPos CROSS=CORE.offset(2,1,1), SPARE=CORE.offset(3,1,2);
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,ResonanceRelayTest::run));}
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),900,0,true)));
    }

    private static void run(GameTestHelper t){
        var level=t.getLevel();long when=level.getOverworldClockTime();
        t.setTime(15000);
        LunariumLayouts.engraving(false).forEach((p,s)->{
            t.setBlock(CORE.offset(p),s);
            if(s.getBlock() instanceof LunariumPart.Aperture)
                for(int y=1;y<=6;y++)t.setBlock(CORE.offset(p).above(y),Blocks.AIR);
        });
        t.setBlock(TABLE.north(),Blocks.BARREL);t.setBlock(TABLE.south(),Blocks.BARREL);
        var in=t.getBlockEntity(TABLE.north(),BarrelBlockEntity.class);
        var out=t.getBlockEntity(TABLE.south(),BarrelBlockEntity.class);
        var bench=t.getBlockEntity(TABLE,ResonantEtchWork.class);
        var cupboard=t.getBlockEntity(CORE,LunariumStore.class);
        var core=t.absolutePos(CORE);
        t.assertTrue(VoxelPlant.refresh(level,core).formed(),"original direct 3-wide apparatus must be operational");
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(cupboard.reserve(),8,"eight real night doses collected"))
            .thenExecute(()->{
                t.setTime(6000);
                in.setItem(0,new ItemStack(MOON_STEEL.get(),2));
                in.setItem(1,new ItemStack(ETCHED_CRYSTAL.get(),2));
            })
            .thenWaitUntil(()->t.assertTrue(bench.progress()>0,"one authentic workpiece paid first"))
            .thenExecute(()->{
                t.assertValueEqual(cupboard.reserve(),6,"first workpiece pays only two doses");
                LunariumLayouts.foldedEngraving(false).forEach((p,s)->{
                    if(s.getBlock() instanceof ResonantEtchBlock.Relay||
                            p.equals(new BlockPos(3,2,1)))t.setBlock(CORE.offset(p),s);
                });
                t.setBlock(CROSS,LunariumLayouts.relay(DOWN,WEST));
                t.setBlock(SPARE,LunariumLayouts.relay(NORTH,SOUTH));
                t.assertTrue(!VoxelPlant.refresh(level,core).formed(),"wrong directional aperture cannot turn through a structural neighbor");
            }).thenExecuteAfter(35,()->{
                t.assertTrue(bench.progress()>0&&out.isEmpty()&&cupboard.reserve()==6&&in.countItem(MOON_STEEL.get())==1,
                        "no subsequent spend, consumption or progress while the physical path is false");
                t.setBlock(CROSS,LunariumLayouts.relay(DOWN,EAST));
                var body=VoxelPlant.refresh(level,core);var lines=ResonantEtchBlock.bind(body);
                t.assertTrue(body.formed()&&body.bounds().x()==4&&lines.size()==1
                       &&lines.getFirst().positions().size()==6&&!lines.getFirst().positions().contains(t.absolutePos(SPARE)),
                        "the same working bench uses two actual poles and three physically installed folds, not the spare");
            }).thenWaitUntil(()->{
                for(var p:java.util.List.of(TABLE.east(),CROSS,CORE.offset(3,1,1)))
                    t.assertTrue(t.getBlockState(p).getValue(ResonantEtchBlock.ACTIVE),"only an actually working path lights");
                t.assertTrue(!t.getBlockState(SPARE).getValue(ResonantEtchBlock.ACTIVE),"connected structural spare carries no light");
            }).thenWaitUntil(()->t.assertValueEqual(out.countItem(ARCANE_CHIP.get()),2,"finish original and make second real workpiece"))
            .thenExecute(()->{
                t.assertTrue(cupboard.reserve()==4&&in.isEmpty(),"all real input and four total doses accounted for");
                t.setTime(when);
                System.out.println("RESONANT_FOLDS_PASS: real night light 8 minus two actual workpieces at 2 doses each; 3 precisely aimed optical prisms, unused spur dark, interrupted workpiece intact.");
            }).thenSucceed();
    }
}
