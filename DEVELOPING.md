# EDOPro DS — developer notes

EDOPro DS is a fork of EDOPro for Android made for dual-screen handhelds (Retroid Pocket Duo).
The game draws on the top screen as usual; the bottom screen is an Android `Presentation`
that mirrors the game's controls in a touch- and controller-friendly layout.

Two repositories, both on the `dual-screen` branch:

| Repo | What's in it |
|------|--------------|
| `hoconuco/edopro-android` | Android app (Java), build scripts, CI. `deps/edopro` is a submodule pointing at the game repo. |
| `hoconuco/edopro` | The game (C++). The dual-screen bridge lives in `gframe/Android/porting_android.cpp`. |

## How the two screens talk

```
 game (C++)                                    bottom screen (Java)
 ───────────                                   ────────────────────
 dualScreenFrame()  ── every 50 ms, only if ──▶  DualScreen.setControls(snapshot)
   collectControls()     the text changed          parses it on the game thread,
   sendSnapshot()                                  then binds views on the UI thread
                                                   (CompanionScreen.bindControls)

 dualScreen*() natives ◀── taps / picks ───────  EpNativeActivity.dualScreen*(…)
   queued with dualScreenQueue(), run on the       called from the UI
   game thread next frame
```

### The cursor on the field

In a duel the left stick jumps from card to card (`updateSelection`, `fieldSpots`, `nextSpot`) and
`drawSelection` draws the frame. It still works by moving the game's mouse pointer to the middle of
the card, so hovering and clicking stay the game's own. "Free" in Settings, or a window on the game
screen (`jumpWanted`), brings the old pointer back. The right stick moves a free cursor
(`pad.floating`) unless the bottom screen has something to scroll (`reportScrolling`). The D-pad always belongs to the bottom screen.
While it has the controller, B only goes back or cancels (`navBack`, `handleBack(true)`); pressing a stick
(`PA_TOGGLE`) is what switches screens, and `guard_ms` keeps that press from counting as a tilt.
A list that opens takes the controller and gives it back when it closes (`updateAutoNav`).

Rules that keep this robust:

* **The game's own windows are "parked"** off screen (moved to -20000,-20000), never hidden, so the
  game still treats them as open. `updateParking()` decides what to park.
* **Buttons are pressed by posting the same GUI event** the real button would send
  (`clickElement`, `dualScreenSetting`). The bottom screen never reimplements game logic.
* **Java errors are cleared on the game thread** (`dualCheckJava`). A pending Java exception on that
  thread silently stops every later update — that was the "blank search screen" bug. Any new
  native → Java call must be followed by `dualCheckJava(env)`.
* If something does go wrong, a red `ERR …` line appears at the top of the game screen.

### Snapshot records (one per line, fields separated by tabs)

| Record | Meaning |
|--------|---------|
| `mode` | `menu`, `deck`, `side` or `duel` |
| `panel` | 1 when the game's side panel is shown again |
| `status` | life points, names, turn |
| `prompt` | question text of an open window (yes/no, options, position…) |
| `ctl idx group role flags label` | a game button; `idx` is what `dualScreenClickIndex` takes |
| `cardlist kind title` + `card …` | cards to pick (`select`), shown until OK (`display`), a pile being looked at (`view`: no answers, B or Back closes it) or on the field (`field`). A card's last field is what it can do right now, as `cardop` bits |
| `cardop bit label` | name of an action a card of a `view` list may offer (Activate, Special Summon, Reset) |
| `pick index` | the choice of a `field` list that was clicked on the game screen (choosing an effect to activate) |
| `back label` | what B does while the controller is on the open list; absent: back to the field |
| `materials code count names` | Xyz materials of the monster under the cursor, shown above its text |
| `fieldcancel` | the field choice can be declined ("Don't activate") |
| `deckinfo`, `deckcard`, `cardstate`, `result`, `resultcount`, `deckitem`, `lfitem`, `typeitem` | deck editor |
| `setting idx kind group label value extra` | the game's settings window (main menu only) |

Groups: 0 phase, 1 card action, 2 prompt, 3 duel tool, 4 deck tool, 5 main menu.
Roles: 1 primary (Y), 2 secondary (X), 3/4 phase left/right, 5 save, 6 filter, 7 danger, 8 exit, 9 more.
Flags: 1 enabled, 2 pressed, 4 current, 8 inert, 16 toggle.

## Where the Java code lives

`src/main/java/io.github.edo9300.edopro/`

| File | Part of the bottom screen |
|------|---------------------------|
| `DualScreen.java` | Finds the second display, keeps the state, parses snapshots, themes, card pictures, small shared widgets (`FlowLayout`, `TileGrid`, `Fx` animations…). |
| `DsBase.java` | All view fields and the small factories: `label`, `button`, `panel`, `glyph`, `show`. |
| `DsKeyboard.java` | On-screen keyboard. |
| `DsNav.java` | Controller navigation (focus ring, D-pad, A/X presses, scrolling). |
| `KeyGeometry.java`, `KeyDrawable.java`, `KeyHive.java` | The honeycomb keyboard: key places, look and light, touch and D-pad (`DsKeyboard.java` holds the text). |
| `TitleArt.java`, `DpadDrawable.java` | The main menu's lettering and the D-pad badge, drawn from strokes (no font or image). |
| `CursorDrawable.java` | The selection frame of the bottom screen. |
| `DsChoice.java` | The question screen (card picks, yes/no, options). |
| `DsDuel.java` | Duel header (LP, phases, tools), card actions, pile row. |
| `DsDeck.java` | Deck editor header, add/remove strip, filters, grids. |
| `DsMenu.java` | Main menu home, themes, settings. |
| `CompanionScreen.java` | Builds the layout, tabs, overlays; `bindControls` hands state to the parts. |

The parts form a chain (`DsBase` ← `DsKeyboard` ← … ← `CompanionScreen`), so each file can call
anything in the files before it. When a part needs something defined in a later file, declare it
`abstract` in `DsBase` (see the list at its top).

## Making a change

1. Native change: edit and commit in `hoconuco/edopro` (`dual-screen`), push.
2. In `edopro-android`, point the submodule at it:
   `git update-index --cacheinfo 160000,<sha>,deps/edopro`, commit, push.
3. CI runs **Java check** (~2 min) first, then the full build (~8 min).
   Maven Central sometimes answers 429 — just re-run the failed job.
4. Install the APK from the run's artifact. Delete older runs so only the latest remains.

Don't change `applicationId` or `fork.jks` — the update must install over the existing app.
Before sharing the fork publicly, move `fork.jks` out of the repo.

## Test checklist for each build

* Main menu: Home buttons, Themes, Settings (toggle, list, slider).
* Deck editor: open deck, search, Category, add/side/remove, save, exit with unsaved changes.
* Duel: normal summon/set, a search effect, an optional trigger ("Don't activate"),
  Synchro/Xyz/Link from the Extra Deck, attack/defense choice, a chain with quick effects,
  view Graveyard/Banished/Extra (yours and opponent's), chat, duel log, surrender/exit.
* Lists: activate from the Graveyard and Extra Deck, a card with two effects, look at the Graveyard
  while "activate an effect?" is waiting (closing it must bring the question back, unanswered).
* Xyz Monster: materials line on hover, also with 0 materials and for the opponent's.
* Controller: D-pad around both screens, A/B/X/Y, L/R phases, L2/R2 tabs, Back button.
* Keyboard: type, symbols, shift, cursor with L/R, enter.

## Third-party assets

* Oxanium, Exo 2, Chakra Petch and Orbitron (font choices, `DsFonts.java`) — SIL Open Font License,
  unmodified, each with its license in `src/main/assets/ds_fonts/`.
* Monochrome icons `res/drawable/ic_ds_*.xml` — Material Design Icons by Pictogrammers (Apache 2.0);
  the rock/paper/scissors hands are Font Awesome Free (CC BY 4.0, © Fonticons, Inc.).
