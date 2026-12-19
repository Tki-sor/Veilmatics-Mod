package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

/// Only non-default sockets are stored. A default socket follows the block facing;
/// a deliberately wired socket stays on its chosen world side, even after a turn.
public record MachinePorts(@Nullable PortStencil type, Direction front, long overrides) {
    public enum Role {
        FEED, REAGENT, CELL, POWER, POWER_OUT, WATER, COOLING, MEDIUM, BYPRODUCT, FUEL,
        HEAT_IN, HEAT_OUT, PRODUCT, SHAFT
    }

    private static final Direction[] FACES = Direction.values();
    private static final Role[] ROLES = Role.values();

    public static boolean permitted(ServerPlayer viewer, ServerLevel level, BlockPos pos) {
        return viewer.level() == level && viewer.isAlive() && !viewer.isSpectator() && viewer.mayBuild()
                && viewer.isWithinBlockInteractionRange(pos, 0) && level.isInWorldBounds(pos)
                && level.getWorldBorder().isWithinBounds(pos) && level.hasChunkAt(pos) && level.mayInteract(viewer,pos);
    }

    public static Direction resolved(Level level, BlockPos pos, Role role, Direction fallback) {
        if (!(level instanceof ServerLevel server) || !server.hasChunkAt(pos)) return fallback;
        var data = server.getDataStorage().get(region(pos));
        if (data == null) return fallback;
        var binding = data.at.get(pos);
        if (binding == null) return fallback;
        var type = PortStencil.of(level.getBlockState(pos));
        return type != null && type.name().equals(binding.model) && type.roles().contains(role)
                ? read(binding.sides, role, fallback) : fallback;
    }

    public static MachinePorts resolve(Level level, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof ShuttleValveBlock) return ShuttleValveBlock.ports(state);
        var type = PortStencil.of(state);
        var front = state.getValueOrElse(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        var ports = new MachinePorts(type,front,0);
        if (type == null || !(level instanceof ServerLevel server)) return ports;
        var region = server.getDataStorage().get(region(pos));
        var binding = region == null ? null : region.at.get(pos);
        if (binding == null || !binding.model.equals(type.name())) return ports;
        return new MachinePorts(type,front,binding.sides);
    }

    public boolean holds(Level level, BlockPos pos, BlockState state) {
        return level.hasChunkAt(pos) && level.getBlockState(pos) == state && equals(resolve(level,pos,state));
    }

    public Direction side(Role role) {
        return type == null ? front : read(overrides,role,type.standard(role,front));
    }

    public MachinePorts with(Role role, Direction side) {
        if (type == null || !type.roles().contains(role)) throw new IllegalArgumentException(role.name());
        int shift = 3*role.ordinal();
        long code = side == type.standard(role,front) ? 0 : side.ordinal()+1;
        return new MachinePorts(type,front,overrides & ~(7L << shift) | code << shift);
    }

    private static Direction read(long bits, Role role, Direction fallback) {
        int id = (int)(bits >>> (3*role.ordinal()) & 7L);
        return id < 1 || id > FACES.length ? fallback : FACES[id-1];
    }

    public boolean valid() {
        if (type == null || overrides >>> (ROLES.length*3) != 0) return false;
        for (var role : ROLES) {
            long code = overrides >>> (role.ordinal()*3) & 7;
            if (code > FACES.length || code != 0 && !type.roles().contains(role)) return false;
        }
        return true;
    }

    public boolean write(ServerLevel level, BlockPos pos, BlockState state) {
        if (!valid() || type != PortStencil.of(state) || !level.hasChunkAt(pos)
                || level.getBlockState(pos) != state || state.getValueOrElse(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH) != front) return false;
        var old = resolve(level,pos,state);
        if (old.equals(this)) return true;
        if (type == PortStencil.VALVE) return ShuttleValveBlock.wire(level, pos, state, this);
        if (type == PortStencil.HALL_PRESS_BED && old.side(Role.FEED) != side(Role.FEED)
                && PressBedSeat.stagedAt(level,pos)) return false;
        bind(level, pos);
        if(state.getBlock() instanceof PressHallController){
            var arranged=state.setValue(PressHallController.SOCKET,side(Role.POWER));
            if(arranged!=state){level.setBlock(pos,arranged,net.minecraft.world.level.block.Block.UPDATE_CLIENTS);state=arranged;}
        }
        if (state.getBlock() instanceof GlassKilnBlock && old.side(Role.PRODUCT) != side(Role.PRODUCT)) {
            var shell = GlassKilnBlock.fitted(state,this);
            if (shell != state) {
                level.setBlock(pos,shell,net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
                state = shell;
            }
            AnnealingRollBlock.reseat(level,pos,old.side(Role.PRODUCT));
            AnnealingRollBlock.reseat(level,pos,side(Role.PRODUCT));
        }
        PowerCableBlock.refreshMachinePorts(level,pos,state);
        FluidPipeBlock.refreshMachinePorts(level, pos, state);
        SteamDuctBlock.renew(level, pos, state);
        LoomContact.refresh(level,pos);
        if (state.getBlock() instanceof BlastFoundryBlock && old.side(Role.WATER) != side(Role.WATER)) {
            BlastStoveBlock.Jacket.refreshCoolant(level,pos,old.side(Role.WATER));
            BlastStoveBlock.Jacket.refreshCoolant(level,pos,side(Role.WATER));
        }
        if (type == PortStencil.PRESS && old.side(Role.PRODUCT) != side(Role.PRODUCT))
            ModuleBench.clearPress(level, pos, true);
        if (type == PortStencil.HALL_PRESS_BED && (old.side(Role.FEED) != side(Role.FEED)
                || old.side(Role.PRODUCT) != side(Role.PRODUCT))){
            PressHallController.portalPortsChanged(level,pos);
            // The actual input and outlet both affect the nearby C-frame preview.
            level.sendBlockUpdated(pos,state,state,net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
        if (refreshOutlet(level, pos, state, old) ||
                state.getBlock() instanceof OreCrusherBlock && state.getValue(OreCrusherBlock.TRAINED)
                        && old.side(Role.FEED)!=side(Role.FEED))
            level.sendBlockUpdated(pos, state, state, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        if (type == PortStencil.LOCATOR || type == PortStencil.JIG) {
            level.scheduleTick(pos, state.getBlock(), 1);
            if (type == PortStencil.JIG) {
                // A table can stay blocked or quota-latched after an exit
                // moves. Its physical lip must still follow the new face.
                if (old.side(Role.PRODUCT) != side(Role.PRODUCT)) {
                    if (level.getBlockEntity(pos) instanceof JigTableEntity jig) jig.resetOutlet();
                    level.sendBlockUpdated(pos, state, state, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
                }
                var prior = pos.relative(old.side(Role.FEED));
                if (level.hasChunkAt(prior) && level.getBlockState(prior).getBlock() instanceof LocatorTableBlock bed)
                    level.scheduleTick(prior, bed, 1);
            }
        }
        if (state.getBlock() instanceof SurgeTankBlock tank) tank.wake(level, pos);
        if (state.getBlock() instanceof RelayPumpBlock) RelayPumpBlock.align(level, pos, state);
        if (state.getBlock() instanceof HeadRunnerBlock) HeadRunnerBlock.reseat(level, pos, state);
        if (state.getBlock() instanceof WeirBlock) level.sendBlockUpdated(pos,state,state,net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        if (state.getBlock() instanceof LavaLadleBlock ladle) ladle.wake(level, pos);
        return true;
    }

    private boolean refreshOutlet(ServerLevel level, BlockPos pos, BlockState state, MachinePorts old) {
        if (type == PortStencil.TWIN) return true;
        if (type == PortStencil.MOON) {
            boolean path = old.side(Role.CELL) != side(Role.CELL) || old.side(Role.FUEL) != side(Role.FUEL);
            boolean cleared = path && level.getBlockEntity(pos) instanceof MoonArmature rotor && rotor.clearStop();
            return cleared || old.side(Role.POWER_OUT) != side(Role.POWER_OUT);
        }
        if (type == PortStencil.ROLLER)
            return level.getBlockEntity(pos) instanceof CaseRollerEntity roller && roller.releaseStop(this);
        if (ProcessBuffer.thermalOutlet(state)) return old.side(Role.PRODUCT) != side(Role.PRODUCT)
                || state.getBlock() instanceof AlloyFurnaceBlock && old.side(Role.FEED) != side(Role.FEED);
        if (!ProcessBuffer.tracksRefusal(state)
                || !(level.getBlockEntity(pos) instanceof ProcessBuffer unit) || unit.mode() != ProcessBuffer.JAMMED)
            return false;
        Role refused = unit.faultPort();
        return refused != null && old.side(refused) != side(refused);
    }

    /// All shells already exist and still have their controls locked. Skip
    /// neighbour updates until the whole paid group has passed validation.
    boolean stage(ServerLevel level, BlockPos pos, BlockState state) {
        if (!valid() || type != PortStencil.of(state) || !level.hasChunkAt(pos)
                || level.getBlockState(pos) != state
                || state.getValueOrElse(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH) != front) return false;
        if (type == PortStencil.VALVE) return equals(ShuttleValveBlock.ports(state));
        bind(level, pos);
        return true;
    }

    private void bind(ServerLevel level, BlockPos pos) {
        if (overrides == 0) removed(level,pos);
        else {
            var data = level.getDataStorage().computeIfAbsent(region(pos));
            var fixed = pos.immutable();
            data.at.put(fixed, new Binding(fixed,type.name(),overrides));
            data.setDirty();
        }
    }

    public static void removed(ServerLevel level, BlockPos pos) {
        var region = level.getDataStorage().get(region(pos));
        if (region != null && region.at.remove(pos)!=null) region.setDirty();
    }

    /// Before the assembler had a charge inlet, belts and boxes both went to
    /// POWER. Its unused MEDIUM row could hold an arbitrary saved face. Carry
    /// the working connection across once, not a permanent link between rows.
    static long legacyAssemblerSides(long sides) {
        int inlet = 3 * Role.MEDIUM.ordinal();
        long wire = sides >>> (3 * Role.POWER.ordinal()) & 7L;
        return (sides & ~(7L << inlet)) | (wire << inlet);
    }

    private record Binding(BlockPos pos, String model, long sides) {
        static final Codec<Binding> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("position").forGetter(Binding::pos),
                Codec.STRING.fieldOf("machine").forGetter(Binding::model),
                Codec.LONG.fieldOf("ports").forGetter(Binding::sides),
                Codec.BOOL.optionalFieldOf("cell_inlet", false)
                        .forGetter(binding -> PortStencil.ASSEMBLER.name().equals(binding.model))
        ).apply(i, (pos, model, sides, split) -> new Binding(pos, model,
                !split && PortStencil.ASSEMBLER.name().equals(model) ? legacyAssemblerSides(sides) : sides)));
    }

    private static final class Region extends SavedData {
        static final Codec<Region> CODEC = Binding.CODEC.listOf().fieldOf("machines").codec()
                .xmap(Region::new, data -> List.copyOf(data.at.values()));
        final Map<BlockPos,Binding> at = new HashMap<>();

        Region() {}
        Region(List<Binding> list) {
            for (var binding : list) at.put(binding.pos,binding);
        }
    }

    private static SavedDataType<Region> region(BlockPos pos) {
        var key = "machine_ports/" + (pos.getX() >> 7) + "_" + (pos.getZ() >> 7);
        return new SavedDataType<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,key),Region::new,Region.CODEC);
    }
}
