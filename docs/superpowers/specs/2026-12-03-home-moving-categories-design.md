# Xenion 1.0 — Easier moving on Home, multi-select, named categories

Status: draft for Kantaphon's approval · 3 Dec 2026 · branch `sea-a` (part of "1.0 Full Release")

## Why
People who tried 2.x said Xenion got harder to use. Moving apps is the worst: after moving one app a menu
(edit icon …) pops up and has to be closed before the next move, and apps can only be moved one at a time.
Categories exist in the app drawer but are hard to find, slow to fill (one app at a time), can't have their own
icon/colour, and the automatic sorting puts some apps in the wrong category. Kantaphon also wants named
categories on Home.

## Goals
1. **No menu in the way when moving.** Holding an app shows its menu only if the finger lifts without moving;
   as soon as the finger moves, the menu goes away and the app follows the finger (one gesture). Dropping never
   leaves a menu, sheet or bar covering Home. (The bug-hunt session fixes the touch being cancelled by the
   menu window; this design keeps that behaviour as the rule.)
2. **Multi-select on Home, both ways:**
   - In edit mode, tapping an app or folder toggles a tick. Dragging any ticked item carries all ticked items as
     a stack; dropping places them in order from the drop cell onward (filling free cells, then the next page),
     or into a folder when dropped on a folder/app. A bar shows "N selected · Move to page… · Put in folder ·
     Remove from Home · Clear".
   - While dragging one item, tapping other apps with another finger adds them to the stack (iPhone style).
3. **Smart folders on Home:** a folder can be linked to a drawer category. It shows the category's name,
   colour and icon, and lists that category's apps live (new apps in that category appear by themselves; apps
   moved out leave). Made from the category's menu ("Add to Home as folder") or by converting a normal folder
   ("Link to category"). Unlinking turns it back into a normal folder with the apps it had.
4. **Drawer categories that are easy to manage:**
   - Easy to find: a "+" at the end of the category bar, "Manage categories" in the drawer menu and in
     Settings → App drawer, and long-press on a category tab.
   - Create/rename with name, **icon** (picker of the app's icon set) and **colour** (palette + custom).
   - **Move many apps at once:** the category's app list has search, ticks, "Select all shown", and "Move N
     apps here"; also from multi-select in the drawer grid (long-press → Select).
   - **Fix wrong automatic sorting:** better built-in rules (Android's app category first, a bigger known-app
     table incl. popular Thai apps, keyword rules), and any app the person moves stays where they put it.
     A "Re-sort automatically" button resets only apps the person never moved.

## Non-goals
- No cloud sync of categories. No AI categorisation. No changes to widgets' editing (beyond not leaving menus open).

## Anti-goals
- A drag that sometimes starts a menu instead of moving, or leaves an overlay that eats taps.
- Smart folders that lose apps the person put in them by hand without saying so.
- Category changes that slow the drawer down.

## Approaches
- **Smart folder = live link to a category (chosen as recommended)** — always up to date, no duplicate data;
  cost: a linked folder's content is the category's, so manual adds go into the category.
- Snapshot folder made from a category — simple, but goes stale as apps are installed.
- Pages per category — big change to Home's model; not asked for.

## Design (decided parts)
- Home DB: `HomeItemEntity` gets `categoryId: Long?` for folders (Room migration 2 → 3, additive); a
  linked folder's members come from `CategoryRepository` at layout time.
- Multi-select state lives in Home edit mode only; leaving edit mode clears it. Stack drop uses
  `HomeRepository.moveMany(ids, page, x, y)` (one transaction) and `putInFolder(ids, folderId|newFolder)`.
- Two-finger pick-up: a second pointer's tap on an app during a drag adds it to the stack (with haptic).
- Category icon/colour stored on `CategoryEntity` (`iconName` exists; add `color: Int?`); Room migration.
- Known-app table and keyword rules live in `BuiltInCategory.kt`, tested per rule.
- All new strings in EN and TH; every gesture respects "Lock layout".

## Left to the builder
- Exact visuals (sea-glass style of 2.4), the stack animation, palette, icon picker layout.
