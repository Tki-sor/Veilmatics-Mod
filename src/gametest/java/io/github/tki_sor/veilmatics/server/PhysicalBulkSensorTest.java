package io.github.tki_sor.veilmatics.server;

import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = "veilmatics")
public final class PhysicalBulkSensorTest {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("veilmatics", "physical_bulk_inventory_probe");
    @SubscribeEvent static void fn(RegisterEvent e) {
        e.register(Registries.TEST_FUNCTION, r -> r.register(ID, PhysicalBulkSensorTest::run));
    }
    @SubscribeEvent static void test(RegisterGameTestsEvent e) {
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),780,0,true)));
    }
    private static void put(ServerLevel l, BlockPos p, Block b) { l.setBlockAndUpdate(p, b.defaultBlockState()); }
    private static Container barrel(ServerLevel l, BlockPos p) {
        put(l,p,Blocks.BARREL);
        return (Container) l.getBlockEntity(p);
    }
    private static boolean live(ServerLevel l,BlockPos p) {return l.getBlockState(p).getValue(StockSensorBlock.POWERED);}
    private static void select(ServerLevel l, BlockPos p, Item material) {
        var player = new FakePlayer(l, new GameProfile(UUID.randomUUID(),"sample_stockyard"));
        player.setPos(Vec3.atBottomCenterOf(p.north()));
        var stack = new ItemStack(material);
        player.setItemInHand(InteractionHand.OFF_HAND, stack);
        var state = l.getBlockState(p);
        STOCK_SENSOR.get().useItemOn(ItemStack.EMPTY,state,l,p,player,InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(p), NORTH,p,false));
        if (stack.getCount() != 1) throw new IllegalStateException("plain sample was consumed");
    }
    private static void run(GameTestHelper t) {
        var l = t.getLevel();
        var p = t.absolutePos(new BlockPos(7,5,5)).above(5);
        var pins = new ArrayList<ChunkPos>();
        for (int x = (p.getX()-5)>>4; x <= (p.getX()+7)>>4; x++)
            for (int z = (p.getZ()-7)>>4; z <= (p.getZ()+5)>>4; z++) {
                if(l.setChunkForced(x,z,true)) pins.add(new ChunkPos(x,z));
                l.getChunk(x,z);
            }
        t.startSequence().thenWaitUntil(() -> t.assertTrue(MechanicalPressBlock.active(l,p)
                && MechanicalPressBlock.active(l,p.east(4)), "real yard chunks active"))
            .thenExecute(() -> install(t,p,pins));
    }
    private static void install(GameTestHelper t, BlockPos p, List<ChunkPos> pins) {
        var l = t.getLevel();
        var feed = p.west().above();
        var toe = p.east(3).above();
        var wall = p.east(2).north().above();
        for (var bed: List.of(p,p.east(),p.east(2),p.east(2).south())) put(l,bed,STOCKYARD_APRON.get());
        for (var k : List.of(feed,toe,wall)) put(l,k.below(),PLANT_FRAME.get());
        // Put the primary probe to one side of the grate, not over its actual output.
        l.setBlockAndUpdate(feed,AGGREGATE_STACKER.get().defaultBlockState().setValue(Stockyard.FACE,WEST));
        l.setBlockAndUpdate(toe,TOE_RECLAIMER.get().defaultBlockState().setValue(Stockyard.FACE,EAST));
        put(l,wall,STOCKYARD_REVETMENT.get());
        var load = barrel(l,feed.west());
        var discharge = barrel(l,toe.east());
        var boiler = feed.north(2);
        barrel(l,boiler.above()).setItem(0,new ItemStack(Items.COAL));
        barrel(l,boiler.north()).setItem(0,new ItemStack(Items.WATER_BUCKET));
        l.setBlockAndUpdate(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH));
        put(l,feed.north(),POWER_CABLE.get());
        put(l,toe.above(),Blocks.REDSTONE_BLOCK);
        var probe = toe.north();
        var witness = wall.north();
        var state = STOCK_SENSOR.get().defaultBlockState().setValue(StockSensorBlock.FACING,SOUTH)
                .setValue(StockSensorBlock.SMART,true);
        l.setBlockAndUpdate(probe,state);
        l.setBlockAndUpdate(witness,state);
        put(l,probe.north(),Blocks.REDSTONE_LAMP);
        put(l,witness.north(),Blocks.REDSTONE_LAMP);
        select(l,probe,Items.GRAVEL);
        select(l,witness,Items.SAND);
        t.assertTrue(VoxelPlant.refresh(l,feed).formed(),"open four-floor irregular stockyard, separate toe and wall");
        load.setItem(0,new ItemStack(Items.GRAVEL,15));
        t.startSequence().thenWaitUntil(() -> {
            var r = BulkStockReadings.measure(l,toe,NORTH,Items.GRAVEL,false);
            t.assertTrue(r.available() && r.formed() && r.amount()==15,"fifteen real paid layers stored");
        }).thenIdle(25).thenExecute(() -> {
            t.assertTrue(!live(l,probe) && !live(l,witness),"copies no nominal depth or alternate material");
            load.setItem(0,new ItemStack(Items.GRAVEL));
        }).thenWaitUntil(() -> {
            t.assertTrue(live(l,probe) && l.hasNeighborSignal(probe.north()) && !live(l,witness),
                    "sixteenth true unit trips only the chosen-grain outward signal");
            t.assertTrue(BulkStockReadings.measure(l,wall,NORTH,Items.GRAVEL,false).amount()==16
                    && BulkStockReadings.measure(l,toe,NORTH,Items.SAND,false).amount()==0,
                    "two exposed roles see the same physical yard and exact sample");
        }).thenExecute(() -> {
            select(l,witness,Items.GRAVEL);
            t.assertTrue(live(l,witness),"off-hand gravel sample now reads the wall, no separate stock inventory");
            l.removeBlock(toe.above(),false);
        }).thenWaitUntil(() -> {
            int n = discharge.countItem(Items.GRAVEL);
            t.assertTrue(n>0 && !live(l,probe) && !live(l,witness) && !l.hasNeighborSignal(probe.north()),
                    "actual reclaim releases both sensors below 16");
            put(l,toe.above(),Blocks.REDSTONE_BLOCK);
            int rem = BulkStockReadings.measure(l,wall,NORTH,Items.GRAVEL,false).amount();
            t.assertValueEqual(rem+n,16,"real remaining pile plus reclaimed items conserved");
            System.out.println("REAL_YARD_STOCK_PASS real 15 -> 16 then reclaimed "+n+"; stock "+rem
                    +" across 4 uneven yards; toe and wall give different samples but share the same physical piles.");
            for (var pin:pins) l.setChunkForced(pin.x(),pin.z(),false);
        }).thenSucceed();
    }
}
