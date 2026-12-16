package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ModuleShelf.Card;
import io.github.tki_sor.veilmatics.server.ModuleShelf.Index;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// Public master on the left, the visitor's private shelf on the right.
/// Client commands are just button numbers. The page always comes from
/// the server's current shelf or from the same, still-present workbench.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class BlueprintMenu extends AbstractContainerMenu {
    public static final Identifier ID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"blueprint_bench");
    public static final MenuType<BlueprintMenu> TYPE = IMenuTypeExtension.create((id,inventory,in) ->
            new BlueprintMenu(id,null,null,Index.CODEC.decode(in),Index.CODEC.decode(in),in.readBoolean(),in.readBoolean()));
    public static final int POST = 0, COPY = ModuleShelf.SLOTS, REMOVE = COPY + ModuleShelf.SLOTS;

    private final @Nullable ServerPlayer worker;
    private final @Nullable BlueprintEntity bench;
    private final Index files;
    private final Index print;
    private final boolean edit, sheet;
    private boolean used;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(Registries.MENU,ID,() -> TYPE);
    }

    private BlueprintMenu(int id, @Nullable ServerPlayer player, @Nullable BlueprintEntity bench,
                          Index files, Index print, boolean edit, boolean sheet) {
        super(TYPE,id);
        this.worker = player;
        this.bench = bench;
        this.files = files;
        this.print = print;
        this.edit = edit;
        this.sheet = sheet;
    }

    private static Index view(long revision, List<Card> cards) {
        return new Index(1,ModuleShelf.Result.BROWSED,revision,0,cards,null);
    }

    static BlueprintMenu snapshot(int id, ServerPlayer player, BlueprintEntity bench) {
        var personal = ModuleArchive.shelf(player);
        var page = bench.page();
        Card mounted = page == null ? new Card(0,"",ModuleShelf.Binding.DEFAULT,0,0,0,0,0,0,List.of()) : page.card(0);
        return new BlueprintMenu(id,player,bench,view(personal.revision(),personal.cards()),
                view(bench.revision(),bench.occupied() ? List.of(mounted) : List.of()),
                bench.editable(player), player.hasInfiniteMaterials() || PaperCopy.sheet(player.getInventory()) >= 0);
    }

    static boolean open(ServerPlayer player, BlueprintEntity bench) {
        if (player.containerMenu != player.inventoryMenu || !bench.accessible(player)) return false;
        return player.openMenu(new SimpleMenuProvider(
                (id, bag, customer) -> snapshot(id,player,bench),bench.getBlockState().getBlock().getName()) {
            @Override public void writeClientSideData(ServerPlayer viewer, AbstractContainerMenu menu,
                                                      RegistryFriendlyByteBuf out) {
                if (!(menu instanceof BlueprintMenu desk) || viewer != desk.worker)
                    throw new IllegalStateException("Mismatched blueprint session");
                Index.CODEC.encode(out,desk.files);
                Index.CODEC.encode(out,desk.print);
                out.writeBoolean(desk.edit).writeBoolean(desk.sheet);
            }
        }).isPresent();
    }

    public @Nullable Card mounted() { return print.at(0); }
    public @Nullable Card card(int slot) { return files.at(slot); }
    public boolean editor() { return edit; }
    public boolean paper() { return sheet; }

    public boolean permits(int key) {
        if (key < 0 || key > REMOVE) return false;
        var shared = mounted();
        if (key == REMOVE) return edit && shared != null;
        if (!sheet) return false;
        if (key >= COPY) return shared != null && !shared.damaged() && card(key-COPY) == null;
        var privateCard = card(key);
        return edit && shared == null && privateCard != null && !privateCard.damaged();
    }

    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }

    @Override public boolean stillValid(Player viewer) {
        if (worker == null) return true;
        return viewer == worker && !used && bench != null && bench.accessible(worker);
    }

    private String execute(ServerPlayer player, BlueprintEntity table, int key) {
        var personal = ModuleArchive.shelf(player);
        if (table.revision() != print.revision() || personal.revision() != files.revision())
            return "changed";
        if (key == REMOVE) return table.takeDown(player) ? "removed" : "changed";
        var bag = player.getInventory();
        int paper = PaperCopy.sheet(bag);
        if (paper < 0 && !player.hasInfiniteMaterials()) return "paper";
        if (key < COPY) {
            var page = personal.get(key);
            if (page == null || !table.pin(player,page)) return "changed";
        } else {
            var page = table.page();
            int slot = key-COPY;
            if (page == null || personal.occupied(slot) || !personal.replace(slot,page))
                return "changed";
        }
        if (!player.hasInfiniteMaterials()) {
            bag.removeItem(paper,1);
            bag.setChanged();
        }
        return key < COPY ? "posted" : "filed";
    }

    @Override public boolean clickMenuButton(Player viewer, int request) {
        if (worker == null || bench == null || worker.containerMenu != this || !stillValid(viewer)
                || !permits(request)) return false;
        used = true;
        String result = execute(worker,bench,request);
        worker.closeContainer();
        worker.sendOverlayMessage(Component.translatable("blueprint.veilmatics." + result));
        return true;
    }
}
