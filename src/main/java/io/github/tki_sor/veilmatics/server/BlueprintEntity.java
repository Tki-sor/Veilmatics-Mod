package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.ModulePlot;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// A detached copy of one page, never a live link to the installer's shelf.
/// The bench gets a new token on every paper change, including removal.
public final class BlueprintEntity extends BlockEntity {
    public record Silhouette(int width, List<Integer> rows, int anchor) {
        public static final Silhouette BLANK = new Silhouette(0,List.of(),-1);

        private int[] pack() {
            int[] data = new int[rows.size()+2];
            data[0] = width;
            data[1] = anchor;
            for (int row=0; row<rows.size(); row++) data[2+row] = rows.get(row);
            return data;
        }

        private static Silhouette read(int[] data) {
            if (data.length < 3 || data.length > 2+ModuleSpan.SIDE || data[0] < 1 || data[0] > ModuleSpan.SIDE)
                return BLANK;
            var rows = new java.util.ArrayList<Integer>(data.length-2);
            int mask = -1 >>> (32-data[0]);
            for (int i=2; i<data.length; i++) rows.add(data[i] & mask);
            int pin = data[1];
            if (pin < 0 || pin >= ModulePlot.ADDRESSES || ModulePlot.eastOf(pin) >= data[0]
                    || ModulePlot.southOf(pin) >= rows.size()) pin = -1;
            return new Silhouette(data[0],List.copyOf(rows),pin);
        }
    }

    private @Nullable UUID owner;
    private @Nullable CompoundTag master;
    private ModuleArchive.@Nullable Page blueprint;
    private Silhouette thumbnail = Silhouette.BLANK;
    private long revision;

    public BlueprintEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.BLUEPRINT_ROLLER.get(),pos,state);
    }

    void install(ServerPlayer actor) {
        if (owner == null) {
            owner = actor.getUUID();
            setChanged();
        }
    }

    boolean editable(ServerPlayer actor) { return owner == null || owner.equals(actor.getUUID()); }
    boolean occupied() { return master != null; }
    long revision() { return revision; }
    ModuleArchive.@Nullable Page page() { return blueprint; }
    public Silhouette image() { return thumbnail; }

    boolean accessible(ServerPlayer actor) {
        var world = actor.level();
        return level == world && !isRemoved() && actor.isAlive() && !actor.isSpectator() && !actor.isSleeping()
                && actor.mayBuild() && actor.isWithinBlockInteractionRange(worldPosition,0)
                && world.hasChunkAt(worldPosition) && world.getBlockEntity(worldPosition) == this
                && world.mayInteract(actor,worldPosition) && PortReadout.allowedSight(actor,worldPosition);
    }

    private void restore(@Nullable CompoundTag print) {
        revision++;
        master = print;
        thumbnail = Silhouette.BLANK;
        blueprint = null;
        if (print == null) return;
        try {
            var page = ModuleArchive.readPrint(print);
            var card = page.card(0);
            thumbnail = new Silhouette(card.width(),card.rows(),card.layout().anchor());
            blueprint = page;
        } catch (RuntimeException obsolete) {
            // Keep the unrecognized sheet in the world. Only its owner may clear it.
        }
    }

    /// Revalidate today's registry before detaching from the author's shelf.
    boolean pin(ServerPlayer actor, ModuleArchive.Page page) {
        if (!editable(actor) || occupied()) return false;
        try {
            restore(ModuleArchive.print(page));
        } catch (RuntimeException invalid) {
            return false;
        }
        if (blueprint == null) { restore(null); return false; }
        install(actor);
        changed();
        return true;
    }

    boolean takeDown(ServerPlayer actor) {
        if (!editable(actor) || !occupied()) return false;
        restore(null);
        changed();
        return true;
    }

    private void changed() {
        setChanged();
        if (level instanceof ServerLevel server) {
            var state = getBlockState();
            server.sendBlockUpdated(worldPosition,state,state,Block.UPDATE_CLIENTS);
        }
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if (owner != null) out.store("owner",UUIDUtil.CODEC,owner);
        if (master != null) out.store("master",CompoundTag.CODEC,master);
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        var image = in.getIntArray("footprint");
        if (image.isPresent()) {
            thumbnail = Silhouette.read(image.get());
            return;
        }
        owner = in.read("owner",UUIDUtil.CODEC).orElse(null);
        restore(in.read("master",CompoundTag.CODEC).orElse(null));
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /// At most 34 integers, no title, author, block names, filters or inventory.
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putIntArray("footprint",thumbnail.pack());
        return tag;
    }
}
