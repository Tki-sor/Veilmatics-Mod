package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class LunarSpringTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","lunar_spring_cascade");
    @SubscribeEvent public static void funcs(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,LunarSpringTest::works));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1600,0,true,Rotation.NONE,false,1,1,true,2)));}
    static void put(ServerLevel l,BlockPos p,BlockState s){l.setBlock(p,s,Block.UPDATE_ALL);}
    static void bl(ServerLevel l,BlockPos p,Block b){put(l,p,b.defaultBlockState());}
    static BlockPos tank(ServerLevel l,BlockPos mouth,Direction side){
        var back=mouth.relative(side.getOpposite());var core=back.below();
        put(l,mouth,VESSEL_PORT.get().defaultBlockState().setValue(WaterworksBlock.Port.FACING,side));
        bl(l,back,PLANT_FRAME.get());bl(l,core,WATERWORKS_CORE.get());bl(l,core.relative(side.getOpposite()),VESSEL_CHAMBER.get());
        VoxelPlant.refresh(l,core);return core;
    }
    static int volume(ServerLevel l,BlockPos p){return ((WaterworksEntity)l.getBlockEntity(p)).volume();}
    static void works(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(7,12,7));var core=p.north();var head=p.above(2);var upper=p;
        var roof=core.above(3);var gap=p.above();var low=p.east().below();
        var third=low.south().below();var last=third.east().below();var thirdCore=last.east(3).below();
        var chunks=new ArrayList<ChunkPos>();for(int x=(p.getX()-4)>>4;x<=(p.getX()+9)>>4;x++)for(int z=(p.getZ()-3)>>4;z<=(p.getZ()+8)>>4;z++){if(l.setChunkForced(x,z,true))chunks.add(new ChunkPos(x,z));l.getChunk(x,z);}
        bl(l,core,LUNARIUM.get());bl(l,core.above(),PLANT_FRAME.get());bl(l,core.above(2),PLANT_FRAME.get());bl(l,roof,LUNAR_APERTURE.get());
        bl(l,head,SPRING_LENS.get());put(l,upper,SPRING_BOWL.get().defaultBlockState().setValue(LunarSpring.FACING,Direction.EAST));
        var a=tank(l,p.east(2),Direction.WEST);var b=tank(l,low.south(2),Direction.NORTH);
        // Keep the native geometric lake/sky separate from the workshop test structure.
        // All the water in both lower works must be made from actual captured doses.
        for(int i=1;i<=20;i++)bl(l,roof.above(i),Blocks.AIR);bl(l,gap,Blocks.AIR);bl(l,p.east(),Blocks.AIR);
        VoxelPlant.refresh(l,core);var owner=(LunariumStore)l.getBlockEntity(core);
        t.setTime(6000);
        t.startSequence().thenExecuteAfter(35,()->{
            t.assertTrue(VoxelPlant.read(l,core).formed(),"a condenser-only lunarium needs no empty-cell conveyor");
            t.assertValueEqual(owner.reserve(),0,"no charge appears in daylight");
            t.assertValueEqual(volume(l,a)+volume(l,b),0,"no paid moonlight means no water");
            t.setTime(15000);
        }).thenWaitUntil(()->t.assertValueEqual(owner.reserve(),8,"the original roof and original sky have collected one complete cell's worth"))
          .thenExecute(()->{t.setTime(6000);bl(l,gap,Blocks.STONE);bl(l,p.east(),FLUID_PIPE.get());})
          .thenExecuteAfter(49,()->{
             t.assertValueEqual(owner.reserve(),8,"a blocked optical gap does not spend daylight reserves");
             t.assertValueEqual(volume(l,a),0,"a stone through the optical space makes no water");
             bl(l,gap,Blocks.AIR);LunariumPart.Core.wake(l,core,1);
          }).thenWaitUntil(()->{t.assertValueEqual(owner.reserve(),0,"4 real draws cost 8 existing lunar steps");t.assertValueEqual(volume(l,a),1000,"one dish returned 4 * 250 mB to the first work");})
          .thenExecute(()->{
              bl(l,p.east(),Blocks.AIR);
              bl(l,p.below(),PLANT_FRAME.get());put(l,low,SPRING_BOWL.get().defaultBlockState().setValue(LunarSpring.FACING,Direction.SOUTH));
              bl(l,low.south(),Blocks.AIR);VoxelPlant.refresh(l,core);var s=VoxelPlant.read(l,core);
              var run=LunarSpring.trace(l,s,s.parts().get(head));t.assertTrue(run!=null&&run.cups().size()==2&&run.face()==Direction.NORTH,"actual second, lower bowl turns the outlet south");
              t.setTime(15000);
          }).thenWaitUntil(()->t.assertValueEqual(owner.reserve(),8,"a stopped outlet holds all new moonlight"))
          .thenExecute(()->t.setTime(6000))
          .thenExecuteAfter(45,()->{
              t.assertValueEqual(owner.reserve(),8,"a free lip over air cannot spend or materialize water");
              t.assertValueEqual(volume(l,b),0,"empty lower works before the pipe is built");
              bl(l,low.south(),FLUID_PIPE.get());LunariumPart.Core.wake(l,core,1);
          }).thenWaitUntil(()->t.assertValueEqual(volume(l,b),1500,"4 * 375 mB from the downward turn, same eight light steps"))
          .thenExecute(()->{
              t.assertValueEqual(volume(l,a),1000,"unplugging the old line left the first real tank's water in place");
              t.assertValueEqual(owner.reserve(),0,"both arrangements cost two doses per draw");
              t.assertTrue(!SPRING_BOWL.get().planState(l.getBlockState(low)).getValue(LunarSpring.ACTIVE),"construction drawing does not copy the recent wet state");
              bl(l,low.south(),Blocks.AIR);bl(l,low.below(),PLANT_FRAME.get());
              put(l,third,SPRING_BOWL.get().defaultBlockState().setValue(LunarSpring.FACING,Direction.EAST));
              bl(l,third.below(),PLANT_FRAME.get());
              put(l,last,SPRING_BOWL.get().defaultBlockState().setValue(LunarSpring.FACING,Direction.EAST));
              var target=tank(l,last.east(2),Direction.WEST);
              t.assertValueEqual(target,thirdCore,"fourth bowl delivers to its own lower works");
              VoxelPlant.refresh(l,core);var s=VoxelPlant.read(l,core);
              var run=LunarSpring.trace(l,s,s.parts().get(head));
              t.assertTrue(s.bounds().y()==7&&s.count("spring_bowl")==4&&run!=null&&run.cups().size()==4,"7-high irregular array traces all four active bowls");
              t.setTime(15000);
          }).thenWaitUntil(()->t.assertValueEqual(owner.reserve(),8,"charge a third clear-sky cycle without a receiving pipe"))
            .thenExecute(()->{t.setTime(6000);bl(l,last.east(),FLUID_PIPE.get());LunariumPart.Core.wake(l,core,1);})
            .thenWaitUntil(()->t.assertValueEqual(volume(l,thirdCore),2500,"four bowls yield 4 * 625 mB at the same real lunar price"))
            .thenExecute(()->{
              t.assertValueEqual(volume(l,a)+volume(l,b)+volume(l,thirdCore),5000,"all three independent works keep their actual delivered water");
              t.assertValueEqual(owner.reserve(),0,"each of the twelve delivered pulses paid 2 real doses");
              for(var c:chunks)l.setChunkForced(c.x(),c.z(),false);
              System.out.println("LUNAR_SPRING_PASS nativeMoonDose=8+8+8 daylightNewDose=0 oneDish=1000mB twoDishesTurning=1500mB fourDishesSevenHigh=2500mB total=5000mB blockedWater=0 unconnectedDebit=0 remainingMoon=0");
          }).thenSucceed();
    }
}
