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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class ResonantEtchingTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","paired_resonant_engravers");
    private static final BlockPos CORE=new BlockPos(5,4,5);
    private static final BlockPos LOW=CORE.offset(LunariumLayouts.ENGRAVE_LOWER);
    private static final BlockPos HIGH=CORE.offset(LunariumLayouts.ENGRAVE_UPPER);
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,ResonantEtchingTest::run));}
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1400,0,true)));
    }
    private static BarrelBlockEntity barrel(GameTestHelper t,BlockPos p){
        t.setBlock(p,Blocks.BARREL);return t.getBlockEntity(p,BarrelBlockEntity.class);
    }
    private static void materials(BarrelBlockEntity box,int n){
        box.setItem(0,new ItemStack(MOON_STEEL.get(),n));box.setItem(1,new ItemStack(ETCHED_CRYSTAL.get(),n));
    }
    private static void place(GameTestHelper t,boolean large){
        var shape=LunariumLayouts.engraving(large);
        shape.forEach((at,s)->{
            var p=CORE.offset(at);
            var state=t.getBlockState(p);
            if(!state.is(s.getBlock())||s.getBlock() instanceof ResonantEtchBlock
                    &&s.getValue(ResonantEtchBlock.FACING)!=state.getValue(ResonantEtchBlock.FACING))t.setBlock(p,s);
            if(s.getBlock() instanceof LunariumPart.Aperture)
                for(int y=1;y<=6;y++)t.setBlock(p.above(y),Blocks.AIR);
        });
    }
    private static void run(GameTestHelper t){
        var l=t.getLevel();var core=t.absolutePos(CORE);
        long sky=l.getOverworldClockTime();
        t.setTime(15000);
        place(t,false);
        var lowerIn=barrel(t,LOW.north());var lowerOut=barrel(t,LOW.south());
        var lower=t.getBlockEntity(LOW,ResonantEtchWork.class);
        var source=t.getBlockEntity(CORE,LunariumStore.class);
        var realEast=RESONANT_EMITTER.get().defaultBlockState().setValue(ResonantEtchBlock.FACING,WEST);
        t.setBlock(LOW.east(),realEast.setValue(ResonantEtchBlock.FACING,EAST));
        t.assertTrue(!VoxelPlant.refresh(l,core).formed(),"two occupied cells with one emitter pointing away cannot form the machine");
        t.startSequence().thenExecuteAfter(22,()->{
            t.assertValueEqual(source.reserve(),0,"an invalid optical line did not collect or charge");
            t.setBlock(LOW.east(),realEast);
            var s=VoxelPlant.refresh(l,core);
            t.assertTrue(s.formed()&&s.bounds().x()==3&&s.bounds().y()==3&&s.bounds().z()==3&&ResonantEtchBlock.bind(s).size()==1,
                    "three high and three wide with one real bench; no filled cuboid");
        }).thenWaitUntil(()->t.assertValueEqual(source.reserve(),8,"an actual exposed aperture collects eight doses at night"))
          .thenExecute(()->{t.setTime(6000);materials(lowerIn,1);})
          .thenWaitUntil(()->t.assertTrue(lower.progress()>0,"paid the first real workpiece before the operator remodels"))
          .thenExecute(()->{
              t.assertValueEqual(source.reserve(),6,"one process only pays two doses");
              t.setBlock(LOW.east(),Blocks.AIR);VoxelPlant.refresh(l,core);
          }).thenExecuteAfter(35,()->{
              t.assertTrue(lower.progress()>0&&lower.progress()<ResonantEtchBlock.STROKES&&lowerOut.isEmpty()&&lowerIn.isEmpty()
                      &&source.reserve()==6,"removing actual pole suspends the clamped work without paying twice");
              t.setBlock(LOW.east(),realEast);VoxelPlant.refresh(l,core);
          }).thenWaitUntil(()->t.assertValueEqual(lowerOut.countItem(ARCANE_CHIP.get()),1,"resume the same paid chip"))
          .thenExecute(()->{
              place(t,true);
              var upperIn=barrel(t,HIGH.west());materials(upperIn,2);
              var full=barrel(t,HIGH.east());
              for(int slot=0;slot<full.getContainerSize();slot++)full.setItem(slot,new ItemStack(Items.COBBLESTONE,64));
              materials(lowerIn,1);
              var s=VoxelPlant.refresh(l,core);
              t.assertTrue(s.formed()&&s.bounds().x()==5&&s.bounds().y()==5&&s.bounds().z()==5&&ResonantEtchBlock.bind(s).size()==2
                  &&!s.parts().containsKey(core.offset(1,2,2)),"same core, a second rotated rig at another level, with a genuine unused center");
          }).thenWaitUntil(()->t.assertValueEqual(lowerOut.countItem(ARCANE_CHIP.get()),2,"the independent lower output continues despite a blocked upper outlet"))
          .thenExecute(()->{
              var upperIn=t.getBlockEntity(HIGH.west(),BarrelBlockEntity.class);
              t.assertTrue(upperIn.countItem(ETCHED_CRYSTAL.get())==2&&upperIn.countItem(MOON_STEEL.get())==2
                          &&source.reserve()==4,"full upper crate did not take materials or moonlight");
              t.getBlockEntity(HIGH.east(),BarrelBlockEntity.class).clearContent();
          }).thenWaitUntil(()->t.assertValueEqual(t.getBlockEntity(HIGH.east(),BarrelBlockEntity.class).countItem(ARCANE_CHIP.get()),2,
                  "both actual upper chips delivered"))
          .thenExecute(()->{
              t.assertValueEqual(source.reserve(),0,"exactly eight sky-earned doses for four actual chips");
              t.assertTrue(lowerIn.isEmpty()&&t.getBlockEntity(HIGH.west(),BarrelBlockEntity.class).isEmpty(),"eight real inputs became four real products");
              t.setTime(sky);
              System.out.println("RESONANT_FACTORY_PASS 3 cubed to 5 cubed same core, physically swapped optical orientation, 4 moonsteel and 4 etched crystals plus 8 stored doses made 4 real arcane chips.");
          }).thenSucceed();
    }
}
