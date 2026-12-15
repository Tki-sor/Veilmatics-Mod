package io.github.tki_sor.veilmatics.server;

import net.minecraft.world.entity.player.Player;

final class MachineHints {
    private MachineHints() {}

    /// 查看状态只占空手输入，留出原版物品交互。
    static boolean handsEmpty(Player player) {
        return player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty();
    }
}
