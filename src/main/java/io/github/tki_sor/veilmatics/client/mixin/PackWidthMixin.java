package io.github.tki_sor.veilmatics.client.mixin;

import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(TransferableSelectionList.PackEntry.class)
abstract class PackWidthMixin {
    @ModifyConstant(method="extractContent", constant=@Constant(intValue=157))
    private int veilmatics$fitColumn(int original) {
        var row=(TransferableSelectionList.PackEntry)(Object)this;
        return Math.min(original,Math.max(40,row.getWidth()-39));
    }
}
