# Redesign, variant A: implementation plan

**Goal:** make the phone interface easier to use, as in the approved mockup
(https://claude.ai/artifact/6Cwaw2QNHfAub9RMVvScEY), and fix the problems found on 4.0.1.

**Architecture:** UI only, in `:ui`. Every screen keeps its view model and its actions; only the
drawing and the way to reach a screen change.

**Spec:** the mockup. Home variant A, chosen by the owner on 2026-12-24.

## Global constraints

- No change to dose calculation, limits, constraint checks, PIN, confirmation or algorithm.
- Mark changes in upstream files with `autoISF build`.
- New strings: English in `values/strings.xml`, Ukrainian in `values-uk-rUA` (fork strings only).
- Explicit imports. Simple English in code and comments.
- `README.md` says what the user sees, in the same commit.
- Commit on `claude/project-thread-siduzl`. Merge only when the owner says so.
- Nothing is called working on a phone until the owner tried it.

## Review focus

- A long Ukrainian text at font 2.0 in a narrow window: it wraps or shrinks, it is never cut.
- A phone language with a decimal comma: every number in a sheet has a comma.
- No profile, no data, no pump: a sheet still opens and says what to do.
- Simple mode, unpaired client, landscape and tablet keep working.
- Screen reader: every button that moves keeps its spoken name.

## Stage 1: fixes

- [x] Numbers in the sheets follow the language (`Double.text` in `TileSheets.kt`).
- [x] Short second line on the basal tile (`BasalUiState.shortText`).
- [x] Pump tile: title "Pump", the model name on its own line.
- [x] Tile lines wrap to a second line instead of being cut; the size sweep test checks side cuts too.
- [x] "Cancel" on the coloured cards is a filled button.
- [x] Ukrainian: "петля" everywhere in the sheets.
- [x] A sheet opens when its data is there; with no active profile the profile sheet says so.

## Stage 2: home and header

- [x] Header: title, search, bell with a count. No round bell button over the graph.
- [x] Tiles: three lines each (icon and name, value, short line), grouped as insulin / food and
      activity / system. BG wide, target beside it.
- [x] Graph right under the tiles; range and "Layers" in one row.

## Stage 3: "Add" and "Manage"

- [x] "+" opens all actions: bolus, carbs, calculator, temp target, pump actions, care records,
      quick launch shortcuts.
- [x] "Manage" is the only menu: therapy, devices, app (the side drawer and the header gear go away).
- [x] "Manage" has History: the graph card has no calendar button, and the changing place of the bottom menu
      does not always show it.

## Stage 4: carbs dialog and bolus calculator

- [x] Carbs: big number, meal list, time and duration chips, temp target as one choice.
- [x] Calculator: result card with its three main parts, toggles with words, the rest folded,
      the button names the dose. Tests that the dose is the same as before for the same input.

## Stage 5: settings, journal, history, statistics

- [ ] Settings grouped, each row shows its current value.
- [ ] Journal as one list with filter chips; delete and "show removed" keep working.
- [ ] History with a date bar and a day summary.
- [ ] Statistics as one page with a period choice; AGP and cycle open from it.
