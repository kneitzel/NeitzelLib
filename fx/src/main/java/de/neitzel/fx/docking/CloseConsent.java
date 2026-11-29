package de.neitzel.fx.docking;

/** A Dockable's answer after any application prompt or save has finished. */
public enum CloseConsent {
    /** Allows the requested close to proceed. */
    ALLOW,
    /** Keeps the content open after its close check. */
    VETO }
