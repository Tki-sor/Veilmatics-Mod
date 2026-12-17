package io.github.tki_sor.veilmatics.server;

/// Used by a plain conduit cell and the space below a flat conveyor.
public interface ConduitHost {
    LoomContents conduits();
    default void conduitsChanged() {}
}
