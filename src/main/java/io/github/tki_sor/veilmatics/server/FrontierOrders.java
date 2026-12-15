package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid="veilmatics")
public final class FrontierOrders {
    private FrontierOrders() {}

    public static final List<Integer> GOALS = List.of(4,16,4,15,5,2,8,1,4,1,24,16,4,2,2,2);
    public static final List<Integer> INDUSTRY_GOALS = List.of(11,2,2,2,3);
    static final int MAX_TRIAL_INFUSERS = 64;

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

    private static void credit(ServerLevel level, Consumer<CompoundTag> result) {
        var server = level.getServer();
        if (!FrontierSession.active(server) || level != server.overworld()) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.level()==level && server.isSingleplayerOwner(player.nameAndId())) {
                result.accept(ledger(player));
                return;
            }
        }
    }

    private static void increment(CompoundTag data, String key) {
        data.putInt(key, data.getIntOr(key,0)+1);
    }

    private static void add(ServerLevel level, String key) {
        credit(level, data -> increment(data,key));
    }

    // Creative destruction bypasses vanilla mining statistics. Keep its tally separate.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void creativeBreak(BreakBlockEvent event) {
        if (event.isCanceled() || !(event.getPlayer() instanceof ServerPlayer player)
                || !player.preventsBlockDrops() || !FrontierSession.active(player.level().getServer())) return;
        var state=event.getState();
        if (state.is(BlockTags.LOGS)) add(player.level(),"cut");
        if (state.is(BlockTags.IRON_ORES)) add(player.level(),"digIron");
        if (state.is(BlockTags.COPPER_ORES)) add(player.level(),"digCopper");
        if (state.is(Blocks.AMETHYST_CLUSTER)) add(player.level(),"harvest");
    }

    public static void plate(ServerLevel level, boolean upgraded) {
        add(level,"plates");
        if (upgraded) add(level,"fast");
    }
    public static void upgrade(ServerLevel level) { add(level,"upgrade"); }
    public static void alloyPlate(ServerLevel level) { add(level,"alloyPlates"); }
    public static void installDrive(ServerLevel level) { add(level,"drives"); }
    public static void etchedCrystal(ServerLevel level) { add(level,"etchedCrystals"); }
    public static void assembledCells(ServerLevel level) {
        credit(level,data -> data.putInt("assembledCells",data.getIntOr("assembledCells",0)+2));
    }

    public static void chargeCell(ServerLevel level) { credit(level,FrontierOrders::chargeCell); }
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
