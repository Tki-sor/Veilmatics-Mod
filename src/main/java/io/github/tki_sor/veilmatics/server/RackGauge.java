package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.LoomPart.Kind;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.component.CustomData;
import org.jspecify.annotations.Nullable;

/// The probe remembers a local cross-section, never an absolute position,
/// network key or captured machine. Its face normal is the direction of draw.
/// Each mark records slot, outgoing, incoming, material and pin respectively.
public record RackGauge(List<Integer> marks) {
    private static final String KEY = "veilmatics_service_comb";
    private static final Kind[] KINDS = Kind.values();

    private static int cross(int p) { return (p-3)/5; }

    /// Sample the visible end of each fitting, not the mounting pin behind an elbow.
    public static @Nullable RackGauge copy(@Nullable Level level, BlockPos pos, List<LoomPart> source, Direction normal) {
        if (level == null || !(level.getBlockEntity(pos) instanceof ConduitHost host)
                || !source.equals(host.conduits().parts())) return null;
        return copy(source,normal,host.conduits().geometry().forms());
    }

    static @Nullable RackGauge copy(List<LoomPart> source, Direction normal) {
        return copy(source,normal,List.of());
    }

    private static @Nullable RackGauge copy(List<LoomPart> source, Direction normal, List<LoomGeometry.Form> forms) {
        var result = new ArrayList<Integer>();
        int occupied = 0;
        for (int i = 0; i < source.size(); i++) {
            var part = source.get(i);
            if (!part.open(normal)) continue;
            int x = part.x(), y = part.y(), z = part.z();
            if (!forms.isEmpty()) {
                for (var leg : forms.get(i).legs()) if (leg.last() && leg.socket() == normal) {
                    x = (int)Math.round(leg.to().x);
                    y = (int)Math.round(leg.to().y);
                    z = (int)Math.round(leg.to().z);
                    break;
                }
            }
            int u = switch (normal) {
                case EAST, UP, DOWN -> z;
                case WEST -> 16-z;
                case SOUTH -> 16-x;
                case NORTH -> x;
            };
            int v = switch (normal) {
                case UP -> 16-x;
                case DOWN -> x;
                default -> y;
            };
            int flow = (part.sends(normal) ? 16 : 0) | (part.accepts(normal) ? 32 : 0);
            if (flow == 0) return null;
            int slot = cross(u)+3*cross(v);
            if ((occupied & 1<<slot) != 0) return null;
            occupied |= 1<<slot;
            result.add(slot | flow | (part.kind().ordinal()<<6) | (part.fixed()?256:0));
        }
        return result.size() < 2 ? null : new RackGauge(List.copyOf(result));
    }

    public static @Nullable RackGauge read(ItemStack probe) {
        if (!probe.is(ContentRegistry.POWER_PROBE.get())) return null;
        var data = probe.get(DataComponents.CUSTOM_DATA);
        if (data == null) return null;
        var words = data.copyTag().getIntArray(KEY).orElse(null);
        if (words == null || words.length < 2 || words.length > 9) return null;
        int seen = 0;
        var list = new ArrayList<Integer>(words.length);
        for (int word : words) {
            int slot = word & 15;
            if (slot > 8 || (word & 48) == 0 || (word & ~511) != 0
                    || (word >>> 6 & 3) >= KINDS.length || (seen & 1<<slot) != 0) return null;
            list.add(word);
            seen |= 1<<slot;
        }
        return new RackGauge(List.copyOf(list));
    }

    /// Decode against the new tangent, including vertical first strokes.
    List<LoomPart> project(Direction d) {
        var parts = new ArrayList<LoomPart>();
        int out = LoomPart.bit(d), in = LoomPart.bit(d.getOpposite());
        for (var mark : marks) {
            int u = 3+5*((mark&15)%3), v = 3+5*((mark&15)/3);
            int x = switch (d) {
                case EAST, WEST -> 8;
                case UP -> 16-v;
                case DOWN -> v;
                case SOUTH -> 16-u;
                case NORTH -> u;
            };
            int y = d.getAxis()==Direction.Axis.Y ? 8 : v;
            int z = switch (d) {
                case NORTH, SOUTH -> 8;
                case WEST -> 16-u;
                default -> u;
            };
            int intake = (mark&16) != 0 ? 0 : in;
            int exhaust = (mark&32) != 0 ? 0 : out;
            int input = 63 ^ (intake | exhaust);
            int output = 63 ^ ((mark&16) != 0 ? 0 : out) ^ ((mark&32) != 0 ? 0 : in);
            parts.add(new LoomPart(0,KINDS[mark>>>6&3],x,y,z,in|out,0,input,output,(mark&256)!=0));
        }
        return List.copyOf(parts);
    }

    static boolean imprint(ServerPlayer player, BlockPos position, List<LoomPart> parts, int id, @Nullable Direction d) {
        var probe = player.getMainHandItem().is(ContentRegistry.POWER_PROBE.get())
                ? player.getMainHandItem() : player.getOffhandItem();
        if (!probe.is(ContentRegistry.POWER_PROBE.get()) || probe.getCount()!=1
                || !player.isWithinBlockInteractionRange(position,0) || !ModuleDrawing.accessible(player,position)
                || Conduits.find(parts,id)==null) return false;
        if (d == null) {
            if (read(probe) == null) return false;
            CustomData.update(DataComponents.CUSTOM_DATA,probe,tag -> tag.remove(KEY));
            player.sendOverlayMessage(Component.translatable("loom.veilmatics.erased"));
        } else {
            var pattern = copy(player.level(),position,parts,d);
            if (pattern == null) return false;
            var words = pattern.marks.stream().mapToInt(Integer::intValue).toArray();
            CustomData.update(DataComponents.CUSTOM_DATA,probe,tag -> tag.putIntArray(KEY,words));
            player.sendOverlayMessage(Component.translatable("loom.veilmatics.saved",words.length));
        }
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
        return true;
    }
}
