package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.CamScore;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// Slotless, owner-bound control panel. The drawing stays client-side until the operator
/// applies both banks together. Identical edits have no effect on the phase of a live drum.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class CamDrumMenu extends AbstractContainerMenu {
    public static final MenuType<CamDrumMenu> TYPE =
            IMenuTypeExtension.create((id, inventory, buffer) -> new CamDrumMenu(id, null, null, null));
    static final int SERIAL_MASK = 1023;
    private static final int PUT = 1 << 30, STEP = 1, PARK = 2;
    private static final int PEGS = 0, BUILD = 1, METER = 2, STRIP = 3, EDGE = 4, SERIAL = 5;
    private static final Direction[] SIDES = Direction.values();
    private final SimpleContainerData data = new SimpleContainerData(6);
    private final @Nullable ServerPlayer owner;
    private final @Nullable CamDrumEntity unit;
    private final BlockPos site;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(Registries.MENU, Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "cam_drum"), () -> TYPE);
    }

    static boolean open(ServerPlayer player, CamDrumEntity unit) {
        return open(player, unit, null);
    }

    static boolean open(ServerPlayer player, CamDrumEntity unit, @Nullable CamScore strip) {
        return player.openMenu(new SimpleMenuProvider((id, inv, who) -> new CamDrumMenu(id, player, unit, strip),
                unit.getBlockState().getBlock().getName())).isPresent();
    }

    private CamDrumMenu(int id, @Nullable ServerPlayer owner, @Nullable CamDrumEntity unit,
                        @Nullable CamScore strip) {
        super(TYPE, id);
        this.owner = owner;
        this.unit = unit;
        site = unit == null ? BlockPos.ZERO : unit.getBlockPos().immutable();
        if (strip != null) {
            data.set(STRIP, strip.word() & 0xffff);
            data.set(EDGE, (strip.word() >>> 16) + 1);
        }
        collect();
        addDataSlots(data);
    }

    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }

    @Override public boolean stillValid(Player viewer) {
        if (owner == null) return true;
        if (viewer != owner || unit == null || !viewer.isAlive() || unit.getLevel() != owner.level()
                || unit.isRemoved() || !viewer.isWithinBlockInteractionRange(site, 0)) return false;
        return TransportBlockEntity.present(owner.level(), site) == unit;
    }

    @Override public void broadcastChanges() {
        collect();
        super.broadcastChanges();
    }

    private void collect() {
        if (owner == null || unit == null || !stillValid(owner)) return;
        var board = unit.getBlockState();
        int shape = (unit.score().word() >>> 16) | (board.getValue(CamDrumBlock.FACING).ordinal() << 4);
        if (MachinePorts.permitted(owner, owner.level(), site)) shape |= 128;
        data.set(PEGS, unit.score().word() & 0xffff);
        data.set(BUILD, shape);
        data.set(METER, (unit.step() + 1) | (unit.clock() ? 16 : 0) | (unit.reset() ? 32 : 0)
                | (board.getValue(CamDrumBlock.JADE) ? 64 : 0)
                | (board.getValue(CamDrumBlock.BRASS) ? 128 : 0) | (unit.linked() ? 256 : 0));
        data.set(SERIAL, unit.serial() + 1);
    }

    public CamScore score() { return new CamScore((data.get(PEGS) & 0xffff) | ((data.get(BUILD) & 15) << 16)); }
    /// Only present when this menu opened with a physical strip. Never installed
    /// automatically, and never sent back as a mutation on closing the menu.
    public @Nullable CamScore strip() {
        return data.get(EDGE) == 0 ? null
                : new CamScore((data.get(STRIP) & 0xffff) | ((data.get(EDGE) - 1) << 16));
    }

    public int revision() { return data.get(SERIAL) - 1; }
    public boolean writable() { return (data.get(BUILD) & 128) != 0; }
    public Direction front() { return SIDES[(data.get(BUILD) >>> 4) & 7]; }
    public int step() { return (data.get(METER) & 15) - 1; }
    public boolean clock() { return (data.get(METER) & 16) != 0; }
    public boolean reset() { return (data.get(METER) & 32) != 0; }
    public boolean linked() { return (data.get(METER) & 256) != 0; }
    public boolean on(int row) { return (data.get(METER) & (row << 6)) != 0; }

    public static int program(int revision, CamScore score) { return PUT | (revision << 20) | score.word(); }
    public static int turn(int revision) { return (revision << 20) | STEP; }
    public static int park(int revision) { return (revision << 20) | PARK; }

    @Override public boolean clickMenuButton(Player viewer, int button) {
        if (owner == null || unit == null || button < 0 || viewer.containerMenu != this || !stillValid(viewer)
                || ((button >>> 20) & SERIAL_MASK) != unit.serial()) return false;
        var level = owner.level();
        if (!MachinePorts.permitted(owner, level, site) || !PowerCableBlock.activePosition(level, site)) return false;
        int command = button & CamScore.MASK;
        if ((button & PUT) != 0) {
            if (command == unit.score().word()) return false;
            unit.install(level, new CamScore(command));
        } else if (command == STEP) {
            if (!unit.turn(level)) return false;
        } else if (command == PARK) {
            if (unit.step() < 0) return false;
            unit.park(level);
        } else return false;
        broadcastChanges();
        return true;
    }
}
