package io.github.tki_sor.veilmatics.bootstrap;

import com.mojang.serialization.MapCodec;
import io.github.tki_sor.veilmatics.server.AlloyFurnaceBlock;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.server.IndustrialGenerator;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.biome.BiomeSource;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.server.MoonInfuserBlock;
import io.github.tki_sor.veilmatics.server.MoonResonatorBlock;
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
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** 工业设备、材料与创造模式标签页。 */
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
    public static final DeferredBlock<TransportBlock.Lift> MECHANICAL_LIFT = BLOCKS.registerBlock(
            "mechanical_lift", TransportBlock.Lift::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(2, 5).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion());
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Veilmatics.MOD_ID);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TransportBlockEntity>> TRANSPORT =
            ENTITIES.register("transport", () -> new BlockEntityType<>(TransportBlockEntity::new,
                    BELT.get(), CHUTE.get(), SPLITTER.get(), MECHANICAL_LIFT.get()));

    public static final DeferredItem<BlockItem> SPLITTER_ITEM = ITEMS.registerSimpleBlockItem(SPLITTER);
    public static final DeferredItem<BlockItem> BELT_ITEM = ITEMS.registerItem(
            "belt", p -> new TransportBlock.BeltItem(BELT.get(), p.useBlockDescriptionPrefix()));
    public static final DeferredItem<BlockItem> CHUTE_ITEM = ITEMS.registerSimpleBlockItem(CHUTE);
    public static final DeferredItem<BlockItem> MECHANICAL_LIFT_ITEM = ITEMS.registerSimpleBlockItem(MECHANICAL_LIFT);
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

    public static final DeferredBlock<AlloyFurnaceBlock> ALLOY_FURNACE = BLOCKS.registerBlock(
            "alloy_furnace", AlloyFurnaceBlock::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(3.5F, 6.0F).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE)
                    .lightLevel(state -> state.getValue(AlloyFurnaceBlock.HEAT) * 3));
    public static final DeferredItem<BlockItem> ALLOY_FURNACE_ITEM = ITEMS.registerSimpleBlockItem(ALLOY_FURNACE);
    public static final DeferredItem<Item> STEEL_PLATE = ITEMS.registerSimpleItem("steel_plate");
    public static final DeferredItem<Item> MOON_DRIVE = ITEMS.registerSimpleItem("moon_drive");
    public static final DeferredItem<Item> MOON_CELL = ITEMS.registerSimpleItem("moon_cell");
    public static final DeferredItem<Item> CHARGED_MOON_CELL = ITEMS.registerSimpleItem("charged_moon_cell");

    public static final DeferredBlock<MoonResonatorBlock> MOON_RESONATOR = BLOCKS.registerBlock(
            "moon_resonator", MoonResonatorBlock::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(3.5F, 6.0F).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE));
    public static final DeferredItem<BlockItem> MOON_RESONATOR_ITEM = ITEMS.registerSimpleBlockItem(MOON_RESONATOR);

    public static final DeferredBlock<SluiceBlock> SLUICE = BLOCKS.registerBlock(
            "sluice", SluiceBlock::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(2, 5).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion());
    public static final DeferredItem<BlockItem> SLUICE_ITEM = ITEMS.registerSimpleBlockItem(SLUICE);

    public static final DeferredBlock<SteamGeneratorBlock> STEAM_GENERATOR = BLOCKS.registerBlock(
            "steam_generator", SteamGeneratorBlock::new, ContentRegistry::machine);
    public static final DeferredBlock<PowerCableBlock> POWER_CABLE = BLOCKS.registerBlock(
            "power_cable", PowerCableBlock::new, p -> p.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                    .strength(1.5F, 4.0F).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE).noOcclusion());
    public static final DeferredBlock<ElectricWorkshopBlock> ELECTROLYSIS_CELL = BLOCKS.registerBlock(
            "electrolysis_cell", ElectricWorkshopBlock::electrolysis, ContentRegistry::machine);
    public static final DeferredBlock<ElectricWorkshopBlock> ARCANE_ASSEMBLER = BLOCKS.registerBlock(
            "arcane_assembler", ElectricWorkshopBlock::assembly, ContentRegistry::machine);

    public static final DeferredItem<BlockItem> STEAM_GENERATOR_ITEM = ITEMS.registerSimpleBlockItem(STEAM_GENERATOR);
    public static final DeferredItem<BlockItem> POWER_CABLE_ITEM = ITEMS.registerSimpleBlockItem(POWER_CABLE);
    public static final DeferredItem<BlockItem> ELECTROLYSIS_CELL_ITEM = ITEMS.registerSimpleBlockItem(ELECTROLYSIS_CELL);
    public static final DeferredItem<Item> ETCHED_CRYSTAL = ITEMS.registerSimpleItem("etched_crystal");
    public static final DeferredItem<BlockItem> ARCANE_ASSEMBLER_ITEM = ITEMS.registerSimpleBlockItem(ARCANE_ASSEMBLER);

    private static Properties machine(Properties properties) {
        return properties.mapColor(MapColor.METAL).sound(BlockSoundSets.METAL)
                .strength(3.5F, 6.0F).requiresCorrectToolForDrops().pushReaction(PushReaction.IMMOVEABLE);
    }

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
                    output.accept(ALLOY_FURNACE_ITEM.get());
                    output.accept(STEEL_PLATE.get());
                    output.accept(MOON_CELL.get());
                    output.accept(CHARGED_MOON_CELL.get());
                    output.accept(MOON_RESONATOR_ITEM.get());
                    output.accept(SLUICE_ITEM.get());
                    output.accept(BELT_ITEM.get());
                    output.accept(MOON_DRIVE.get());
                    output.accept(SPLITTER_ITEM.get());
                    output.accept(CHUTE_ITEM.get());
                    output.accept(MECHANICAL_LIFT_ITEM.get());
                    output.accept(STEAM_GENERATOR_ITEM.get());
                    output.accept(POWER_CABLE_ITEM.get());
                    output.accept(ELECTROLYSIS_CELL_ITEM.get());
                    output.accept(ETCHED_CRYSTAL.get());
                    output.accept(ARCANE_ASSEMBLER_ITEM.get());
                })
                .build());

        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
        TABS.register(modBus);
    }
}
