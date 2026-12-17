package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jspecify.annotations.Nullable;

@EventBusSubscriber(modid="veilmatics")
public final class FrontierOrders {
    private FrontierOrders() {}

    public static final List<Integer> GOALS = List.of(4,16,4,15,5,2,8,1,4,1,24,16,4,2,2,2);
    public static final List<Integer> INDUSTRY_GOALS = List.of(11,2,2,2,3);
    static final int MAX_TRIAL_INFUSERS = 64;
    private static final String MINE_DELIVERY = "mineDelivered";
    private static final String CHIP_DELIVERY = "arcaneChipDelivered";
    private static final String SENSOR_UPGRADE = "sensorUpgraded";
    private static final String SHARD_DELIVERY = "shardsDelivered";
    private static final String WATER_DELIVERY = "waterDelivered";
    private static final String INGOT_RECOVERED = "ingotRecovered";
    private static final String ORE_REDUCED = "oreReduced";
    private static final String FLUX_DELIVERY = "fluxDelivered";
    private static final String SORTED_DELIVERY = "sortedDelivered";
    private static final String QUENCHED_STEEL = "steelQuenched";

    public record FieldProjects(boolean mineDelivered, boolean chipDelivered, boolean sensorUpgraded,
                                boolean shardsDelivered, boolean waterDelivered, boolean ingotRecovered,
                                boolean oreReduced, boolean fluxDelivered, boolean sortedDelivered, boolean steelQuenched) {
        public FieldProjects(boolean mineDelivered, boolean chipDelivered, boolean sensorUpgraded,
                             boolean shardsDelivered, boolean waterDelivered, boolean ingotRecovered, boolean oreReduced) {
            this(mineDelivered, chipDelivered, sensorUpgraded, shardsDelivered, waterDelivered, ingotRecovered,
                    oreReduced, false, false, false);
        }

        public FieldProjects(boolean mineDelivered, boolean chipDelivered, boolean sensorUpgraded,
                             boolean shardsDelivered, boolean waterDelivered, boolean ingotRecovered) {
            this(mineDelivered, chipDelivered, sensorUpgraded, shardsDelivered, waterDelivered, ingotRecovered, false);
        }

        public FieldProjects(boolean mineDelivered, boolean chipDelivered, boolean sensorUpgraded,
                             boolean shardsDelivered, boolean waterDelivered) {
            this(mineDelivered, chipDelivered, sensorUpgraded, shardsDelivered, waterDelivered, false);
        }
    }

    public record Progress(BlockPos camp, BlockPos iron, BlockPos copper, BlockPos crystal,
                           List<Integer> amounts, List<Integer> industry) {
        public int current() { return firstPending(GOALS, amounts); }
        public int industrialStep() { return firstPending(INDUSTRY_GOALS, industry); }

        private static int firstPending(List<Integer> goals, List<Integer> counts) {
            for (int i=0; i<goals.size(); i++) if (counts.get(i)<goals.get(i)) return i;
            return goals.size();
        }
    }

    private static CompoundTag ledger(ServerPlayer player) {
        var root = player.getPersistentData();
        var kept = root.getCompoundOrEmpty(Player.PERSISTED_NBT_TAG);
        if (!root.contains(Player.PERSISTED_NBT_TAG)) root.put(Player.PERSISTED_NBT_TAG, kept);
        var orders = kept.getCompoundOrEmpty("veilmatics.frontier");
        if (!kept.contains("veilmatics.frontier")) kept.put("veilmatics.frontier", orders);
        return orders;
    }

    static void sites(ServerPlayer player, BlockPos camp, BlockPos iron, BlockPos copper, BlockPos crystal) {
        var data = ledger(player);
        data.putLong("camp",camp.asLong());
        data.putBoolean("refreshLight",true);
        data.putLong("iron",iron.asLong());
        data.putLong("copper",copper.asLong());
        data.putLong("crystal",crystal.asLong());
    }

    // Login can send the first chunk before skylight catches up with the new floor.
    // Resend only the small camp footprint once after the initial light pass.
    @SubscribeEvent
    public static void refresh(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount!=40) return;
        var level=player.level();
        if (!FrontierSession.active(level.getServer()) || level!=level.getServer().overworld()) return;
        var data=ledger(player);
        if (!data.getBooleanOr("refreshLight",false)) return;
        data.remove("refreshLight");
        var center=BlockPos.of(data.getLongOr("camp",0));
        for (int x=(center.getX()-5)>>4;x<=((center.getX()+5)>>4);x++) {
            for (int z=(center.getZ()-5)>>4;z<=((center.getZ()+5)>>4);z++) {
                if (level.getChunkSource().hasChunk(x,z)) player.connection.send(
                        new ClientboundLightUpdatePacket(new ChunkPos(x,z),level.getLightEngine(),null,null));
            }
        }
    }

    /// 主世界仍在运行的机器按实际交割记账，房主换维度不重置试产。
    private static @Nullable ServerPlayer campaignOwner(ServerLevel level) {
        var server = level.getServer();
        if (!FrontierSession.active(server) || level != server.overworld()) return null;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!player.hasDisconnected() && server.isSingleplayerOwner(player.nameAndId())) return player;
        }
        return null;
    }

    private static void credit(ServerLevel level, Consumer<CompoundTag> result) {
        var owner=campaignOwner(level);
        if (owner!=null) result.accept(ledger(owner));
    }

    private static void increment(CompoundTag data, String key) {
        data.putInt(key, data.getIntOr(key,0)+1);
    }

    private static void recordAction(ServerLevel level, String key) {
        var owner=campaignOwner(level);
        if (owner!=null && owner.level()==level) increment(ledger(owner),key);
    }

    /// 创造模式不累计原版挖掘统计，只补记房主本人采集的方块。
    private static void recordHarvest(ServerPlayer player, String key) {
        if (campaignOwner(player.level()) == player) increment(ledger(player),key);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void creativeBreak(BreakBlockEvent event) {
        if (event.isCanceled() || !(event.getPlayer() instanceof ServerPlayer player)
                || !player.preventsBlockDrops() || !FrontierSession.active(player.level().getServer())) return;
        var state=event.getState();
        if (state.is(BlockTags.LOGS)) recordHarvest(player,"cut");
        if (state.is(BlockTags.IRON_ORES)) recordHarvest(player,"digIron");
        if (state.is(BlockTags.COPPER_ORES)) recordHarvest(player,"digCopper");
        if (state.is(Blocks.AMETHYST_CLUSTER)) recordHarvest(player,"harvest");
    }

    static long plantHistory(ServerPlayer player) {
        if (campaignOwner(player.level().getServer().overworld()) != player) return 0;
        var data = ledger(player);
        long past = 0;
        if (data.getIntOr("plates", 0) > 0) past = PlantMilestone.PRESSED.include(past);
        if (data.getIntOr("alloyPlates", 0) > 0) past = PlantMilestone.STEEL.include(past);
        if (data.getIntOr("etchedCrystals", 0) > 0) past = PlantMilestone.ETCHED.include(past);
        if (data.getBooleanOr(WATER_DELIVERY, false)) past = PlantMilestone.WATER.include(past);
        if (data.getBooleanOr(INGOT_RECOVERED, false)) past = PlantMilestone.INGOT.include(past);
        if (data.getBooleanOr(MINE_DELIVERY, false) || data.getBooleanOr(SORTED_DELIVERY, false))
            past = PlantMilestone.MINE.include(past);
        return past;
    }

    public static void plate(ServerLevel level, boolean upgraded) {
        PlantMilestone.PRESSED.earn(level);
        credit(level,data -> {
            increment(data,"plates");
            if (upgraded) increment(data,"fast");
        });
    }
    public static void upgrade(ServerLevel level) { recordAction(level,"upgrade"); }
    public static void alloyPlate(ServerLevel level) {
        PlantMilestone.STEEL.earn(level);
        credit(level,data -> increment(data,"alloyPlates"));
    }
    public static void installDrive(ServerLevel level) { recordAction(level,"drives"); }
    public static void etchedCrystal(ServerLevel level) {
        PlantMilestone.ETCHED.earn(level);
        credit(level,data -> increment(data,"etchedCrystals"));
    }
    public static void assembledCells(ServerLevel level) {
        credit(level,data -> data.putInt("assembledCells",data.getIntOr("assembledCells",0)+2));
    }

    /// 设备在交割后记一次，旧存档可由下一批出料补记。
    private static void markProject(@Nullable ServerPlayer owner, String key) {
        if (owner==null) return;
        var data=ledger(owner);
        if (!data.getBooleanOr(key,false)) data.putBoolean(key,true);
    }

    public static void mineDelivered(ServerLevel level) {
        PlantMilestone.MINE.earn(level);
        markProject(campaignOwner(level),MINE_DELIVERY);
    }
    public static void arcaneChipDelivered(ServerLevel level) { markProject(campaignOwner(level),CHIP_DELIVERY); }
    static void shardsDelivered(ServerLevel level) { markProject(campaignOwner(level),SHARD_DELIVERY); }
    static void waterDelivered(ServerLevel level) {
        PlantMilestone.WATER.earn(level);
        markProject(campaignOwner(level),WATER_DELIVERY);
    }
    static void ingotRecovered(ServerLevel level) {
        PlantMilestone.INGOT.earn(level);
        markProject(campaignOwner(level),INGOT_RECOVERED);
    }
    static void oreReduced(ServerLevel level) { markProject(campaignOwner(level),ORE_REDUCED); }
    static void sortedDelivered(ServerLevel level) {
        PlantMilestone.MINE.earn(level);
        markProject(campaignOwner(level),SORTED_DELIVERY);
    }

    /// 只在首批交割前复制预留槽，避免容器回调连同用作凭据的物品堆一起改掉。
    record FactoryReceipt(ServerPlayer owner, String key, List<SlotChange> expected) {
        void confirm(ServerLevel level) {
            if (campaignOwner(level)!=owner) return;
            for (var change : expected) {
                if (!ItemStack.matches(change.box().getItem(change.slot()),change.replacement())) return;
            }
            markProject(owner,key);
        }
    }

    private static @Nullable FactoryReceipt receipt(ServerLevel level, String key, List<SlotChange> slots) {
        var owner=campaignOwner(level);
        if (owner==null || ledger(owner).getBooleanOr(key,false)) return null;
        var expected=slots.stream().map(s -> new SlotChange(s.box(),s.slot(),s.replacement().copy())).toList();
        return new FactoryReceipt(owner,key,expected);
    }

    static @Nullable FactoryReceipt fluxReceipt(ServerLevel level, List<SlotChange> slots) {
        return receipt(level,FLUX_DELIVERY,slots);
    }

    static @Nullable FactoryReceipt quenchReceipt(ServerLevel level, @Nullable SlotChange water, SlotChange plate) {
        return receipt(level,QUENCHED_STEEL,water == null ? List.of(plate) : List.of(water,plate));
    }

    public static void sensorUpgraded(ServerLevel level, Player installer) {
        var owner=campaignOwner(level);
        if (owner==installer) markProject(owner,SENSOR_UPGRADE);
    }

    public static FieldProjects projects(ServerPlayer player) {
        var data=ledger(player);
        return new FieldProjects(data.getBooleanOr(MINE_DELIVERY,false),data.getBooleanOr(CHIP_DELIVERY,false),
                data.getBooleanOr(SENSOR_UPGRADE,false),data.getBooleanOr(SHARD_DELIVERY,false),
                data.getBooleanOr(WATER_DELIVERY,false),data.getBooleanOr(INGOT_RECOVERED,false),
                data.getBooleanOr(ORE_REDUCED,false),data.getBooleanOr(FLUX_DELIVERY,false),
                data.getBooleanOr(SORTED_DELIVERY,false),data.getBooleanOr(QUENCHED_STEEL,false));
    }

    public static void chargeCell(ServerLevel level) { credit(level,FrontierOrders::chargeCell); }

    /// 灌注机交出满匣会用尽本机余量；谐振器充匣不影响试产。
    static void infuserChargedCell(ServerLevel level, BlockPos pos) {
        credit(level,data -> {
            retireInfuserTrial(data,pos);
            chargeCell(data);
        });
    }

    public static void dischargeCell(ServerLevel level, BlockPos pos) {
        credit(level,data -> dischargeCell(data,pos));
    }
    public static void steel(ServerLevel level, BlockPos pos) {
        credit(level,data -> steel(data,pos));
    }

    /// Both cell recipes produce the same stackable item. Prove the workshop sequence, not item identity.
    static void chargeCell(CompoundTag data) {
        increment(data,"chargedCells");
        if (data.getIntOr("assembledCells",0)>0 && data.getIntOr("cellTrial",0)==0) {
            data.putInt("cellTrial",1);
        }
    }

    static void dischargeCell(CompoundTag data, BlockPos pos) {
        increment(data,"dischargedCells");
        int step=data.getIntOr("cellTrial",0);
        if (step==1 || step==2) {
            var machines=trialInfusers(data);
            var id=LongTag.valueOf(pos.asLong());
            machines.remove(id);
            machines.add(id);
            if (machines.size()>MAX_TRIAL_INFUSERS) machines.removeFirst();
            data.putInt("cellTrial",2);
        }
    }

    static void infuserRemoved(ServerLevel level, BlockPos pos) {
        credit(level,data -> retireInfuserTrial(data,pos));
    }

    /// 退回本机的换匣步骤，不影响仍可出钢的并联工位。
    private static void retireInfuserTrial(CompoundTag data, BlockPos pos) {
        if (data.getIntOr("cellTrial",0)!=2) return;
        var machine=LongTag.valueOf(pos.asLong());
        var pending=data.get("trialInfuser");
        if (pending instanceof ListTag machines) {
            if (!machines.remove(machine) || !machines.isEmpty()) return;
        } else if (!machine.equals(pending)) return;
        data.remove("trialInfuser");
        data.putInt("cellTrial",1);
    }

    /// Several infusers may exchange cells before the first one delivers.
    private static ListTag trialInfusers(CompoundTag data) {
        var saved=data.get("trialInfuser");
        if (saved instanceof ListTag machines) return machines;
        var machines=new ListTag();
        if (saved instanceof LongTag single) machines.add(single);
        data.put("trialInfuser",machines);
        return machines;
    }

    static void steel(CompoundTag data, BlockPos pos) {
        increment(data,"steel");
        if (data.getIntOr("cellTrial",0)==2 && trialInfusers(data).contains(LongTag.valueOf(pos.asLong()))) {
            data.putInt("cellTrial",3);
            data.remove("trialInfuser");
        }
    }

    private static int madeOrPlaced(ServerPlayer player, Item item) {
        var stats=player.getStats();
        return stats.getValue(Stats.ITEM_CRAFTED,item)>0 || stats.getValue(Stats.ITEM_USED,item)>0 ? 1 : 0;
    }

    /// Server thread only. Vanilla statistics retain credit after consuming materials.
    public static Progress progress(ServerPlayer player) {
        var data = ledger(player);
        var stats = player.getStats();
        int logs = data.getIntOr("cut",0);
        for (var block : BuiltInRegistries.BLOCK.getTagOrEmpty(BlockTags.LOGS))
            logs += stats.getValue(Stats.BLOCK_MINED, block.value());
        int steel = data.getIntOr("steel",0);
        int plates = data.getIntOr("alloyPlates",0);
        int power = madeOrPlaced(player,ContentRegistry.STEAM_GENERATOR_ITEM.get())
                + madeOrPlaced(player,ContentRegistry.POWER_CABLE_ITEM.get());
        return new Progress(BlockPos.of(data.getLongOr("camp",0)),BlockPos.of(data.getLongOr("iron",0)),
                BlockPos.of(data.getLongOr("copper",0)),BlockPos.of(data.getLongOr("crystal",0)),List.of(
                logs, data.getIntOr("digIron",0)+stats.getValue(Stats.BLOCK_MINED,Blocks.IRON_ORE)+stats.getValue(Stats.BLOCK_MINED,Blocks.DEEPSLATE_IRON_ORE),
                data.getIntOr("digCopper",0)+stats.getValue(Stats.BLOCK_MINED,Blocks.COPPER_ORE)+stats.getValue(Stats.BLOCK_MINED,Blocks.DEEPSLATE_COPPER_ORE),
                stats.getValue(Stats.ITEM_CRAFTED,Items.IRON_INGOT),stats.getValue(Stats.ITEM_CRAFTED,Items.COPPER_INGOT),
                stats.getValue(Stats.ITEM_USED,ContentRegistry.BELT_ITEM.get()), data.getIntOr("plates",0),
                data.getIntOr("harvest",0)+stats.getValue(Stats.BLOCK_MINED,Blocks.AMETHYST_CLUSTER),steel,data.getIntOr("upgrade",0),
                data.getIntOr("fast",0),steel,plates,data.getIntOr("drives",0),
                data.getIntOr("chargedCells",0),data.getIntOr("dischargedCells",0)),
                List.of(plates,power,data.getIntOr("etchedCrystals",0),data.getIntOr("assembledCells",0),
                        data.getIntOr("cellTrial",0)));
    }
}
