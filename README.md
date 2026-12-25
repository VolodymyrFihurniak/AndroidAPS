# AAPS 4.0.1 with autoISF 3.2.1 (release candidate)
* For documentation about AAPS without autoISF, check the wiki: https://wiki.aaps.app
* Everyone who’s been looping with AAPS needs to fill out the form after 3 days of looping
  https://docs.google.com/forms/d/14KcMjlINPMJHVt28MDRupa4sz4DDIooI4SrW0P3HSN8/viewform?c=0&w=1

> **Status: release candidate, not tested on a phone yet.** This branch moves autoISF 3.2.1 from
> AAPS 3.4.2.6 to AAPS 4.0.0. AAPS 4.0 is a big rewrite (Kotlin Multiplatform, Compose UI, Metro
> instead of Dagger), so most of the autoISF code was ported by hand, not just merged.
> Run it in open loop first and compare the results with your current autoISF 3.2.x build.

## What is autoISF?
AutoISF adds more power to the algorithm used in AAPS by adjusting the insulin sensitivity
based on different scenarios (e.g. high BG, accelerating/decelerating BG, BG plateau).
autoISF has many different settings to fine-tune these adjustments.
However, it is important to start with well-tested basal rate and settings for insulin sensitivity
and carb ratios.

## Where to find documentation about autoISF
* Please visit ga-zelle’s repository [GitHub - ga-zelle/autoISF](https://github.com/ga-zelle/autoISF/tree/A3.4.2.6_ai3.2.1).
* This repo contains a [ReadMe document](https://github.com/ga-zelle/autoISF/blob/A3.4.2.6_ai3.2.1/README.md) with a description of the latest changes to AutoISF
* The [**Quick Guide (bzw. Kurzanleitung)**](https://github.com/ga-zelle/autoISF/blob/A3.4.2.6_ai3.2.1/autoISF3.2.0_Quick_Guide.pdf) provides an overview of autoISF and its features

## What this branch contains
* [AAPS 4.0.0](https://github.com/nightscout/AndroidAPS/releases/tag/4.0.0) from the official
  [Nightscout AAPS](https://github.com/nightscout/AndroidAPS) repo, with its new design and features.
* autoISF 3.2.1 from [3.4.2.6+aisf3.2.1](https://github.com/T-o-b-i-a-s/AndroidAPS/tree/3.4.2.6+aisf3.2.1),
  merged into it. The git history of both lines is kept (a merge commit), so later updates of
  AAPS and of autoISF can be merged again.

### autoISF features in this build
* AutoISF algorithm 3.2.1: acce_ISF, bg_ISF, pp_ISF, dura_ISF, iobTH, SMB delivery ratio,
  "even/odd target" SMB control. The plugin can be selected without dev mode.
* Activity monitor: the steps and the movement of the phone change the sensitivity
  (settings: *OpenAPS AutoISF → Activity modifies sensitivity*). It also works with OpenAPS SMB.
  The app asks for the "Physical activity" permission when the activity monitor is switched on.
* Exercise mode (high temp target raises sensitivity) and the half basal exercise target
  (now in the units of the user) for AutoISF and SMB.
* Libre special settings: calibration offset/slope and smoothing of 1 minute values from xDrip+,
  a 20 minute stop of SMB after a new calibration, and a shorter database cleanup.
* 1 minute data (Libre 2/3 from xDrip+): the loop runs for every reading and starts its glucose
  status at the newest reading, as aisf did on AAPS 3.4. The BG value and the trend arrow on the
  main screen, the widget, the notification, the watch and the bolus wizard also change with every
  reading. AAPS 4.0 alone does all of this only every 5 minutes. The 5 minute grid of AAPS 4.0
  stays for autosens and the graph. Nothing to switch on:
  it works as soon as xDrip+ sends a value every minute ("Broadcast locally" in its Inter-app
  settings). How often SMBs are given is still limited by *SMB interval*.
* The AutoISF key values of every loop run are stored in the database (table `autoIsfValues`) and
  can be shown in the overview: add the series *AutoISF factors* (acce, bg, pp, dura, final) or
  *IOB threshold* to a graph below the BG graph. The sensitivity dialog shows the factors of the
  last run.
* BG parabola on the BG graph (option *BG parabola (autoISF)* in the BG graph settings, on by
  default): the fitted part is a solid line, the next 20 minutes are dashed and shown only together
  with the predictions.
* Exercise mode in the overview: the *Activity* tile (see the tiles below). It shows and switches *High temp target raises sensitivity*.
  It is shown while AutoISF or SMB is the active APS. While the mode is on, the widget shows the same
  icon next to the temp basal icon.
* AAPSClient shows the algorithm of the master (*ALG: AutoISF*, *DynISF*, *SMB*, ...) next to the
  OpenAPS status. Tap the card to see the debug lines of the last loop run of the master (the
  "Script debug" of aisf).
* Automation: actions *Enable/Disable glucose ISF weights*, *Set bgAccel weight*, *Set iobTH*,
  *Set automation state*; triggers *iobTH percent*, *BgAccel weight*, *Check automation state*.
* Automation States plugin: named states like `Sleeping` with their possible values. AutoISF
  reads `Sleeping` to stop the inactivity detection.
* Logs are rolled every hour into `Documents/aapsLogs` and kept for 30 days.

### Ready made automations
They are added once to the automation list. The AutoISF examples are **switched off**: their
values are only a starting point. Check and change them, then switch on the ones you want.

| Automation | When | What |
|---|---|---|
| AutoISF example: night, iobTH 80% | every day at 22:00 | iobTH 80% |
| AutoISF example: day, iobTH 100% | every day at 06:00 | iobTH 100% |
| AutoISF example: sport, high temp target | 1500 steps or more in 30 minutes | temp target 140 mg/dL for 60 min (with exercise mode on, this raises the sensitivity) |
| AutoISF example: meal, bgAccel weight up | BG ≥ 120 mg/dL, delta ≥ +6 mg/dL, bgAccel weight < 0.2 | bgAccel weight 0.2 |
| AutoISF example: after meal, bgAccel weight back | delta ≤ 0, bgAccel weight > 0.1 | bgAccel weight 0.1 (set your own normal value) |
| Daily settings export (**on**) | every day at 03:00 | export of the settings |

For the daily export, *Unattended settings export* is on by default (Maintenance settings). It needs
the master password: do one export by hand (Maintenance → Export settings), then the password is
kept for the automatic export. When it must be entered again, the app shows a notification.

For a sleeping state as in aisf: create the state `Sleeping` with the values `True` and `False` in the
Automation States plugin, and add *Set automation state* to the night and day automations. Once the
state exists, AutoISF uses it instead of the overnight hours to stop the inactivity detection.

### Unlocked in this build
* **Simple mode is off.** Simple mode hides the AutoISF settings and uses their default values
  (weights 0, AutoISF off), so AutoISF cannot work in it. It is off by default, and AutoISF switches
  it off every time it starts. The switch stays in the general settings for the other algorithms.
* **All objectives are done.** At every start, each objective that is not done yet is marked as
  started and accomplished, so closed loop, SMB, autosens, automation and the insulin concentration
  are open at once. Objectives that were done before keep their dates. This build is meant for users
  who looped with autoISF before: make sure you know how to run the loop safely.
* The debug controls of the objectives screen (*Enable fake time and progress*, *Reset*) are shown.
* Engineering mode is always on, so the AutoISF automations and Autotune are available.
* **All sensitivity plugins can be chosen**, as in AAPS 3.x: *Sensitivity Oref1*, *Sensitivity AAPS*
  and *Sensitivity WeightedAverage*. AAPS 4.0 shows the last two only with AMA. With SMB or AutoISF
  they work too, but UAM is off unless Oref1 is chosen.
* **Insulins by trade name**, as in JugglucoNG: the insulin editor offers *NovoRapid*, *Humalog*,
  *Apidra* (75 min) and *Fiasp* (55 min) beside the AAPS templates (*Lyumjev* is one already). Each
  takes the peak of the AAPS template it belongs to and the trade name as its name; peak and DIA can
  still be changed. The clinical curves of JugglucoNG are not used: they put the peak much later
  (Fiasp about 91 min, Lyumjev about 120 min), and the loop would then give more insulin.

### Basal card on the main screen
* **Colours "Graphite"**, chosen by the user: the black theme has a pure black page (dark pixels are off on an
  OLED screen) and cool near-black tiles, the white theme a pure white page and light grey tiles, both with one blue
  accent. The BG ranges, the predictions, the loop, insulin, carbs and basal have colours of the same lightness and a
  little muted (in range green, high amber, low red), so they no longer fight each other like the neon green and
  yellow did. Only the Compose screens use them; the old XML screens keep the AAPS colours.
* On a phone the top of the overview is a grid of tiles. Each tile has an icon, a title, a value and one short line.
  A tap opens the sheet of the tile (see *Tile sheets* below); a long press opens the full screen the tile showed
  before:
  - *BG* (wide): the value in the colour of its range, the trend, the age of the reading and the change over 5 minutes
    (the changes over 15 and 40 minutes are in its sheet); it opens the BG check. Beside it *Target*: the temp target
    with its time left and the colour of its reason, or "from profile" when no temp target runs; it opens the temp
    targets. The BG tile has no title line.
  - *Bolus* (the advice of the loop, see below), *IOB* (and under it the part from boluses; opens the IOB details) and
    *Basal* (the temp basal with the time left; opens the basal sheet).
  - *Carbs* (the carbs on board; "15 g needed" in the warning colour when the loop asks for carbs), *Activity* (see
    below) and *Loop* (*Closed*, *Open*, *LGS* or *Off*, or a paused or disconnected mode; under it the time left of a
    temporary mode, or else when the loop last ran, in the warning colour after 15 minutes; it opens the running modes).
    The autosens ratio is in the Loop sheet, and a tap on it opens the sensitivity details.
  - *Pump*: the reservoir and one line: low insulin, change cannula, the pump battery when it is critical (the AAPS
    warning level is 51 %, so a half full battery was always shown), or the age of the cannula. It opens the pump sheet.
    *Sensor* opens a sheet with the status: sensor, insulin, cannula and battery. *Profile*: the name, and the
    percentage or the time left of a temporary profile with a bar, yellow when the profile is changed; it opens the
    profile management.
    *Activity* (only while AutoISF or SMB is the active APS): *Off*, *On* (waits for a high temp target),
    or, while a high temp target runs with the mode on, the basal share and the ISF factor the loop
    uses (e.g. *basal 60 %, ISF ×1.7*). It opens a sheet with the mode switch, the activity target
    (start the *Activity* temp target preset, or cancel the running target, both with a confirm
    dialog; without a preset a link to the temp targets), the effect at that target (the same formula
    as the algorithm: c / (c + target − 99), c = half basal exercise target − 99) and the steps and
    heart rate of the last hour when a watch sends them.
  **Tile sheets.** Each sheet has the icon, the title and the state of its tile at the top, then
  cards with the quick actions and links. An open sheet reads its data again every 10 seconds, so the
  numbers, the ages and the time left follow the clock:
  - *BG*: the last hour as a small line with the time in range, a meter BG entry with +/− (save as a
    BG check, or calibrate when the CGM can), a link to the BG history.
  - *Target*: the running temp target with *Cancel*, the presets (a tap starts one), *Custom…*, the
    profile target now and its next change, a link to all temp targets.
  - *Bolus*: the advice of the loop. Only when the advice is *suggest* (open loop, or no SMB) is there
    a *Give* button for that dose; in closed loop with SMB the sheet only says that the loop gives it,
    so the dose is never given twice. Then another dose with +/−, *Record only*, the calculator.
  - *Carbs*: COB with a bar, the last meal, an entry with +/−, the time (now or ± minutes), the
    *Hypo* target switch, the calculator.
  - *IOB*: bolus and basal IOB, the activity now, until what time the insulin acts (when the IOB
    curve of the algorithm stays under 0.05 U), a chart of the IOB from the last bolus or SMB until
    it is gone, with the clock time of the dose, the full hours, now and the end, and the doses that
    still act (within the DIA), newest first: boluses and SMBs of the user and the loop with the
    insulin left of each, temp basals and extended boluses. A link to the IOB details.
  - *Basal*: the rate now in large type with the share of the profile, the time left of a temp
    basal with *Cancel* (or, without one, when the profile rate changes next), a chart of the last
    6 hours and the next 3 (given basal filled, profile dashed, a line for now), the basal given
    today against the profile and the difference, the last temp basals, an own temp basal, a link to
    the basal rates of the profile. The own temp basal starts empty: type a value (a percent, or U/h
    with the switch), tap a chip (0, 50, 80, 120, 150 %) or use + and −, then pick 30 min, 1, 2 or 4 h.
    The button names what it will start and is off until the value is valid. Below the field the card
    says what the value comes to (rate, difference to the profile, units more or less over the time)
    and, when the pump works in steps (e.g. 10 %), the value it will really take. A value over the limit
    of the pump or over the max basal of the settings is an error and stops the start. A warning that
    does not stop it: the value is more than 0.5 U away from the advice, or it raises the basal while
    glucose or the prediction is below the low mark. The card also gives an advice for the chosen time:
    from the last run of the algorithm (on a client: the run the master sent) it takes the lower of the
    lowest predicted value and the eventual BG, works out the insulin to the target with the ISF of the
    run, takes off the SMB that was just given, keeps within the room left to max IOB, and spreads the
    rest over the time. The percent is rounded down to the step of the pump, so the advice never gives
    more insulin than the maths. *Use* only fills the field. There is no advice (and no *Use* button)
    when the last run is older than 15 minutes, there is no glucose value, or the change is under
    0.05 U. When glucose or the prediction is below the low mark the advice never raises: it lowers
    (down to 0 %) or says to hold the profile rate.
    A line in the warning colour says when the rate may not be what the pump gives: the pump sent no data
    for longer than the *pump unreachable* time of the settings (at least 30 minutes; the loop does not
    call the pump when it changes nothing, so 15 to 20 minutes of silence is normal), it is suspended, or
    it is disconnected.
  - *Loop*: the running mode as segmented buttons, *Pause* and *Pump off* with a time, the last run,
    its decision and autosens, *Run now*, a link to the algorithm.
  - *Sensor*: sensor, insulin, cannula and battery with their age and a *Change* button where it
    applies, a link to the status light settings.
  - *Profile*: the profiles to switch to, the percentage and the time, *Switch*, *View*.
  - *Pump*: the connection, reservoir, battery, age of the cannula and of the insulin, basal now and last bolus,
    *Refresh*, *History*, *Disconnect pump* (the time is chosen in the Loop sheet), the pump screen.
  Every action closes the sheet, asks for the PIN when the element is protected and shows the same
  confirm dialog as the full screen. An AAPSClient that is not paired, or a role that may not do it,
  sees the sheet with the buttons off.
  The titles of the tiles are small and grey, the values large. With a big system font a line of words goes onto a
  second line. The graph card has no title row: the ranges and *Layers* are in one row, so the graph gets the height.
  The *Bolus* tile shows the advice of the loop, and a
  tap opens the Insulin dialog, where the same advice stands at the top with its numbers (BG in 1 h,
  eventual BG, insulin the loop needs, ISF, age of the run). The advice comes from the last algorithm
  run, not from the bolus wizard (which counts a negative IOB as missing insulin and so could advise
  a bolus at 3.9 mmol/l). In this order: BG below the low mark, carbs asked by the loop, or any
  prediction curve (IOB, COB, UAM, zero-temp) below the low mark in the next 2 hours means *no
  bolus*, with the reason; no need means *not needed*; in closed loop with SMB the loop gives the
  insulin itself, so no dose is offered; in open loop the dose is the need minus the SMB of that run,
  capped by the max bolus and rounded down to the pump step, and a button puts it into the amount
  field. Nothing is given until the user confirms with OK. A run older than 15 minutes gives no
  advice. The
  graphs sit in one card: the ranges 3 h, 6 h, 12 h and 24 h and the button *Layers* (the labels stay on one line and
  get smaller with a big system font on a narrow screen, as on Samsung phones; a very narrow screen shows *Layers* as
  its icon), the BG graph and a strip under it. The sheet of *Layers* has a switch for each layer (*Predictions*,
  *Parabola*, *GRU*, *Linear*, *IOB*, *COB*, *Basal*, *Activity*) with the colour and the line of the layer, so it is
  the legend too. It stays open while you switch (in simple mode the switches only show what is drawn). The history
  browser is in the bottom menu and in *Manage*. The predictions of the loop are dashed lines in the
  usual AAPS colours (IOB blue, COB orange, UAM yellow, zero-temp cyan) instead of dots, so the COB
  prediction is no longer mixed up with high readings. The strip under BG holds IOB (U, left axis),
  COB (g, right axis, in its colour), the SMBs and boluses, the insulin activity and, at the bottom,
  the basal band: it grows up from the bottom edge (given basal filled, profile basal dashed). Before
  this, IOB and COB were areas on the BG axis with no scale of their own and the basal hung from the
  top of the BG graph. The graph settings (pencil on the BG graph) can still switch each layer, and
  *Glucose as a line* draws the readings as a line instead of dots (above the high mark in the high
  colour; a low reading keeps its red dot). Without events (notes, exercise, a running mode that is
  not closed loop) the belt above BG is a thin strip instead of an empty 48 dp box. The names of the
  graphs below BG are on the left, so they no longer cover the labels of the right axis, and the
  AutoISF graph names its five lines (acce, bg, pp, dura, final) in their colours. The low and the
  high mark are dashed lines with their value on the right. The target is a thicker line with
  *target* and its value on the left. A config saved before gets IOB, COB and
  the basal switched on, and a graph with COB alone below BG is removed. A hold on the graphs shows the values of that time in a card, as in xdripswift: the time
  (with *forecast* after now), the glucose large with its unit, then IOB, COB and basal with their
  names. The card stands at the top on the side away from the finger. Under the IOB strip a mini map
  shows the whole loaded range with the shown part framed; a tap moves the graph there, a drag moves
  it with the finger. The BG graph grows to fill the screen, with at least 200 dp. Under the graphs: the statistics of today (time in the
  overview's range, CV and the average, each with a bar; tap opens the statistics).
* **Landscape and tablets** show the same cards: on the left the cards (a tablet has a large clock
  above them), on the right the graph card with the statistics of today. The BG graph there fills the
  height of the screen too. The card has no title there: the ranges and *Layers* are in one row, so
  the graph gets the height. Before, a turned phone showed the old screen with the BG circle and the
  chips. The status (sensor, insulin, cannula, battery) opens from the *Sensor* tile.
* The bottom menu has **five places that never move**: *Log* (the treatment history), *Statistics*, a *+* in the
  middle (the *Add* sheet, a pill of 56 x 32 dp like the Material indicator), one changing place and *Manage* (the
  menu of the app, see "Redesign, part 3").
  The changing place shows the first of these that applies: a loop request waits, the BG source has a problem,
  permissions are missing, the pump needs setup, objectives are not finished (*Objectives 3/12*), scenes exist; when
  none applies it shows *History*. When the first one goes away, the next one shows up, and nothing else moves. Before,
  the number of buttons depended on how many setup buttons were visible, so the menu rearranged itself when for
  example the objectives were finished. There is no *Home*: the menu belongs to the
  home screen, so Home did nothing. Every label has one line and one size, and the labels do not follow a system font
  bigger than 100 %, five buttons do not fit then. A label that is still too long gets smaller instead of breaking in the
  middle of a word. The *+* is painted behind a normal icon slot, so its label is on the same line as the others.
* **Who gave it**, in the treatment history: each bolus and each temp basal gets a small line
  *Algorithm* (an SMB or a TBR of the loop), *Automation*, *Client: <device name>*, or *You* with the
  screen it came from (*You · Bolus wizard*, *You · Wear*, ...). It is read from the user entry log,
  no database change. From now on the master writes the device name of a paired client into the
  user entry of each action it does for that client; older client actions, and records entered in
  Nightscout, show *Client or Nightscout*. A bolus read from pump history has no line.
* The strings this build adds (basal card, graph card, statistics, menu, AutoISF settings and
  automations) have a Ukrainian translation. Upstream strings still come from Crowdin.
* **Basal card** next to IOB and COB, in their style: the basal given now in U/h, and under it the
  percent of the active profile and the state: *By profile*, *TBR · 12 min left*, *PS 110%* while a
  profile switch is active, or *Asked 0.90 U/h* while the loop asked for a temp basal the pump has
  not set yet (open loop, or a failed command). The percent is worked out against the basal of the
  profile at this time, with the percent of a profile switch already in it, so a TBR and a profile
  switch are never mixed up; "—" when the profile basal is 0 or not known.
* The card does not show an old rate as the basal now. With no pump data for 15 minutes it shows
  "—" and *No recent pump data*. A pump that suspended itself shows 0 U/h and *Suspended by pump*,
  a disconnected pump 0 U/h and *Pump disconnected*. On AAPSClient the data of the master's pump is
  used.
* Tap the card for the details: profile, profile basal now, basal given, percent, profile switch,
  temp basal and the time left, the age of the pump data, the basal of the profile over the day,
  and a button to the profiles.
* The icon-only temp basal chip is gone: the card shows the same icons.
* IOB/BAS graph: the basal band is at the bottom and grows up, IOB starts above it. Where more basal
  is given than the profile, the band is orange; where less, blue.
  While the pump itself is suspended the given basal is drawn as 0. Holding a graph shows the
  profile basal of the same minute next to the given basal. The basal band can be switched off in
  the settings of the IOB graph (*Basal (profile and given)*); a graph setup saved before keeps it on.
* Only the display changed: the basal the loop, the pump and the IOB calculation use is the same.

### Personal prediction (experimental)
A test feature that learns from the history on the phone how BG reacts to insulin, carbs and the
time of day, and predicts BG for the next 2 hours as two curves. **It never changes insulin
delivery**: the loop, SMB, temp basals and all limits work as before, and the loop never waits for it.
* Switch it on in *Config Builder → Experimental → Personal prediction*. Its one setting is how many
  days of history it learns from (180 by default, 30 to 730); older days count less (half every 90
  days), and a moment whose next 2 hours reach 80 mg/dl or below counts 8 times (only for the two
  networks, not for the personal ISF), because lows are rare and a plain mean error is smallest for a
  curve that never goes low (measured on made-up days: a tenth more lows seen, 3 % worse mean error at
  60 minutes). The model is saved on the phone and is not part of the settings export.
* **Two curves.**
  * *Expected*: where BG really goes, the loop included, as the loop usually acted in the history. A
    small recurrent network (GRU, 32 units) reads the last 3 hours step by step (BG, insulin, IOB,
    carbs, COB, temp basal, time of day) and what BG did at the same time of day on the last 7 days.
  * *No more insulin*: what happens if nothing more is given, like the IOB curve of the loop. A
    linear part learns the personal ISF by time of day (kept within 50 % to 200 % of the profile ISF),
    how strongly and how fast carbs act (absorption of 1 to 6 hours), what BG does on its own by time
    of day, and the BG trend; it is pulled towards the profile, so with little data it stays the
    profile. The insulin acts along the known curve of each dose. A small network (16 inputs, 32
    units) learns what is left over at 30, 60, 90 and 120 minutes, limited to ±60 mg/dl.
  * All in plain Kotlin, on the phone.
* **How it learns.** The history becomes a grid of 5-minute steps (BG, every bolus and SMB with its
  own insulin curve, temp basals and extended boluses as insulin above or below the profile basal,
  carbs, the profile active at that time). Priming boluses are not counted. Meals that were eaten but
  not entered are found from BG alone (a rise faster than insulin and entered carbs explain) and left
  out of the linear part, so a full closed loop without carb entries does not make insulin look weak.
  A meal that goes on now (BG rose faster than insulin and entered carbs explain in the last 30
  minutes) goes on in the curve and fades as fast as it already slows down, as oref's UAM does; the
  GRU gets that rise as an input too. What BG does on its own is kept within 1 mmol/l per hour.
  With a 1-minute sensor
  the grid is built 5 times, shifted by 0 to 4 minutes (for the last 180 days at most), so the
  expected curve sees 5 times more moments; it keeps at most 100 000 of them.
* **How it is measured.** The last 14 days are kept back as test days, and the 7 days before them
  as validation days. The networks learn from the days before those and stop when the validation
  days stop getting better; the test days only measure. A moment whose next 2 hours reach into the
  next part is left out, so no part sees the BG of the next one. On the test days both curves,
  AutoISF (its stored loop runs), a yardstick that reads only BG and "BG stays the same" are
  compared as they would be live, at 30, 60 and 120 minutes, on the same moments. The yardstick
  ("BG only": one ridge fit per point on the BG change over 5 to 60 minutes, BG against its 24-hour
  mean, BG and the time of day, the idea of the forecast of
  [JugglucoNG](https://github.com/ctqvva/JugglucoNG)) shows whether a curve earns its size. For each
  curve the plugin also counts the lows below 70 mg/dl at 30 or 60 minutes that it saw coming and
  its false warnings, and gives the 60-minute error minus that of AutoISF with a 95 % range over
  the test days (whole days drawn again 1000 times); a range that holds 0 is not sure. A curve is
  *ready* when it beats AutoISF at 60 minutes there, and those moments cover at least half of the
  test days, and, once there are at least 20 lows on those moments, it sees at least as many of
  them coming as AutoISF; without enough stored AutoISF runs neither curve is ready. Then both
  learn again on all days. The database may keep the loop runs for fewer days, so
  the plugin keeps its own copy of the AutoISF predictions of the last 15 days (at 30, 60 and 120
  minutes, one every 5 minutes); the log shows for each test day which part of it had a run.
* **Live check.** The plugin also keeps its own forecasts of the last 8 days and checks them every
  hour against the real BG, next to AutoISF and "BG stays the same" on the same moments. A curve may
  give a dose only when it is better than AutoISF at 60 minutes in this live check, on at least 3
  days of moments with an AutoISF prediction, **and** it is *ready* on the kept-back test days as
  well: both checks, never one of them. The screen shows the table of the last 7 days.
* **When it learns.** When it is switched on without a model, then once a day while the phone is
  charging (after two days also without a charger), or on *Train now*. The final GRU starts from
  the one of the last model when it has the same size, so one more day of data needs few epochs.
  The GRU that is measured does so only when the last model never saw the validation and test days;
  else its test error would look better than it is.
  A training stops after 20 minutes at most, and *Stop* ends it; the old model stays until a new one
  is ready. The two passes of the expected curve take at most 6 minutes each, and never more than
  what is left of those 20 minutes once 3 are kept for measuring and saving, so a slow phone finishes
  with a model instead of being stopped with nothing. It needs at least about
  4 weeks of history (3 of them are kept back to validate and test). A model saved by an older
  version is not used; it learns again.
* **Every minute.** Each new reading in the database gives a new forecast that starts at that
  reading, not at the last whole 5 minutes.
* **Its screen** shows one ready line per curve, the error table (both curves, AutoISF and "BG stays
  the same"), how many 1-minute phases were used, how long each part of the training took, what it
  learned (ISF and BG on its own at 3:00, 9:00, 15:00 and 21:00, the carb factor and absorption), the
  buttons *Train now*, *Stop* and *Reset model*, and a log of each training (with insulin per day as
  the model sees it, to compare with the TDD) and of both curves every 15 minutes, as on the NSClient
  screen.
* **Graph.** The BG graph gets two layers (in the layer menu only while the plugin is on, on by
  default): the GRU curve as a solid purple line with a dashed band of its typical error, and the
  linear curve as a dashed purple line. The layer switches of the graph card name them *GRU* and
  *Linear*, and the value card shows both values on the future part. A forecast older than 15
  minutes is not drawn.
* **Insulin dialog.** Under the advice of the loop a second block *Model advice (experimental)*:
  the same guards first (BG low now, no fresh forecast, not ready, a low in the next 2 hours on either
  curve, BG falling), then the units missing or too much (with the grams that would cover them), from
  the eventual BG of the "no more insulin" curve, the target and the ISF (never below the profile
  ISF), rounded towards 0 to the pump step. A learned ISF below the profile also lifts the eventual
  BG itself, so the advice takes the lower of two end points: the one of the curve, and the one with
  the insulin counted at the profile ISF. In closed loop with SMB it notes that the loop may give
  part of it. The expected curve gives no dose: it already holds what the loop gives next. Under it
  BG in 30, 60 and 120 minutes on both curves, the eventual BG, the personal ISF, the typical error
  and when the model learned. There is no button: a dose is typed by hand.
* **Warnings.** In the settings of the plugin two switches, off by default: *Warn of a low* (the
  forecast, minus half of the typical error the test days measured for that point, goes below the low
  mark in the next 30 minutes; that lower edge is the value the warning names, because a curve fitted
  on the mean error lands above a real low more often than in it) and *Warn of a high* (above the high mark
  in the next 60 minutes). They use the GRU curve, and do not wait for the live check: a warning is
  not a dose. The same warning comes again after 30 minutes at the soonest.
* **Copy report** on the plugin screen puts a text report of the model, both error tables, the live
  check and the log on the clipboard, to send when something looks wrong.
* **Its data** (the model, the copy of the AutoISF predictions and its own forecasts) lives in files
  of the plugin, not in the settings, so a settings export stays small. A model kept in the settings
  by an older build moves to its file on the first start.
* It works on AAPSClient too, from the client's own database.

### Ported from iAPS and JugglucoNG (not tested on a phone)
Ideas and code from [iAPS](https://github.com/Artificial-Pancreas/iAPS) (MIT) and
[JugglucoNG](https://github.com/ctqvva/JugglucoNG) (GPL-3.0). Everything is **off by default**.
* **Keto protection** (OpenAPS AutoISF > Keto protection). When the loop asks for a zero temp, a
  small safety basal (5-50 % of the profile basal, or a fixed rate up to 2 U/h) runs instead, so
  there is never many hours without insulin. Only when BG is at or above the target, never with an
  SMB in the same run. "Only with negative IOB" (on by default) waits until IOB is below minus one
  hour of basal.
* **B30** (OpenAPS AutoISF > B30). After a meal bolus of at least *minimum bolus* with a low temp
  target, the loop runs a higher temp basal (basal × factor, at most max basal) for 30 min. It never
  lowers what the loop wants and never runs when the loop holds back insulin. While BG is still low
  and flat it also stops SMBs.
* **Auto CR** (OpenAPS AutoISF settings). The loop changes the carb ratio by the same factor as
  AutoISF changes the ISF. The bolus wizard keeps the profile CR.
* **Loop settings in a scene** (new wizard step "Loop settings"). A scene can change ISF, CR and
  basal (50-200 %), max IOB, the SMB and UAM minutes, iobTH and the AutoISF weights, like an iAPS
  override. It can also end on its own: when carbs are entered, or when BG goes above or below a
  limit. Only the AutoISF loop reads these settings.
* **Low warning needs a confirmation** (personal prediction). A low forecast far away must be seen
  in two readings, and a fall back to the level before a short rise without insulin is not a low.
  A low soon or strong insulin still warns at once. From JugglucoNG.
* **Meal calculator in the carbs dialog.** "Add food" searches My foods and 232 common foods
  (USDA values, names in English, Ukrainian and Russian) on the phone, and on request
  [Open Food Facts](https://world.openfoodfacts.org) by name or by a typed barcode. Each food with
  its weight adds carbs, fat and protein. Typing carbs by hand clears the list.
* **Fat and protein as extended carbs** (carbs dialog settings). With the setting on, the fat and
  protein of the meal become extended carbs of the same entry, after a delay (Warsaw method, factor
  0.5 by default). From iAPS.
* **Carbs from a meal photo** (carbs dialog settings). With your own API key for OpenAI, Anthropic
  Claude or Google Gemini, the Photo button sends a photo of the plate (made smaller, 1024 px) and
  adds the foods it sees. It is only a guess: check every amount. Only on Android.
* **Insulin curves from the studies:** [docs/insulin-curve-evidence.md](docs/insulin-curve-evidence.md),
  a short reading aid from JugglucoNG.

### Screens from the UI review (not tested on a phone)

Changes from the UI review of 2026-12-20 (findings П1–П26 and Ф1–Ф19 of the review, mockups "before / after").
They change the screens only: no dose calculation, limit, PIN or confirmation is changed. Nothing here is tested
on a phone yet; the screenshot tests draw them.

- **Insulin dialog (Ф1, П8).** The amount field comes first. The advice of the loop and of the personal prediction
  come under it, folded to two lines; "Why?" opens the numbers. An advice that warns (low now, low predicted, carbs
  needed, BG falling, too much insulin) is never folded and stays above the field. "Record only" is one of two
  segments, "Give with the pump" and "Record only", and the button says what happens: "Give 0.80 U with the pump" or
  "Record 2.00 U without the pump" (the screen reader reads the same text). A record-only dose has an outlined
  button in the warning colour. The eating soon switch shows its target and duration.
- **Bolus sheet (Ф19, Ф2, Ф7, Ф4).** One "Give" button. The advice of the loop no longer gives its dose at once:
  "Use" puts it into the amount, and the dose is given with the same button (one tap more, chosen on 2026-12-20).
  "Record only" is a segment over the button, not a chip next to the amounts. The advice of the personal prediction
  is one line under the advice of the loop, the highest amount is shown, and "Open full dialog" opens the Insulin
  dialog.
- **Carbs sheet (П7, Ф2, Ф7).** The temp target with the carbs is one choice of None, Hypo, Eating soon and Activity,
  the same three targets as in the Carbs dialog (before, the sheet had the hypo target only). The highest amount is
  shown, and "Meal calculator" opens the Carbs dialog with its meal calculator.
- **Pump sheet (Ф11).** The pump is disconnected in one place, the card "Temporary" of the Loop sheet, where the time
  is chosen and the button says "Disconnect for 30 min". The pump sheet has a row that opens it (before, it had its
  own "30 min" button).
- **Target and Profile sheets (Ф11, Ф16).** "Custom…" and "All temp targets" opened the same screen; they are one
  link, "Own target, presets and history". When a percentage runs that is not one of the chips (70 %), it gets a chip
  of its own ("70 % · now") and is the one picked, instead of 100 %.
- **Basal sheet (Ф6).** The chart and the last changes are folded to one line with the sums of today ("Chart and
  changes"), so the own temp basal is not two screens down. The own temp basal is three steps in the order they
  depend on each other: 1 time, 2 value, 3 the advice of the loop for that time. The quick percent chips stay
  (0 % is kept as a fast way to stop the basal).
- **Main screen tiles (Ф15, П5, П6).** When the loop gives the insulin itself, the Bolus tile says "≈1.20 U, loop
  gives it (SMB)" in a muted colour, so it does not read as a dose to give. The pump tile says "low insulin" or
  "Battery 12 %" in words. A changed profile says "temporary · 1h 20min" in words, not only by its colour.
  A screen reader names the long press of a tile ("Open full screen").
- **Notifications (П19).** "Dismiss all (3)" over the list closes the routine notifications. An urgent or important
  one, and one with its own action, stays.
- **Personal prediction screen (Ф14).** The buttons come first, over the cards. "Reset model" asks first and says
  that the Insulin dialog shows no advice of the model until it has learned again. "Copy report" says "Report copied".
- **Bolus wizard (П5).** The toggles of what the calculation uses have a word under their icons (BG, TT, Trend, IOB,
  COB), and so do the carb types (Normal, Some fat, Fatty). The calculation is not changed.
- **Profile editor (П25, part).** The reset button next to save asks before it drops the unsaved changes.

### Layout fixes of 2026-12-24 (seen on an emulator, not tested on a phone)
Found on pictures of every menu with the test devices, in Ukrainian, light and dark, with a big font and a small screen.
- **Tile sheets** open in full height. Before, the button at the end of a long sheet was under the edge of the screen.
- **Units** in the calculator and in the care, temp target and calibration dialogs are in the language of the app.
- **Maintenance.** The chips *Local* and *Cloud* are under the text and not beside it.
- **Other cut texts.** The basal sums, the title of the *Activity* tile, the carbs column of the daily doses, the unit
  in the *Average* card, the word *Active* on the insulin card.
- **Version label.** It stands inside the header and keeps its size with a big font. Before, the tiles moved under it.
- **Temp target cards.** The icon stands before the name. Before, a long name lay over it.
- **Names of rows, fields and buttons** in the calculator, the entry dialogs and the tile sheets: a word wider than its
  place gets smaller letters, it is not broken.
- **BG, IOB and COB** at the top of the insulin and carbs dialogs go onto a second line. Before, the COB was cut off on
  a narrow screen with a big font.
- **Glucose tile.** The change over 5 minutes was not visible on a small screen with a big font.
- **Presets** of the target sheet are cards, so their round ends do not cut the text.
- **Bell.** The number on it is not cut with a big font.
- A glucose value older than 9 minutes is always struck out. Before, the mark could stay off when the signal was lost.
- **Manage** page: the cards stay under the header when the page scrolls. Before, they moved under the name of the page.
- **mmol/L** in the statistics, the history, the profile and the settings summary is in the language of the app.
- **Objectives.** The texts of the test controls are translated.

### Test devices (not tested on a phone)
For trying the app on a phone without a sensor and a pump. They are temporary. They are only in the test app "AAPS Test":
the usual AAPS and AAPSClient do not have them in their lists.
* **Test pump** in Configuration > Pump: a virtual pump whose reservoir and battery go down and fill up
  again on their own.
* **Test sensor (made up data)** in Configuration > BG Source: a reading every 5 minutes and, on the first start, the
  24 hours before. Its settings choose what it shows: a day with meals, stable, high, low or signal lost. The curve does
  not react to insulin or carbs.
* The test sensor is in the list only while the test pump or the virtual pump is selected. With a real pump it is off.
  After a switch to a real pump the loop stays off for 24 hours after the last made up reading, and a bolus is not
  possible for 15 minutes.
* Made up readings are not sent to Nightscout, xDrip+ and Tidepool. Boluses, carbs and temp basals of the test pump are
  sent like those of the virtual pump, so do not connect the test app to your real Nightscout site.
* `./gradlew :app:assembleFullRelease -PaapsTestApp` builds the app as "AAPS Test" with its own id
  `info.nightscout.androidaps.test`. It installs next to the real AAPS and does not touch its data.

### Redesign, part 1: fixes (not tested on a phone)

Findings of a visual check of 2026-12-24. They change the screens only: no dose calculation, limit, PIN or
confirmation is changed. The screenshot and size tests draw them.

- **Numbers in the tile sheets** use the decimal sign of the language of the phone (0,80 in Ukrainian, 0.80 in
  English), also on the "+0,5" chips.
- **Basal tile.** The second line of a running temp basal is only the time left, "28 min left".
- **Pump tile.** The title is "Pump". Before, a long model name was cut.
- **Big system font.** A tile grows and a line of words goes onto a second line. A word that is wider than the tile
  gets smaller letters, it is not broken in the middle.
- **"Cancel"** of a running temp target, temp basal or activity target is a filled button.
- **A tile sheet opens when its data is there.** Opened empty, it could stay at the bottom edge of the screen. When
  the data cannot be loaded, the sheet says so.
- **Profile sheet with no active profile** says "No profile is active yet". No profile is picked in advance, and
  "Switch" works after you pick one.
- **Ukrainian** texts of the sheets say "петля" for the loop.

### Redesign, part 2: home screen and header (not tested on a phone)

Screens only: no dose calculation, limit, PIN or confirmation is changed.

- **Header.** The name of the app, search, and a bell with the number of notifications. The round bell button over the
  graph is gone. The menu and the settings button go away in part 3.
- **Tiles** have the same three lines and are grouped: insulin; food, activity and the loop; pump, sensor and profile.
  What left the tiles is in their sheets: the autosens ratio (Loop sheet), the pump model and the age of the insulin
  (pump sheet), the changes over 15 and 40 minutes (BG sheet).
- **Graph card.** The ranges and *Layers* are in one row, the layer switches are in its sheet. The calendar button is
  gone: the history browser is in the bottom menu, and in *Manage* when another item takes its place there.

### Redesign, part 3: "Add" and "Manage" (not tested on a phone)

Screens only: no dose calculation, limit, PIN or confirmation is changed. The same actions open the same screens.

- **The + is "Add".** Its sheet has everything that gives insulin or writes a record: your shortcuts and quick
  wizards at the top, then *Bolus*, *Carbs*, *Calculator* and *Temp target* as large cards, then the pump (temp basal,
  extended bolus, their cancel buttons, actions of the pump) and *Care and records* (sensor, cannula, battery, BG check,
  exercise, note, question, announcement). The floating row of shortcuts over the home screen is gone: the shortcuts
  are in this sheet, and *Change* opens their settings. A long press on a shortcut says what it does.
- **"Manage" is the only menu.** It is a page over the home screen with *Therapy* (profile, insulin, temp target,
  quick wizard, automation, scenes, food, profile helper, history browser), *Devices* (pump, BG source, site rotation,
  clients) and *App* (settings, configuration, maintenance, setup wizard, about, exit). Back, the arrow in the header,
  or *Manage* again goes back to the home screen.
- **Gone:** the side menu, its button in the header and the settings button. In simple mode the header still shows the
  crossed gear, which is not a button now.
- **Narrow screen or big font:** cards go from two columns to one, so no word is broken.

### Redesign, part 4: carbs and calculator (not tested on a phone)

Screens only: no dose calculation, limit, PIN or confirmation is changed. A test checks that the same input asks
the calculator for the same dose as before.

- **Carbs.** The grams are a large number with *−* and *+*. *When* is one choice: now, +15 min, +30 min or another time.
  *Duration* is one choice: 0 to 3 h, or *More*. The temp target is one choice (none, hypo, eating soon, activity).
  With a meal, the number is the sum of the meal, and *Clear meal* empties it. The button says what it records
  ("Record 24 g").
- **Calculator.** The dose is in a card with the parts that make it (carbs, BG, IOB and so on). *All calculation steps*
  shows the full calculation. What the calculation uses is switched by words. Correction, percentage, BG, carb time,
  profile and notes are folded under one row, which opens by itself when the BG is old or missing. *From meal* adds the
  carbs of a food. It adds no fat and protein, for that use the Carbs screen. The button says what it does
  ("Deliver 1.90 U, record 24 g").
- **Food type** (Normal, Some fat, Fatty) is chosen by words; the icons are gone.

### Redesign, part 5: settings, statistics, history, journal (not tested on a phone)

Screens only: no dose calculation, limit, PIN or confirmation is changed.

- **Settings** stand in three groups: *Treatment*, *Devices and data*, *App*. Under most headings is the current value,
  for example the highest bolus and carbs, or the kind of bolus protection.
- **Statistics** is one page for the last 7, 14, 30 or 90 days: time in range (3.9 to 10 mmol/l) with five bands,
  mean glucose, GMI and insulin per day. It says when the glucose readings cover only part of the period. The old
  four tabs are now pages linked from it: time in range by day, insulin by day, daily profile (AGP) and cycle by
  weeks. The screen remembers the chosen number of days.
- **History** has the day between two arrows, and *Now* in the top bar. Under it are three numbers for that day:
  time in range, mean glucose and insulin. It says when the glucose readings cover only part of the day.
- **Journal** (the old treatment history) opens on *All*: every record of the last 30 days in one list, by day, with
  the bolus insulin and the carbs of each day. Basal insulin is not in that sum. Filter chips show one kind, with
  boluses and carbs now apart. Records are removed, and removed records shown, under their chip; a tap on a record in
  *All* opens it. With a closed loop, *All* holds many temporary basals.

### Redesign, part 6: one style for all screens (not tested on a phone)

Where this part differs from the parts above, this part counts. It changes the screens and the texts. No dose calculation,
limit or PIN is changed, and every confirmation stays.

- **Colour means a state.** The rest is black, white and grey. Insulin is blue, food orange, targets violet. What is
  chosen is black on white (white on black in the dark theme). Every state is also said in words.
- **Glucose board** in place of the glucose tile, over the whole width: the value, *In range*, *High* or *Low*, the trend,
  the age, the place in the range, the glucose expected in 30 minutes and what the basal does now. A value older than
  9 minutes is grey and called old. After 15 minutes without a value there is no large number: the board says for how long,
  what the pump gives meanwhile, and to check with a finger prick. The loop, the search and the bell are on the board.
- **Six tiles:** IOB, COB, basal, bolus, target, profile. The pump, the sensor and the cannula are one row under them.
  *Activity* is in the sheet of the target. With a big font the tiles are two in a row, with a very big one a list.
- **The dose on the button.** The confirmation says "Give 0.80 U": the amount after the limits and the rounding, as the pump
  gets it. When a limit has changed the amount, it says so.
- **The glucose stays in sight** in every dialog and sheet that gives insulin or carbs.
- **What needs you** (a request of the loop, a problem of the glucose source, permissions, a pump that is not set up) stands
  in words under the board, all of it at once. The bottom bar never changes: *Home*, *Log*, *+*, *Statistics*, *Manage*.
  It stays under the log and the statistics too.
- **Notifications** are in two groups: what needs an act, and what is good to know.
- **Settings** have a page of their own for each heading, a search over all of them, and the limits beside the values. A
  warning says when the alarm for lost glucose is off.
- **Lists, not carousels,** for profiles, insulins, temp targets and quick boluses.
- **Care records** (sensor, cannula, battery, BG check, note and so on) have one form, and the button says what is written down.
- **Manage** is a list. Each row says its state now, so most pages do not have to be opened to look.
- **Automation** reads each rule as a sentence, "If ... then ...", with a switch on it. The order is changed in its own mode.
- **Objectives** have names. The current one stands on top, the finished ones are folded.
- **The loop modes in words.** Each mode in the *Loop* sheet has a line on what it does; LGS is called *Only guards against
  lows*. The own temp basal has the advice on top and no numbered steps.
- **No button floats over a list** of temp targets, insulins, quick boluses, rules, scenes, food or paired phones. The plus is
  in the top bar, and the main button under the page says what it does, for example *5.0 for 45 min* or *Turn on Fiasp*.
- **Extended bolus:** the warning that the closed loop stops stands on the page and in the confirmation. It no longer pops up
  before the page.
- **Site rotation:** each site on the body has the number of days since it was last used, and a line names the one that has
  rested longest.
- **Statistics** say first how many days of the period have data. **Journal** folds the decisions of the loop into one row.
- **First run** has five stages, and its first page says what to have at hand. The order of the pages is changed: the master
  password and the units come before the sensor. What is asked is the same.
- **Direct sensors** have the same style.

### Direct sensors (experimental, not tested on a phone or a real sensor)
* **BG source *Direct sensor*:** AAPS reads the sensor itself by Bluetooth, with no other app, one sensor at a time. The
  protocols and calculations come from [Glucy](https://github.com/ctqvva/Glucy) 1.3.4-Alpha and
  [Juggluco](https://github.com/j-kaltes/Juggluco) (GPL-3.0-or-later), the Bluetooth layer and Dexcom from AAPS 4.1.
* **None of them was tried on a real sensor.** They were tested only with made up sensors, built from what the drivers
  know. Compare with a fingerstick before the loop uses the values.

| Sensor | To connect it | Good to know |
| --- | --- | --- |
| Libre 2 / 2 Plus | hold the phone to it | a scan also fills a gap of up to 8 hours |
| Libre 3 / 3 Plus | the keys of Abbott's app, then hold the phone to it | the keys are not part of AAPS, see below |
| Dexcom G7 / ONE+ | the code on the applicator | a certificate once on a phone, from a QR code; it is not part of AAPS |
| Medtrum Nano | the serial number | no value before the first fingerstick |
| CareSens Air | the code on the box | |
| Accu-Chek SmartGuide | the code on the applicator and the PIN | without the correction the maker's app makes after 12 hours |
| Sinocare iCan | the serial number | must be started in the maker's app first |
| Sibionics GS1, 2, GS3 | the code on the box | with the name alone the average sensitivity counts |
| AiDEX X / LinX | the serial number, or from the list | connecting starts a new sensor; not the F series |
| Yuwell Anytime | the name and the code of the sensor | Anytime 3 gives no value before its whole history was read |
| Glutec MQ | the name | the first fingerstick gives the sensitivity, no value before it |

* **Not possible:** Ottai / Syai and the F series of AiDEX need keys from the server of the maker. Libre 1 has no Bluetooth.
* **Libre 3, the keys:** a sensor answers only an app that has the keys of Abbott's app. They belong to Abbott, so AAPS has
  neither the keys nor an address of them. The user adds them once: a JSON file, or an https address and the SHA-256 of
  the file. A file with another checksum is not opened. The keys stay in the private storage of the app, out of every
  export and log.
* **Libre 3, the account:** a sensor that was started in Abbott's app answers only the number of that LibreView account.
  To move it to AAPS, sign in to LibreView for the account ID, or type the ID. The password goes into one request to
  Abbott's server, and is not kept. No glucose is sent there. A new sensor needs no account: it gets a number of this
  phone. A sensor that AAPS has connected keeps its number when the choice changes. The sign-in was tried only with a
  made up server.
* **Connect:** Manage > the BG source, or the *Sensor* tile. A new Libre is started only after a question. The sensor is
  taken away from its other app.
* **Values:** at the time the sensor measured them. No value goes to the loop during the warm-up, more than a day after
  the end, outside of 20 to 600 mg/dL, from the future, from a damaged message, or when the sensor doubts it. A gap is filled
  from the history of the sensor. The *Libre special settings* count for Libre 2 and 3 only.
* **Fingerstick:** Medtrum Nano, AiDEX X, Anytime 5 and Glutec MQ can be calibrated on the screen of the sensor.
* **Screen of the sensor:** its state and what to do, the last value, its start and end, the link, the skin
  temperature. The *Sensor* tile shows the same in short; a long press opens the supplies.
* **Sensor errors:** a list of the last 3 weeks: when, what it means, how often, and the code of the sensor or the
  phone. *Copy the list* copies it without the serial number, the address and the keys.

### Fixes compared to AAPS 4.0
* **Bolus PIN works on its own, as in AAPS 3.4.** AAPS 4.0 ignored every protection while no master
  password was set, and the bolus protection while the settings had none, without telling. Now each
  level (application, bolus, settings) is protected on its own. Opening settings that have no
  protection does not let the next bolus pass without its PIN.
* **Commands from AAPSClient no longer expire because the phone clocks differ.** A command is valid
  for 8 seconds, and the master checked that time with its own clock: a master clock ahead by 8 s or
  more made every command "expired". The client now learns the clock of the master from its signed
  answers and gives the time in that clock. The first command after a start can still expire when
  the clocks are far apart; the next one works. A master that receives a command late (screen off,
  battery saving) still rejects it, on purpose. The NSClient log shows how late an expired command
  was (master) and how far the clocks are apart (client).
* **The NSClient log shows why a client command got no answer.** AAPS 4.0 wrote it only to the AAPS
  log file. Now the master writes to the NSClient log how many seconds each command took to come,
  why it ignored a command (wrong signature, old command number, phone not paired, clock more than
  5 minutes off), and when Nightscout refused its answer. Before, a refused answer was logged as
  written, and the client only showed "No reply from the master in time". The client logs the
  command number that got no answer, so a late answer can be found next to it.

Everything of aisf 3.2.1 is ported. The aisf widget showed the AutoISF factor as "ai: 85%"; the
AAPS 4.0 widget shows the profile ISF and the ISF in use (from → to), which for AutoISF is the
result of AutoISF.

### Changes compared to autoISF 3.2.1 on AAPS 3.4
* The UKF smoothing plugin of AAPS 4.0 is used. It comes from the same source as the one in aisf.
* The database version is 37 (AAPS 4.0 = 36, plus the autoISF table). A database of an
  aisf 3.2.x build (version 32) is upgraded: the migration adds what AAPS 4.0 added in its own
  version 32, so no data is lost.
* Automations, automation states and settings of aisf 3.2.x are read with the same names.
* The steps count trigger uses the newest steps of the last 5 minutes, from the watch or from the
  phone. This is the newer fix of ga-zelle for AAPS 4.0, not the 1 minute window of aisf 3.2.1.

## Keeping up with autoISF
ga-zelle, the author of autoISF, works on autoISF for AAPS 4.0 in the branch
[`400-dev/v400-dev`](https://github.com/ga-zelle/AndroidAPS/tree/400-dev/v400-dev). Its newest fix
(steps count trigger) is already in this branch. To see whether there is something new:

```bash
git remote add gazelle https://github.com/ga-zelle/AndroidAPS.git
git fetch gazelle 400-dev/v400-dev
git log --oneline --author=ga-zelle HEAD..gazelle/400-dev/v400-dev
```

Take his commits with `git cherry-pick <commit>`. When he releases autoISF for AAPS 4.0, merge his
release branch into this one.

## Updating from autoISF 3.2.x (AAPS 3.4)
1. Export your settings in the old build (Maintenance → Export settings).
2. Read the [AAPS 4.0 release notes](https://github.com/nightscout/AndroidAPS/releases/tag/4.0.0)
   first. AAPS 4.0 itself has many changes (new UI, insulin management, ...).
3. Install this build over the old one (same signing key). Do **not** uninstall the old app.
4. Check the AutoISF settings and the activity monitor settings, then start in open loop.

# Building
## Version of this build
The version is `4.0.1-aisf3.2.1-b2-test`. The browser build puts its files into the folder `AAPS/4.0.1-aisf3.2.1-b2-test` of your
Google Drive, so the files of an older build stay where they are.
* `fullRelease` is the app that runs the loop. It has the id of AAPS (`info.nightscout.androidaps`), so it replaces the
  AAPS on the phone when both are signed with the same key. Export the settings before.
* `aapsclientRelease` is AAPSClient (`info.nightscout.aapsclient`), for a second phone. It sees and controls the first one
  through Nightscout.

### This branch: a separate app to try a new version
The branch `claude/release-test-app` builds the same code as version `4.0.1-aisf3.2.1-b2`, but as separate apps. Both files are
signed with the same key as always, and the version is `4.0.1-aisf3.2.1-b2-test`.

| Variant | Name under the icon | Id |
|---|---|---|
| `fullRelease` | AAPS Тест | `info.nightscout.androidaps.trial` |
| `aapsclientRelease` | Client Тест | `info.nightscout.aapsclient.trial` |

They install next to the working apps and have their own settings and their own database. The files for the watch have the
same new ids, because a watch only talks to the phone app with its own id. The line `aapsTrial=true` in `gradle.properties`
switches this on, and without it the build is the normal one.

The two apps are separate, but the things around them are not. Before you use the test app, think of these:
* **The pump and the sensor**: only one of the two apps may be connected. Choose the virtual pump in the test app. An imported
  settings file brings the real pump and its pairing with it.
* **Nightscout**: two apps that upload to the same site mix their treatments, profile and settings there, and AAPSClient would
  follow both. Give the test app another site, or leave the upload off.
* **SMS commands**: when they are on in both apps, both answer the same message.
* **The folder on the phone and the cloud**: choose another folder for the test app, so that its exports do not mix with the others.
* **Glucose from another app**, such as xDrip+: both apps get it when both have this source.
* **Data of AAPSClient on the watch of the same phone** (`app.aaps.weardata.permission`): this stays with the working AAPS.

## How to build this branch within the Browser (Github Actions)
1. Sign in to Github, or [create a new Github Account](https://github.com/signup) if you do not
   have one yet
2. Create a fork of this repo in your own account by pressing the "Fork" button.
3. If you have never used the browser build before, follow the [preparation steps](https://wiki.aaps.app/en/latest/SettingUpAaps/BrowserBuild.html#preparation-steps)
   to create secrets within your forked repository. This is a one time step.
4. Start the browser build using the Github Action
   [aaps-ci](https://wiki.aaps.app/en/latest/SettingUpAaps/BrowserBuild.html#aaps-ci-github-actions-to-build-the-aaps-apk).
   When the description asks you to select the branch, select this branch `4.0.0+aisf3.2.1-rc`.
   The action builds the branch you select, there is no version to choose.
5. After the build is completed, you can download the APK from your Google Drive that was used when
   setting up the Github repository secrets in step 3

## How to build this branch in Android Studio
1. Get the latest version of Android Studio (AAPS 4.0 needs JDK 21 and Android SDK 37)
2. Use "Get from VCS" with the url of this repository, without a branch name.
3. Switch to the branch `4.0.0+aisf3.2.1-rc` (Remote branches → `origin/4.0.0+aisf3.2.1-rc` → Checkout).
4. Build the APK with Build -> Generate signed Bundle / APK
5. In case of any error messages during the build, try a "Clean build" first
   (Build -> Clean) and then start the APK build again.

General remark:
If you have not used AAPS 4.0 before, please first build and run the regular AAPS 4.0.0 from
https://github.com/nightscout/AndroidAPS and check that it works fine. Only then upgrade to the
version including autoISF.
