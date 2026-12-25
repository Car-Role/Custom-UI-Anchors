/*
 * Copyright (c) 2024, Car_role
 * All rights reserved.
 */
package com.anchorplugin;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class AnchorRegion {
    private int id;
    private String name;
    // Positional fields are written from the AWT mouse thread (AnchorInputListener
    // during drag/resize) and read from the client thread (AnchorCustomizerPlugin's
    // snap loop). Marking them volatile prevents torn reads of a half-updated
    // rectangle for a single tick. Int writes are already atomic per JLS; volatile
    // adds the visibility guarantee across threads without needing a lock.
    /** The smallest width and height of a box, in pixels. */
    static final int MIN_SIZE = 10;

    private volatile int x;
    private volatile int y;
    private volatile int width;
    private volatile int height;
    private volatile AnchorConstraint constraint;
    private volatile AnchorAlignment alignment = AnchorAlignment.CENTER; // Default to Center
    private volatile AnchorStacking stacking = AnchorStacking.VERTICAL; // Default to Vertical

    // When true, the anchor cannot be moved or resized on the canvas and is fully
    // click-through for anchor picking (clicks fall through to anchors layered
    // beneath). Panel edits (X/Y/W/H spinners etc.) still work as an escape hatch.
    // Volatile: written from the EDT (panel checkbox via clientThread.invoke lands on
    // the client thread, but reads happen on the AWT mouse thread in the input
    // listener) — same visibility rationale as x/y above. Defaults to false, which
    // Gson also yields for legacy persisted data missing the field.
    private volatile boolean locked = false;

    // Origin snapshot used by the constraint-derivation tick loop. Captured at the
    // most recent user edit (drag end, edge-resize end, panel field commit, region
    // create). Each tick the live (x, y) is recomputed deterministically from
    // (origin, currentCanvasDim, constraint), making the position immune to phantom
    // dimension samples and accumulated delta drift.
    //
    // Persisted alongside x/y/width/height. On legacy data (where these are zero),
    // the tick loop seeds them from the loaded (x, y) plus the first valid canvas
    // dim it observes, so the first tick after upgrade is a no-op for the user.
    //
    // Volatile for the same reason as x/y — read on the client thread, written
    // from the AWT thread (input listener) and the client thread (panel commits
    // marshalled via clientThread.invoke).
    private volatile int originX;
    private volatile int originY;
    private volatile int originW;
    private volatile int originH;

    // Stored INVERTED (disabled, not enabled) so that legacy persisted data missing the
    // field deserializes to false = enabled (Gson yields false for absent booleans).
    // A disabled anchor is not rendered, not pickable on the canvas, and skipped by the
    // snap pass — its overlays float free — but assignments/order are retained so
    // re-enabling restores everything, and it stays listed/editable in the panel.
    private volatile boolean disabled = false;

    // Which end of the box the first overlay is placed at when stacking wraps
    // (GitHub issue #24). Only meaningful for the FILL_* stacking modes; stale
    // "fillOrigin" keys from the abandoned corner-based design are ignored, and any
    // null direction is treated as FORWARD everywhere.
    private volatile AnchorFillDirection fillDirection = AnchorFillDirection.FORWARD;

    // Which way new rows/columns are added once the first is full when stacking wraps
    // (FILL_* modes only): FORWARD = rows top->bottom / columns left->right, REVERSE =
    // rows bottom->top / columns right->left. Legacy JSON gets FORWARD via the
    // initializer; any null is treated as FORWARD everywhere.
    private volatile AnchorFillDirection wrapDirection = AnchorFillDirection.FORWARD;

    // When true, the box's vertical position tracks the top of the chatbox instead of the
    // window constraint, so it rides up/down as the chat opens and closes (GitHub issue #17).
    private volatile boolean pinToChat = false;

    // Chatbox top (absolute canvas Y) captured at the same time as the origin snapshot.
    // 0 = not seeded yet; the recompute path seeds it lazily on the first tick the chat
    // widget is available, like the legacy origin fields.
    private volatile int originChatTop = 0;

    // Gap between items stacked in this box, in pixels (GitHub issue #30). Null = use the
    // global "Stack spacing" setting; Gson leaves it null for legacy data and omits it
    // when writing, so existing layouts are unchanged.
    private volatile Integer spacing = null;

    // False (the default, and what Gson yields for older data) = automatic: the plugin
    // picks the constraint. When the user drops or moves the box, it is pinned to the
    // nearest corner / edge / centre of the game window. True = manual: the pin is left
    // alone until the user changes it in the side panel. A pin becomes manual when the
    // user picks one in the side panel, and when a session ends in which the box held
    // UI and the user did not move it (AnchorCustomizerPlugin.settlePins).
    private volatile boolean manualPin = false;

    // True = the user selected "Automatic" in the side panel: the plugin never makes
    // this pin manual by itself.
    private volatile boolean keepAutoPin = false;

    // Helper to get bounds as AWT Rectangle. Snapshots the four volatile fields in a
    // single call so callers get a self-consistent rectangle (still possible for x/y
    // vs width/height to be read across a drag update, but the worst case is a
    // one-frame visual glitch, never a crash).
    public java.awt.Rectangle getBounds() {
        return new java.awt.Rectangle(x, y, width, height);
    }

    // Deep copy with all geometry fields (live x/y/w/h and the origin snapshot)
    // multiplied by the given factor and rounded to the nearest pixel. Used by the
    // resolution-profile system for deep copies (factor == 1.0) and for the one-time
    // seed of a brand-new profile from the outgoing layout.
    public AnchorRegion scaledCopy(double factor) {
        return scaledCopy(factor, factor);
    }

    // Per-axis variant: horizontal fields (x/width and their origins) scale by fx,
    // vertical fields by fy. Used when seeding a new resolution profile from the
    // observed canvas change, whose axes rarely scale by exactly the same ratio
    // (window chrome, taskbar, sidebar).
    public AnchorRegion scaledCopy(double fx, double fy) {
        return new AnchorRegion(
                id,
                name,
                (int) Math.round(x * fx),
                (int) Math.round(y * fy),
                (int) Math.round(width * fx),
                (int) Math.round(height * fy),
                constraint,
                alignment,
                stacking,
                locked,
                (int) Math.round(originX * fx),
                (int) Math.round(originY * fy),
                (int) Math.round(originW * fx),
                (int) Math.round(originH * fy),
                disabled,
                fillDirection,
                wrapDirection,
                pinToChat,
                (int) Math.round(originChatTop * fy),
                spacing,
                manualPin,
                keepAutoPin);
    }
}
