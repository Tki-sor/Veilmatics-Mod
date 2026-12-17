package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class WarehouseStockProbeTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"whole_warehouse_sensor");
    @SubscribeEvent public static void functions(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,WarehouseStockProbeTest::run));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        var env=e.registerEnvironment(ID);
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(env,Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),200,0,true)));
    }

    static void run(GameTestHelper h){
        var l=h.getLevel();var p=new BlockPos(3,2,4);
        var plan=WarehouseLayouts.example(5);
        plan.cells().forEach((cell,state)->h.setBlock(p.offset(cell),state));
        var s=VoxelPlant.refresh(l,h.absolutePos(p));
        h.assertTrue(s.formed()&&s.parts().size()==plan.cells().size(),"Real scaffold with irregular five-storey warehouse shape");
        var sensor=p.west();
        var detector=STOCK_SENSOR.get();
        var readState=detector.defaultBlockState().setValue(StockSensorBlock.FACING,Direction.EAST).setValue(StockSensorBlock.SMART,true);
        h.setBlock(sensor,readState);
        h.setBlock(sensor.west(),Blocks.REDSTONE_LAMP);
        var absolute=h.absolutePos(sensor);
        var player=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"warehouse_sample"));
        player.setPos(Vec3.atBottomCenterOf(absolute.west(2)));
        player.setShiftKeyDown(true);
        var copper=new ItemStack(Items.COPPER_INGOT);
        player.setItemInHand(InteractionHand.MAIN_HAND,copper);
        detector.useItemOn(copper,readState,l,absolute,player,InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(absolute),Direction.WEST,absolute,false));
        var original=p.offset(plan.lowGate());
        var outlet=h.getBlockEntity(original,WarehouseGate.class);
        var gatePos=h.absolutePos(original);
        player.setPos(Vec3.atBottomCenterOf(gatePos.east(2).below()));
        var state=h.getBlockState(original);
        ((WarehouseBlock.Port)state.getBlock()).useItemOn(copper,state,l,gatePos,player,InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(gatePos),Direction.EAST,gatePos,false));
        h.assertTrue(outlet.sample()==Items.COPPER_INGOT && copper.getCount()==1,"Actual crouch-sample behavior does not consume the sample");
        outlet.park(new ItemStack(IRON_PLATE.get())); // Already committed before retagging, not part of the stencil.
        var drawing=ModuleDrawing.capturePlant(player,gatePos);
        var blueprint=drawing.drawing().parts.stream().filter(x->drawing.base().offset(x.offset()).equals(gatePos)).findFirst().orElseThrow();
        h.assertTrue(blueprint.note().ids().equals(java.util.List.of(Identifier.withDefaultNamespace("copper_ingot"))),
                "Record only the plain filter, not the parked plate or bay storage");
        var turn=Rotation.CLOCKWISE_90;
        var target=p.east(8).above();
        var restored=blueprint.rule().rotate(blueprint.shape(),turn);
        h.setBlock(target,restored);
        var placed=new ModuleRule.Site(l,h.absolutePos(target),restored,blueprint.note(),turn,null,new ModuleRule.Draft(){
            @Override public BlockState planned(BlockPos other){return null;}
            @Override public MachinePorts plannedPorts(BlockPos other){return null;}
        });
        h.assertTrue(blueprint.rule().install(placed)&&h.getBlockEntity(target,WarehouseGate.class).sample()==Items.COPPER_INGOT
                &&h.getBlockEntity(target,WarehouseGate.class).empty()&&restored.getValue(WarehouseBlock.Port.FACING)==Direction.SOUTH,
                "Rotated fitting retains copper policy, never the real iron plate");
        var a=h.getBlockEntity(p.offset(plan.shelves().get(0)),WarehouseStock.class);
        var b=h.getBlockEntity(p.offset(plan.shelves().get(2)),WarehouseStock.class);
        a.setItem(0,new ItemStack(Items.COPPER_INGOT,7));
        b.setItem(0,new ItemStack(Items.COPPER_INGOT,8));
        var tagged=new ItemStack(Items.COPPER_INGOT);
        tagged.set(DataComponents.CUSTOM_NAME,Component.literal("Not a plain sample"));
        b.setItem(1,tagged);
        var input=p.offset(plan.inlet());
        h.setBlock(input.north().below(),Blocks.STONE);
        h.setBlock(input.north(),BELT.get().defaultBlockState().setValue(TransportBlock.FACING,Direction.SOUTH));
        h.setBlock(input.north(2),Blocks.BARREL);
        h.getBlockEntity(input.north(2),BarrelBlockEntity.class).setItem(0,new ItemStack(Items.COPPER_INGOT));
        h.startSequence().thenExecuteAfter(70,()->{
            h.assertTrue(!h.getBlockEntity(input,WarehouseGate.class).empty()&&!h.getBlockState(sensor).getValue(StockSensorBlock.POWERED),
                    "15 actual plain copper in two shelves, a named one and an arriving one are not the plain stored 16th");
            b.setItem(0,new ItemStack(Items.COPPER_INGOT,9));
        }).thenExecuteAfter(30,()->{
            h.assertTrue(h.getBlockState(sensor).getValue(StockSensorBlock.POWERED)&&l.hasNeighborSignal(h.absolutePos(sensor.west())),
                    "The actual outward signal rises only at 16 stored plain pieces");
            a.setItem(0,new ItemStack(Items.COPPER_INGOT,6));
        }).thenExecuteAfter(30,()->{
            h.assertTrue(!h.getBlockState(sensor).getValue(StockSensorBlock.POWERED)&&!l.hasNeighborSignal(h.absolutePos(sensor.west())),
                    "Taking an actual stored piece switches the real signal off again");
            System.out.println("VEIL_WAREHOUSE_SENSOR: two physical shelves, 15->16->15 ordinary copper; ignore renamed and inbound; real redstone off/on/off; rotated fitting retains only copper rule.");
        }).thenSucceed();
    }
}
