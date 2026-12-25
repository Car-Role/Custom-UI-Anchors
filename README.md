[![ko-fi](https://ko-fi.com/img/githubbutton_sm.svg)](https://ko-fi.com/car_role)
# Custom UI Anchors

A RuneLite plugin that allows you to customize overlay anchor positions with configurable X/Y offsets so you can get a consistent UI when you resize RuneLite.

https://github.com/user-attachments/assets/7ba959b9-2887-45c4-9f86-2a4a2857afd0

## Features

- **Custom anchor boxes**: Create any number of anchor regions and drag overlays into them to group them
- **Pin box to window**: Each box is pinned to a corner, a side, or the center of the game window, so it stays put when RuneLite is resized. On **Automatic**, the plugin picks the nearest one when you drop a box (a dotted line shows which). Click an arrow in the side panel to pick the pin yourself: the pin is then **Manual** and stays there. An automatic pin also becomes manual after a session in which you change your layout but do not move that box (it must have UI in it)
- **One layout everywhere**: The same layout is used at every window size and on every monitor. Fixed (classic) mode keeps its own layout
- **Align items in box & stacking**: Control where overlays sit inside a box and how multiple overlays stack (vertical, horizontal, or wrapping fill). This does not move the box itself
- **On/off switch and padlock**: Each anchor in the side panel list has a switch to turn it off (the box is hidden; its overlays stay where they are but no longer follow the box, until you turn it on again) and a padlock to lock it in place
- **Live editing**: Hold Alt in-game to see and drag anchor boxes; edit position, size, and behavior from the side panel

## Usage

1. Enable the plugin and open the Custom UI Anchors side panel
2. Log in and click **Add New Region Anchor** to create a box
3. Hold **Alt** in-game to show the boxes, then drag a RuneLite overlay into one to assign it. The middle of the overlay must be inside the box. To take an overlay out, hold **Alt** and drag it away from the box
4. Alt + drag a box to move it, or use the panel to change its pin (**Pin box to window**), its item alignment (**Align items in box**), stacking, position, and size

**Alt** is the normal key. If you changed **Drag hotkey** in RuneLite's own settings, use that key. The boxes also stay visible while the side panel is open

https://github.com/user-attachments/assets/714d35a6-1b93-4244-bbfa-0a0fa91ce468

## Installation

### From Plugin Hub
Search for "Custom UI Anchors" in the RuneLite Plugin Hub.


## License

BSD 2-Clause License

## Credits

Inspired by [GitHub Issue #8515](https://github.com/runelite/runelite/issues/8515) proposing customizable anchors.
