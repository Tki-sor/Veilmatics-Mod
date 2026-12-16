package io.github.tki_sor.veilmatics.simulation;

/// A permit to withdraw a batch from a real store, never goods in escrow.
/// Every withdrawal rechecks the remaining stock, including in mid-batch.
public record DispatchWindow(int reserve, int batch, int pending) {
    public static final DispatchWindow EMPTY = new DispatchWindow(0, 1, 0);

    public DispatchWindow {
        reserve = Math.clamp(reserve, 0, 99);
        batch = switch (batch) {
            case 4, 8, 16, 32, 64 -> batch;
            default -> 1;
        };
        pending = Math.clamp(pending, 0, batch - 1);
    }

    public DispatchWindow nextBatch() {
        return new DispatchWindow(reserve, batch == 1 ? 4 : batch == 64 ? 1 : batch * 2, 0);
    }

    public DispatchWindow retarget(int target) {
        return new DispatchWindow(target, batch, 0);
    }

    public int required() {
        return pending == 0 ? batch : pending;
    }

    public boolean canRelease(int stock) {
        return stock - reserve >= required() && stock > 0;
    }

    public DispatchWindow released() {
        return new DispatchWindow(reserve, batch, required() - 1);
    }

    /// The brass index in the middle marks the boundary between kept and releasable stock.
    public int graduations(int stock) {
        if (stock < reserve) return Math.max(0, stock) * 4 / reserve;
        return 4 + Math.min(required(), stock - reserve) * 4 / required();
    }
}
