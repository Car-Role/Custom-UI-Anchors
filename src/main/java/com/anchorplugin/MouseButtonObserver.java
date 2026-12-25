/*
 * Copyright (c) 2024, Car_role
 * All rights reserved.
 */
package com.anchorplugin;

import java.awt.Dimension;
import java.awt.Point;
import java.awt.event.MouseEvent;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.swing.SwingUtilities;
import lombok.Getter;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.ui.overlay.Overlay;

/**
 * Passive observer of the left mouse button. Registered at index 0 in the
 * {@link net.runelite.client.input.MouseManager} chain so it runs BEFORE RuneLite's
 * OverlayRenderer — the renderer consumes presses it grabs, and consumed events never
 * reach later listeners, so only an early observer reliably sees the button state.
 *
 * The plugin uses this to detect that a RuneLite-renderer overlay drag may be in
 * progress (left button down while neither an anchor nor a plugin-initiated overlay
 * drag is active), because the drag can reassign overlay origins on the AWT thread
 * mid-flight.
 */
public class MouseButtonObserver extends MouseAdapter {

    // Package-private (not private) so unit tests can poke the state directly.
    @Getter
    volatile boolean leftButtonDown = false;

    // Timestamp of the most recent left-button release, so a just-finished release whose
    // AWT event chain is still unwinding still counts as "a drag may be settling".
    @Getter
    volatile long lastLeftReleaseMs = 0L;

    // True while the left button is held after a press that grabbed a capturable overlay
    // (drag hotkey held + pointer on movable UI) — i.e. the UI is physically in the user's
    // hand. Drives the "While dragging" anchor visibility mode.
    @Getter
    volatile boolean overlayGrabbed = false;

    // The overlay that press grabbed (null when none).
    @Getter
    volatile Overlay grabbedOverlay = null;

    // The overlay grabbed by the most recent left press; NOT cleared on release, so moves that
    // land in the release-settle window can still be attributed to it.
    @Getter
    volatile Overlay lastGrabbedOverlay = null;

    // Where the grabbed overlay's preferredLocation was when it was pressed (null = RuneLite
    // placed it in a snap corner), so a plain click can be told apart from a drag.
    @Getter
    volatile Point locationAtPress = null;

    // Its preferredSize at the press (null = its own size), so a resize can be told apart too.
    volatile Dimension sizeAtPress = null;

    // Whether the drag hotkey was held at the most recent left press. RuneLite only starts
    // moving UI from such a press, so any other press can never be a UI drag.
    @Getter
    volatile boolean pressHadHotkey = false;

    // Time of the most recent press (left or right) with the drag hotkey held, or of the
    // release that ended it. RuneLite puts UI into a snap corner on such a release, and
    // resets UI on such a right press; both clear the overlay's preferredLocation.
    @Getter
    volatile long lastHotkeyClickMs = 0L;

    // Resolves at press time which overlay (if any) the press grabs; set by the plugin.
    Function<MouseEvent, Overlay> grabTest = e -> null;

    // Handles a left press before RuneLite sees it. True = handled; set by the plugin.
    Predicate<MouseEvent> takeOver = e -> false;

    // Whether the drag hotkey is held for this event; set by the plugin.
    Predicate<MouseEvent> hotkeyTest = e -> false;

    @Override
    public MouseEvent mousePressed(MouseEvent e) {
        if (SwingUtilities.isLeftMouseButton(e)) {
            leftButtonDown = true;
            pressHadHotkey = hotkeyTest.test(e);
            Overlay grabbed = grabTest.apply(e);
            Point loc = grabbed != null ? grabbed.getPreferredLocation() : null;
            locationAtPress = loc != null ? new Point(loc) : null;
            Dimension size = grabbed != null ? grabbed.getPreferredSize() : null;
            sizeAtPress = size != null ? new Dimension(size) : null;
            grabbedOverlay = grabbed;
            overlayGrabbed = grabbed != null;
            lastGrabbedOverlay = grabbed;
            if (pressHadHotkey) {
                lastHotkeyClickMs = System.currentTimeMillis();
            }
            if (takeOver.test(e)) {
                e.consume();
            }
        } else if (SwingUtilities.isRightMouseButton(e) && hotkeyTest.test(e)) {
            lastHotkeyClickMs = System.currentTimeMillis();
        }
        return e;
    }

    /** Whether this overlay is the one last pressed, and that press changed its size. */
    boolean resizedByLastPress(Overlay overlay) {
        return overlay == lastGrabbedOverlay && !Objects.equals(sizeAtPress, overlay.getPreferredSize());
    }

    /**
     * Whether the last thing the user did was a click on this overlay with the drag hotkey held
     * (not a right click, which resets it).
     */
    boolean lastClickWasOn(Overlay overlay) {
        return !leftButtonDown && pressHadHotkey && overlay == lastGrabbedOverlay
                && lastHotkeyClickMs == lastLeftReleaseMs;
    }

    /** Forget everything about the last press (the plugin is turned on or off). */
    void reset() {
        leftButtonDown = false;
        overlayGrabbed = false;
        grabbedOverlay = null;
        lastGrabbedOverlay = null;
        locationAtPress = null;
        sizeAtPress = null;
        pressHadHotkey = false;
        lastHotkeyClickMs = 0L;
        lastLeftReleaseMs = 0L;
    }

    @Override
    public MouseEvent mouseReleased(MouseEvent e) {
        if (SwingUtilities.isLeftMouseButton(e)) {
            leftButtonDown = false;
            overlayGrabbed = false;
            grabbedOverlay = null;
            lastLeftReleaseMs = System.currentTimeMillis();
            if (pressHadHotkey) {
                lastHotkeyClickMs = lastLeftReleaseMs;
            }
        }
        return e;
    }
}
