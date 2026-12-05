# Tutorial chapter format

The in-game tutorial (`/acousticarchitect tutorial`, the Studio's Tutorial button, or the unbound "Open the Acoustic
Architect tutorial" key) is data: one JSON file per chapter. This page is everything you need to write one.

- Chapters: `src/main/resources/assets/acoustic_architect/tutorial/<chapter_id>.json`
- Menu order: `src/main/resources/assets/acoustic_architect/tutorial/index.json`
- Text: `src/main/resources/assets/acoustic_architect/lang/en_us.json`
- Model chapters to copy from: `getting_started.json`, `box_zone.json`, `door_binding.json`

## Adding a chapter: the checklist

1. Create `tutorial/<chapter_id>.json`. The `id` inside must equal the file name.
2. Add `"<chapter_id>"` to one category's `chapters` list in `tutorial/index.json`. The position in the list is the
   reading order. A chapter's category is where the index lists it.
3. Add the text to `en_us.json` (keep the file sorted, one key per line):
   - `tutorial.acoustic_architect.<chapter_id>.title` (at most 28 characters)
   - `tutorial.acoustic_architect.<chapter_id>.<name>` for every short key name the chapter uses
4. Validate: `bash /c/Users/braxt/Desktop/Minecraft/.agent-locks/gate.sh "$PWD" <your-slug> build`.
   `TutorialContentTest` loads every file through the real parser and tells you the file, step, action and field of
   anything wrong. `LangCoverageTest` and `StudioLangTest` check `en_us.json` is sorted.
5. Block, item, entity and sound ids cannot be checked without the game. The dev end-to-end run (step 19) walks
   every step of every chapter in the real client, fails on any id that did not resolve, and saves a screenshot of
   each step. Whoever merges the chapters runs it once.

The parser is strict. An unknown field, a missing field or a value out of range is an error, never ignored.

## Accuracy rules for the text

- Read the code before you describe it: `item/TuningBatonItem`, `item/AcousticReelItem`, `item/BatonEvents`,
  `client/ClientSelection`, `client/screen/StudioOpener`, `client/screen/AcousticStudioScreen`, `docs/SPEC.md`.
- Name buttons, tabs and fields exactly as `en_us.json` does. In a `studio` mock, do not retype a widget's name:
  reference the Studio's own key (for example `screen.acoustic_architect.inspector.create`), so the tutorial can
  never drift from the real screen.
- A step caption is 1 to 3 short sentences, at most 200 characters. A callout is a label, at most 40 characters.
  A Studio mock row's label or value is at most 26 characters.
- Say "sneak and right-click", not "shift-click": sneak is rebindable.

## Lang keys

Any text field takes one of two forms:

- A **short name** (`a-z`, `0-9`, `_`), such as `"pick_sound"`. It means the chapter's own key
  `tutorial.acoustic_architect.<chapter_id>.pick_sound`. `title` is reserved for the chapter title.
- A **full key of this mod** (it contains dots), such as `"screen.acoustic_architect.inspector.channel"`.

Writing the sentence itself into the JSON is an error. Every `tutorial.acoustic_architect.*` key in `en_us.json`
must be used by some chapter; a leftover key fails the test (it is usually a typo).

Category headings are `tutorial.acoustic_architect.category.<category_id>`.

## index.json

```json
{
  "categories": [
    { "id": "basics", "chapters": ["getting_started"] },
    { "id": "zones", "chapters": ["box_zone"] },
    { "id": "sound", "chapters": [] },
    { "id": "bindings", "chapters": ["door_binding"] },
    { "id": "studio", "chapters": [] },
    { "id": "servers", "chapters": [] }
  ]
}
```

Categories show in this order; a category with no chapters is hidden. Every listed chapter must have a file and
every file must be listed, exactly once.

## Chapter file

| Field   | Type   | Meaning |
|---------|--------|---------|
| `id`    | string | Chapter id: lower case `a-z`, `0-9`, `_`, starting with a letter, at most 40 characters. Equals the file name. |
| `icon`  | id     | An item id shown in the chapter list (`minecraft:jukebox`, `acoustic_architect:tuning_baton`). |
| `scene` | object | The stage, below. |
| `steps` | array  | 1 to 12 steps, below. |

Ids are always written with their namespace: `minecraft:oak_door`, never `oak_door`.

### scene

| Field    | Type   | Default | Meaning |
|----------|--------|---------|---------|
| `size`   | int    | required | The floor is `size` × `size` blocks, 3 to 15. Use the smallest that fits: 7 or 9 reads best. |
| `floor`  | id     | `minecraft:smooth_stone` | The floor block (the layer at y = 0). |
| `camera` | object | yaw 35, pitch 28, zoom 1 | Starting view: `yaw` (degrees around the vertical axis), `pitch` (5 to 85, how far the camera looks down), `zoom` (0.5 to 2.5; 1 fits the whole stage). |
| `fill`   | array  | none | Boxes of one block: `{ "from": [x,y,z], "to": [x,y,z], "block": id, "state": {...} }`. |
| `blocks` | array  | none | Single blocks: `{ "pos": [x,y,z], "block": id, "state": {...} }`. Applied after `fill`, so a block replaces what a fill put there, and `"block": "minecraft:air"` cuts a hole (a doorway). |

Coordinates:

- x and z run from 0 to `size - 1`. **The floor is y = 0; blocks stand on y = 1** and may go up to y = 8.
- At yaw 0 the viewer stands at +z looking toward -z, with +x to the right. So a back wall goes at a low z, and
  the things the player should watch go in front of it.
- **Block positions** (`pos`, `from`, `to`, `seed`) are whole numbers. **Points** (`point`, `center`) are decimals
  in the same units: the centre of the block at `[3, 1, 2]` is `[3.5, 1.5, 2.5]`, and the top of the floor is
  y = 1.0.

`state` holds the blockstate properties that differ from the block's default, as in `/setblock`:
`{ "half": "upper", "facing": "south", "open": "true" }`. Numbers and booleans may be written bare.

Tall blocks are two blocks. A door is a lower half and an upper half, and anything you do to it you do to both:

```json
{ "pos": [3, 1, 2], "block": "minecraft:oak_door", "state": { "half": "lower", "facing": "south" } },
{ "pos": [3, 2, 2], "block": "minecraft:oak_door", "state": { "half": "upper", "facing": "south" } }
```

### steps

| Field      | Type   | Meaning |
|------------|--------|---------|
| `text`     | key    | The caption under the scene. |
| `duration` | int    | Length of the step's animation in ticks (20 per second), 20 to 400. The step then holds until the player presses Next, so this is only how long the choreography takes. 80 to 120 is typical. |
| `actions`  | array  | Up to 24 actions, optional. Order in the file does not matter; `at` does. |

What carries over from one step to the next: **blocks** (every `place`, `remove` and `blockstate` is permanent),
the **camera**, and visuals marked `"keep": true`. Everything else belongs to its step. Going Back or jumping to a
step replays the chapter up to that point, so a chapter is always consistent.

## Actions

Every action has:

| Field  | Type | Default | Meaning |
|--------|------|---------|---------|
| `type` | string | required | One of the 14 types below. |
| `at`   | int  | 0 | The tick within the step at which it starts. Must be less than the step's `duration`. |

Actions that draw something (the highlights, `callout`, `item`, `entity`, `sound`, `studio`) also take:

| Field  | Type | Default | Meaning |
|--------|------|---------|---------|
| `for`  | int  | until the step is left | Ticks it stays before fading out. `at + for` may not pass the step's `duration`. |
| `keep` | bool | false | Stay on screen through the following steps, until a `clear`. Not together with `for`. |
| `id`   | string | none | A name for a later `clear`. Only with `"keep": true`. Unique in the chapter. |

They fade in over 5 ticks. Stagger `at` by 6 to 15 ticks so things arrive one after another, in the order the
caption mentions them.

### Blocks

| Type | Fields | What it does |
|------|--------|--------------|
| `place` | `pos`, `block`, `state` (optional) | The block drops into place over 8 ticks. Replaces a block already there. |
| `remove` | `pos` | The block shrinks away over 5 ticks. There must be a block there. |
| `blockstate` | `pos`, `state` | Changes properties of the block at `pos`: open a door (`{"open": "true"}`), flip a lever (`{"powered": "true"}`), power dust (`{"power": 15}`). There must be a block there. Instant. |

Blocks are drawn with exactly the state you give them, at full brightness. Because nothing in a scene casts light,
two things get a glow so "on" reads at a glance: redstone dust with `power` above 0 (a red wash on the ground,
stronger with more power) and a redstone lamp with `"lit": "true"`. Power dust one block after another, a few ticks
apart, and the signal is seen running down the line.

### Highlights (zone outlines)

Drawn like the world overlay: translucent faces, bright edges, in the overlay's colours.

| Type | Fields | What it does |
|------|--------|--------------|
| `highlight_box` | `from`, `to`, `color` | A box around the blocks `from`..`to`, both included. One block: `from` = `to`. |
| `highlight_sphere` | `center` (point), `radius` (0.5 to 15), `color` | A sphere zone. |
| `highlight_cylinder` | `center` (point, the middle of the base), `radius`, `height` (0.5 to 10), `color` | A cylinder zone standing on `center`. |
| `highlight_room` | `from`, `to`, `seed` (optional block inside), `color` | A flood-fill room: the fill spreads across the floor of `from`..`to` from `seed` (default: `from`), then the outline appears. Give it the room's interior air, not its walls. |

`color` is a name, default `music`:

| Name | Colour | Use it for |
|------|--------|-----------|
| `music` | cyan | MUSIC zones |
| `ambient` | blue | AMBIENT zones |
| `sfx` | light grey | SFX zones |
| `event` | amber | bindings, and zones with conditions or enter/exit triggers |
| `silence` | crimson | silence zones, anything that mutes vanilla sound |
| `selection` | green | the Baton's PosA/PosB selection |
| `accent` | amethyst | neutral pointers that are not zones |

### callout

`point`, `text` (key), `color` (optional, default `accent`).
A short label joined to a point in the scene by a leader line. Put the point at the thing, not beside it; the
label places itself. Keep two callouts in one step at least 1.5 blocks apart.

### item

`point`, `item` (id), `click` (optional: `none`, `left`, `right`, `sneak_right`; default `none`).
Shows an item hovering at the point, drawn about one block across. With a `click`, a mouse hint appears above it
("Left-click", "Right-click", "Sneak + right-click") and the item pulses as if clicking. Put the item about one
block above what it clicks, and a callout for the clicked thing on the thing itself, so the two do not overlap.

### entity

`point` (where its feet are), `entity` (an entity id such as `minecraft:zombie`, or `player` for the viewer's own
character), `to` (optional point: it walks there), `walk` (optional, ticks the walk takes, default 40; only with
`to`), `yaw` (optional facing in degrees; 0 faces +z, toward the viewer at camera yaw 0. Without it a walker faces
where it is going).

A walking entity plays its own walk animation: its legs (and arms, for mobs that swing them) step as far as it
travels, start gently and come to rest when it arrives. An entity without `to`, or one that has arrived, stands
still. The walk eases in and out, so a longer `walk` over the same distance is a slower stroll with a smaller
swing; about 15 to 25 ticks per block looks like walking.

To have an entity walk in one step and stand there in the next, show it again in the next step with `point` set
to where it arrived.

### sound

`point`, `channel` (`music`, `ambient` or `sfx`: sets the ring colour), `play` (optional vanilla sound event id,
played once, quietly, when the action starts, if the player has tutorial sounds on), `fade` (optional: `in`, `out`
or `none`; the rings grow or die away over the action's life, for walking into or out of a zone).
Rings spread over the ground from the point, with a note badge at the source. Use short one-shot sounds for
`play` (`minecraft:block.note_block.harp`, `minecraft:block.wooden_door.open`), never music discs or ambient loops.

### camera

`yaw`, `pitch`, `zoom`: any of them, at least one. `for` is how long the move takes (default 20 ticks).
The camera eases to the new view and stays there for the following steps. Move it to bring the subject of the
step to the front; do not spin it for decoration. The player can also drag and scroll the scene.

### studio

A small mock of one Studio panel on the right of the scene, to show where to click. One per step.

| Field | Meaning |
|-------|---------|
| `title` | Key for the panel's title: use the real section or tab name. |
| `rows` | 1 to 7 rows, each `{ "kind": ..., "label": key, "value": key (optional) }`. |
| `pointer` | Optional index (from 0) of the row to point at with a pulsing frame and arrow. |

| `kind` | Looks like | `value` |
|--------|-----------|---------|
| `section` | a section heading | not used |
| `tab` | a selected tab | not used |
| `button` | the primary button (Create, Apply) | not used |
| `dropdown` | label + dropdown | the chosen option, such as `screen.acoustic_architect.enum.channel.music` |
| `slider` | label + slider | not used |
| `toggle` | label + switch | present = on (use `screen.acoustic_architect.tutorial.toggle.on`), absent = off |
| `field` | label + text box | the text in the box |
| `list_row` | a row of the sound browser | not used |

Show only the rows the step is about, in the order the Studio shows them. On a small window the scene may be too
short for every row: the mock then shows the rows around the `pointer` row with arrows for the rest, so always
point at the row the caption talks about.

### clear

`target`: the `id` of a kept visual. It fades out at `at`. The id must be on screen at that point.

## A complete example

`tutorial/lever_lamp.json` (not shipped; it shows every part working together):

```json
{
  "id": "lever_lamp",
  "icon": "minecraft:lever",
  "scene": {
    "size": 7,
    "floor": "minecraft:smooth_stone",
    "camera": { "yaw": 30, "pitch": 26, "zoom": 1.1 },
    "fill": [
      { "from": [1, 1, 1], "to": [5, 3, 1], "block": "minecraft:stone_bricks" }
    ],
    "blocks": [
      { "pos": [3, 2, 1], "block": "minecraft:redstone_lamp" },
      { "pos": [3, 2, 2], "block": "minecraft:lever", "state": { "face": "wall", "facing": "south" } }
    ]
  },
  "steps": [
    {
      "text": "aim",
      "duration": 90,
      "actions": [
        { "type": "item", "at": 5, "point": [3.5, 3.4, 3.0], "item": "acoustic_architect:tuning_baton", "click": "sneak_right" },
        { "type": "highlight_box", "at": 25, "from": [3, 2, 2], "to": [3, 2, 2], "color": "event", "id": "bound", "keep": true },
        { "type": "callout", "at": 30, "point": [3.5, 2.5, 2.5], "text": "lever", "color": "event" }
      ]
    },
    {
      "text": "trigger",
      "duration": 80,
      "actions": [
        {
          "type": "studio", "at": 5, "title": "screen.acoustic_architect.inspector.section.triggers",
          "rows": [
            { "kind": "toggle", "label": "screen.acoustic_architect.enum.binding_trigger.block_interact", "value": "screen.acoustic_architect.tutorial.toggle.on" },
            { "kind": "button", "label": "screen.acoustic_architect.inspector.create" }
          ],
          "pointer": 1
        }
      ]
    },
    {
      "text": "flip",
      "duration": 100,
      "actions": [
        { "type": "clear", "at": 0, "target": "bound" },
        { "type": "camera", "at": 0, "for": 25, "yaw": 15, "zoom": 1.3 },
        { "type": "blockstate", "at": 30, "pos": [3, 2, 2], "state": { "powered": "true" } },
        { "type": "blockstate", "at": 30, "pos": [3, 2, 1], "state": { "lit": "true" } },
        { "type": "sound", "at": 30, "for": 50, "point": [3.5, 2.5, 2.5], "channel": "sfx", "play": "minecraft:block.lever.click" }
      ]
    }
  ]
}
```

What happens:

- **Scene**: a brick wall along the back (low z), a lamp set into it, a lever on the lamp's front face. `fill` built
  the wall and the lamp in `blocks` replaced one brick.
- **Step 1** (`aim`): the Baton appears above the lever with the "Sneak + right-click" hint; 20 ticks later an amber
  box marks the lever and stays for the next step (`keep` + `id`); a callout names it.
- **Step 2** (`trigger`): the box is still there. A Studio mock slides in with the trigger switched on and the
  pointer on Create. Both rows use the Studio's own keys.
- **Step 3** (`flip`): the box is cleared, the camera moves in, and at tick 30 the lever flips, the lamp lights and
  grey sound rings spread from the lever with a quiet click.

Its `index.json` entry: add `"lever_lamp"` to the `bindings` category's `chapters`.

Its `en_us.json` keys:

```json
"tutorial.acoustic_architect.lever_lamp.aim": "Hold the Tuning Baton, sneak and right-click the lever. The Studio opens on the Block Binding tab.",
"tutorial.acoustic_architect.lever_lamp.flip": "Flip the lever and your sound plays from it.",
"tutorial.acoustic_architect.lever_lamp.lever": "Bound lever",
"tutorial.acoustic_architect.lever_lamp.title": "A sound on a lever",
"tutorial.acoustic_architect.lever_lamp.trigger": "A lever starts with Used switched on. Pick a sound on the left, then click Create.",
```

## Errors you may see

Messages have the form `file: steps[N].actions[M] (type): field 'name' problem`, counting from 0.

| Message | Fix |
|---------|-----|
| `field 'x' is not a known field here (known: [...])` | A typo, or a field that belongs to another action type. |
| `field 'text' is '...'; write a short key name` | The JSON holds the sentence. Put a key name there and the sentence in `en_us.json`. |
| `field 'pos' y must be 1..8 (y 0 is the floor)` | Blocks stand on y = 1. |
| `there is no block at [x, y, z] to remove / to change` | An earlier step did not leave a block there, or `at` runs before the `place`. |
| `nothing with id '...' and "keep": true is on screen at this point` | The `clear` names an id that was never kept or is already cleared. |
| `at A + for B runs past the step's duration D` | Shorten `for`, start earlier, or lengthen the step. |
| `lang key '...' is missing from en_us.json` | Add the key. |
| `'...' is N characters; at most M fit on a small screen` | Shorten the text. |
| `a HIGHLIGHT_BOX that starts at T never becomes fully visible` | It starts in the last ticks of the step; start it earlier. |
| `tutorial.* keys in en_us.json that no chapter uses` | A key name in the JSON and in `en_us.json` differ. |

## How it is built (for maintainers)

- `net.acousticarchitect.tutorial` (no client classes, unit-tested): `TutorialParser` (JSON to records, all
  validation), `TutorialChapter`, `TutorialAction`, `TutorialIndex`, `SceneTimeline` (the state of a step at any
  time: blocks, visuals, camera; allocation-free queries), `SceneCamera` (projection), `TutorialProgress`
  (watched chapters and the sounds switch, in `config/acoustic_architect-tutorial.txt`).
  `WalkCycle` (a walking entity's path progress and limb swing as pure functions of its age).
- `net.acousticarchitect.client.tutorial`: `TutorialScreen`, `TutorialSceneRenderer` (blocks and entities with the
  game's renderers, overlays in 2D through the same camera), `TutorialLibrary` (loads through the resource
  manager, so resource packs can add chapters), `TutorialOpener` (key mapping, entry point), `TutorialLayout`
  (where everything goes for a screen size; pure and unit-tested).
- Layout: 600×320 GUI pixels and up is the wide layout (chapter list on the left). Smaller is compact: the list is
  a drawer under the header's Chapters button, the scene and caption take the full width, a caption with more
  lines than the bar scrolls with the mouse wheel, and the step dots give way to the buttons. It is tested down to
  320×240; 480×270 and 427×240 are the sizes to look at after a change.
- Opened from another screen (`TutorialOpener.open(chapter, parent)`, as the Studio's Tutorial button does), the
  tutorial returns to that same screen on Esc, the close button, the header's "Back to Studio" button and the last
  step's button. Opened by command or key it closes to the game.
- The dev end-to-end run reads back what the scene drew (`TutorialScreen.limbSpeedNow`, `limbPositionNow`,
  `drawnDustPower`) to check walk cycles and block states in the real client.
- `network/s2c/OpenTutorial` is sent by `/acousticarchitect tutorial [chapter]` and `/acoustic tutorial [chapter]`.
- To add an action type: add it to `TutorialAction.Type`, parse it in `TutorialParser.parseAction`, draw it in
  `TutorialSceneRenderer`, document it here, and cover it in `TutorialParserTest`.
