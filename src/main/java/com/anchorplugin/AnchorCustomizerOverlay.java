/*
 * Copyright (c) 2024, Car_role
 * All rights reserved.
 */
package com.anchorplugin;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

public class AnchorCustomizerOverlay extends Overlay {
    // Colors
    private static final Color ANCHOR_BORDER_COLOR = Color.CYAN;
    private static final Color ANCHOR_FILL_COLOR = new Color(0, 255, 255, 20);
    private static final Color ANCHOR_DRAGGING_COLOR = Color.GREEN;
    private static final Color ANCHOR_DRAGGING_FILL_COLOR = new Color(0, 255, 0, 40);
    private static final Color RESIZE_HANDLE_COLOR = Color.WHITE;

    @Inject
    private Client client;

    private final AnchorCustomizerPlugin plugin;

    @Inject
    public AnchorCustomizerOverlay(AnchorCustomizerPlugin plugin) {
        this.plugin = plugin;
        setPosition(OverlayPosition.DYNAMIC);
        setLayer(OverlayLayer.ABOVE_WIDGETS);
        setPriority(100.0f); // High priority
        setDragTargetable(true); // Allow other overlays to be dragged onto this
    }

    @Override
    public boolean onDrag(Overlay other) {
        // Called when another overlay is dragged onto this overlay
        // This is how we capture overlays without reflection
        plugin.onOverlayDragged(other);
        return false; // Don't consume the event, let normal drag behavior continue
    }

    @Override
    public Dimension render(Graphics2D graphics) {
        if (!plugin.isOverlaysVisible()) {
            return null;
        }

        graphics.setStroke(new BasicStroke(2));

        // Get dragging state
        AnchorRegion draggingAnchor = null;
        AnchorInputListener inputListener = plugin.getInputListener();
        if (inputListener != null && inputListener.isDragging()) {
            draggingAnchor = inputListener.getDraggedAnchor();
        }

        net.runelite.api.Point mouseCanvasPos = client.getMouseCanvasPosition();
        java.awt.Point mouseAwt = new java.awt.Point(mouseCanvasPos.getX(), mouseCanvasPos.getY());

        // Highlights/resize handles light up for the user's configured drag hotkey (not a
        // hardcoded Alt), so they match whatever key actually edits — e.g. if the drag hotkey
        // is "g", g shows the anchors. Mirrors the drag detection in AnchorInputListener.
        boolean editActive = plugin.isDragHotkeyActive();

        List<AnchorRegion> regions = plugin.getAnchorRegions();

        // Hover visuals follow the pick path: only the region a click would actually hit
        // (topmost unlocked under the cursor) lights up — overlapped regions beneath it
        // and locked regions stay at their resting style. Reuses this frame's snapshot.
        AnchorRegion hoverTarget = inputListener != null ? inputListener.pickTopAnchorAt(mouseAwt, regions) : null;

        // Draw in REVERSE list order so the panel list reads top-down as the layer
        // stack: index 0 is drawn last and therefore renders on top of everything else.
        for (int i = regions.size() - 1; i >= 0; i--) {
            AnchorRegion region = regions.get(i);
            if (region.isDisabled()) {
                continue;
            }
            boolean isDraggingThis = draggingAnchor != null && draggingAnchor.getId() == region.getId();
            boolean isHovering = hoverTarget != null && hoverTarget.getId() == region.getId();

            drawAnchorRegion(graphics, region, isDraggingThis, isHovering, editActive);
        }

        // Pin line: where the box is pinned — or, during a drag, where it will be pinned
        // when dropped (the plugin picks the nearest corner / edge / centre on drop
        // unless the user set the pin by hand). Shown for the dragged box, else for the
        // box under the pointer while the edit hotkey is held.
        if (plugin.getConfig().showPinIndicator()) {
            AnchorRegion shown = draggingAnchor != null ? draggingAnchor : (editActive ? hoverTarget : null);
            // A chat-pinned box follows the chatbox vertically, not this pin: no line.
            if (shown != null && !shown.isDisabled() && !shown.isPinToChat()) {
                AnchorConstraint pin = draggingAnchor != null
                        ? plugin.pinIfDroppedNow(shown)
                        : (shown.getConstraint() != null ? shown.getConstraint() : AnchorConstraint.TOP_LEFT);
                drawPinIndicator(graphics, shown.getBounds(), pin,
                        draggingAnchor != null ? ANCHOR_DRAGGING_COLOR : Color.YELLOW);
            }
        }

        return null;
    }

    // Marker size and how far it sits in from the canvas edge so it is never cut off.
    private static final int PIN_DOT_RADIUS = 2;
    private static final int PIN_DOT_INSET = 5;
    // The pin line is a hint, not a part of the layout: small dots, partly see-through,
    // so a long line across the game view does not draw the eye away from the box.
    private static final int PIN_LINE_ALPHA = 200;
    private static final BasicStroke PIN_LINE_STROKE = new BasicStroke(2f, BasicStroke.CAP_ROUND,
            BasicStroke.JOIN_ROUND, 1f, new float[] { 0.1f, 6f }, 0f);

    /**
     * A dotted line from the box's corner / edge midpoint / centre to the matching point
     * of the game window, with a small dot on the window's point.
     */
    private void drawPinIndicator(Graphics2D graphics, Rectangle box, AnchorConstraint pin, Color color) {
        Rectangle canvas = plugin.getViewportBounds();
        if (canvas == null || canvas.width <= 0 || canvas.height <= 0) {
            return;
        }
        paintPinIndicator(graphics, pin.boxPoint(box),
                pin.canvasPoint(canvas.width, canvas.height, PIN_DOT_INSET), color);
    }

    static void paintPinIndicator(Graphics2D graphics, java.awt.Point from, java.awt.Point to, Color color) {
        java.awt.Stroke oldStroke = graphics.getStroke();
        Object oldHint = graphics.getRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING);
        graphics.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), PIN_LINE_ALPHA));
        graphics.setStroke(PIN_LINE_STROKE);
        // Drawn from the window's point, so the dots stay still there while the box is dragged.
        graphics.drawLine(to.x, to.y, from.x, from.y);
        graphics.fillOval(to.x - PIN_DOT_RADIUS, to.y - PIN_DOT_RADIUS, 2 * PIN_DOT_RADIUS + 1, 2 * PIN_DOT_RADIUS + 1);
        graphics.setStroke(oldStroke);
        graphics.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                oldHint != null ? oldHint : java.awt.RenderingHints.VALUE_ANTIALIAS_DEFAULT);
    }

    private void drawAnchorRegion(Graphics2D graphics, AnchorRegion region, boolean isDragging, boolean isHovering,
            boolean editActive) {
        // Locked regions are click-through (never the hover/pick target, never dragged),
        // so they always render at the resting style plus a lock glyph under the label.
        boolean locked = region.isLocked();

        // Only show yellow highlight if dragging OR (hovering AND the edit hotkey is held).
        // If just hovering without the hotkey, show standard border (Cyan).
        boolean showHighlight = !locked && (isDragging || (isHovering && editActive));

        Color borderColor = showHighlight ? (isDragging ? ANCHOR_DRAGGING_COLOR : Color.YELLOW) : ANCHOR_BORDER_COLOR;
        Color fillColor = isDragging ? ANCHOR_DRAGGING_FILL_COLOR : ANCHOR_FILL_COLOR;

        Rectangle bounds = region.getBounds();

        // Fill
        graphics.setColor(fillColor);
        graphics.fill(bounds);

        // Border
        graphics.setColor(borderColor);
        graphics.draw(bounds);

        // Label
        String label = region.getName();
        int textWidth = graphics.getFontMetrics().stringWidth(label);
        int textX = bounds.x + (bounds.width - textWidth) / 2;
        int textY = bounds.y + bounds.height / 2 + 5;

        graphics.setColor(Color.WHITE);
        graphics.drawString(label, textX, textY);

        // Lock glyph centered below the label, in the same color as the anchor border.
        if (locked) {
            drawLockIcon(graphics, bounds.x + bounds.width / 2, textY + 5, borderColor);
        }

        // Draw resize handles if (hovering AND the edit hotkey is held) or dragging.
        if (!locked && ((isHovering && editActive) || isDragging)) {
            drawResizeHandles(graphics, bounds);
        }
    }

    /**
     * Tiny padlock: an arc shackle over a filled body, centered horizontally on
     * {@code cx} with the shackle's top at {@code topY}.
     */
    private void drawLockIcon(Graphics2D graphics, int cx, int topY, Color color) {
        // bodyW is odd so fillRect(cx - bodyW/2, ..) spans symmetrically around cx —
        // at 8 wide the body sat 1px short on the right relative to the shackle.
        final int bodyW = 9;
        final int bodyH = 6;
        final int shackleW = 6;
        final int shackleH = 6;

        graphics.setColor(color);
        // Shackle (upper half-circle), overlapping the body slightly so they connect.
        graphics.drawArc(cx - shackleW / 2, topY, shackleW, shackleH, 0, 180);
        // Body
        graphics.fillRect(cx - bodyW / 2, topY + shackleH / 2 + 1, bodyW, bodyH);
    }

    private void drawResizeHandles(Graphics2D graphics, Rectangle bounds) {
        int size = 6;
        int half = size / 2;

        graphics.setColor(RESIZE_HANDLE_COLOR);

        // Corners
        graphics.fillRect(bounds.x - half, bounds.y - half, size, size); // TL
        graphics.fillRect(bounds.x + bounds.width - half, bounds.y - half, size, size); // TR
        graphics.fillRect(bounds.x - half, bounds.y + bounds.height - half, size, size); // BL
        graphics.fillRect(bounds.x + bounds.width - half, bounds.y + bounds.height - half, size, size); // BR

        // Sides
        graphics.fillRect(bounds.x + bounds.width / 2 - half, bounds.y - half, size, size); // Top
        graphics.fillRect(bounds.x + bounds.width / 2 - half, bounds.y + bounds.height - half, size, size); // Bottom
        graphics.fillRect(bounds.x - half, bounds.y + bounds.height / 2 - half, size, size); // Left
        graphics.fillRect(bounds.x + bounds.width - half, bounds.y + bounds.height / 2 - half, size, size); // Right
    }
}
