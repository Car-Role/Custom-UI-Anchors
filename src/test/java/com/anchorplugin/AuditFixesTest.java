/*
 * Copyright (c) 2024, Car_role
 * All rights reserved.
 */
package com.anchorplugin;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import net.runelite.client.ui.overlay.Overlay;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Problems found in a full review of the plugin: saved data that was lost or written to the
 * wrong profile, boxes that moved by themselves, and UI that did not stay where it was put.
 */
public class AuditFixesTest {
    private static final Gson GSON = new Gson();

    private static final class MemConfig implements AnchorCustomizerConfig {
        String layouts = "";
        String regions = "[]";
        int writes = 0;

        @Override public String layoutsJson() { return layouts; }
        @Override public void setLayoutsJson(String json) { layouts = json; writes++; }
        @Override public String regionJson() { return regions; }
        @Override public void setSelectedRegionId(int id) { }
    }

    /** UI whose drawn place follows preferredLocation, or a fixed corner when it has none. */
    private static final class FakeUi extends Overlay {
        final String name;
        Dimension size = new Dimension(40, 20);

        FakeUi(String name) {
            this.name = name;
            setMovable(true);
        }

        @Override public String getName() { return name; }
        @Override public Dimension render(Graphics2D g) { return null; }

        @Override
        public Rectangle getBounds() {
            if (size == null) {
                return new Rectangle();
            }
            Point p = getPreferredLocation();
            return p == null ? new Rectangle(0, 0, size.width, size.height) : new Rectangle(p, size);
        }
    }

    private static final class Rig {
        final AnchorCustomizerPlugin p = new AnchorCustomizerPlugin();
        final MemConfig cfg = new MemConfig();
        final List<Overlay> ui = new ArrayList<>();
        final List<Overlay> saved = new ArrayList<>();
        Dimension canvas = new Dimension(1920, 1080);
        Integer chatTop = null;
        long profile = 1L;
        boolean hotkey = false;

        Rig() {
            p.gson = GSON;
            p.config = cfg;
            p.overlayScanHandler = pred -> ui.forEach(pred::test);
            p.resetOverlayHandler = o -> {
                o.setPreferredSize(null);
                o.setPreferredLocation(null);
                o.setPreferredPosition(null);
            };
            p.saveOverlayHandler = saved::add;
            p.chatTopSupplier = () -> chatTop;
            p.canvasDimSupplier = () -> canvas;
            p.resizedSupplier = () -> true;
            p.legacyDisplayKeySupplier = () -> null;
            p.noticeHandler = s -> { };
            p.configProfileIdSupplier = () -> profile;
            p.hotkeySupplier = () -> hotkey;
        }

        AnchorRegion box(int id, int x, int y, int w, int h, AnchorConstraint pin) {
            AnchorRegion r = LayoutStoreTest.region(id, "box" + id, x, y, pin, canvas.width, canvas.height);
            r.setWidth(w);
            r.setHeight(h);
            p.anchorRegions.add(r);
            return r;
        }

        void start() {
            p.loadLayouts();
            p.activateLayout(p.store.main, canvas);
        }

        void resizeTo(int w, int h) {
            canvas = new Dimension(w, h);
            for (AnchorRegion r : p.anchorRegions) {
                p.recomputePosition(r, canvas);
            }
        }

        /** The tick that finds the UI, and the one that places it. */
        void settle() {
            p.snapAndStackOverlays(false);
            p.snapAndStackOverlays(false);
        }

        FakeUi anchoredUi(String name, int boxId) {
            FakeUi u = new FakeUi(name);
            ui.add(u);
            p.overlayAssignments.put(name, boxId);
            return u;
        }
    }

    @Test
    public void aSettingChangedAfterAResizeDoesNotMoveTheBox() {
        Rig rig = new Rig();
        rig.start();
        AnchorRegion r = rig.box(1, 1800, 100, 100, 50, AnchorConstraint.TOP_RIGHT);
        rig.resizeTo(1678, 1080);
        assertEquals(1558, r.getX());

        rig.p.applyRegionUpdate(r, b -> b.setAlignment(AnchorAlignment.TOP_LEFT));

        assertEquals(1558, r.getX());
        rig.resizeTo(1920, 1080);
        assertEquals(1800, r.getX());
    }

    @Test
    public void aBoxCannotGetSmallerThanTheMinimum() {
        Rig rig = new Rig();
        rig.start();
        AnchorRegion r = rig.box(1, 100, 100, 100, 50, AnchorConstraint.TOP_LEFT);
        rig.p.applyRegionUpdate(r, b -> b.setWidth(-50));
        assertEquals(AnchorRegion.MIN_SIZE, r.getWidth());
    }

    @Test
    public void anEditToABoxThatIsNoLongerShownIsIgnored() {
        Rig rig = new Rig();
        rig.start();
        AnchorRegion old = rig.box(1, 100, 100, 100, 50, AnchorConstraint.TOP_LEFT);
        rig.p.anchorRegions.clear();
        rig.p.applyRegionUpdate(old, b -> b.setName("changed"));
        assertFalse("changed".equals(old.getName()));
    }

    @Test
    public void aResizeWritesNothing() {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 1800, 100, 100, 50, AnchorConstraint.TOP_RIGHT);
        rig.p.saveRegions();
        rig.p.flushPendingSaves(true);
        int writes = rig.cfg.writes;

        rig.resizeTo(1000, 700);
        rig.p.saveRegions();
        rig.p.flushPendingSaves(true);

        assertEquals("a second client that was only resized must not overwrite the first", writes, rig.cfg.writes);
        assertEquals(1800, rig.p.store.main.getRegions().get(0).getX());
    }

    @Test
    public void startingWithoutChangesWritesNothing() {
        Rig first = new Rig();
        first.start();
        first.box(1, 1800, 100, 100, 50, AnchorConstraint.TOP_RIGHT);
        first.p.saveRegions();
        first.p.flushPendingSaves(true);

        Rig second = new Rig();
        second.cfg.layouts = first.cfg.layouts;
        second.canvas = new Dimension(1200, 800);
        second.start();
        assertEquals(1080, second.p.anchorRegions.get(0).getX());
        assertEquals(0, second.cfg.writes);
    }

    @Test
    public void switchingTheRuneLiteProfileKeepsEveryProfilesLayout() {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 10, 10, 100, 50, AnchorConstraint.TOP_LEFT).setName("profile A");
        rig.p.saveRegions();
        rig.p.flushPendingSaves(true);
        String a = rig.cfg.layouts;

        // RuneLite swaps the config first. A save before the plugin is told goes nowhere.
        rig.profile = 2L;
        rig.cfg.layouts = "";
        rig.p.saveRegions();
        rig.p.flushPendingSaves(true);
        assertEquals("", rig.cfg.layouts);

        rig.p.reloadAfterProfileChange();
        assertTrue(rig.p.anchorRegions.isEmpty());
        rig.box(5, 20, 20, 100, 50, AnchorConstraint.TOP_LEFT).setName("profile B");
        rig.p.saveRegions();
        rig.p.flushPendingSaves(true);
        assertTrue(rig.cfg.layouts.contains("profile B"));

        // And back, without a login in between.
        rig.profile = 1L;
        rig.cfg.layouts = a;
        rig.p.reloadAfterProfileChange();
        assertEquals("profile A", rig.p.anchorRegions.get(0).getName());
        rig.p.activateLayout(rig.p.store.main, rig.canvas);
        assertTrue(rig.cfg.layouts.contains("profile A"));
        assertFalse(rig.cfg.layouts.contains("profile B"));
    }

    @Test
    public void nothingIsSavedAfterThePluginIsTurnedOff() {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 10, 10, 100, 50, AnchorConstraint.TOP_LEFT);
        rig.p.saveRegions();
        rig.p.flushPendingSaves(true);
        String before = rig.cfg.layouts;

        rig.p.clearLiveState();
        rig.p.saveRegions();
        rig.p.flushPendingSaves(true);
        assertEquals(before, rig.cfg.layouts);
    }

    @Test
    public void anImportCanBeUndoneAndADamagedOneChangesNothing() {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 10, 10, 100, 50, AnchorConstraint.TOP_LEFT).setName("mine");
        rig.p.store.ensureFixed().getRegions().add(LayoutStoreTest.region(1, "my fixed", 5, 5, AnchorConstraint.TOP_LEFT, 765, 503));

        assertNotNull(rig.p.checkLayoutImport("{\"format\":\"custom-ui-anchors\",\"version\":2}"));
        String broken = "{\"format\":\"custom-ui-anchors\",\"version\":2,\"layout\":{\"regions\":[{\"x\":\"abc\"}]}}";
        assertNotNull(rig.p.checkLayoutImport(broken));
        rig.p.applyLayoutImportOnClientThread(GSON.fromJson(broken, JsonElement.class).getAsJsonObject());
        assertEquals("mine", rig.p.anchorRegions.get(0).getName());

        String empty = "{\"format\":\"custom-ui-anchors\",\"version\":2,\"layout\":{\"regions\":[]}}";
        assertNull(rig.p.checkLayoutImport(empty));
        rig.p.applyLayoutImportOnClientThread(GSON.fromJson(empty, JsonElement.class).getAsJsonObject());
        assertTrue(rig.p.anchorRegions.isEmpty());
        assertEquals("an import without a fixed layout keeps ours", "my fixed", rig.p.store.fixed.getRegions().get(0).getName());

        rig.p.restoreOldLayoutOnClientThread(LayoutStore.BEFORE_IMPORT_ID);
        assertEquals("mine", rig.p.anchorRegions.get(0).getName());
    }

    @Test
    public void unreadableSavedDataIsKept() {
        Rig rig = new Rig();
        List<String> kept = new ArrayList<>();
        rig.p.unreadableHandler = kept::add;
        rig.cfg.layouts = "{\"main\":{\"regions\":[{\"x\":\"abc\"}]}}";
        rig.p.loadLayouts();
        assertEquals(Collections.singletonList("{\"main\":{\"regions\":[{\"x\":\"abc\"}]}}"), kept);
    }

    @Test
    public void resettingTheSettingsKeepsTheLayoutInTheRestoreMenu() {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 10, 10, 100, 50, AnchorConstraint.TOP_LEFT).setName("mine");
        rig.cfg.layouts = "";
        rig.p.reloadLayoutsFromConfig();
        assertTrue(rig.p.anchorRegions.isEmpty());
        assertEquals("mine", rig.p.store.old(LayoutStore.BEFORE_RESET_ID).getRegions().get(0).getName());
    }

    @Test
    public void aProfileSwitchNeverSavesUiPositionsIntoTheOtherProfile() {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 500, 500, 200, 100, AnchorConstraint.TOP_LEFT);
        FakeUi u = rig.anchoredUi("timer", 1);
        rig.settle();
        rig.saved.clear();
        rig.profile = 2L;
        u.setPreferredLocation(new Point(10, 10)); // RuneLite loaded the other profile's place
        rig.p.onClientTick(null);
        rig.p.onBeforeRender(null);
        assertTrue(rig.saved.isEmpty());
        assertEquals(new Point(10, 10), u.getPreferredLocation());
    }

    @Test
    public void uiIsNotPlacedBeforeTheRealLayoutIsKnown() {
        // "timer" is in a box in resizable mode, and in a free place in fixed mode.
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 500, 500, 200, 100, AnchorConstraint.TOP_LEFT);
        rig.p.overlayAssignments.put("timer", 1);
        rig.p.store.ensureFixed().setUnseeded(false);
        rig.p.saveRegions();
        rig.p.flushPendingSaves(true);

        Rig fixed = new Rig();
        fixed.cfg.layouts = rig.cfg.layouts;
        FakeUi u = new FakeUi("timer");
        u.setPreferredLocation(new Point(10, 400));
        fixed.ui.add(u);
        fixed.p.loadLayouts();
        fixed.settle();
        fixed.p.activateLayout(fixed.p.store.fixed, new Dimension(765, 503));
        fixed.settle();
        assertEquals(new Point(10, 400), u.getPreferredLocation());
    }

    @Test
    public void aFixedModeLayoutIsKeptAndRestoredToFixedMode() {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 10, 10, 100, 50, AnchorConstraint.TOP_LEFT).setName("mine");
        rig.p.store.ensureFixed().getRegions().add(LayoutStoreTest.region(1, "my fixed", 5, 5, AnchorConstraint.TOP_LEFT, 765, 503));
        rig.cfg.layouts = "";
        rig.p.reloadLayoutsFromConfig();
        rig.p.restoreOldLayoutOnClientThread(LayoutStore.FIXED_BEFORE_RESET_ID);
        assertEquals("my fixed", rig.p.store.fixed.getRegions().get(0).getName());
        assertTrue(rig.p.store.main.getRegions().isEmpty());
    }

    @Test
    public void aBoxPinnedToTheChatStaysOnASmallWindow() {
        Rig rig = new Rig();
        rig.start();
        AnchorRegion r = rig.box(1, 10, 300, 100, 50, AnchorConstraint.TOP_LEFT);
        r.setPinToChat(true);
        r.setOriginChatTop(915);
        rig.chatTop = 435;
        rig.resizeTo(1000, 600);
        assertEquals(0, r.getY());
    }

    // GitHub issue #33
    @Test
    public void uiResetWithTheHotkeyLeavesItsBox() {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 500, 500, 200, 100, AnchorConstraint.TOP_LEFT);
        FakeUi u = rig.anchoredUi("timer", 1);
        rig.settle();
        assertTrue(new Rectangle(500, 500, 200, 100).contains(u.getBounds()));

        rig.p.buttonObserver.lastHotkeyClickMs = System.currentTimeMillis();
        u.setPreferredLocation(null); // OverlayManager.resetOverlay
        rig.p.snapAndStackOverlays(false);

        assertFalse(rig.p.overlayAssignments.containsKey("timer"));
        assertNull(u.getPreferredLocation());
    }

    @Test
    public void uiClearedByAnythingElseGoesBackIntoItsBox() {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 500, 500, 200, 100, AnchorConstraint.TOP_LEFT);
        FakeUi u = rig.anchoredUi("timer", 1);
        rig.settle();
        u.setPreferredLocation(null);
        rig.p.snapAndStackOverlays(false);
        rig.p.snapAndStackOverlays(false);

        assertEquals(Integer.valueOf(1), rig.p.overlayAssignments.get("timer"));
        assertTrue(new Rectangle(500, 500, 200, 100).contains(u.getBounds()));
    }

    @Test
    public void aPluginThatMovesItsOwnUiIsPutBackInTheBox() {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 500, 500, 200, 100, AnchorConstraint.TOP_LEFT);
        FakeUi u = rig.anchoredUi("chat widget", 1);
        rig.settle();
        Point inBox = u.getPreferredLocation();
        for (int i = 0; i < 5; i++) {
            u.setPreferredLocation(new Point(3, 3));
            rig.p.snapAndStackOverlays(false);
            assertEquals(inBox, u.getPreferredLocation());
        }
        assertEquals(Integer.valueOf(1), rig.p.overlayAssignments.get("chat widget"));
    }

    @Test
    public void anOrdinaryClickNeverTakesUiOutOfItsBox() {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 500, 500, 200, 100, AnchorConstraint.TOP_LEFT);
        FakeUi u = rig.anchoredUi("timer", 1);
        rig.settle();
        rig.p.buttonObserver.leftButtonDown = true; // a click in the game, no hotkey
        u.setPreferredLocation(new Point(3, 3));
        rig.p.snapAndStackOverlays(false);
        assertFalse(rig.p.lastUserMoveTime.containsKey("timer"));
        assertEquals(Integer.valueOf(1), rig.p.overlayAssignments.get("timer"));
    }

    // GitHub issue #33
    @Test
    public void uiDroppedOnARuneLiteCornerInsideABoxGoesIntoTheBox() throws Exception {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 0, 0, 200, 100, AnchorConstraint.TOP_LEFT);
        FakeUi u = new FakeUi("timer");
        u.setPreferredLocation(new Point(600, 600));
        rig.ui.add(u);
        rig.settle();
        dragTo(rig, u, new Point(30, 40));
        // RuneLite snaps it to the corner on release, which clears its location.
        u.setPreferredLocation(null);
        release(rig);
        rig.p.snapAndStackOverlays(false);
        Thread.sleep(300); // the drop is decided when the UI has been still for a moment
        rig.p.snapAndStackOverlays(false);
        rig.p.snapAndStackOverlays(false);
        assertEquals(Integer.valueOf(1), rig.p.overlayAssignments.get("timer"));
        assertEquals(new Point(80, 40), u.getPreferredLocation());
    }

    @Test
    public void uiDroppedOnARuneLiteCornerOutsideEveryBoxLeavesItsBox() {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 500, 500, 200, 100, AnchorConstraint.TOP_LEFT);
        FakeUi u = rig.anchoredUi("timer", 1);
        rig.settle();
        dragTo(rig, u, new Point(3, 3));
        u.setPreferredLocation(null);
        release(rig);
        rig.p.snapAndStackOverlays(false);
        assertFalse(rig.p.overlayAssignments.containsKey("timer"));
        assertNull(u.getPreferredLocation());
    }

    private static void dragTo(Rig rig, FakeUi u, Point to) {
        MouseButtonObserver b = rig.p.buttonObserver;
        rig.hotkey = true;
        b.leftButtonDown = true;
        b.pressHadHotkey = true;
        b.overlayGrabbed = true;
        b.grabbedOverlay = u;
        b.lastGrabbedOverlay = u;
        b.locationAtPress = new Point(u.getPreferredLocation());
        u.setPreferredLocation(to);
        rig.p.snapAndStackOverlays(false);
    }

    private static void release(Rig rig) {
        MouseButtonObserver b = rig.p.buttonObserver;
        b.leftButtonDown = false;
        b.overlayGrabbed = false;
        b.grabbedOverlay = null;
        b.lastLeftReleaseMs = System.currentTimeMillis();
        b.lastHotkeyClickMs = b.lastLeftReleaseMs;
    }

    @Test
    public void uiOfABoxThatIsOffIsNotTouchedAtTheNextStart() {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 500, 500, 100, 100, AnchorConstraint.TOP_LEFT).setDisabled(true);
        FakeUi u = rig.anchoredUi("a", 1);
        u.setPreferredLocation(new Point(20, 20));
        FakeUi inCorner = rig.anchoredUi("b", 1);
        rig.settle();
        rig.settle();
        assertEquals(new Point(20, 20), u.getPreferredLocation());
        assertNull(inCorner.getPreferredLocation());
        assertEquals(2, rig.p.overlayAssignments.size());
    }

    @Test
    public void aTinyMoveInAStackBiggerThanItsBoxKeepsTheUiInTheBox() throws Exception {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 500, 500, 100, 100, AnchorConstraint.TOP_LEFT);
        for (String name : new String[] { "a", "b", "c" }) {
            rig.anchoredUi(name, 1).size = new Dimension(129, 80);
        }
        rig.settle();
        FakeUi a = (FakeUi) rig.ui.get(0);
        Point p = a.getPreferredLocation();
        dragTo(rig, a, new Point(p.x + 1, p.y));
        release(rig);
        Thread.sleep(200);
        rig.settle();
        assertEquals(Integer.valueOf(1), rig.p.overlayAssignments.get("a"));

        // Really taken out: far from everything in the box.
        dragTo(rig, a, new Point(20, 20));
        release(rig);
        Thread.sleep(200);
        rig.settle();
        assertFalse(rig.p.overlayAssignments.containsKey("a"));
        assertEquals(new Point(20, 20), a.getPreferredLocation());
        assertTrue("its place is saved", rig.saved.get(rig.saved.size() - 1) == a);
    }

    @Test
    public void uiMovedInsideItsOwnHiddenBoxStaysInIt() throws Exception {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 500, 500, 200, 100, AnchorConstraint.TOP_LEFT);
        FakeUi u = rig.anchoredUi("a", 1);
        rig.settle();
        Point p = u.getPreferredLocation();
        dragTo(rig, u, new Point(p.x + 3, p.y));
        rig.hotkey = false;
        release(rig);
        rig.p.snapAndStackOverlays(false);
        Thread.sleep(200);
        rig.settle();
        assertEquals(Integer.valueOf(1), rig.p.overlayAssignments.get("a"));
    }

    @Test
    public void thePlaceOfAnchoredUiIsSavedWhenTheBoxStopsHoldingIt() {
        Rig rig = new Rig();
        rig.start();
        AnchorRegion r = rig.box(1, 500, 500, 200, 100, AnchorConstraint.TOP_LEFT);
        FakeUi u = rig.anchoredUi("a", 1);
        rig.settle();
        r.setX(900);
        rig.settle();
        rig.saved.clear();
        rig.p.saveOverlayPlaces(1);
        assertEquals(Collections.singletonList(u), rig.saved);
        assertEquals(980, u.getPreferredLocation().x);
    }

    @Test
    public void importingYourOwnExportsDoesNotPileUpOldLayouts() {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 10, 10, 100, 50, AnchorConstraint.TOP_LEFT);
        for (String id : new String[] { "old-1920x1080", "old-3440x1440" }) {
            AnchorLayout old = new AnchorLayout();
            old.setId(id);
            old.setName(id);
            AnchorRegion oldBox = new AnchorRegion();
            oldBox.setId(1);
            oldBox.setName("Box");
            oldBox.setConstraint(AnchorConstraint.TOP_LEFT);
            oldBox.setWidth(100);
            oldBox.setHeight(50);
            old.getRegions().add(oldBox);
            rig.p.store.oldLayouts.add(old);
        }
        for (int i = 0; i < 6; i++) {
            rig.p.applyLayoutImportOnClientThread(
                    GSON.fromJson(rig.p.buildExportJson(GSON), JsonElement.class).getAsJsonObject());
        }
        assertEquals("the two old ones and one backup", 3, rig.p.store.oldLayouts.size());
    }

    @Test
    public void aLongReportKeepsTheRecentEventsAndHidesTheNameInAnyCase() {
        java.util.Map<String, String> sections = new java.util.LinkedHashMap<>();
        sections.put("Saved layouts", String.join("", Collections.nCopies(80_000, "x")));
        List<String> events = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            events.add("event " + i + " ZEZIMA");
        }
        String report = DiagnosticsReport.render(new java.util.LinkedHashMap<>(), sections, events,
                Collections.singletonMap("Zezima", "<player>"));
        assertTrue(report.length() <= DiagnosticsReport.MAX_REPORT_CHARS);
        assertTrue(report.contains("event 199"));
        assertTrue(report.contains("event 150"));
        assertFalse(report.contains("ZEZIMA"));
    }

    /** Let go of the mouse and wait until the drop is decided. */
    private static void drop(Rig rig) throws InterruptedException {
        release(rig);
        rig.p.snapAndStackOverlays(false);
        Thread.sleep(200);
        rig.settle();
    }

    @Test
    public void aResetRightAfterADropTakesTheUiOut() throws Exception {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 500, 500, 200, 100, AnchorConstraint.TOP_LEFT);
        FakeUi u = new FakeUi("timer");
        u.setPreferredLocation(new Point(900, 800));
        rig.ui.add(u);
        rig.settle();
        dragTo(rig, u, new Point(560, 540));
        drop(rig);
        assertEquals(Integer.valueOf(1), rig.p.overlayAssignments.get("timer"));

        rig.p.buttonObserver.lastHotkeyClickMs = System.currentTimeMillis() + 1; // the right click
        u.setPreferredLocation(null);
        rig.settle();
        assertFalse(rig.p.overlayAssignments.containsKey("timer"));
    }

    @Test
    public void uiDraggedAcrossAnotherBoxStaysWhereItIsDropped() throws Exception {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 100, 100, 200, 100, AnchorConstraint.TOP_LEFT);
        rig.box(2, 800, 600, 200, 100, AnchorConstraint.TOP_LEFT);
        FakeUi u = rig.anchoredUi("timer", 1);
        rig.settle();
        dragTo(rig, u, new Point(850, 640));
        u.setPreferredLocation(new Point(500, 400));
        rig.p.snapAndStackOverlays(false);
        drop(rig);
        assertFalse(rig.p.overlayAssignments.containsKey("timer"));
    }

    @Test
    public void aPlainClickOnUiOverARuneLiteCornerKeepsItInItsBox() throws Exception {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 0, 0, 200, 100, AnchorConstraint.TOP_LEFT);
        FakeUi u = rig.anchoredUi("timer", 1);
        rig.settle();
        dragTo(rig, u, u.getPreferredLocation()); // pressed, not moved
        release(rig);
        u.setPreferredLocation(null); // RuneLite snaps it on the release all the same
        rig.p.snapAndStackOverlays(false);
        assertEquals(Integer.valueOf(1), rig.p.overlayAssignments.get("timer"));
        assertNotNull(u.getPreferredLocation());
    }

    @Test
    public void bigUiCanBeTakenOutOfASmallBox() throws Exception {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 500, 500, 60, 30, AnchorConstraint.TOP_LEFT);
        FakeUi u = rig.anchoredUi("big", 1);
        u.size = new Dimension(500, 160);
        rig.settle();
        Point p = u.getPreferredLocation();
        dragTo(rig, u, new Point(p.x + 230, p.y + 60));
        drop(rig);
        assertFalse(rig.p.overlayAssignments.containsKey("big"));
    }

    @Test
    public void uiMadeBiggerFromItsLeftEdgeStaysInItsBox() throws Exception {
        Rig rig = new Rig();
        rig.start();
        rig.box(1, 500, 500, 100, 100, AnchorConstraint.TOP_LEFT);
        FakeUi u = rig.anchoredUi("panel", 1);
        rig.settle();
        Point p = u.getPreferredLocation();
        u.setPreferredSize(new Dimension(400, 20));
        u.size = new Dimension(400, 20);
        dragTo(rig, u, new Point(p.x - 360, p.y));
        drop(rig);
        assertEquals(Integer.valueOf(1), rig.p.overlayAssignments.get("panel"));
    }

    @Test
    public void hiddenItemsKeepTheirPlaceInTheOrder() {
        AnchorCustomizerPlugin p = new AnchorCustomizerPlugin();
        String[] ids = { "a", "b", "c", "d", "e" };
        for (int i = 0; i < ids.length; i++) {
            p.overlayAssignments.put(ids[i], 1);
            p.overlayOrder.put(ids[i], i);
        }
        p.overlayAssignments.put("f", 1);
        // Only e is drawn; the user drops f after it.
        p.saveOrder(1, Arrays.asList("e", "f"), new HashSet<>(Collections.singletonList("f")));
        assertOrder(p, "a", "b", "c", "d", "e", "f");
        // Only f is drawn, and it is dropped again: it goes after everything else.
        p.saveOrder(1, Collections.singletonList("f"), new HashSet<>(Collections.singletonList("f")));
        assertOrder(p, "a", "b", "c", "d", "e", "f");
        // c is dropped before a, while b and d are hidden.
        p.saveOrder(1, Arrays.asList("c", "a", "e", "f"), new HashSet<>(Collections.singletonList("c")));
        assertOrder(p, "c", "a", "b", "d", "e", "f");
    }

    private static void assertOrder(AnchorCustomizerPlugin p, String... ids) {
        for (int i = 0; i < ids.length; i++) {
            assertEquals(ids[i], Integer.valueOf(i), p.overlayOrder.get(ids[i]));
        }
    }

    @Test
    public void aBoxThatHoldsTheChatboxDoesNotFollowIt() {
        Rig rig = new Rig();
        rig.start();
        rig.chatTop = 900;
        AnchorRegion r = rig.box(1, 10, 300, 500, 140, AnchorConstraint.TOP_LEFT);
        r.setPinToChat(true);
        r.setOriginChatTop(900);
        rig.p.overlayAssignments.put("RESIZABLE_VIEWPORT_CHATBOX_PARENT", 1);
        rig.chatTop = 1042;
        rig.p.recomputePosition(r, rig.canvas);
        assertEquals(300, r.getY());
    }

    @Test
    public void aThinBoxCanBeMoved() {
        Rectangle thin = new Rectangle(100, 100, 200, 14);
        assertEquals(0, AnchorInputListener.getResizeDirection(thin, new Point(200, 107)));
        assertTrue(AnchorInputListener.getResizeDirection(thin, new Point(200, 100)) != 0);
        assertTrue(AnchorInputListener.getResizeDirection(thin, new Point(200, 114)) != 0);
    }
}
