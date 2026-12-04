# Easier Moving, Multi-Select and Named Categories Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Move many apps at once on Home (tap-to-select in edit mode, second-finger pick-up), drag apps out of folders, smart folders linked to drawer categories, and drawer categories that are easy to create, colour, fill and keep correct.

**Architecture:** Selection and stacks live in Home's edit-mode UI state; the repository gains batch moves and folder linking in single transactions. A linked folder (`FolderEntity.categoryId`) takes its members from `CategoryRepository` when the layout is built. Drawer category management reuses `CategoryEditor`/`CategoryApps`, made reachable and given colour (existing `categoryAccent`) and bulk moves.

**Tech Stack:** Kotlin, Compose, Room (migration 2→3), Robolectric/Roborazzi.

**Spec:** `docs/superpowers/specs/2026-12-03-home-moving-categories-design.md`

## Global Constraints
- Branch sea-a in /home/claude/xe2 (after the 2.3.2 merge). Every gesture respects "Lock layout" (`HomeCallbacks.canMove`).
- No menu, sheet or bar may stay over Home after a drop (bug-hunt commits d19d9cb, 4331d3e are the baseline — keep their tests green).
- Room: `XeDatabase` version 3 with an additive `MIGRATION_2_3`; existing data untouched.
- Category colour = existing `XeSettings.categoryAccent: Map<Long, Long>`; no new colour column.
- Strings EN + TH; sea-glass look of 2.4 (`SettingsKit`, `SeaGlass`, `LiquidSurface`).
- Test-first; Gradle under `flock /tmp/xe-gradle.lock`; before the full suite `./gradlew -q --stop; pkill -f 'org.jetbrains.kotlin.daemon'`; suite green after every task; commit per task with the session's attribution lines. No push, no release.

## Review Focus
1. Stack dropped where fewer free cells remain than selected apps: the rest go to the next pages (new page if needed), none lost → test in Task 2.
2. A linked folder whose category is deleted: becomes a normal folder with its last apps → test in Task 5.
3. Selecting apps, then leaving edit mode (Done, Home press, swipe to drawer): selection cleared, nothing moved → test in Task 3.
4. Second-finger tap on an item already in the stack, or on a widget: ignored → test in Task 3.
5. Backup from 2.3.x (DB v2) imported into v3: imports fine, folders unlinked → test in Task 1.

---

### Task 1: DB 2→3 — folders can link to a category
**Files:** `data/Entities.kt` (`FolderEntity(id, name, categoryId: Long? = null)`), `data/XeDatabase.kt` (version 3, `MIGRATION_2_3` = `ALTER TABLE folders ADD COLUMN categoryId INTEGER`), `backup/BackupManager.kt` (accept v2 and v3 folder rows); Test `data/MigrationTest.kt`, `backup/BackupManagerTest.kt`.
- [ ] Failing tests: `migration2to3_keepsFoldersAndAddsNullCategory`, `backupFromV2_importsWithUnlinkedFolders`.
- [ ] RED → implement → GREEN; full suite; commit `feat(home): folders can be linked to a category (DB v3)`.

### Task 2: Batch moves in the repository
**Files:** `home/HomeRepository.kt`; Test `home/HomeRepositoryTest.kt`.
**Produces:** `suspend fun moveMany(ids: List<Long>, page: Int, x: Int, y: Int): Unit` (first id at (x,y) if free else next free; the rest in reading order after it; overflow to following pages/new pages; apps from dock/folders leave them, folders dissolve if < 2); `suspend fun putInFolder(ids: List<Long>, targetId: Long): Long` (target app → new folder named like `dropOnto`; target folder → appended; returns folder id); `suspend fun moveOutOfFolder(itemId: Long, page: Int, x: Int, y: Int)`; `suspend fun removeMany(ids: List<Long>)`.
- [ ] Failing tests: `moveMany_keepsOrder_fromTheDropCell`, `moveMany_overflowGoesToNextPages_noneLost`, `moveMany_fromDockAndFolder_leavesThem`, `putInFolder_ontoApp_makesFolder`, `putInFolder_ontoFolder_appends`, `moveOutOfFolder_dissolvesFolderOfOne`, `removeMany`.
- [ ] RED → implement (one transaction each) → GREEN; commit `feat(home): move, group and remove many items at once`.

### Task 3: Multi-select on Home
**Files:** `home/HomeScreen.kt`, `home/ItemGestures.kt`, `home/EditMode.kt`, `XeApp.kt`, new `home/SelectionBar.kt`; Test `home/MultiSelectTest.kt`.
**Produces:** `HomeCallbacks.selected: Set<Long>`, `onToggleSelect(id)`, `onDropMany(ids, req)`; in edit mode a tap toggles a tick on apps/folders (widgets not selectable); dragging a ticked item carries all ticked items as a stack (count badge); a second pointer's tap on an app/folder during a drag adds it to the stack (haptic); `SelectionBar` shows "N selected", "Move to page…", "Put in folder", "Remove from Home", "Clear"; leaving edit mode clears the selection.
- [ ] Failing tests: `editMode_tapTicksAndUnticks`, `dragTicked_carriesAll_dropsInOrder`, `secondFingerTap_addsToStack`, `secondFingerOnWidgetOrStacked_ignored`, `leavingEditMode_clearsSelection_movesNothing`, `lockedLayout_noSelectionDrag`, `selectionBar_putInFolder_and_remove`.
- [ ] RED → implement → GREEN; screenshot of a stack mid-drag (look at it); commit `feat(home): select many apps and move them together`.

### Task 4: Drag apps out of folders
**Files:** `home/FolderPopup.kt`, `XeApp.kt`; Test `home/FolderDragOutTest.kt`.
- [ ] Failing tests: `holdAndDragOutOfFolder_closesPopup_andDropsOnHome`, `dragOutLastButOne_dissolvesFolder`.
- [ ] RED → implement (hold in popup → popup fades, item follows finger, drop via `moveOutOfFolder`/`moveMany`) → GREEN; commit `feat(home): drag apps out of folders`.

### Task 5: Smart folders
**Files:** `home/HomeRepository.kt` (`linkFolder(folderId, categoryId)`, `unlinkFolder(folderId)` = materialise current members, `addCategoryFolder(categoryId, page): Long`), layout building (linked members from `CategoryRepository`, name/accent/icon from the category), category deletion hook, menus in `XeApp.kt` (category tab menu "Add to Home as folder"; folder menu "Link to category…/Unlink"); Test `home/SmartFolderTest.kt`.
- [ ] Failing tests: `linkedFolder_showsCategoryAppsLive`, `newAppInCategory_appearsInFolder`, `unlink_keepsCurrentApps`, `categoryDeleted_folderBecomesNormal`, `linkedFolderUsesCategoryNameAndColour`.
- [ ] RED → implement → GREEN; commit `feat(home): smart folders linked to categories`.

### Task 6: Category management that's easy to find and use
**Files:** `drawer/CategoryBar.kt` ("+" chip at the end, long-press a tab → edit), `drawer/DrawerMenuSheet.kt` ("Manage categories"), `settings/ui/*` (App drawer page → "Categories"), `drawer/CategoryEditor.kt` (name, icon picker from the app's icon set, colour palette + custom → `categoryAccent`), `drawer/CategoryApps.kt` (search, ticks, "Select all shown", "Move N apps here"); drawer grid long-press → "Select" → multi-select bar "Move to category…"; Test `drawer/CategoryManageTest.kt`.
- [ ] Failing tests: `plusChip_createsNamedCategory`, `longPressTab_opensEditor`, `pickColour_savesAccent`, `pickIcon_savesIconName`, `searchSelectAll_movesN`, `drawerMultiSelect_moveToCategory`, `settingsCategoriesEntry_opensManager`.
- [ ] RED → implement → GREEN; screenshots (editor, apps list) — look at them; commit `feat(drawer): easy category management`.

### Task 7: Better automatic sorting
**Files:** `categories/BuiltInCategory.kt` (bigger known-app table incl. Thai apps: LINE, LINE MAN, Shopee, Lazada, TikTok, Grab, Robinhood, foodpanda, TrueMoney, K PLUS, SCB EASY, Krungthai NEXT, Bualuang mBanking, KMA, MyMo, Pantip, Wongnai, Blockdit, Thai Post, Paotang, ThaID, Mor Prom, AIS/True/dtac apps, Joox, Truevisions/TrueID, Ookbee, Kbank/Make etc. — verify package names), keyword rules, `CategoryRepository.resortAutomatically()` (clears auto assignments, keeps the person's overrides); button in category management; Test `categories/BuiltInCategoryTest.kt`.
- [ ] Failing tests: one per added rule group (`thaiBanks_areFinance`, `foodDelivery_isFood`/matching existing categories, …), `resort_keepsManualMoves`.
- [ ] RED → implement → GREEN; commit `feat(categories): smarter automatic sorting; re-sort keeps your moves`.

### Task 8: Finish
- [ ] Full suite green; final whole-branch review of this plan's commits; fix Critical/Important test-first; screenshots of Home edit mode with selection and of category management saved as ≤200 KB JPEGs to /home/claude/send/preview-1.0/.
