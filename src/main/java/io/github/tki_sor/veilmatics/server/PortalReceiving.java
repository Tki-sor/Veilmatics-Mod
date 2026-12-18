package io.github.tki_sor.veilmatics.server;
import net.minecraft.world.item.ItemStack;

/// A trackside carrier accepts at most one finished part. A quote transfers nothing.
public interface PortalReceiving { boolean receiveFromGantry(ItemStack one,boolean commit); }
