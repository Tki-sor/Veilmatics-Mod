package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/// An ordinary rail vehicle with a single physical water inventory. The
/// station does not own a fake tote, a tank copy, or a second cargo ledger.
public final class RailTankCart extends AbstractMinecart {
    public static final int CAPACITY = 16_000;
    private static final String WATER = "retained_water";
    private static final EntityDataAccessor<Integer> DISPLAY =
            SynchedEntityData.defineId(RailTankCart.class, EntityDataSerializers.INT);
    private int water;
    private final WaterJournal journal = new WaterJournal();

    public RailTankCart(EntityType<? extends RailTankCart> type, Level level) {
        super(type, level);
    }

    public static int retained(ItemStack stack) {
        return Math.clamp(stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY)
                .copyTag().getIntOr(WATER,0),0,CAPACITY);
    }
    public static Component reading(int volume) {
        return Component.translatable("status.veilmatics.rail_tank_cart.volume",volume,CAPACITY);
    }
    public int volume() { return level().isClientSide() ? entityData.get(DISPLAY) : water; }

    void restore(ItemStack stack) {
        install(retained(stack));
        var label=stack.get(DataComponents.CUSTOM_NAME);
        if(label!=null)setCustomName(label);
    }

    private void install(int volume) {
        water=Math.clamp(volume,0,CAPACITY);
        entityData.set(DISPLAY,water);
    }

    /// Return storage counts, not a new FluidStack object with an independent owner.
    boolean shift(int change,TransactionContext tx) {
        if(!isAlive()||level().isClientSide()||change==0||change < -water || change > CAPACITY-water)return false;
        journal.updateSnapshots(tx);
        water+=change;
        return true;
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DISPLAY,0);
    }
    @Override protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        if(water>0)out.putInt(WATER,water);
    }
    @Override protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        install(in.getIntOr(WATER,0));
    }
    @Override public InteractionResult interact(Player player,InteractionHand hand,Vec3 contact) {
        if(hand!=InteractionHand.MAIN_HAND)return InteractionResult.PASS;
        if(!level().isClientSide())player.sendOverlayMessage(reading(volume()));
        return InteractionResult.SUCCESS;
    }

    @Override protected Item getDropItem() { return ContentRegistry.RAIL_TANK_CART_ITEM.get(); }
    /// Creative pick always supplies an empty cart. Dismantling the real entity,
    /// if the world's drop rule allows, packs the one existing water inventory.
    @Override public ItemStack getPickResult() {return new ItemStack(getDropItem());}
    @Override public void destroy(ServerLevel level,Item item) {
        if(isRemoved())return;
        var drop=new ItemStack(getDropItem());
        if(water>0){
            var record=new CompoundTag();
            record.putInt(WATER,water);
            drop.set(DataComponents.CUSTOM_DATA,CustomData.of(record));
        }
        var label=getCustomName();
        if(label!=null)drop.set(DataComponents.CUSTOM_NAME,label);
        kill(level);
        if(level.getGameRules().get(GameRules.ENTITY_DROPS))spawnAtLocation(level,drop);
    }
    @Override public BlockState getDefaultDisplayBlockState() {
        return ContentRegistry.RAIL_TANK_HULL.get().defaultBlockState()
                .setValue(Hull.BAND,Math.ceilDiv(volume(),4_000));
    }

    private final class WaterJournal extends SnapshotJournal<Integer> {
        @Override protected Integer createSnapshot(){return water;}
        @Override protected void revertToSnapshot(Integer original){water=original;}
        @Override protected void onRootCommit(Integer original){
            if(original!=water)entityData.set(DISPLAY,water);
        }
    }

    /// Display-only shell. Only the vehicle above has fluid or a survival item.
    public static final class Hull extends Block {
        public static final IntegerProperty BAND=IntegerProperty.create("band",0,4);
        public Hull(Properties properties){
            super(properties);
            registerDefaultState(defaultBlockState().setValue(BAND,0));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> state){
            state.add(BAND);
        }
    }
}
