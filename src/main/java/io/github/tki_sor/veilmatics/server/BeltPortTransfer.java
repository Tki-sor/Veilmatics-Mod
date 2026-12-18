package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/// A real one-piece belt contact scoped to an exposed, adjacent machine socket.
/// Contact points from the external belt toward that socket. This internal
/// bridge is not an item capability for arbitrary hoppers or remote callers.
final class BeltPortTransfer {
    private BeltPortTransfer() {}

    static @Nullable ResourceHandler<ItemResource> at(ServerLevel level, BlockPos externalBelt,
                                                       Direction contact, boolean inserting) {
        if (!contact.getAxis().isHorizontal() || !TransportBlockEntity.available(level,externalBelt)
                || !(TransportBlockEntity.present(level,externalBelt) instanceof TransportBlockEntity belt)
                || !belt.transactionalBelt(level)) return null;
        return new Seat(level,belt,externalBelt.relative(contact),contact.getOpposite(),inserting);
    }

    private record Seat(ServerLevel level, TransportBlockEntity belt, BlockPos socket,
                        Direction intoBelt, boolean inserting) implements ResourceHandler<ItemResource> {
        @Override public int size() { return 1; }
        @Override public ItemResource getResource(int slot) {
            return slot==0 && !inserting ? belt.portParcel(level,socket) : ItemResource.EMPTY;
        }
        @Override public long getAmountAsLong(int slot) { return getResource(slot).isEmpty()?0:1; }
        @Override public long getCapacityAsLong(int slot,ItemResource resource) {
            return slot==0 && !resource.isEmpty() && belt.transactionalBelt(level)?1:0;
        }
        @Override public boolean isValid(int slot,ItemResource resource) {
            return inserting && getCapacityAsLong(slot,resource)==1;
        }
        @Override public int insert(int slot,ItemResource resource,int amount,TransactionContext tx) {
            return slot==0 && amount>0 && isValid(slot,resource)
                    && belt.portInsert(level,socket,intoBelt,resource,tx)?1:0;
        }
        @Override public int extract(int slot,ItemResource resource,int amount,TransactionContext tx) {
            return slot==0 && amount>0 && !inserting && !resource.isEmpty()
                    && belt.portExtract(level,socket,resource,tx)?1:0;
        }
    }
}
