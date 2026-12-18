package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class PressHallShapeTest {
    static final Identifier CASE=Identifier.fromNamespaceAndPath("veilmatics","press_hall_actual_parallel_tower_and_bent");
    @SubscribeEvent public static void function(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(CASE,PressHallShapeTest::run));}
    @SubscribeEvent public static void cases(RegisterGameTestsEvent e){e.registerTest(CASE,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,CASE),new TestData<>(e.registerEnvironment(CASE),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1200,0,true)));}
    record Rig(BlockPos control,BlockPos boiler,List<BlockPos> dies,List<Container> inputs,List<Container> outputs){}
    static PressHallLayouts.Draft draft(BlockPos p,int shape){return PressHallLayouts.build(p,shape);}
    private static Container barrel(ServerLevel l,BlockPos p,ItemStack value){
        l.setBlockAndUpdate(p,Blocks.BARREL.defaultBlockState());
        var inv=(Container)l.getBlockEntity(p);if(!value.isEmpty()){inv.setItem(0,value);inv.setChanged();}return inv;
    }
    static Rig install(ServerLevel l,PressHallLayouts.Draft d,int perBay){
        for(var block:d.body().entrySet())l.setBlockAndUpdate(block.getKey(),block.getValue());
        var power=d.control().west(2);var steam=STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST);
        l.setBlockAndUpdate(power,steam);
        MachinePorts.resolve(l,power,steam).with(MachinePorts.Role.WATER,WEST).with(MachinePorts.Role.FUEL,SOUTH).with(MachinePorts.Role.POWER_OUT,EAST).write(l,power,steam);
        barrel(l,power.south(),new ItemStack(Items.COAL));barrel(l,power.west(),new ItemStack(Items.WATER_BUCKET));l.setBlockAndUpdate(d.control().west(),PowerCableBlock.connections(l,d.control().west(),POWER_CABLE.get().defaultBlockState(),java.util.Set.of()));
        var in=new ArrayList<Container>();var out=new ArrayList<Container>();
        for(var p:d.dies()){
            var face=l.getBlockState(p).getValue(PressHallBed.FACING);
            in.add(barrel(l,p.relative(face.getOpposite()),new ItemStack(Items.IRON_INGOT,perBay)));
            out.add(barrel(l,p.relative(face),ItemStack.EMPTY));
        }
        VoxelPlant.refresh(l,d.control());
        return new Rig(d.control(),power,d.dies(),List.copyOf(in),List.copyOf(out));
    }
    private static boolean made(Container c,int count){return c.countItem(IRON_PLATE.get())==count;}
    static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(6,5,5));
        var a=install(l,draft(p,0),2);var b=install(l,draft(p.south(16),1),2);var dc=draft(p.east(16),2);var c=install(l,dc,2);
        for(var plant:List.of(a,b,c)){
            var shape=VoxelPlant.refresh(l,plant.control);
            h.assertTrue(shape.formed()&&PressHallPlan.read(shape).bays().size()==2,"Both physical stems belong to one press");
        }
        h.assertTrue(b.dies.get(1).getY()==b.dies.get(0).getY()+5&&c.dies.get(1).getZ()!=c.dies.get(0).getZ(),"One machine is stacked and one has a truly bent arm");
        var roof=c.dies.get(0).above();l.setBlockAndUpdate(roof,Blocks.STONE.defaultBlockState());
        var vacant=dc.root().offset(-1,1,4);l.setBlockAndUpdate(vacant,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,EAST));
        var cBed=(PressBayEntity)l.getBlockEntity(c.dies.get(0));boolean[] animation={false};
        h.onEachTick(()->{if(cBed.phase()==PressBayEntity.Phase.WORKING&&cBed.paid()>0)animation[0]=true;});
        h.startSequence().thenWaitUntil(()->h.assertTrue(made(c.outputs.get(1),2),"Other arm keeps working when one stroke lane is closed"))
            .thenExecute(()->{
                h.assertTrue(c.inputs.get(0).countItem(Items.IRON_INGOT)==2&&!made(c.outputs.get(0),1)&&cBed.paid()==0,"Occupied ram does not charge or pull the original billet");
                l.setBlockAndUpdate(roof,Blocks.AIR.defaultBlockState());
            }).thenWaitUntil(()->{
                for(var z:List.of(a,b,c))for(var dest:z.outputs)h.assertTrue(made(dest,2),"Both bays of each true shape must finish");
            }).thenExecute(()->{
                h.assertTrue(l.getBlockState(vacant).is(BELT.get())&&animation[0],"Empty interior remains usable, working progress comes from the real charge");
                int exact=32000-4*(3600+600);for(var z:List.of(a,b,c)){
                    h.assertTrue(z.inputs.stream().allMatch(Container::isEmpty),"No hidden material or alternate source");
                    h.assertValueEqual(EnergyBuffer.storedJ(l,z.boiler,l.getBlockState(z.boiler)),exact,"Actual boiler joules left");
                }
                System.out.println("PRESS_HALL_NATIVE_PASS layouts=3 bays_each=2 products=12 native_crown_bend=true tower_delta=5 row_width=7 local_obstruction_only=true interior_belt_retained=true charged_each_hall="+(32000-exact));
            }).thenSucceed();
    }
}
