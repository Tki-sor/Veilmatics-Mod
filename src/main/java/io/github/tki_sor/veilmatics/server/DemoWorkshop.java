package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.minecraft.world.level.Level;

/** 新建试玩存档时使用。所有局部坐标以缺口为原点。 */
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class DemoWorkshop {
    public static final BlockPos GAP = new BlockPos(0, -60, 0);
    public static final BlockPos INPUT = GAP.north(2);
    public static final BlockPos PRESS = GAP.north(3);
    public static final BlockPos OUTPUT = GAP.north(6);
    public static final String TARGET_TAG = "veilmatics_training";

    private DemoWorkshop() {}

    public static void build(ServerPlayer player) {
        ServerLevel level = player.level();
        courtyard(level);
        productionLine(level, GAP);
        var inventory = player.getInventory();
        inventory.setSelectedSlot(0);
        inventory.setItem(0, new ItemStack(ContentRegistry.BELT_ITEM.get(), 16));
        inventory.setItem(1, new ItemStack(Items.IRON_SWORD));
        inventory.setItem(2, new ItemStack(ContentRegistry.SHAFT_ITEM.get(), 8));
        inventory.setItem(3, new ItemStack(ContentRegistry.CHUTE_ITEM.get(), 8));
        inventory.setItem(4, new ItemStack(ContentRegistry.SPLITTER_ITEM.get(), 4));
        inventory.setItem(5, new ItemStack(Items.BARREL, 8));
        inventory.setItem(6, new ItemStack(ContentRegistry.WATER_WHEEL_ITEM.get(), 2));
        inventory.setItem(7, new ItemStack(ContentRegistry.MECHANICAL_PRESS_ITEM.get(), 2));
        inventory.setItem(8, new ItemStack(Items.WATER_BUCKET));
        var dummy = EntityTypes.IRON_GOLEM.create(level, EntitySpawnReason.COMMAND);
        if (dummy != null) {
            dummy.snapTo(4.5, GAP.getY(), 2.5, 70, 0);
            dummy.setNoAi(true);
            dummy.setPlayerCreated(true);
            dummy.setPersistenceRequired();
            dummy.addTag(TARGET_TAG);
            dummy.setCustomName(Component.translatable("entity.veilmatics.training_dummy"));
            dummy.setCustomNameVisible(true);
            level.addFreshEntity(dummy);
        }
        player.teleportTo(level, 0.5, GAP.getY(), 3.5, Set.of(), 180, 28.37f, true);
    }

    @SubscribeEvent
    public static void trainingDeath(LivingDeathEvent event) {
        if (event.getEntity().getType() == EntityTypes.IRON_GOLEM
                && event.getEntity().level() instanceof ServerLevel level && DemoSession.active(level.getServer())
                && event.getEntity().entityTags().contains(TARGET_TAG)) {
            event.setCanceled(true);
            event.getEntity().setHealth(event.getEntity().getMaxHealth());
        }
    }

    // 仅在试玩金色维修位校正边缘点击，保留原版放置校验和消耗。
    @SubscribeEvent
    public static void alignRepair(BlockEvent.EntityPlaceEvent event) {
        if (GAP.equals(event.getPos()) && event.getLevel() instanceof ServerLevel level
                && level.dimension() == Level.OVERWORLD && DemoSession.active(level.getServer())
                && level.getBlockState(GAP.below()).is(Blocks.GOLD_BLOCK)
                && event.getPlacedBlock().is(ContentRegistry.BELT.get())) {
            level.setBlockAndUpdate(GAP, event.getPlacedBlock()
                    .setValue(TransportBlock.FACING, Direction.NORTH)
                    .setValue(TransportBlock.SLOPE, TransportBlock.Slope.FLAT));
        }
    }

    private static void put(ServerLevel level, BlockPos pos, Block block) {
        level.setBlockAndUpdate(pos, block.defaultBlockState());
    }

    /** GameTest 与实际关卡调用相同的布线，不填充压机或接收箱。 */
    public static void productionLine(ServerLevel level, BlockPos gap) {
        put(level, gap.below(), Blocks.GOLD_BLOCK);
        var belt = ContentRegistry.BELT.get().defaultBlockState();
        var east = belt.setValue(TransportBlock.FACING, Direction.EAST);
        BlockPos feed = gap.west(6).above();
        level.setBlockAndUpdate(feed.below(), east);
        put(level, feed, ContentRegistry.CHUTE.get());
        put(level, feed.above(), Blocks.BARREL);
        ((Container) level.getBlockEntity(feed.above())).setItem(0, new ItemStack(Items.IRON_INGOT, 8));
        for (int i = 1; i <= 5; i++) {
            BlockPos p = gap.west(i);
            if (i == 5) {
                level.setBlockAndUpdate(p, east.setValue(TransportBlock.SLOPE, TransportBlock.Slope.UP));
            } else if (i == 4) {
                put(level, p, Blocks.CUT_COPPER.waxed().unaffected());
                level.setBlockAndUpdate(p.above(), east);
            } else {
                level.setBlockAndUpdate(p, i == 3 ? east.setValue(TransportBlock.SLOPE, TransportBlock.Slope.DOWN) : east);
            }
        }
        var north = belt.setValue(TransportBlock.FACING, Direction.NORTH);
        var press = gap.north(3);
        // Expose both sides of the press. A billet crosses the workshop floor
        // on the same belt that meets the ram; the plate appears on its far
        // side before reaching the store. Neither transfer uses a hidden bin.
        for (int i = 1; i <= 2; i++) {
            level.setBlockAndUpdate(press.south(i), north);
            level.setBlockAndUpdate(press.north(i), north);
        }
        level.setBlockAndUpdate(press.north(3), ContentRegistry.WORKS_CRATE.get().defaultBlockState()
                .setValue(BarrelBlock.FACING, Direction.UP));
        level.setBlockAndUpdate(press, ContentRegistry.MECHANICAL_PRESS.get().defaultBlockState()
                .setValue(MechanicalPressBlock.FACING, Direction.NORTH));
        for (int i = 1; i <= 4; i++) {
            Block part = i == 4 ? ContentRegistry.WATER_WHEEL.get() : ContentRegistry.SHAFT.get();
            level.setBlockAndUpdate(press.east(i), part.defaultBlockState()
                    .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        }
        BlockPos wheel = press.east(4);
        for (int i = 1; i <= 4; i++) {
            BlockPos channel = wheel.north(i);
            put(level, channel.below(), Blocks.DARK_PRISMARINE);
            put(level, channel.east(), Blocks.CUT_COPPER.waxed().weathered());
            put(level, channel.west(), Blocks.CUT_COPPER.waxed().weathered());
        }
        put(level, wheel.north(5), Blocks.CHISELED_STONE_BRICKS);
        put(level, wheel.north(4), Blocks.WATER);
    }

    private static void courtyard(ServerLevel level) {
        for (int x = -11; x <= 11; x++) {
            for (int z = -10; z <= 9; z++) {
                BlockPos pos = GAP.offset(x, 0, z);
                int edge = Math.min(11 - Math.abs(x), Math.min(z + 10, 9 - z));
                boolean path = Math.abs(x) <= 1 || Math.abs(z - 3) <= 1;
                Block floor = edge < 2 ? Blocks.STONE_BRICKS
                        : Math.abs(x) == 8 || z == -7 || z == 6 ? Blocks.DARK_OAK_PLANKS
                        : z < -1 ? Blocks.POLISHED_ANDESITE
                        : path ? Blocks.OAK_PLANKS : Blocks.SPRUCE_PLANKS;
                put(level, pos.below(), floor);
                if (edge == 0 && Math.abs(x) > 1 && Math.abs(z - 3) > 1) {
                    boolean post = Math.abs(x) == 11 ? z % 4 == 0 || z == -10 || z == 9 : x % 4 == 0;
                    put(level, pos, post ? Blocks.CUT_COPPER.waxed().unaffected() : Blocks.STONE_BRICKS);
                    if (post) put(level, pos.above(), Blocks.LANTERN);
                    else if (Math.abs(x) > 6) {
                        level.setBlockAndUpdate(pos.above(), Blocks.AZALEA_LEAVES.defaultBlockState()
                                .setValue(LeavesBlock.PERSISTENT, true));
                    }
                }
            }
        }
        for (int x : new int[]{-8, 8}) {
            for (int z : new int[]{-6, 6}) {
                BlockPos p = GAP.offset(x, 0, z);
                put(level, p, Blocks.CHISELED_STONE_BRICKS);
                put(level, p.above(), Blocks.SPRUCE_FENCE);
                put(level, p.above(2), Blocks.LANTERN);
                put(level, p.east(), Blocks.FLOWERING_AZALEA);
                put(level, p.west(), Blocks.AZALEA);
            }
        }
        for (int x = -6; x <= -3; x++) {
            BlockPos p = GAP.offset(x, 0, -5);
            put(level, p, x == -6 ? Blocks.BLAST_FURNACE : x == -5 ? Blocks.STONECUTTER
                    : x == -4 ? Blocks.SMITHING_TABLE : Blocks.STRIPPED_SPRUCE_LOG);
            if (x == -3) put(level, p.above(), Blocks.LANTERN);
        }
        for (int x : new int[]{-7, 7}) {
            put(level, GAP.offset(x, 0, -2), Blocks.CUT_COPPER.waxed().unaffected());
            put(level, GAP.offset(x, 1, -2), Blocks.LANTERN);
        }
        serviceAisle(level, GAP.offset(-5, -1, 1), Direction.EAST, 4);
        serviceAisle(level, GAP.offset(-1, -1, -5), Direction.SOUTH, 4);
        serviceAisle(level, GAP.offset(1, -1, -5), Direction.SOUTH, 4);
        BlockPos supply = GAP.offset(-4, 0, 3);
        put(level, supply.west(), Blocks.CRAFTING_TABLE);
        put(level, supply, Blocks.CHEST);
        Container stock = (Container) level.getBlockEntity(supply);
        stock.setItem(0, new ItemStack(Items.IRON_INGOT, 16));
        stock.setItem(1, new ItemStack(ContentRegistry.BELT_ITEM.get(), 32));
        stock.setItem(2, new ItemStack(Items.SPRUCE_PLANKS, 32));
        stock.setItem(3, new ItemStack(Items.CUT_COPPER.waxed().unaffected(), 16));
    }

    /// Keep the working surface flush. Only the ends light up: the gold
    /// repair square and the items passing over it stay the focus at night.
    private static void serviceAisle(ServerLevel level, BlockPos start, Direction direction, int length) {
        var grate = ContentRegistry.SERVICE_DECK.get().defaultBlockState()
                .setValue(ServiceDeckBlock.AXIS, direction.getAxis());
        var lamp = ContentRegistry.INSET_LAMP.get().defaultBlockState().setValue(WorkLampBlock.FACING, Direction.UP);
        for (int i = 0; i < length; i++) {
            var p = start.relative(direction, i);
            boolean end = i == 0 || i == length - 1;
            if (!end) put(level, p.below(), Blocks.POLISHED_DEEPSLATE);
            level.setBlockAndUpdate(p, end ? lamp : grate);
        }
    }
}
