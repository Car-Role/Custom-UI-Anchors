/*
 * Copyright (c) 2024, Car_role
 * All rights reserved.
 */
package com.anchorplugin;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Toolkit;
import java.util.List;
import java.util.function.Consumer;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListModel;
import javax.swing.DropMode;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.TransferHandler;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PluginPanel;

public class AnchorCustomizerPanel extends PluginPanel {
    private final AnchorCustomizerPlugin plugin;
    private final DefaultListModel<AnchorRegion> listModel = new DefaultListModel<>();
    private final JList<AnchorRegion> regionList;

    // Properties Panel
    private final JPanel propertiesPanel;
    private final JTextField nameField;
    private final JSpinner xSpinner;
    private final JSpinner ySpinner;
    private final JSpinner widthSpinner;
    private final JSpinner heightSpinner;
    // "Pin box to window": a 3x3 arrow grid for the pin, and above it the two-part
    // switch Automatic / Manual. Together they show the state and are the way to change
    // it. The pin's name is written out next to the label.
    private final ArrowGridPicker<AnchorConstraint> pinPicker;
    private final JToggleButton pinAutomaticButton;
    private final JToggleButton pinManualButton;
    private final JLabel pinNameLabel;
    private final ArrowGridPicker<AnchorAlignment> alignmentPicker;
    private final JComboBox<AnchorStacking> stackingComboBox;
    private final JLabel fillLabel;
    private final JComboBox<AnchorFillDirection> fillDirectionComboBox;
    private final JLabel wrapLabel;
    private final JComboBox<AnchorFillDirection> wrapDirectionComboBox;
    private final JComboBox<Integer> spacingComboBox;
    // Spacing choices: "Default" (follow the global setting) then 0..MAX_SPACING px,
    // matching the global Stack spacing range.
    private static final int DEFAULT_SPACING = -1;
    private static final int MAX_SPACING = 20;
    private final JCheckBox pinToChatCheckBox;

    // Width of the clickable padlock zone at the right edge of each list row.
    private static final int LOCK_ZONE_WIDTH = 28;
    // Width of the clickable on/off switch zone, to the left of the padlock zone.
    private static final int ENABLE_ZONE_WIDTH = 30;

    private AnchorRegion selectedRegion;
    private boolean isUpdating = false;
    // The name the plugin last put in the name field. Different text there = the user is typing.
    private String shownName = "";

    // "Restore old layout" submenu; only shown when there are old layouts to restore.
    private final javax.swing.JMenu restoreMenu;

    public AnchorCustomizerPanel(AnchorCustomizerPlugin plugin) {
        super();
        this.plugin = plugin;

        setLayout(new BorderLayout());
        setBackground(ColorScheme.DARK_GRAY_COLOR);

        // --- List Panel ---
        JPanel listContainer = new JPanel(new BorderLayout());
        listContainer.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        listContainer.setBorder(new EmptyBorder(10, 10, 10, 10));

        // Visibility is now automatic (Panel Open OR Alt Held)
        JPanel topControlPanel = new JPanel(new BorderLayout());
        topControlPanel.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        // topControlPanel.setBorder(new EmptyBorder(0, 0, 10, 0));

        // Clipboard export/import of the whole layout (GitHub issue #23); all logic
        // lives in the plugin, these are just the UI entry points. One button with a
        // menu: two side-by-side buttons didn't fit the sidebar width, which hid Import.
        JPanel ioPanel = new JPanel(new FlowLayout(FlowLayout.CENTER));
        ioPanel.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        JPopupMenu ioMenu = new JPopupMenu();
        JMenuItem exportItem = new JMenuItem("Export layout");
        exportItem.setToolTipText("Copy all anchors and overlay assignments to the clipboard as JSON.");
        exportItem.addActionListener(e -> exportLayout());
        JMenuItem importItem = new JMenuItem("Import layout");
        importItem.setToolTipText("Replace all anchors and overlay assignments with a layout JSON on the clipboard.");
        importItem.addActionListener(e -> importLayout());
        // Old layouts: the per-monitor layouts of older plugin versions, and the layout
        // replaced by the last restore. Filled by updateOldLayouts.
        restoreMenu = new javax.swing.JMenu("Restore old layout");
        restoreMenu.setToolTipText("<html>Older versions kept a separate layout for each monitor. The plugin now uses<br>"
                + "one layout everywhere; the others are kept here so you can bring one back.</html>");
        restoreMenu.setVisible(false);
        ioMenu.add(exportItem);
        ioMenu.add(importItem);
        ioMenu.add(restoreMenu);
        JButton ioButton = new JButton("Export / Import");
        ioButton.setToolTipText("Copy your layout to the clipboard, or load one from it.");
        ioButton.addActionListener(e -> ioMenu.show(ioButton, 0, ioButton.getHeight()));
        ioPanel.add(ioButton);
        topControlPanel.add(ioPanel, BorderLayout.CENTER);

        listContainer.add(topControlPanel, BorderLayout.NORTH);

        regionList = new JList<AnchorRegion>(listModel) {
            // The switch and the padlock of a row each have their own tooltip.
            @Override
            public String getToolTipText(java.awt.event.MouseEvent e) {
                int zone = rowZone(e.getPoint());
                if (zone == ZONE_LOCK) {
                    return "Lock or unlock this anchor. A locked anchor can't be moved or resized on the canvas.";
                }
                if (zone == ZONE_ENABLE) {
                    return "<html>Turn this anchor on or off.<br>Off: the box is hidden. Its overlays stay where they are, "
                            + "but no longer follow the box.<br>The plugin remembers them. Turn the anchor on again and they "
                            + "go back into the box.</html>";
                }
                int row = locationToIndex(e.getPoint());
                if (row >= 0 && row < listModel.size() && getCellBounds(row, row).contains(e.getPoint())) {
                    // The row shortens a long name, so the tooltip starts with the whole name.
                    String name = listModel.get(row).getName().replace("&", "&amp;").replace("<", "&lt;");
                    return "<html><b>" + name + "</b><br>" + super.getToolTipText(e).substring("<html>".length());
                }
                return super.getToolTipText(e);
            }

            // A long name is shortened ("..."). Without this the row got wider than the side
            // panel, and the switch and the padlock of every row were out of view.
            @Override
            public boolean getScrollableTracksViewportWidth() {
                return true;
            }
        };
        regionList.setCellRenderer(new AnchorRegionListRenderer());
        regionList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        regionList.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        regionList.setToolTipText(
                "<html>Drag a row to change the order. When boxes overlap, the one higher in the list is<br>"
                        + "drawn on top, and a click picks it first. New anchors are added at the bottom.<br>"
                        + "Use the switch to turn an anchor on or off, and the padlock to lock it.</html>");

        // Click-to-toggle: a click on the padlock at the right edge of a row flips that
        // anchor's lock, and a click on the switch next to it turns the anchor on or off
        // (GitHub issue #18: an anchor that is off is hidden and click-through on the
        // canvas, and its overlays float free until it is on again). Uses mouseClicked
        // (press+release without movement) so starting a reorder drag from an icon
        // doesn't also toggle it.
        regionList.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                int zone = rowZone(e.getPoint());
                if (zone == ZONE_NONE) {
                    return;
                }
                AnchorRegion region = listModel.get(regionList.locationToIndex(e.getPoint()));
                // Immediate EDT write for instant visual feedback (volatile booleans,
                // no geometry/list mutation involved), then persist via the client
                // thread. No origin rebaseline needed — geometry is untouched.
                if (zone == ZONE_LOCK) {
                    region.setLocked(!region.isLocked());
                    plugin.saveRegionsFromAnyThread();
                } else {
                    plugin.setAnchorDisabled(region, !region.isDisabled());
                }
                regionList.repaint();
            }
        });

        // Drag-and-drop reordering: list order IS the layer stack (index 0 = topmost).
        regionList.setDragEnabled(true);
        regionList.setDropMode(DropMode.INSERT);
        regionList.setTransferHandler(new ListReorderHandler());

        regionList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !isUpdating) {
                // Route through the plugin so the selected region id is persisted (Fix SEL).
                // plugin.selectAnchor schedules our setSelectedRegion back on the EDT, which
                // is a no-op if the selection is already where we set it here.
                plugin.selectAnchor(regionList.getSelectedValue());
            }
        });

        JScrollPane scrollPane = new JScrollPane(regionList);
        scrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPane.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        listContainer.add(scrollPane, BorderLayout.CENTER);

        JButton addButton = new JButton("Add New Region Anchor");
        addButton.setToolTipText("<html>Make a new anchor box. You see it in the game after you log in.<br>"
                + "Hold the RuneLite drag hotkey (normally Alt) to drag the box, or to drag overlays into it.</html>");
        addButton.addActionListener(e -> {
            plugin.createNewAnchor();
            // Plugin will trigger updateList()
        });

        JPanel btnPanel = new JPanel(new FlowLayout(FlowLayout.CENTER));
        btnPanel.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        btnPanel.add(addButton);
        listContainer.add(btnPanel, BorderLayout.SOUTH);

        add(listContainer, BorderLayout.NORTH);

        // --- Properties Panel ---
        propertiesPanel = new JPanel();
        propertiesPanel.setLayout(new GridBagLayout());
        propertiesPanel.setBackground(ColorScheme.DARK_GRAY_COLOR);
        propertiesPanel.setBorder(BorderFactory.createTitledBorder("Properties"));
        propertiesPanel.setVisible(false);

        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(4, 4, 4, 4);
        c.weightx = 1;
        c.gridx = 0;
        c.gridy = 0;

        // Name
        JLabel nameLabel = new JLabel("Name:");
        nameLabel.setToolTipText("The name of this anchor. It is shown in the list above and on the box in the game.");
        propertiesPanel.add(nameLabel, c);
        c.gridy++;
        nameField = new JTextField();
        nameField.setToolTipText(nameLabel.getToolTipText());
        nameField.addActionListener(e -> commitName());
        nameField.addFocusListener(new java.awt.event.FocusAdapter() {
            public void focusLost(java.awt.event.FocusEvent evt) {
                commitName();
            }
        });
        propertiesPanel.add(nameField, c);

        // ---- Box position: where the box is, and what it follows -------------------
        c.gridy++;
        propertiesPanel.add(sectionHeader("Box position",
                "Where this box is in the game window, and what it follows when the window changes."), c);

        // Pin (the anchor's constraint). The label row also names the pin in words.
        c.gridy++;
        String pinTip = "<html>The corner or side of the game window this box stays next to.<br>"
                + "When the window size changes, the box keeps its distance to it.<br><br>"
                + "<b>Automatic</b>: the plugin picks the nearest corner or side each time you move the box.<br>"
                + "When you change your layout but leave a box with UI in it where it is, the plugin<br>"
                + "keeps the pin of that box after the session (Manual). Click Automatic here and it stays automatic.<br><br>"
                + "<b>Manual</b>: the pin stays where it is until you change it here.<br>"
                + "Click an arrow to pick the pin yourself.<br><br>"
                + "This does not move the things inside the box. For that, use <b>Align items in box</b>.</html>";
        JPanel pinLabelRow = new JPanel(new BorderLayout());
        pinLabelRow.setBackground(ColorScheme.DARK_GRAY_COLOR);
        JLabel pinLabel = new JLabel("Pin box to window:");
        pinLabel.setToolTipText(pinTip);
        pinNameLabel = new JLabel();
        pinNameLabel.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
        pinNameLabel.setToolTipText(pinTip);
        pinLabelRow.add(pinLabel, BorderLayout.WEST);
        pinLabelRow.add(pinNameLabel, BorderLayout.EAST);
        propertiesPanel.add(pinLabelRow, c);

        // Automatic / Manual: the state of the pin, and the way to change it.
        c.gridy++;
        JPanel pinModeRow = new JPanel(new GridLayout(1, 2, 2, 0));
        pinModeRow.setBackground(ColorScheme.DARK_GRAY_COLOR);
        pinModeRow.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 2));
        pinAutomaticButton = new JToggleButton("Automatic");
        pinAutomaticButton.setToolTipText("<html>The plugin picks the nearest corner or side each time you move the box.<br>"
                + "The dimmed arrow below shows the pin it has now.</html>");
        pinManualButton = new JToggleButton("Manual");
        pinManualButton.setToolTipText("<html>The pin stays where it is until you change it.<br>"
                + "Click an arrow below to pick a different pin.</html>");
        ButtonGroup pinModeGroup = new ButtonGroup();
        for (JToggleButton b : new JToggleButton[] { pinAutomaticButton, pinManualButton }) {
            b.setFocusPainted(false);
            b.setMargin(new Insets(3, 4, 3, 4));
            // RuneLite's look and feel (FlatLaf) uses its own text colour for a selected
            // toggle button, which is hard to read on orange. Ask it for black.
            b.putClientProperty("FlatLaf.style", "selectedForeground: #000000");
            pinModeGroup.add(b);
            pinModeRow.add(b);
            b.addActionListener(e -> {
                if (isUpdating) return;
                showPinMode();
                savePin();
            });
        }
        propertiesPanel.add(pinModeRow, c);

        c.gridy++;
        AnchorConstraint[] pinGrid = {
                AnchorConstraint.TOP_LEFT, AnchorConstraint.TOP_CENTER, AnchorConstraint.TOP_RIGHT,
                AnchorConstraint.CENTER_LEFT, AnchorConstraint.CENTER, AnchorConstraint.CENTER_RIGHT,
                AnchorConstraint.BOTTOM_LEFT, AnchorConstraint.BOTTOM_CENTER, AnchorConstraint.BOTTOM_RIGHT,
        };
        String[] pinCellTips = {
                "Pin the box to the top-left corner of the game window.",
                "Pin the box to the top side, horizontally centered.",
                "Pin the box to the top-right corner of the game window.",
                "Pin the box to the left side, vertically centered.",
                "Pin the box to the center of the game window.",
                "Pin the box to the right side, vertically centered.",
                "Pin the box to the bottom-left corner of the game window.",
                "Pin the box to the bottom side, horizontally centered.",
                "Pin the box to the bottom-right corner of the game window.",
        };
        pinPicker = new ArrowGridPicker<>(pinGrid, pinCellTips);
        pinPicker.setToolTipText(pinTip);
        // onChange only fires for a user click (not for setSelectedValue): a pin picked
        // by hand is manual, and the plugin does not re-pin that anchor.
        pinPicker.setOnChange(v -> {
            if (isUpdating) return;
            pinManualButton.setSelected(true);
            showPinMode();
            savePin();
        });
        propertiesPanel.add(pinPicker, c);

        // Pin-to-chat toggle (GitHub issue #17)
        c.gridy++;
        pinToChatCheckBox = new JCheckBox("Pin vertically to chatbox");
        pinToChatCheckBox.setBackground(ColorScheme.DARK_GRAY_COLOR);
        pinToChatCheckBox.setToolTipText(
                "<html>The box moves up and down with the top of the chatbox, so it stays above the chat<br>"
                        + "when the chat opens or closes. Left and right, the box still follows Pin box to window.<br>"
                        + "This does nothing for a box that holds the chatbox itself.</html>");
        pinToChatCheckBox.addActionListener(e -> {
            final boolean on = pinToChatCheckBox.isSelected();
            edit(r -> r.setPinToChat(on));
        });
        propertiesPanel.add(pinToChatCheckBox, c);

        // Position
        c.gridy++;
        JPanel posPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        posPanel.setBackground(ColorScheme.DARK_GRAY_COLOR);
        String posTooltip = "<html>Where the box is now: its top-left corner, in pixels from the top-left<br>"
                + "of the game window. Positive X goes right, positive Y goes down.</html>";
        xSpinner = createSpinner(-50000, AnchorRegion::setX);
        xSpinner.setToolTipText(posTooltip);
        ySpinner = createSpinner(-50000, AnchorRegion::setY);
        ySpinner.setToolTipText(posTooltip);
        JLabel xLabel = new JLabel("X: ");
        xLabel.setToolTipText(posTooltip);
        JLabel yLabel = new JLabel("  Y: ");
        yLabel.setToolTipText(posTooltip);
        posPanel.add(xLabel);
        posPanel.add(xSpinner);
        posPanel.add(yLabel);
        posPanel.add(ySpinner);
        propertiesPanel.add(posPanel, c);

        // Size
        c.gridy++;
        JPanel sizePanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        sizePanel.setBackground(ColorScheme.DARK_GRAY_COLOR);
        String sizeTooltip = "Width and height of the anchor box, in pixels.";
        widthSpinner = createSpinner(AnchorRegion.MIN_SIZE, AnchorRegion::setWidth);
        widthSpinner.setToolTipText(sizeTooltip);
        heightSpinner = createSpinner(AnchorRegion.MIN_SIZE, AnchorRegion::setHeight);
        heightSpinner.setToolTipText(sizeTooltip);
        JLabel wLabel = new JLabel("W: ");
        wLabel.setToolTipText(sizeTooltip);
        JLabel hLabel = new JLabel("  H: ");
        hLabel.setToolTipText(sizeTooltip);
        sizePanel.add(wLabel);
        sizePanel.add(widthSpinner);
        sizePanel.add(hLabel);
        sizePanel.add(heightSpinner);
        propertiesPanel.add(sizePanel, c);

        // ---- Items in box: how the UI inside the box is arranged --------------------
        c.gridy++;
        propertiesPanel.add(sectionHeader("Items in box",
                "How the UI you put in this box is arranged inside it."), c);

        // Alignment picker (3x3 grid)
        c.gridy++;
        JLabel alignLabel = new JLabel("Align items in box:");
        alignLabel.setToolTipText(
                "<html>The corner or side of this box that the items inside it line up against.<br><br>"
                        + "This does not move the box. For that, use <b>Pin box to window</b>.</html>");
        propertiesPanel.add(alignLabel, c);
        c.gridy++;
        AnchorAlignment[] alignGrid = {
                AnchorAlignment.TOP_LEFT, AnchorAlignment.TOP_CENTER, AnchorAlignment.TOP_RIGHT,
                AnchorAlignment.CENTER_LEFT, AnchorAlignment.CENTER, AnchorAlignment.CENTER_RIGHT,
                AnchorAlignment.BOTTOM_LEFT, AnchorAlignment.BOTTOM_CENTER, AnchorAlignment.BOTTOM_RIGHT,
        };
        String[] alignCellTips = {
                "Line the items up against the top-left of this box.",
                "Line the items up against the top, horizontally centered.",
                "Line the items up against the top-right of this box.",
                "Line the items up against the left, vertically centered.",
                "Put the items in the center of this box.",
                "Line the items up against the right, vertically centered.",
                "Line the items up against the bottom-left of this box.",
                "Line the items up against the bottom, horizontally centered.",
                "Line the items up against the bottom-right of this box.",
        };
        alignmentPicker = new ArrowGridPicker<>(alignGrid, alignCellTips);
        alignmentPicker.setToolTipText(alignLabel.getToolTipText());
        alignmentPicker.setOnChange(v -> edit(r -> r.setAlignment(v != null ? v : AnchorAlignment.CENTER)));
        propertiesPanel.add(alignmentPicker, c);

        // Stacking
        c.gridy++;
        JLabel stackingLabel = new JLabel("Stacking:");
        stackingLabel.setToolTipText(
                "<html>How the overlays in this box are arranged.<br>"
                        + "<b>Vertical</b>: from top to bottom.<br><b>Horizontal</b>: from left to right.<br>"
                        + "<b>Fill-Horizontal</b>: in rows. A new row starts when the box is full.<br>"
                        + "<b>Fill-Vertical</b>: in columns. A new column starts when the box is full.</html>");
        propertiesPanel.add(stackingLabel, c);
        c.gridy++;
        stackingComboBox = new JComboBox<>(AnchorStacking.values());
        stackingComboBox.setToolTipText(stackingLabel.getToolTipText());
        stackingComboBox.setRenderer(new DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                setText(value instanceof AnchorStacking ? ((AnchorStacking) value).label() : "");
                return this;
            }
        });
        // Listener attached after fillDirectionComboBox is constructed below (the
        // callback touches it, and a blank final can't be captured before assignment).
        propertiesPanel.add(stackingComboBox, c);

        // Fill direction (GitHub issue #24): only shown for the wrapping fill modes.
        c.gridy++;
        fillLabel = new JLabel("Fill direction:");
        fillLabel.setToolTipText(
                "<html>At which end of the box the first overlay goes.<br>"
                        + "Fill-Horizontal: left to right or right to left.<br>"
                        + "Fill-Vertical: top to bottom or bottom to top.</html>");
        propertiesPanel.add(fillLabel, c);
        c.gridy++;
        fillDirectionComboBox = new JComboBox<>(AnchorFillDirection.values());
        fillDirectionComboBox.setToolTipText(fillLabel.getToolTipText());
        // The labels are axis-specific, so they follow whichever stacking mode is
        // currently shown in the stacking combo.
        fillDirectionComboBox.setRenderer(new DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                AnchorStacking s = (AnchorStacking) stackingComboBox.getSelectedItem();
                setText(value instanceof AnchorFillDirection
                        ? ((AnchorFillDirection) value).label(s != null ? s : AnchorStacking.FILL_HORIZONTAL)
                        : "");
                return this;
            }
        });
        fillDirectionComboBox.addActionListener(e -> {
            final AnchorFillDirection picked = (AnchorFillDirection) fillDirectionComboBox.getSelectedItem();
            edit(r -> r.setFillDirection(picked != null ? picked : AnchorFillDirection.FORWARD));
        });
        propertiesPanel.add(fillDirectionComboBox, c);

        // Wrap direction (GitHub issue #24): the cross axis — which way new
        // rows/columns are added once the first is full. Same visibility rule.
        c.gridy++;
        wrapLabel = new JLabel("Wrap direction:");
        wrapLabel.setToolTipText(
                "<html>On which side a new row or column is added when the first one is full.<br>"
                        + "Fill-Horizontal: rows top to bottom or bottom to top.<br>"
                        + "Fill-Vertical: columns left to right or right to left.</html>");
        propertiesPanel.add(wrapLabel, c);
        c.gridy++;
        wrapDirectionComboBox = new JComboBox<>(AnchorFillDirection.values());
        wrapDirectionComboBox.setToolTipText(wrapLabel.getToolTipText());
        wrapDirectionComboBox.setRenderer(new DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                AnchorStacking s = (AnchorStacking) stackingComboBox.getSelectedItem();
                setText(value instanceof AnchorFillDirection
                        ? ((AnchorFillDirection) value).wrapLabel(s != null ? s : AnchorStacking.FILL_HORIZONTAL)
                        : "");
                return this;
            }
        });
        wrapDirectionComboBox.addActionListener(e -> {
            final AnchorFillDirection picked = (AnchorFillDirection) wrapDirectionComboBox.getSelectedItem();
            edit(r -> r.setWrapDirection(picked != null ? picked : AnchorFillDirection.FORWARD));
        });
        propertiesPanel.add(wrapDirectionComboBox, c);

        // Per-anchor spacing (GitHub issue #30): the gap between items stacked in this
        // box. "Default" follows the global Stack spacing setting.
        c.gridy++;
        JLabel spacingLabel = new JLabel("Spacing:");
        spacingLabel.setToolTipText("<html>The gap between the items in this box, in pixels.<br>"
                + "Default uses the Stack spacing setting of the plugin.<br>"
                + "0 leaves no gap, so a click cannot fall between two items.</html>");
        propertiesPanel.add(spacingLabel, c);
        c.gridy++;
        Integer[] spacingChoices = new Integer[MAX_SPACING + 2];
        spacingChoices[0] = DEFAULT_SPACING;
        for (int i = 0; i <= MAX_SPACING; i++) {
            spacingChoices[i + 1] = i;
        }
        spacingComboBox = new JComboBox<>(spacingChoices);
        spacingComboBox.setToolTipText(spacingLabel.getToolTipText());
        spacingComboBox.setRenderer(new DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                int v = value instanceof Integer ? (Integer) value : DEFAULT_SPACING;
                setText(v == DEFAULT_SPACING
                        ? "Default (" + plugin.getConfig().stackSpacing() + " px)"
                        : v + " px");
                return this;
            }
        });
        spacingComboBox.addActionListener(e -> {
            final Integer picked = (Integer) spacingComboBox.getSelectedItem();
            edit(r -> r.setSpacing(picked == null || picked == DEFAULT_SPACING ? null : picked));
        });
        propertiesPanel.add(spacingComboBox, c);

        // Switching stacking mode flips the fill/wrap axis labels and may
        // hide/show the controls entirely; refresh both before saving.
        stackingComboBox.addActionListener(e -> {
            if (isUpdating) return;
            updateFillDirectionVisibility();
            fillDirectionComboBox.repaint();
            wrapDirectionComboBox.repaint();
            final AnchorStacking picked = (AnchorStacking) stackingComboBox.getSelectedItem();
            edit(r -> r.setStacking(picked));
        });

        // Delete Button
        c.gridy++;
        JButton deleteButton = new JButton("Delete Region Anchor");
        deleteButton.setToolTipText("Delete this anchor for good. The overlays in it stay where they are and no longer follow a box.");
        deleteButton.setBackground(Color.RED.darker());
        deleteButton.setForeground(Color.WHITE);
        deleteButton.addActionListener(e -> deleteSelectedRegion());
        propertiesPanel.add(deleteButton, c);

        add(propertiesPanel, BorderLayout.CENTER);
        add(buildSupportPanel(), BorderLayout.SOUTH);
    }

    /**
     * The state of the pin in words: "Automatic: bottom right" (the plugin picks; that
     * is the pin it has now) or "Manual: bottom left" (the pin stays).
     */
    static String pinStateText(boolean manual, AnchorConstraint pin) {
        String name = (pin != null ? pin : AnchorConstraint.TOP_LEFT).label().toLowerCase();
        return (manual ? "Manual: " : "Automatic: ") + name;
    }

    /**
     * Paint Automatic / Manual and the pin grid for the mode that is selected now.
     * Automatic: the pin's arrow is dimmed, because the plugin can change it.
     */
    private void showPinMode() {
        boolean manual = pinManualButton.isSelected();
        for (JToggleButton b : new JToggleButton[] { pinAutomaticButton, pinManualButton }) {
            b.setBackground(b.isSelected() ? ColorScheme.BRAND_ORANGE : ColorScheme.DARKER_GRAY_COLOR);
            b.setForeground(b.isSelected() ? Color.BLACK : Color.WHITE);
        }
        pinPicker.setSoftSelection(!manual);
        AnchorConstraint pin = pinPicker.getSelectedValue();
        pinNameLabel.setText(pin != null ? pin.label().toLowerCase() : "");
        String state = pinStateText(manual, pin);
        pinAutomaticButton.getAccessibleContext().setAccessibleDescription(state);
        pinManualButton.getAccessibleContext().setAccessibleDescription(state);
    }

    private static final int ZONE_NONE = 0;
    private static final int ZONE_ENABLE = 1;
    private static final int ZONE_LOCK = 2;

    /** Which clickable part of a list row is at this point: the switch, the padlock, or none. */
    private int rowZone(java.awt.Point p) {
        int idx = regionList.locationToIndex(p);
        if (idx < 0 || idx >= listModel.size()) {
            return ZONE_NONE;
        }
        java.awt.Rectangle cell = regionList.getCellBounds(idx, idx);
        if (cell == null || !cell.contains(p)) {
            return ZONE_NONE;
        }
        int fromRight = cell.x + cell.width - p.x;
        if (fromRight <= LOCK_ZONE_WIDTH) {
            return ZONE_LOCK;
        }
        return fromRight <= LOCK_ZONE_WIDTH + ENABLE_ZONE_WIDTH ? ZONE_ENABLE : ZONE_NONE;
    }

    /** A group title inside the properties: a line above it, and bold text. */
    private static JLabel sectionHeader(String title, String tooltip) {
        JLabel header = new JLabel(title);
        header.setFont(header.getFont().deriveFont(java.awt.Font.BOLD));
        header.setForeground(Color.WHITE);
        header.setToolTipText(tooltip);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ColorScheme.MEDIUM_GRAY_COLOR),
                new EmptyBorder(6, 0, 0, 0)));
        return header;
    }

    /** "Having a problem?" section: copy diagnostics, report on GitHub, open the logs folder. */
    private JPanel buildSupportPanel() {
        JPanel support = new JPanel(new GridLayout(0, 1, 0, 4));
        support.setBackground(ColorScheme.DARK_GRAY_COLOR);
        support.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("Having a problem?"), new EmptyBorder(2, 4, 4, 4)));

        JButton copyButton = new JButton("Copy diagnostics");
        copyButton.setToolTipText("<html>Shows a report of your setup to copy into a GitHub issue: versions, monitors,<br>"
                + "settings, enabled plugins, your anchors and anchored UI, and recent events.<br>"
                + "Your account name and folders are left out. Nothing is sent anywhere.</html>");
        copyButton.addActionListener(e -> showDiagnostics());

        JButton reportButton = new JButton("Report issue on GitHub");
        reportButton.setToolTipText("<html>Copies the diagnostics and opens the GitHub bug form in your browser.<br>"
                + "Nothing is posted until you submit the form.</html>");
        reportButton.addActionListener(e -> reportIssue());

        JButton logsButton = new JButton("Copy logs folder path");
        logsButton.setToolTipText("Copies where RuneLite keeps client.log, so you can open it and attach the file to your issue.");
        logsButton.addActionListener(e -> copyLogsFolderPath());

        support.add(copyButton);
        support.add(reportButton);
        support.add(logsButton);
        return support;
    }

    /**
     * Plugin Hub plugins may not open folders (process execution isn't allowed) and
     * should keep away from file APIs, so copy RuneLite's standard logs location as
     * plain text and tell the user where to paste it.
     */
    private void copyLogsFolderPath() {
        String os = System.getProperty("os.name", "").toLowerCase();
        boolean windows = os.contains("win");
        String path = windows ? "%USERPROFILE%\\.runelite\\logs" : "~/.runelite/logs";
        if (!copyOrWarn(path)) {
            return;
        }
        String howTo = windows ? "Press Win+R, paste it and press Enter."
                : os.contains("mac") ? "In Finder press Cmd+Shift+G, paste it and press Enter."
                : "Paste it into your file manager's location bar.";
        JOptionPane.showMessageDialog(this,
                "Copied the logs folder path:\n" + path + "\n\n" + howTo
                        + "\nThen drag client.log into your GitHub issue.",
                "Custom UI Anchors", JOptionPane.INFORMATION_MESSAGE);
    }

    /** Build the report in the background, then run {@code action} with it on the EDT (or warn on failure). */
    private void withReport(Consumer<String> action) {
        plugin.buildDiagnosticsReport(report -> {
            if (report == null) {
                JOptionPane.showMessageDialog(this, "Couldn't build the diagnostics. Please attach client.log instead.",
                        "Custom UI Anchors", JOptionPane.ERROR_MESSAGE);
                return;
            }
            action.accept(report);
        });
    }

    private void showDiagnostics() {
        withReport(report -> DiagnosticsDialog.show(this, report, plugin::openIssueForm));
    }

    private void reportIssue() {
        withReport(report -> {
            boolean copied = DiagnosticsDialog.copy(report);
            plugin.openIssueForm(report);
            JOptionPane.showMessageDialog(this, !copied ? DiagnosticsDialog.CLIPBOARD_BUSY
                    + "\nThe GitHub form is open in your browser. Use Copy diagnostics to try the copy again."
                    : "The diagnostics are on your clipboard. If the Diagnostics box on GitHub is empty, paste them there.\n"
                            + "Videos and screenshots help a lot.",
                    "Custom UI Anchors", JOptionPane.INFORMATION_MESSAGE);
        });
    }

    /** Copy text to the clipboard, or tell the user that it did not work. */
    private boolean copyOrWarn(String text) {
        if (DiagnosticsDialog.copy(text)) {
            return true;
        }
        JOptionPane.showMessageDialog(this, DiagnosticsDialog.CLIPBOARD_BUSY, "Custom UI Anchors", JOptionPane.ERROR_MESSAGE);
        return false;
    }

    private JSpinner createSpinner(int min, java.util.function.BiConsumer<AnchorRegion, Integer> setter) {
        // Range widened to comfortably cover ultra-wide and multi-monitor canvas sizes.
        JSpinner spinner = new JSpinner(new SpinnerNumberModel(Math.max(min, 0), min, 50000, 1));
        spinner.setPreferredSize(new Dimension(85, 25));
        spinner.addChangeListener(e -> {
            final int value = (Integer) spinner.getValue();
            edit(r -> setter.accept(r, value));
        });
        return spinner;
    }

    /** The side panel was opened: boxes can have moved since it was last shown. */
    @Override
    public void onActivate() {
        refreshPropertiesUI();
    }

    public void updateList(List<AnchorRegion> regions) {
        // Values the user is typing right now stay in their fields (see refreshPropertiesUI).
        isUpdating = true;
        AnchorRegion currentlySelected = selectedRegion;

        listModel.clear();
        for (AnchorRegion r : regions) {
            listModel.addElement(r);
        }

        // Reselect if possible
        if (currentlySelected != null) {
            for (int i = 0; i < listModel.size(); i++) {
                if (listModel.get(i).getId() == currentlySelected.getId()) {
                    regionList.setSelectedIndex(i);
                    regionList.ensureIndexIsVisible(i);
                    selectedRegion = listModel.get(i);
                    break;
                }
            }
        }

        isUpdating = false;
        refreshPropertiesUI();
    }

    /**
     * Refresh property spinners/combos for the currently selected region without
     * touching JList selection. Safe to call frequently (e.g., during anchor drag).
     */
    public void refreshSelectedRegionProperties(AnchorRegion region) {
        if (region == null || selectedRegion == null || region.getId() != selectedRegion.getId()) {
            return;
        }
        refreshPropertiesUI();
    }

    public void setSelectedRegion(AnchorRegion region) {
        if (isUpdating)
            return;

        if (region != selectedRegion) {
            commitPendingEdits();
        }
        this.selectedRegion = region;

        // Sync selection in list if set externally
        if (region != null) {
            regionList.setSelectedValue(region, true);
        } else {
            regionList.clearSelection();
        }

        refreshPropertiesUI();
    }

    // The anchor whose values the fields show.
    private AnchorRegion shownFor = null;

    /** Save what the user typed but did not confirm with Enter, before the fields show something else. */
    private void commitPendingEdits() {
        if (selectedRegion == null || isUpdating || shownFor != selectedRegion) {
            return;
        }
        commitName();
        for (JSpinner s : new JSpinner[] { xSpinner, ySpinner, widthSpinner, heightSpinner }) {
            try {
                s.commitEdit(); // tells the spinner's own listener when the number changed
            } catch (java.text.ParseException ex) {
                // not a number: the field goes back to the saved value
            }
        }
    }

    private void commitName() {
        final String typed = LayoutStore.oneLine(nameField.getText());
        if (isUpdating || selectedRegion == null || shownFor != selectedRegion || typed.equals(shownName)) {
            return;
        }
        if (typed.isEmpty()) {
            nameField.setText(shownName);
            return;
        }
        shownName = typed;
        edit(r -> r.setName(typed));
    }

    // Edits that the client thread has not applied yet. Swing thread only.
    private int pendingEdits = 0;

    private void refreshPropertiesUI() {
        if (selectedRegion == null) {
            propertiesPanel.setVisible(false);
            return;
        }

        isUpdating = true; // Prevent loop
        // With an edit still on its way, the box has an older number than the field. Putting that
        // back made a held arrow button lose steps.
        boolean keepNumbers = pendingEdits > 0 && shownFor == selectedRegion;
        // Leave a name alone that the user is typing right now.
        if (shownFor != selectedRegion || !nameField.isFocusOwner() || nameField.getText().equals(shownName)) {
            shownFor = selectedRegion;
            shownName = selectedRegion.getName() != null ? selectedRegion.getName() : "";
            if (!nameField.getText().equals(shownName)) {
                nameField.setText(shownName);
            }
        }
        if (!keepNumbers) {
            xSpinner.setValue(selectedRegion.getX());
            ySpinner.setValue(selectedRegion.getY());
            widthSpinner.setValue(selectedRegion.getWidth());
            heightSpinner.setValue(selectedRegion.getHeight());
        }
        // During a drag on the canvas this is the pin the box gets if it is dropped now,
        // so the grid follows the pin line while the mouse button is still down.
        AnchorConstraint pin = plugin.pinToShow(selectedRegion);
        pinPicker.setSelectedValue(pin);
        (selectedRegion.isManualPin() ? pinManualButton : pinAutomaticButton).setSelected(true);
        showPinMode();

        AnchorAlignment currentAlign = selectedRegion.getAlignment() != null
                ? selectedRegion.getAlignment() : AnchorAlignment.CENTER;
        // Legacy STRETCH values from older configs are displayed (and saved) as CENTER
        // now that the Stretch toggle has been removed from the UI.
        if (currentAlign == AnchorAlignment.STRETCH) {
            currentAlign = AnchorAlignment.CENTER;
        }
        alignmentPicker.setSelectedValue(currentAlign);

        stackingComboBox.setSelectedItem(
                selectedRegion.getStacking() != null ? selectedRegion.getStacking() : AnchorStacking.VERTICAL);
        fillDirectionComboBox.setSelectedItem(
                selectedRegion.getFillDirection() != null ? selectedRegion.getFillDirection() : AnchorFillDirection.FORWARD);
        wrapDirectionComboBox.setSelectedItem(
                selectedRegion.getWrapDirection() != null ? selectedRegion.getWrapDirection() : AnchorFillDirection.FORWARD);
        updateFillDirectionVisibility();
        Integer spacing = selectedRegion.getSpacing();
        spacingComboBox.setSelectedItem(spacing == null ? DEFAULT_SPACING : Math.max(0, Math.min(MAX_SPACING, spacing)));
        pinToChatCheckBox.setSelected(selectedRegion.isPinToChat());
        isUpdating = false;

        propertiesPanel.setVisible(true);
        revalidate();
        repaint();
    }

    /**
     * The fill-direction row only exists for the wrapping fill modes (GitHub issue
     * #24); hide label and combo together for plain Vertical/Horizontal and revalidate
     * so the grid collapses the empty row.
     */
    private void updateFillDirectionVisibility() {
        AnchorStacking s = (AnchorStacking) stackingComboBox.getSelectedItem();
        boolean show = AnchorFillDirection.appliesTo(s);
        fillLabel.setVisible(show);
        fillDirectionComboBox.setVisible(show);
        wrapLabel.setVisible(show);
        wrapDirectionComboBox.setVisible(show);
        propertiesPanel.revalidate();
    }

    /**
     * Change one setting of the selected anchor. Only that setting is written: the box can
     * have moved since the fields were filled in (window resized, chat opened), and writing
     * every field moved it back to its old place.
     */
    private void edit(Consumer<AnchorRegion> change) {
        if (selectedRegion == null || isUpdating) {
            return;
        }
        pendingEdits++;
        plugin.updateRegion(selectedRegion, change);
        // Show the result after the change ran on the client thread.
        plugin.runAfterEdits(() -> {
            pendingEdits--;
            regionList.repaint();
            refreshPropertiesUI();
        });
    }

    /** The user clicked the pin grid, Automatic or Manual. */
    private void savePin() {
        final boolean manual = pinManualButton.isSelected();
        final AnchorConstraint picked = pinPicker.getSelectedValue();
        edit(r -> {
            if (manual) {
                if (picked != null) {
                    r.setConstraint(picked);
                }
                r.setManualPin(true);
                r.setKeepAutoPin(false);
            } else {
                // Automatic: the plugin picks the nearest pin now and on every move,
                // and never makes it manual by itself.
                r.setManualPin(false);
                r.setKeepAutoPin(true);
            }
        });
    }

    /** Export the whole layout to the system clipboard (GitHub issue #23). */
    private void exportLayout() {
        plugin.exportLayoutJson(json -> {
            if (json == null) {
                JOptionPane.showMessageDialog(this, "The export did not work. See client.log.",
                        "Custom UI Anchors", JOptionPane.ERROR_MESSAGE);
            } else if (copyOrWarn(json)) {
                JOptionPane.showMessageDialog(this, "Layout copied to clipboard",
                        "Custom UI Anchors", JOptionPane.INFORMATION_MESSAGE);
            }
        });
    }

    /** Import a layout from the system clipboard, replacing all current anchors. */
    private void importLayout() {
        String text;
        try {
            Object data = Toolkit.getDefaultToolkit().getSystemClipboard()
                    .getData(DataFlavor.stringFlavor);
            text = data instanceof String ? (String) data : null;
        } catch (Exception ex) {
            text = null;
        }
        String error = plugin.checkLayoutImport(text);
        if (error != null) {
            JOptionPane.showMessageDialog(this, error, "Custom UI Anchors", JOptionPane.ERROR_MESSAGE);
            return;
        }
        int choice = JOptionPane.showConfirmDialog(this,
                "This replaces ALL anchors and overlay assignments in the current RuneLite profile.\n"
                        + "Your current layout is kept in this menu, under Restore old layout.\n"
                        + "If the import has no layout for fixed mode, yours stays. Continue?",
                "Import layout", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }
        plugin.applyLayoutImport(text);
    }

    /**
     * Fill the "Restore old layout" submenu. Each entry is an old layout's id and its
     * label (name and anchor count); the submenu is hidden when there are none.
     */
    public void updateOldLayouts(List<String> ids, List<String> labels) {
        restoreMenu.removeAll();
        for (int i = 0; i < ids.size(); i++) {
            final String id = ids.get(i);
            final String label = labels.get(i);
            JMenuItem item = new JMenuItem();
            item.putClientProperty("html.disable", true); // the name can come from an imported layout
            item.setText(label);
            item.addActionListener(e -> restoreOldLayout(id, label));
            restoreMenu.add(item);
        }
        restoreMenu.setVisible(!ids.isEmpty());
    }

    private void restoreOldLayout(String id, String label) {
        boolean fixed = LayoutStore.isFixedBackup(id);
        int choice = JOptionPane.showConfirmDialog(this,
                "Replace your anchors (in " + (fixed ? "fixed" : "resizable") + " mode) with the old layout \"" + label + "\"?\n"
                        + "Your current layout is kept in this menu as \""
                        + (fixed ? LayoutStore.FIXED_BEFORE_RESTORE_NAME : LayoutStore.BEFORE_RESTORE_NAME) + "\".",
                "Restore old layout", JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (choice == JOptionPane.OK_OPTION) {
            plugin.restoreOldLayout(id);
        }
    }

    private void deleteSelectedRegion() {
        final AnchorRegion region = selectedRegion;
        if (region == null) {
            return;
        }
        int overlays = plugin.countOverlaysIn(region);
        int choice = JOptionPane.showConfirmDialog(this,
                "Delete the box \"" + region.getName() + "\"?"
                        + (overlays == 0 ? "" : "\nIt holds " + overlays + (overlays == 1 ? " overlay. It stays" : " overlays. They stay")
                        + " on the screen but no longer follow" + (overlays == 1 ? "s" : "") + " a box."),
                "Delete anchor", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (choice == JOptionPane.OK_OPTION) {
            plugin.deleteRegion(region);
        }
    }

    /**
     * Drag-and-drop reordering for the region list. The list order is the layer stack
     * (index 0 = topmost on canvas), so a reorder here is routed to
     * {@link AnchorCustomizerPlugin#moveRegionToIndex} which mutates the authoritative
     * region list on the client thread, persists it, and refreshes this panel.
     */
    private class ListReorderHandler extends TransferHandler {
        private final DataFlavor flavor = new DataFlavor(Integer.class, "RegionListIndex");
        private int fromIndex = -1;

        @Override
        protected Transferable createTransferable(JComponent c) {
            fromIndex = regionList.getSelectedIndex();
            if (fromIndex < 0) {
                return null;
            }
            return new Transferable() {
                @Override
                public DataFlavor[] getTransferDataFlavors() {
                    return new DataFlavor[] { flavor };
                }

                @Override
                public boolean isDataFlavorSupported(DataFlavor f) {
                    return flavor.equals(f);
                }

                @Override
                public Object getTransferData(DataFlavor f) {
                    return fromIndex;
                }
            };
        }

        @Override
        public int getSourceActions(JComponent c) {
            return MOVE;
        }

        @Override
        public boolean canImport(TransferSupport support) {
            return support.isDrop() && support.isDataFlavorSupported(flavor);
        }

        @Override
        public boolean importData(TransferSupport support) {
            if (!canImport(support) || fromIndex < 0 || fromIndex >= listModel.size()) {
                return false;
            }
            JList.DropLocation dl = (JList.DropLocation) support.getDropLocation();
            int dropIndex = dl.getIndex();
            if (dropIndex < 0) {
                return false;
            }
            // INSERT drop mode gives the gap index; account for the removal of the
            // dragged element when it sits above the drop gap.
            int target = dropIndex > fromIndex ? dropIndex - 1 : dropIndex;
            if (target == fromIndex) {
                return true;
            }
            plugin.moveRegionToIndex(listModel.get(fromIndex), target);
            return true;
        }
    }

    private static class AnchorRegionListRenderer extends JPanel implements javax.swing.ListCellRenderer<AnchorRegion> {
        private final JLabel nameLabel = new JLabel();
        private final JLabel enableLabel = new JLabel();
        private final JLabel lockLabel = new JLabel();

        public AnchorRegionListRenderer() {
            super(new BorderLayout());
            setOpaque(true);
            setBorder(new EmptyBorder(5, 10, 5, 6));
            // A name from an imported layout is plain text, never HTML (which could load a picture).
            nameLabel.putClientProperty("html.disable", true);
            nameLabel.setOpaque(false);
            lockLabel.setOpaque(false);
            lockLabel.setHorizontalAlignment(JLabel.CENTER);
            lockLabel.setPreferredSize(new Dimension(LOCK_ZONE_WIDTH - 6, 16));
            enableLabel.setOpaque(false);
            enableLabel.setHorizontalAlignment(JLabel.CENTER);
            enableLabel.setPreferredSize(new Dimension(ENABLE_ZONE_WIDTH, 16));
            JPanel icons = new JPanel(new BorderLayout());
            icons.setOpaque(false);
            icons.add(enableLabel, BorderLayout.WEST);
            icons.add(lockLabel, BorderLayout.EAST);
            add(nameLabel, BorderLayout.CENTER);
            add(icons, BorderLayout.EAST);
        }

        @Override
        public java.awt.Component getListCellRendererComponent(JList<? extends AnchorRegion> list, AnchorRegion value,
                int index, boolean isSelected, boolean cellHasFocus) {
            nameLabel.setText(value.getName() + " (ID: " + value.getId() + ")");

            Color fg = isSelected ? Color.BLACK : Color.WHITE;
            setBackground(isSelected ? ColorScheme.BRAND_ORANGE : ColorScheme.DARKER_GRAY_COLOR);
            // An anchor that is off has a dimmed name.
            boolean on = !value.isDisabled();
            nameLabel.setForeground(on ? fg : (isSelected ? new Color(0, 0, 0, 130) : ColorScheme.MEDIUM_GRAY_COLOR));
            enableLabel.setIcon(new SwitchIcon(on, isSelected));

            // Locked: solid icon in the row's foreground color. Unlocked: dimmed open
            // padlock so the toggle is discoverable without shouting.
            Color iconColor = value.isLocked()
                    ? fg
                    : (isSelected ? new Color(0, 0, 0, 110) : ColorScheme.MEDIUM_GRAY_COLOR);
            lockLabel.setIcon(new LockToggleIcon(value.isLocked(), iconColor));
            return this;
        }
    }

    /**
     * Painted on/off switch for the list rows, like the switches in RuneLite's own
     * plugin list: the knob is at the right and the track is bright when the anchor is on.
     */
    private static class SwitchIcon implements javax.swing.Icon {
        private final boolean on;
        private final boolean onSelectedRow;

        SwitchIcon(boolean on, boolean onSelectedRow) {
            this.on = on;
            this.onSelectedRow = onSelectedRow;
        }

        @Override
        public void paintIcon(java.awt.Component c, java.awt.Graphics g, int x, int y) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                    java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getIconWidth();
            int h = getIconHeight();
            // A selected row is orange, so the switch is drawn in black there.
            Color track;
            Color knob;
            if (onSelectedRow) {
                track = on ? new Color(0, 0, 0, 215) : new Color(0, 0, 0, 80);
                knob = on ? ColorScheme.BRAND_ORANGE : new Color(0, 0, 0, 150);
            } else {
                track = on ? ColorScheme.BRAND_ORANGE : ColorScheme.MEDIUM_GRAY_COLOR;
                knob = on ? Color.WHITE : ColorScheme.LIGHT_GRAY_COLOR;
            }
            g2.setColor(track);
            g2.fillRoundRect(x, y, w, h, h, h);
            int d = h - 4;
            g2.setColor(knob);
            g2.fillOval(on ? x + w - d - 2 : x + 2, y + 2, d, d);
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return 22;
        }

        @Override
        public int getIconHeight() {
            return 12;
        }
    }

    /**
     * Painted padlock for the list rows: closed shackle when locked, shackle swung
     * open to the right when unlocked.
     */
    private static class LockToggleIcon implements javax.swing.Icon {
        private final boolean closed;
        private final Color color;

        LockToggleIcon(boolean closed, Color color) {
            this.closed = closed;
            this.color = color;
        }

        @Override
        public void paintIcon(java.awt.Component c, java.awt.Graphics g, int x, int y) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                    java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(color);
            g2.setStroke(new java.awt.BasicStroke(1.6f));

            final int bodyW = 9;
            final int bodyH = 7;
            final int shackleW = 6;
            final int shackleH = 8;
            int cx = x + getIconWidth() / 2;
            int bodyY = y + 6;

            if (closed) {
                // Shackle centered over the body.
                g2.drawArc(cx - shackleW / 2, y + 1, shackleW, shackleH, 0, 180);
            } else {
                // Shackle swung open: anchored near the body's right edge, arcing away.
                g2.drawArc(cx - shackleW / 2 + 5, y, shackleW, shackleH, 0, 180);
            }
            g2.fillRect(cx - bodyW / 2, bodyY, bodyW, bodyH);
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return 18;
        }

        @Override
        public int getIconHeight() {
            return 16;
        }
    }
}
