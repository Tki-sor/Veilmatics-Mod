package io.github.tki_sor.veilmatics.bootstrap;

import com.mojang.serialization.MapCodec;
import io.github.tki_sor.veilmatics.server.IndustrialGenerator;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.biome.BiomeSource;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.server.MoonInfuserBlock;
import io.github.tki_sor.veilmatics.server.SluiceBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** 作坊的方块、物品和独立创造模式标签页。 */
public final class ContentRegistry {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Veilmatics.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Veilmatics.MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Veilmatics.MOD_ID);

    public static final DeferredBlock<RotatedPillarBlock> SHAFT = BLOCKS.registerBlock(
            "shaft", DriveBlock::shaft, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(2.0F, 5.0F).requiresCorrectToolForDrops().noOcclusion());
    public static final DeferredBlock<RotatedPillarBlock> WATER_WHEEL = BLOCKS.registerBlock(
            "water_wheel", DriveBlock::waterWheel, p -> p.mapColor(MapColor.WOOD).sound(BlockSoundSets.WOOD)
                    .strength(2.0F, 3.0F).noOcclusion());
    public static final DeferredBlock<MechanicalPressBlock> MECHANICAL_PRESS = BLOCKS.registerBlock(
            "mechanical_press", MechanicalPressBlock::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(3.5F, 6.0F).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion());

    public static final DeferredBlock<TransportBlock.Belt> BELT = BLOCKS.registerBlock(
            "belt", TransportBlock.Belt::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(2, 5).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion());
    public static final DeferredBlock<TransportBlock.Splitter> SPLITTER = BLOCKS.registerBlock(
            "splitter", TransportBlock.Splitter::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(2, 5).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion());
    public static final DeferredBlock<TransportBlock> CHUTE = BLOCKS.registerBlock(
            "chute", TransportBlock::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(2, 5).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion());
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Veilmatics.MOD_ID);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TransportBlockEntity>> TRANSPORT =
            ENTITIES.register("transport", () -> new BlockEntityType<>(TransportBlockEntity::new, BELT.get(), CHUTE.get(), SPLITTER.get()));

    public static final DeferredItem<BlockItem> SPLITTER_ITEM = ITEMS.registerSimpleBlockItem(SPLITTER);
    public static final DeferredItem<BlockItem> BELT_ITEM = ITEMS.registerItem(
            "belt", p -> new TransportBlock.BeltItem(BELT.get(), p.useBlockDescriptionPrefix()));
    public static final DeferredItem<BlockItem> CHUTE_ITEM = ITEMS.registerSimpleBlockItem(CHUTE);
    public static final DeferredItem<BlockItem> SHAFT_ITEM = ITEMS.registerSimpleBlockItem(SHAFT);
    public static final DeferredItem<BlockItem> WATER_WHEEL_ITEM = ITEMS.registerSimpleBlockItem(WATER_WHEEL);
    public static final DeferredItem<BlockItem> MECHANICAL_PRESS_ITEM = ITEMS.registerSimpleBlockItem(MECHANICAL_PRESS);
    public static final DeferredItem<Item> IRON_PLATE = ITEMS.registerSimpleItem("iron_plate");

    public static final DeferredBlock<MoonInfuserBlock> MOON_INFUSER = BLOCKS.registerBlock(
            "moon_infuser", MoonInfuserBlock::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(3.5F, 6.0F).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion()
                    .lightLevel(state -> state.getValue(MoonInfuserBlock.CHARGE)));
    public static final DeferredItem<BlockItem> MOON_INFUSER_ITEM = ITEMS.registerSimpleBlockItem(MOON_INFUSER);
    public static final DeferredItem<Item> MOON_STEEL = ITEMS.registerSimpleItem("moon_steel");

    public static final DeferredBlock<SluiceBlock> SLUICE = BLOCKS.registerBlock(
            "sluice", SluiceBlock::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(2, 5).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion());
    public static final DeferredItem<BlockItem> SLUICE_ITEM = ITEMS.registerSimpleBlockItem(SLUICE);

    private ContentRegistry() {}

    public static void register(IEventBus modBus) {
        DeferredRegister<MapCodec<? extends ChunkGenerator>> generators =
                DeferredRegister.create(Registries.CHUNK_GENERATOR, Veilmatics.MOD_ID);
        generators.register("industrial", () -> IndustrialGenerator.CODEC);
        generators.register(modBus);
        DeferredRegister<MapCodec<? extends BiomeSource>> sources =
                DeferredRegister.create(Registries.BIOME_SOURCE, Veilmatics.MOD_ID);
        sources.register("industrial", () -> IndustrialGenerator.Regions.CODEC);
        sources.register(modBus);

        TABS.register("main", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.veilmatics"))
                .icon(() -> MECHANICAL_PRESS_ITEM.get().getDefaultInstance())
                .displayItems((parameters, output) -> {
                    output.accept(WATER_WHEEL_ITEM.get());
                    output.accept(SHAFT_ITEM.get());
                    output.accept(MECHANICAL_PRESS_ITEM.get());
                    output.accept(IRON_PLATE.get());
                    output.accept(MOON_INFUSER_ITEM.get());
                    output.accept(MOON_STEEL.get());
                    output.accept(SLUICE_ITEM.get());
                    output.accept(BELT_ITEM.get());
                    output.accept(SPLITTER_ITEM.get());
                    output.accept(CHUTE_ITEM.get());
                })
                .build());

        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
        TABS.register(modBus);
    }
}
