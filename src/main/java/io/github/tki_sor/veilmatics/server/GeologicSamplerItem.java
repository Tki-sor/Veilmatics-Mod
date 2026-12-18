package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AmethystBlock;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/// 普通取样读取命中的方块，潜行布点读取该格的原生品位。
public final class GeologicSamplerItem extends Item {
    private static final String MESSAGE = "message.veilmatics.geologic_sampler.";

    public GeologicSamplerItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    /// 实测历史只包含已记录的地格，不向界面提供矿藏种子。
    public record Sample(int x, int z, DeepLodes.Material material, int grade, boolean spent) {}

    public static Component bearing(int dx, int dz) { return SurveyNotes.bearing(dx, dz); }

    public interface Trail {
        Sample selected();
        List<Sample> chart(Level level);
        Component expected();
        boolean matches(ItemStack sampler);
        @Nullable Component guide(Level level, BlockPos observer);
    }

    public static @Nullable Trail preview(ItemStack sampler, Level level, BlockPos observer) {
        return SurveyNotes.preview(sampler, level, observer);
    }

    public static @Nullable Trail reported(ItemStack sampler, Level level, Component receipt) {
        return SurveyNotes.reported(sampler, level, receipt);
    }

    /// 在红石矿等方块响应右键前取样，其他交互照常处理。
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        return useOn(context);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;
        Level level = context.getLevel();
        var pos = context.getClickedPos();
        if (!level.isInWorldBounds(pos)) return InteractionResult.FAIL;
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null) return InteractionResult.FAIL;
        boolean secondary = context.isSecondaryUseActive();
        if (secondary && context.getHand() == InteractionHand.MAIN_HAND && player.getOffhandItem().isEmpty()
                && context.getClickedFace() == Direction.UP && !context.isInside()
                && state.is(ContentRegistry.SHAFT.get()) && !WorkshopReach.active(player))
            return PoweredMineBlock.sampleRearColumn(context, player, state);
        String kind = secondary && state.getBlock() instanceof PoweredMineBlock ? "mine" : sampleKind(state);
        if (kind == null) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) {
            if (secondary) {
                if (player.level() != server || player.isSpectator() || !player.isWithinBlockInteractionRange(pos, 0.0)
                        || !server.getWorldBorder().isWithinBounds(pos) || !server.mayInteract(player, pos))
                    return InteractionResult.FAIL;
                if (kind.equals("mine") && state.getValue(PoweredMineBlock.REAR_BORE)) {
                    var rear = PoweredMineBlock.activeBore(pos, state);
                    if (!PowerCableBlock.activePosition(server, rear) || !player.isWithinBlockInteractionRange(rear, 0.0)
                            || !server.mayInteract(player, rear)) return InteractionResult.FAIL;
                }
                ItemStack held = player.getItemInHand(context.getHand());
                if (!held.is(this) || held != context.getItemInHand() || PowerCableBlock.loaded(server, pos) != state)
                    return InteractionResult.FAIL;
                player.sendOverlayMessage(survey(server, context, kind, player, state));
            } else {
                player.sendOverlayMessage(Component.translatable(MESSAGE + "sample",
                        Component.translatable(MESSAGE + kind), state.getBlock().getName(),
                        DeepLodes.cell(pos.getX()), DeepLodes.cell(pos.getZ()), pos.getY()));
            }
        }
        return InteractionResult.SUCCESS;
    }

    private static Component survey(ServerLevel level, UseOnContext context, String kind, Player player,
                                    BlockState state) {
        if (level.dimension() != Level.OVERWORLD) return Component.translatable(MESSAGE + "unsupported");
        if(kind.equals("soil")){
            var f=SeepAquifer.field(level,context.getClickedPos());if(f.capacity()==0)return Component.translatable(WellGalleryBlock.K+"dry");int left=SeepAquifer.stock(level,f);
            if(left<=0)return Component.translatable(WellGalleryBlock.K+"spent",f.top()-3,f.capacity());
            int high=f.top();while(high>f.top()-3&&left<=f.reserve(high))high--;
            return Component.translatable(WellGalleryBlock.K+"survey",f.top()-3,high,left,f.capacity());
        }
        boolean mine = kind.equals("mine");
        if (!mine && !kind.equals("ore") && !kind.equals("rock")) return Component.translatable(MESSAGE + "matrix");

        BlockPos head = context.getClickedPos();
        BlockPos pos = mine ? PoweredMineBlock.activeBore(head, state) : head;
        if (mine && state.getValue(PoweredMineBlock.REAR_BORE)) {
            var fault = PoweredMineBlock.rearSurveyFault(level, head, state, pos, player);
            if (fault != null) return fault;
        }
        if(!mine && context.getHand()==InteractionHand.MAIN_HAND &&
                (player.getOffhandItem().is(ContentRegistry.GEOTHERMAL_CASING_ITEM.get()) || player.getOffhandItem().is(ContentRegistry.BORE_EXCHANGER_ITEM.get()))){
            var field=FormationHeat.at(level.getSeed(),pos);int lower=Math.floorDiv(field.top(),8)*8;
            return GeothermalWell.word("survey",lower,lower+7,field.flux()*20);
        }
        var observation = DeepLodeReserves.observe(level, pos);
        if (observation == null) return Component.translatable(MESSAGE + "site.unavailable");
        var lode = observation.lode();
        boolean spent = lode.present() && observation.remaining() == 0;
        if (mine && !spent) {
            if (!lode.present()) return Component.translatable("status.veilmatics.powered_mine.barren");
            /// 后井已在现场核过双柱。消耗只证明这一格开发过，不归到某台机器。
            if (state.getValue(PoweredMineBlock.REAR_BORE) && observation.remaining() < lode.initialUnits()
                    && context.getHand() == InteractionHand.MAIN_HAND
                    && !player.getOffhandItem().is(ContentRegistry.SHAFT_ITEM.get())) {
                var recovered = SurveyNotes.recoverRear(context.getItemInHand(), level, lode);
                if (recovered != null) return withReserve(recovered, observation);
            }
            return withReserve(Component.translatable(MESSAGE + "not_spent"), observation);
        }
        boolean site = !spent && lode.present() && context.getClickedFace() == Direction.UP;
        var offhand = player.getOffhandItem();
        boolean stake = site && context.getHand() == InteractionHand.MAIN_HAND
                && offhand.is(ContentRegistry.SHAFT_ITEM.get()) && offhand.getComponentsPatch().isEmpty();
        var reading = SurveyNotes.remember(context.getItemInHand(), level, lode, spent, player.blockPosition(), pos, stake);
        reading = withReserve(reading, observation);
        if(!mine && lode.present() && !spent)reading=reading.copy().append(" · ").append(GangueScreen.survey(level,lode));
        if (!site || stake) return reading;
        return reading.copy().append(" · ").append(PoweredMineBlock.surfaceHint(level, pos, context));
    }

    /// 现场余量不写入历史页，旧点只记录当时的地质与已尽标记。
    private static Component withReserve(Component reading, DeepLodeReserves.Observation observation) {
        var band = PoweredMineBlock.reserveBand(observation);
        if (band == null) return reading;
        return reading.copy().append(" · ").append(Component.translatable(MESSAGE + "reserve", band));
    }

    static boolean rock(BlockState state) {
        return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER)
                || state.is(Blocks.CALCITE) || state.is(Blocks.SMOOTH_BASALT) || state.is(Blocks.BEDROCK)
                || state.is(Blocks.DRIPSTONE_BLOCK) || state.is(Blocks.SANDSTONE)
                || state.is(Blocks.RED_SANDSTONE)
                || state.getBlock().asItem().builtInRegistryHolder().is(ItemTags.STONE_CRAFTING_MATERIALS);
    }

    private static @Nullable String sampleKind(BlockState state) {
        if (state.is(BlockTags.ORES)) return "ore";
        if (state.getBlock() instanceof AmethystBlock
                || state.getBlock() instanceof AmethystClusterBlock) return "crystal";
        if (rock(state)) return "rock";
        if (state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(Blocks.GRASS_BLOCK)
                || state.is(Blocks.PODZOL) || state.is(Blocks.MYCELIUM) || state.is(Blocks.GRAVEL)
                || state.is(Blocks.CLAY) || state.is(Blocks.MUD)) return "soil";
        return null;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level instanceof ServerLevel server && !player.isSpectator()) {
            player.sendOverlayMessage(airHint(server, player, hand));
        }
        return InteractionResult.SUCCESS;
    }

    private Component airHint(ServerLevel level, Player player, InteractionHand hand) {
        ItemStack sampler = player.getItemInHand(hand);
        var observer = player.blockPosition();
        if (player.isSecondaryUseActive()){
            var section=hand==InteractionHand.MAIN_HAND?SeismicSection.read(player.getOffhandItem()):null;
            if(section!=null&&!section.thermal().isEmpty())return ThermalSection.navigate(section,level,observer);
            return SurveyNotes.next(sampler, level, observer);
        }
        var help = Component.translatable("tooltip.veilmatics.geologic_sampler");
        if (hand != InteractionHand.MAIN_HAND || !sampler.is(this) || player.level() != level) return help;
        ItemStack ore = player.getOffhandItem();
        var sector=SeismicSection.read(ore);
        if(sector!=null)return sector.lead(level,observer);
        if (!ore.getComponentsPatch().isEmpty() || !(ore.is(Items.RAW_IRON) || ore.is(Items.RAW_COPPER))) return help;

        /// 方块不响应时也可能进入 use。俯视光标与玩家视线不一致，不能据此判定对空。
        int radius = (int) Math.ceil(player.blockInteractionRange()) + 1;
        if (WorkshopReach.active(player) || !level.isAreaLoaded(observer, radius)) return help;
        if (getPlayerPOVHitResult(level, player, ClipContext.Fluid.NONE).getType() != HitResult.Type.MISS) return help;
        var material = ore.is(Items.RAW_IRON) ? DeepLodes.Material.IRON : DeepLodes.Material.COPPER;
        return SurveyNotes.locate(sampler, level, observer, material);
    }
}
