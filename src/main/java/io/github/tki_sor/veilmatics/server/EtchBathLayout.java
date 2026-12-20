package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.EtchBathPlan.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/// The built bath footprint is the contract between gameplay, the moving clamp,
/// collision and the assembled model. Render data represents installed parts,
/// not a fabricated overall shape or a second liquid inventory.
public final class EtchBathLayout {
    private static final int ENVELOPE = 1;
    private static final int STRIDE = 4;
    private static final Direction[] DIRECTIONS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    public static final int CAPACITY_MB = 1_000;
    public static final float FLOOR = .194f;
    public static final float LIP = .55f;
    public static final float MAX_DEPTH = .312f;
    // Same installed bus blades govern the scene and the loaded-jaw clearance test.
    public static final float ELECTRODE_CENTER = .2125f;
    public static final float RETAINER_HALF = .0375f;
    public static final float JAW_CHANNEL = 1 - 2*(ELECTRODE_CENTER+RETAINER_HALF);
    public static final float IMMERSED = .264f;
    public static final float ABOVE_LIP = .635f;
    public static final EtchBathLayout EMPTY = new EtchBathLayout(new Layout(List.of(), Map.of()), List.of(), List.of(), List.of());

    private record Tile(Cell cell, int connected, int handoff) {}

    /// An open lane exists only for an actual directly coupled outfeed facing this bath.
    public record Handoff(Cell cell, Side side) {}

    private final Layout bath;
    public record Electrode(Cell cell, Side side) {}
    private final List<Handoff> doors;
    private final List<Electrode> electrodes;
    private final List<Basin> fillOrder;

    private EtchBathLayout(Layout bath,List<Handoff> doors,List<Electrode> electrodes,List<Basin> fillOrder) {
        this.bath = bath;
        this.doors = List.copyOf(doors);
        this.electrodes = List.copyOf(electrodes);
        this.fillOrder = List.copyOf(fillOrder);
    }

    public Layout basins() { return bath; }
    public List<Handoff> handoffs() { return doors; }
    public List<Electrode> electrodes() { return electrodes; }

    public static Vec3 station(BlockPos bench, boolean lifted) {
        return Vec3.atLowerCornerWithOffset(bench,.5,lifted ? ABOVE_LIP : IMMERSED,.5);
    }

    /// Height is measured from the lower face of the actual bath cell. A
    /// controller can reject a mechanically dry dip without faking its level.
    public record WaterLevel(int volumeMb,int capacityMb,float surfaceAboveBath){
        public boolean covers(float relativeHeight){
            return volumeMb>0 && Float.isFinite(relativeHeight) && surfaceAboveBath>=relativeHeight;
        }
        /// MAX_VALUE means this branch cannot immerse a part at that height,
        /// even when full. The visual epsilon does not reduce the physical bill.
        public int minimumToCover(float relativeHeight){
            if(capacityMb<=0||!Float.isFinite(relativeHeight)||relativeHeight>FLOOR+MAX_DEPTH)return Integer.MAX_VALUE;
            int lo=1,hi=capacityMb;
            while(lo<hi){int mid=(lo+hi)>>>1;if(height(mid,capacityMb)>=relativeHeight)hi=mid;else lo=mid+1;}
            return lo;
        }
    }

    /// Use on a shared legacy supply. This is exactly the allocation also used
    /// by the whole-machine liquid surface, not a fictitious full per-cell tank.
    public @Nullable WaterLevel levelAt(BlockPos root,BlockPos bath,int actualTotalMb){
        return levelAt(root,bath,fill(actualTotalMb));
    }

    /// Use when the server has scoped supply to individual physical basins.
    public @Nullable WaterLevel levelAt(BlockPos root,BlockPos bath,int[] exactPoolMb){
        var relative=new Cell(bath.getX()-root.getX(),bath.getY()-root.getY(),bath.getZ()-root.getZ());
        var pool=this.bath.index().get(relative);
        if(pool==null||pool.index()>=exactPoolMb.length)return null;
        int capacity=CAPACITY_MB*pool.cells().size(),actual=Math.clamp(exactPoolMb[pool.index()],0,capacity);
        return new WaterLevel(actual,capacity,height(actual,capacity));
    }

    /// A block update may transport this small immutable geometry description once the
    /// actual structure changes. The caller uses the same anchor on both sides.
    public static int[] capture(VoxelPlant.Snapshot snapshot) {
        if (!snapshot.formed() || snapshot.core() == null) return new int[0];
        var anchor = snapshot.core();
        var baths = snapshot.parts().values().stream()
                .filter(p -> p.state().getBlock() instanceof EtchingPart.Bath)
                .sorted(Comparator.comparingLong(p -> p.pos().asLong())).toList();
        if (baths.isEmpty()) return new int[0];
        int[] words = new int[1 + baths.size() * STRIDE];words[0]=ENVELOPE;
        // Use the paired working station, not just any adjacent electrical port.
        var terminals = new HashMap<BlockPos,BlockPos>();
        for (var station : EtchingGallery.stations(snapshot)) if (!station.press()) terminals.put(station.bench(),station.terminal());
        int i = 1;
        for (var part : baths) {
            var at = part.pos();
            words[i++] = at.getX() - anchor.getX();
            words[i++] = at.getY() - anchor.getY();
            words[i++] = at.getZ() - anchor.getZ();
            int connect = 0, take = 0, terminal = 0;
            for (int n=0;n<DIRECTIONS.length;n++) {
                var side = DIRECTIONS[n];
                if (at.relative(side).equals(terminals.get(at))) terminal |= 1<<n;
                if (part.exposed(side)) continue;
                var peer = snapshot.parts().get(at.relative(side));
                if (peer == null || peer.exposed(side.getOpposite())) continue;
                if (peer.state().getBlock() instanceof EtchingPart.Bath) connect |= 1<<n;
                else if (EtchLinkBlock.input(peer.state()) == side.getOpposite()) take |= 1<<n;
            }
            words[i++] = connect | take<<4 | terminal<<8;
        }
        return words;
    }

    public static EtchBathLayout read(int[] words) {
        if (words.length < 1 + STRIDE || words[0] != ENVELOPE || (words.length - 1)%STRIDE != 0
                || words.length > 1 + STRIDE * VoxelPlant.PART_LIMIT) return EMPTY;
        var byCell = new HashMap<Cell,Tile>();
        var ordered = new ArrayList<Cell>();
        var handoffs = new ArrayList<Handoff>();
        var directions = Side.values();
        var electrodes = new ArrayList<Electrode>();
        for (int i=1;i<words.length;i+=STRIDE) {
            if (Math.abs((long)words[i]) > VoxelPlant.PART_LIMIT || Math.abs((long)words[i+1]) > VoxelPlant.PART_LIMIT
                    || Math.abs((long)words[i+2]) > VoxelPlant.PART_LIMIT || (words[i+3]&~4095)!=0) return EMPTY;
            var c = new Cell(words[i],words[i+1],words[i+2]);
            int connected=words[i+3]&15, take=(words[i+3]>>>4)&15, power=words[i+3]>>>8;
            if ((connected&take)!=0 || ((connected|take)&power)!=0 || Integer.bitCount(power)>1 || byCell.put(c,new Tile(c,connected,take))!=null) return EMPTY;
            ordered.add(c);
            for (var side : directions) if ((take&(1<<side.ordinal()))!=0) handoffs.add(new Handoff(c,side));
            for (var side : directions) if ((power&(1<<side.ordinal()))!=0) electrodes.add(new Electrode(c,side));
        }
        var layout = build(ordered,(first,second)->{
            var found=byCell.get(first);
            if (found==null) return false;
            for (var side : directions) if (first.step(side).equals(second)) return (found.connected&(1<<side.ordinal()))!=0;
            return false;
        });
        return new EtchBathLayout(layout,handoffs,electrodes,ordered.stream().map(layout.index()::get).toList());
    }

    /// Preserve exactly the server's actual fill order and full capacity while
    /// coalescing the displayed liquid in a continuous connected portion.
    public int[] fill(int actualMb) {
        int[] wells = new int[bath.basins().size()];
        int left = Math.max(0,actualMb);
        for (var basin : fillOrder) {
            int add = Math.min(left,CAPACITY_MB);
            wells[basin.index()] += add;
            left -= add;
            if (left <= 0) break;
        }
        return wells;
    }

    private static float height(int volume,int capacity){return FLOOR+MAX_DEPTH*Math.clamp((float)volume/capacity,0,1);}
    public static float surface(Basin basin,int filledMb) {
        return basin.y()+height(filledMb,basin.cells().size()*CAPACITY_MB);
    }
}
