package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class InertiaPlantTests {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","industrial_flywheel");
    @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,InertiaPlantTests::cycle));}
    @SubscribeEvent static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),680,0,true)));}
    private static Container barrel(ServerLevel l,BlockPos p,ItemStack stack){
        l.setBlockAndUpdate(p,Blocks.BARREL.defaultBlockState());var b=(Container)l.getBlockEntity(p);b.setItem(0,stack);return b;
    }
    private static void cycle(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(5,2,5)).above(12);
        var tap=p.east();var press=p.east(2);var source=p.west(4);var cable=p.west();var left=p.above().west();var right=p.above().east();
        l.setBlockAndUpdate(p,INERTIA_SPINDLE.get().defaultBlockState());
        l.setBlockAndUpdate(p.above(),FLYWHEEL_AXLE.get().defaultBlockState());
        l.setBlockAndUpdate(left,FLYWHEEL_RIM.get().defaultBlockState());l.setBlockAndUpdate(right,FLYWHEEL_RIM.get().defaultBlockState());
        l.setBlockAndUpdate(tap,FLYWHEEL_CLUTCH.get().defaultBlockState().setValue(InertiaBlock.Clutch.FACING,EAST));
        var initial=VoxelPlant.refresh(l,p);
        t.assertTrue(initial.formed(),"two opposing cast weights actually form a usable rotor");
        var b=(KineticStore)l.getBlockEntity(p);t.assertValueEqual(b.rotor().capacity(),2400,"two adjacent weights hold 2.4 kJ");
        var south=p.above(4).south(2);
        for(int i=2;i<=4;i++)l.setBlockAndUpdate(p.above(i),FLYWHEEL_AXLE.get().defaultBlockState());
        for(var side:new net.minecraft.core.Direction[]{WEST,EAST}){
            l.setBlockAndUpdate(p.above().relative(side),FLYWHEEL_SPOKE.get().defaultBlockState());l.setBlockAndUpdate(p.above().relative(side,2),FLYWHEEL_RIM.get().defaultBlockState());
        }
        for(var side:new net.minecraft.core.Direction[]{NORTH,SOUTH}){
            l.setBlockAndUpdate(p.above(4).relative(side),FLYWHEEL_SPOKE.get().defaultBlockState());l.setBlockAndUpdate(p.above(4).relative(side,2),FLYWHEEL_RIM.get().defaultBlockState());
        }
        var large=VoxelPlant.refresh(l,p);t.assertTrue(large.formed(),"the staggered decks form");
        t.assertValueEqual(large.bounds().x()*large.bounds().y()*large.bounds().z(),125,"rotors occupy an open 5 × 5 × 5 envelope");
        t.assertValueEqual(large.parts().size(),14,"only fourteen player-fitted parts in the 125-cell envelope");
        t.assertValueEqual(b.rotor().capacity(),20800,"moving real weight outward and adding an upper deck increases capacity");
        var st=l.getBlockState(p);MachinePorts.resolve(l,p,st).with(MachinePorts.Role.POWER,WEST).write(l,p,st);
        barrel(l,source.west(),new ItemStack(Items.WATER_BUCKET));barrel(l,source.above(),new ItemStack(Items.COAL));
        l.setBlockAndUpdate(source,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST));
        for(int x=1;x<=3;x++)l.setBlockAndUpdate(p.west(x),POWER_CABLE.get().defaultBlockState());
        l.setBlockAndUpdate(press,MECHANICAL_PRESS.get().defaultBlockState().setValue(MechanicalPressBlock.FACING,NORTH));
        var input=barrel(l,press.south(),ItemStack.EMPTY);var out=barrel(l,press.north(),ItemStack.EMPTY);
        final int[] start={0};
        t.startSequence().thenWaitUntil(()->t.assertTrue(b.reserve()==20800,"only one finite coal/water boiler spins the full bank"))
            .thenExecute(()->{
                l.removeBlock(cable,false);l.removeBlock(south,false);
                t.assertTrue(!VoxelPlant.refresh(l,p).formed(),"one missing upper weight unbalances this wheel");
                int afterRemove=b.reserve();t.assertValueEqual(afterRemove,16000,"the removed weight takes out its share");
                l.setBlockAndUpdate(south,FLYWHEEL_RIM.get().defaultBlockState());VoxelPlant.refresh(l,p);
                t.assertValueEqual(b.reserve(),afterRemove,"adding mass back is not a free recharge");
                l.setBlockAndUpdate(p.above().north(),Blocks.STONE.defaultBlockState());
            }).thenExecuteAfter(12,()->{
                t.assertTrue(!b.clear(l),"a solid block in a previously empty sweep stops the wheel");
                l.removeBlock(p.above().north(),false);
            }).thenExecuteAfter(12,()->{
                t.assertTrue(b.clear(l),"the same saved energy can turn again when the obstruction is cleared");
                start[0]=b.reserve();input.setItem(0,new ItemStack(Items.IRON_INGOT,2));input.setChanged();
            }).thenWaitUntil(()->t.assertValueEqual(out.countItem(IRON_PLATE.get()),2,"two native iron plates after the only power lead was physically removed"))
            .thenExecute(()->{
                t.assertTrue(b.delivered()>0&&b.reserve()+b.delivered()<=start[0],"actual work plus passive drag is paid from the wheel");
                System.out.println("INERTIA_PIT_PASS shape=5x5x5 actualParts=14 decks=2; fitted weights 2400J -> 20800J; detached weight conserved remaining 16000J; coal and water powered input then unplugged; real iron plates=2 mechanicalJ="+b.delivered()+" remainingJ="+b.reserve());
            }).thenSucceed();
    }
}
