package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.CamScore;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// One clock edge drives one escapement. A relay can clock another relay, but propagation
/// is always deferred, never a recursive redstone call chain. No idle block-entity ticker.
public final class CamDrumEntity extends BlockEntity {
    private CamScore score = CamScore.SHUTTLE;
    private int step = -1;
    private long strike = -1;
    private int serial;
    // Sixteen input strokes make one revolution; the pawl trips each quarter-turn.
    // Fixed angular units preserve partial travel through gear changes and reloading.
    private static final int ONE=531441, QUARTER=4*ONE, BURST=8;
    private int shaftTravel, shaftPending;
    private boolean primed, clock, reset, crankPending, stopPending;

    public CamDrumEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.CAM_DRIVE.get(), pos, state);
    }

    public CamScore score() { return score; }
    public int step() { return step; }
    public long strike() { return strike; }
    int serial() { return serial; }
    boolean clock() { return clock; }
    boolean reset() { return reset; }
    boolean linked() { return primed; }

    boolean faces(BlockPos outlet) {
        return worldPosition.relative(getBlockState().getValue(CamDrumBlock.FACING)).equals(outlet);
    }
    void shaft(ServerLevel level,int teeth,int exponent) {
        if(reset||stopPending||teeth<=0||exponent < -12)return;
        long sector=ONE;
        for(int i=0;i<Math.min(12,exponent);i++)sector*=3;
        for(int i=0;i< -exponent;i++)sector/=3;
        long travel=shaftTravel+teeth*sector;
        shaftTravel=(int)(travel%QUARTER);
        int strikes=(int)Math.min(BURST,travel/QUARTER);
        shaftPending=Math.min(BURST,shaftPending+strikes);
        setChanged();
        if(strikes!=0)wake(level,1);
    }

    @Override public void onLoad() {
        super.onLoad();
        primed = false;
        if (level instanceof ServerLevel server) wake(server, 1);
    }

    private void wake(ServerLevel level, int ticks) {
        level.scheduleTick(worldPosition, getBlockState().getBlock(), ticks);
    }

    /// A high wire on first connection is not a delivered pulse. A high reset pin, on the
    /// other hand, always holds the shuttle parked even when the neighboring chunk reloads.
    void sample(ServerLevel level) {
        var face = getBlockState().getValue(CamDrumBlock.FACING);
        var input = worldPosition.relative(face);
        var home = worldPosition.relative(face.getOpposite());
        if (!level.isAreaLoaded(input, 1) || !level.isAreaLoaded(home, 1)) {
            if (primed || crankPending || shaftPending!=0) {
                primed = clock = reset = false;
                wake(level, 1);
            }
            return;
        }
        var port=PowerCableBlock.loaded(level,input);
        if(port!=null&&port.getBlock() instanceof GearCaseBlock.Port out&&!out.isPlantCore()
                &&port.getValue(GearCaseBlock.Port.FACING)==face.getOpposite()){
            var head=GearCaseBlock.find(level,input);
            if(head!=null)head.trackCam(level,input,worldPosition);
        }
        boolean high = level.hasSignal(input, face);
        boolean held = level.hasSignal(home, face.getOpposite());
        if (held) {
            stopPending |= step != -1 || crankPending || shaftPending!=0 || shaftTravel!=0;
            shaftTravel=shaftPending=0;
            crankPending = false;
        } else if (primed && high && !clock && !stopPending) {
            crankPending = true;
        }
        clock = high;
        reset = held;
        primed = true;
        if (crankPending || stopPending) {
            level.blockEntityChanged(worldPosition);
            wake(level, 1);
        }
    }

    void tick(ServerLevel level) {
        if (!primed) sample(level);
        boolean move = primed && (crankPending || shaftPending>0) && !reset && !stopPending;
        if(move && shaftPending>0)shaftPending--;
        boolean stop = stopPending;
        crankPending = stopPending = false;
        if (move || stop) {
            step = stop ? -1 : score.advance(step);
            strike = stop ? -1 : level.getGameTime();
        }
        finish(level, move || stop);
        if (!primed) wake(level, 8);
        else if(shaftPending>0)wake(level,1);
    }

    /// Stop the physical drum before new cams take effect. Editing a resting program
    /// must not inadvertently start a machine connected to the currently selected tooth.
    void install(ServerLevel level, CamScore drawing) {
        score = drawing;
        serial = (serial + 1) & CamDrumMenu.SERIAL_MASK;
        park(level);
    }

    void park(ServerLevel level) {
        shaftTravel=shaftPending=0;
        crankPending = stopPending = false;
        step = -1;
        strike = -1;
        finish(level, true);
    }

    boolean turn(ServerLevel level) {
        sample(level);
        if (reset || !primed || crankPending || shaftPending!=0 || stopPending || strike == level.getGameTime()) return false;
        step = score.advance(step);
        strike = level.getGameTime();
        finish(level, true);
        return true;
    }

    private void finish(ServerLevel level, boolean changed) {
        long age = level.getGameTime() - strike;
        if (score.ringing(step, age)) wake(level, 1);
        if (changed) level.blockEntityChanged(worldPosition);
        int driven = score.drive(step, age);
        ((CamDrumBlock) getBlockState().getBlock()).publish(level, worldPosition, getBlockState(), driven, changed);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("score", score.word());
        out.putInt("index", step);
        out.putLong("strike", strike);
        out.putInt("serial", serial);
        if(shaftTravel!=0)out.putInt("shaft_travel",shaftTravel);
        if(shaftPending!=0)out.putInt("shaft_pending",shaftPending);
        if (crankPending) out.putBoolean("advance", true);
        if (stopPending) out.putBoolean("stop", true);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        score = new CamScore(input.getIntOr("score", CamScore.SHUTTLE.word()) & CamScore.MASK);
        int index = input.getIntOr("index", -1);
        step = index >= 0 && index < score.span() ? index : -1;
        strike = input.getLongOr("strike", -1);
        serial = input.getIntOr("serial", 0) & CamDrumMenu.SERIAL_MASK;
        shaftTravel=Math.clamp(input.getIntOr("shaft_travel",0),0,QUARTER-1);
        shaftPending=Math.clamp(input.getIntOr("shaft_pending",0),0,BURST);
        crankPending = input.getBooleanOr("advance", false);
        stopPending = input.getBooleanOr("stop", false);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider provider) {
        var tag = new CompoundTag();
        tag.putInt("score", score.word());
        tag.putInt("index", step);
        tag.putLong("strike", strike);
        return tag;
    }
}
