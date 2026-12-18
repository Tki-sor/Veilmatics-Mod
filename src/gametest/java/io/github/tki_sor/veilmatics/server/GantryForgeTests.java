package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class GantryForgeTests{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","variable_drop_forge");
    @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,GantryForgeTests::run));}
    @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),750,0,true)));}
    record Yard(BlockPos bed,BlockPos head,Container in,Container out,Container coal,Container water){
        ForgingHammer motor(ServerLevel l){return (ForgingHammer)l.getBlockEntity(head);}
    }
    static Yard stand(ServerLevel l,BlockPos p,boolean broad){ ForgePlan.sample(broad).forEach((at,state)->l.setBlockAndUpdate(p.offset(at),state));
        var head=p.above(broad?4:3);var gen=head.north();l.setBlockAndUpdate(gen,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH));
        var in=EnginePumpTest.bin(l,p.north(2));var out=EnginePumpTest.bin(l,p.south());var coal=EnginePumpTest.bin(l,gen.above());var water=EnginePumpTest.bin(l,gen.north());
        coal.setItem(0,new ItemStack(Items.COAL));water.setItem(0,new ItemStack(Items.WATER_BUCKET));coal.setChanged();water.setChanged();
        in.setItem(0,new ItemStack(broad?ROLLED_STEEL_SLEEVE.get():IRON_BLANK.get(),broad?1:2));
        in.setItem(1,new ItemStack(STEEL_PLATE.get(),broad?2:1));in.setItem(2,new ItemStack(Items.CHARCOAL));in.setChanged();
        VoxelPlant.refresh(l,head);return new Yard(p,head,in,out,coal,water);
    }
    static void run(GameTestHelper t){
        var l=t.getLevel();var small=t.absolutePos(new BlockPos(4,4,2)).above(6);var large=small.south(9);var pins=new ArrayList<ChunkPos>();
        for(int x=(small.getX()-4)>>4;x<=(large.getX()+4)>>4;x++)for(int z=(small.getZ()-4)>>4;z<=(large.getZ()+4)>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
        var y=new Yard[2];
        t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,small)&&MechanicalPressBlock.active(l,large),"charged positions"))
        .thenExecute(()->{
            var a=y[0]=stand(l,small,false);var b=y[1]=stand(l,large,true);
            var sa=VoxelPlant.read(l,a.head);var ba=VoxelPlant.read(l,b.head);
            var af=ForgeFrame.read(sa);var bf=ForgeFrame.read(ba);
            t.assertTrue(sa.formed()&&ba.formed()&&af!=null&&bf!=null&&af.score()==1&&bf.score()==6&&af.span()==3&&bf.span()==5&&ba.bounds().x()==5&&ba.bounds().y()==5&&ba.bounds().z()==5&&ba.parts().size()<50,"both viable real hoist frames; heavy head has 3 weights and a 2-block drop");
            // A bent beam reaches two offset eastern feet. Take away its far
            // north pier: the real hammer hangs outside the other two supports.
            var foot=b.bed.east(2).north(2);l.removeBlock(foot,false);
            t.assertTrue(!VoxelPlant.refresh(l,b.head).formed(),"a missing fork foot leaves the hoist cantilevered outside the supported span");
            l.setBlockAndUpdate(foot,FORGE_UPRIGHT.get().defaultBlockState());VoxelPlant.refresh(l,b.head);
            // External obstruction and an underweight wide frame are independent. Neither is entitled to fuel or metal.
            l.setBlockAndUpdate(a.bed.above(),Blocks.STONE.defaultBlockState());l.removeBlock(b.head.below().west(),false);VoxelPlant.refresh(l,b.head);
        }).thenIdle(38).thenExecute(()->{
            var a=y[0];var b=y[1];t.assertTrue(a.motor(l).work()==0&&b.motor(l).work()==0&&a.in.countItem(Items.CHARCOAL)==1&&b.in.countItem(Items.CHARCOAL)==1,"stone in the path or insufficient hammer mass consumes no fuel, metal or power");
            l.removeBlock(a.bed.above(),false);l.setBlockAndUpdate(b.head.below().west(),HAMMER_TUP.get().defaultBlockState());VoxelPlant.refresh(l,b.head);
        }).thenWaitUntil(()->{
            t.assertValueEqual(y[0].out.countItem(STEPPED_SHAFT.get()),1,"small frame forges a stepped shaft");t.assertValueEqual(y[1].out.countItem(FORGED_RING.get()),1,"paired dies and three real lifted weights forge a ring");
        }).thenExecute(()->{
            var a=y[0];var b=y[1];t.assertTrue(a.motor(l).work()==200&&b.motor(l).work()==1200&&a.in.isEmpty()&&b.in.isEmpty(),"actual 200 J and 1200 J, hearths spent one charcoal each");
            t.assertTrue(a.coal.isEmpty()&&b.coal.isEmpty()&&a.water.countItem(Items.BUCKET)==1&&b.water.countItem(Items.BUCKET)==1,"two actual boilers consumed fuel and water");
            // Remove both forming tools without touching the wide beam: hot shaft forging now works there too.
            for(var d:List.of(WEST,EAST))l.setBlockAndUpdate(b.bed.relative(d),PLANT_FRAME.get().defaultBlockState());
            var f=ForgeFrame.read(VoxelPlant.refresh(l,b.head));t.assertTrue(f!=null&&!f.ring()&&f.score()==6,"real tool change, same wide frame");
            b.in.setItem(0,new ItemStack(IRON_BLANK.get(),2));b.in.setItem(1,new ItemStack(STEEL_PLATE.get()));b.in.setChanged();
        }).thenWaitUntil(()->t.assertValueEqual(y[1].out.countItem(STEPPED_SHAFT.get()),1,"residual hearth heat forges the second job"))
        .thenExecute(()->{t.assertValueEqual(y[1].motor(l).work(),2400L,"heavy head always pays for all three weights, including the second smaller forging");
            System.out.println("VARIABLE_DROP_FORGE_PASS forked open 5x5x5 gantry on three physical feet: 1 weight x 1 block = 200 J / one stepped shaft; 3 weights x 2 blocks = 1200 J / one forged ring. Missing weight or stone jam paid zero. Same large open bay with opposed dies removed: 1200 J / one stepped shaft, retained hearth heat.");for(var p:pins)l.setChunkForced(p.x(),p.z(),false);
        }).thenSucceed();
    }
}
