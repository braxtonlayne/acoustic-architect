# Acoustic Architect — Specification (from the user, 2026-12-04)

> Target is **Minecraft 1.20.1 Forge**. Where this spec names NeoForge-only APIs (`CustomPacketPayload`,
> `StreamCodec`, DataComponents, NeoForge events), use the Forge 1.20.1 equivalents listed in `CLAUDE.md`.
> Audio format decisions (Bake Trim without re-encode, WAV stored as PCM) are also in `CLAUDE.md`.

## 1. Core Architectural Constraints
1. **Zero Idle Server Tick Cost:** No ticking `BlockEntity` for zones or block triggers. All zones and block/entity
   hooks live in chunk-indexed `SavedData` on the server, backed by a fast spatial lookup (chunk-bucketed spatial
   hash), synced to clients on chunk load and delta-updated on edit.
2. **Zero External Native Binaries for Playback:** Use LWJGL's bundled `STBVorbis` and `AL11` for sample-accurate
   seeking, custom loop points, waveform peak extraction and OpenAL buffer/stream management. Pure-Java decoders may
   be used only on the client import pipeline. Accept `.ogg` + `.wav`.
3. **Hard Audio Safety:** Every custom or pitched/amplified sound passes a client-side amplitude clamp/limiter
   (peak ≤ -0.5 dBFS) before OpenAL gain, preventing "+30 dB earrape" exploits in multiplayer.

## 2. Survival Items, Recipes & In-World Rendering
### 2.1 Items & Crafting
- **Tuning Baton** (`acoustic_architect:tuning_baton`). Shaped diagonal recipe: stick (bottom-left), note block
  (center), amethyst shard (top-right).
  - Left-click block: set PosA of the selection (cancel block breaking while held).
  - Right-click block: set PosB, or select an existing zone intersecting the clicked block.
  - Shift + right-click block: bind/edit a **Block Trigger** at that pos (doors, trapdoors, fence gates, chests,
    barrels, buttons, levers, pressure plates, note blocks, sculk sensors, any redstone-receiving block).
  - Shift + right-click LivingEntity: bind/edit an **Entity Trigger** tracked by UUID (or custom name/type rule).
  - Shift + right-click air: open the **Acoustic Architect Studio GUI** (creates a zone from PosA/PosB if selected,
    otherwise opens the library / currently active zone editor).
- **Acoustic Reel** (`acoustic_architect:acoustic_reel`). Recipe: 1 honeycomb + 2 paper.
  - Shift + right-click a configured block/zone: copy its `SoundProfile` (clip, pitch, volume, fade, conditions,
    muteVanilla) into the item. Right-click targets to paste in bulk. Tooltip shows stored cue name and trigger mode.

### 2.2 Client World Overlay (Baton or Reel held)
- Translucent depth-tested wireframe + lightly shaded faces around zones within 64 blocks:
  cyan/blue = MUSIC/AMBIENT; amber/gold = conditional or event-driven; crimson = vanilla-mute/silence;
  green pulse = current PosA–PosB selection preview.
- Small billboarded icon + cue label above hooked BlockPos targets within 24 blocks.

## 3. Spatial Zones, Shapes & Trigger Engine
### 3.1 Data Schema (`AcousticZone` & `AcousticBinding`), NBT + ByteBuf
- `UUID id`, `UUID ownerUuid`, `String ownerName`, `String label`
- Geometry `ZoneShape`: `AABB(BlockPos min, BlockPos max)`; `SPHERE(Vec3 center, float radius)`;
  `CYLINDER(Vec3 center, float radius, float minY, float maxY)`; `FLOOD_ROOM(BlockPos origin, int maxBlocks)` — BFS
  bounded by solid/closed blocks, capped at 4096, cached as a compressed BitSet relative to bounds so sound stays
  inside irregular rooms/caves.
- Routing: `Channel` MUSIC|AMBIENT|SFX; `int priority` 0–100; `int fadeInMs`, `fadeOutMs` 0–15000;
  `boolean suppressVanillaMusic` (auto-true on MUSIC unless toggled off); `boolean muteVanillaSound`;
  `SpatialMode` UI_2D | POSITIONAL_3D (OpenAL distance rolloff + optional raycast occlusion low-pass/gain ducking);
  `float attenuationDistance` 4–128.

### 3.2 Trigger Matrix & Conditions
1. Zone presence (ON_ENTER, ON_EXIT, WHILE_INSIDE): client-side against the camera position every 2 ticks using the
   local chunk spatial cache.
2. Block state (BLOCK_OPEN, BLOCK_CLOSE, BLOCK_INTERACT, BLOCK_STEP): doors, trapdoors, fence gates, buttons,
   levers, pressure plates, chests/barrels change state or are used.
3. Redstone edge (REDSTONE_RISING, REDSTONE_FALLING, REDSTONE_ANALOG): hook `neighborChanged` with an O(1) per-chunk
   lookup (chunks without bindings early-return). ANALOG optionally maps power 1–15 linearly to pitch or volume.
4. Entity lifecycle (ENTITY_AGGRO, ENTITY_HURT, ENTITY_DEATH, ENTITY_PROXIMITY): boss music when a hooked mob targets
   a player or enters combat radius, then a victory/death sting on `LivingDeathEvent`.
5. Environmental conditions (AND-combined, on any trigger): time of day (ANY, DAY, NIGHT, DAWN_DUSK); weather (ANY,
   CLEAR, RAIN, THUNDER); max sky/block light at player (0–15); dimension / Y-level.

### 3.3 Playback Modifiers (`SoundCueProfile`)
- `PlaybackMode`: LOOP, ONE_SHOT, ONCE_PER_PLAYER_SESSION, SHUFFLE_PLAYLIST (list of clips, gap `minGapTicks`–`maxGapTicks`), LAYERED (see 3.5).
- `volume` 0–2 (still limited), `basePitch` 0.5–2, `pitchVariance` 0–0.25, `volumeVariance` 0–0.25, `cooldownTicks` (server-side, counted separately for each trigger of a binding).

### 3.4 Zone Reverb (`ZoneAcoustics`, added 2026-12-04)
- Every zone carries `ZoneAcoustics(ReverbPreset reverb, float reverbMix)`: `reverb` is NONE, AUTO, SMALL_ROOM,
  STONE_ROOM, HALL, CAVE, CHAPEL or UNDERWATER (standard EFX values from OpenAL Soft's `efx-presets.h`: ROOM,
  STONEROOM, CONCERTHALL, CAVE, CHAPEL, UNDERWATER); `reverbMix` is the send level 0–1 (clamped by `sanitized()`).
- AUTO picks from the zone's volume (a flood room's filled-block count, i.e. its bitset cardinality; other shapes
  their block volume): ≤128 SMALL_ROOM, ≤1024 STONE_ROOM, ≤4096 HALL, larger CHAPEL.
- Saved under the zone's `acoustics` NBT tag and appended to the zone's ByteBuf form. Saves from before reverb have no
  tag and load as NONE/0; an unknown preset name also loads as NONE.
- Client: one EFX auxiliary effect slot per preset in use (EAX reverb, or the standard reverb if the device lacks it),
  made lazily on the sound thread. A sound's source is routed on auxiliary send 0 with send gain = mix, choosing its
  own zone's reverb, else the reverb zone it is emitted from (3D), else the reverb zone the listener is in (so 2D
  sounds get the room the player stands in). Routing is re-checked every 4 ticks without allocating and only reaches
  the sound thread when it changes. Without `ALC_EXT_EFX` sounds stay dry. Slot ids are dropped when the sound engine
  reloads (the old OpenAL context frees them).

### 3.5 Layered Music (`PlaybackMode.LAYERED`, added 2026-12-04)
- A LAYERED cue plays all its clips ("stems", at most `SoundCueProfile.MAX_LAYERS` = 4; extra clips are dropped by
  `sanitized()` because every stem streams and the client has ~8 streaming channels) at the same moment, all looping.
  LAYERED is appended after SHUFFLE_PLAYLIST (ordinals are on the wire).
- Every `CueClip` has a `LayerRule layer` (default ALWAYS; other modes ignore it): ALWAYS; COMBAT / NOT_COMBAT (a
  hostile `Enemy` mob within 16 blocks that the client sees attacking, i.e. its synced aggressive flag or a swelling
  creeper, or the player was hurt in the last 10 s); NIGHT / DAY (NIGHT band [13000, 22000); dawn and dusk count as
  day); RAIN / CLEAR (raining or thundering); UNDERWATER (player under water). Saved as the clip's `layer` NBT string
  (omitted for ALWAYS; missing or unknown names load as ALWAYS) and appended to the clip's ByteBuf form as an ordinal.
- Client: the planner treats LAYERED like LOOP (one playback and one sound id: same priority, crossfade and
  enter/leave fades), and the mixer starts one sound per stem under that id, all in one tick with one volume and
  pitch. Stems whose rule is false play silently so they stay in step; every 10 ticks the rules are re-evaluated
  (allocation-free; the entity scan for combat runs only while a stem has a combat rule) and each stem fades toward
  on/off over 1.5 s, multiplied with the zone fade. Stems with equal clip ranges stay aligned across loops; stems of
  different lengths each loop on their own. Nothing starts until every stem's audio is available; a missing stem is
  left out. All stems need free streaming slots at once (the mixer keeps 4), evicting lower-priority streams if needed.

## 4. Audio Engine, Clipping & Custom Upload Pipeline
### 4.1 `AudioSourceRef`
1. `VANILLA_REGISTRY(ResourceLocation)` — works with uploads off; resolves the `.ogg` from the ResourceManager so
   vanilla sounds and discs also get waveform display, clipping, loop points and pitch.
2. `CUSTOM_HASH(sha256, displayName, sampleRate, channels, totalSamples)` — content-addressed custom file.

### 4.2 `ClippedVorbisStream`
- Cue defines `startSample`, `endSample` (-1 = EOF), `loopStartSample` (intro `start→loopStart`, then gapless
  `loopStart→end` loop).
- Open via `stb_vorbis_open_memory` (small clips < 5 s cached) or stream larger files in 16–64 KB PCM chunks.
- Seek on init with `stb_vorbis_seek_frame`. Track `currentSample`; at `endSample`, LOOP seeks to
  `loopStartSample >= startSample ? loopStartSample : startSample` inside the same buffer fill (zero gap); ONE_SHOT
  signals EOF.
- POSITIONAL_3D + stereo source → downmix `(L+R)*0.5` to mono on the fly.

### 4.3 Custom Import, Trim Baking & Network Sync (when `allowCustomUploads = true`)
1. Import: drag-and-drop (`Screen#onFilesDrop`) and TinyFD open dialog run off the render thread. `.ogg`/`.wav`;
   reject others with a clear toast.
2. Virtual Cue (full file uploaded once, SHA-256 deduplicated, trims in metadata) vs Bake Trim (only the slice,
   optional -1 dBFS normalize + 5 ms micro-fades at cut boundaries).
3. Chunked protocol: `C2S_UploadInit(sha256, byteSize, metadata)` → server checks config, permission level, quota,
   max size, existing file → `S2C_UploadStatus(NEED_CHUNKS | ALREADY_EXISTS | REJECTED(reason))`.
   `C2S_UploadChunk(sha256, chunkIndex, bytes)` 32 KB chunks, rate-limited per player. Server verifies final SHA-256
   and header (`OggS` + stb_vorbis header parse; RIFF/WAVE for wav) before committing to disk.
   Lazy client sync: within `syncPreloadRadius` (96) of a zone with an unknown hash, client sends
   `C2S_RequestAudio(sha256)`; cache to `.minecraft/cache/acoustic_architect/` with LRU (`maxClientCacheMB = 512`).

## 5. Vanilla Sound & Music Interception (Mixins)
1. `MusicManager`: while any MUSIC zone with `suppressVanillaMusic` is active, ramp the vanilla music gain down over
   40 ticks and block new vanilla music until all MUSIC zones fade out.
2. `SoundEngine#play(SoundInstance)`: per-chunk `Long2ObjectOpenHashMap` of muted BlockPos (keyed `asLong`); cancel a
   vanilla sound within 1.25 blocks of a muted pos, or inside a Silence Zone matching its `SoundSource`.

## 6. In-Game Studio & Waveform Clipper GUI (`AcousticStudioScreen`, dark theme)
1. Source browser (left): tabs Vanilla Sounds (live search over `SOUND_EVENT` registry, category filter, 1-click
   preview) | Server Custom Library | Import File (greyed with tooltip if uploads disabled).
2. Waveform clipper (top/center): async min/max peaks (256–512 buckets); wheel zoom & pan; playhead scrubber with
   `MM:SS.mmm` + sample readout; draggable green Start, yellow Loop, red End handles; transport: Play Selection,
   Test Loop Transition (jump to 2 s before End), Stop, Normalize, Bake Slice.
3. Trigger & zone inspector: context tabs for Zone / Block Binding / Entity Binding; shape, priority, channel, fades,
   spatial mode + rolloff, pitch/volume + jitter, conditions, Mute Vanilla Sound.
4. Diagnostics & anti-grief drawer: "Now Playing Custom Audio" (zone, owner, distance) with [Mute This Creator] /
   [Mute Zone] client blocklist buttons. An "Acoustic Architect" master volume slider in Sound Options (or at the top
   right of the Studio and Pause screen).

## 7. Permissions, Claims & Config
- Server config: `allowCustomUploads` (false), `uploadPermissionLevel` 0–4 (0), `maxSingleFileBytes` (8 388 608),
  `maxStorageQuotaPerPlayerBytes` (52 428 800), `maxZoneVolumeBlocks` (65 536; OP ≥ 2 bypasses), `maxZonesPerChunk` (16).
- Before create/edit/delete: `Level#mayInteract(player, pos)` + standard Forge interaction/modification event checks
  so FTB Chunks, Flan, Open Parties & Claims block edits in others' claims. Only the owner or OP ≥ 2 may edit/delete.
- `/acoustic list [radius]` (click-to-teleport, click-to-delete), `/acoustic purge player <player>`,
  `/acoustic quota <player>`.
- OP (level 2, command blocks work): `/acoustic play <bindingId> [targets] [pos]` fires a binding cue as BLOCK_INTERACT (or its
  first trigger), ignoring the cooldown; without targets it reaches the players `CueSender.play` would; `pos` defaults to
  the binding target. `/acoustic stop <bindingId> [targets]`. `/acoustic audio list [player]` shows stored clips (hash,
  name, uploader, size, zones/bindings using it). `/acoustic audio gc` previews, `gc confirm` deletes stored clips that no
  zone/binding in any dimension references and no upload is writing; claims are refunded, files deleted off-thread.

### 7.1 Zone packs and datapack zones (added 2026-12-04)
- One JSON format (`pack.ZonePack`, version 1): `origin` `[x,y,z]`, optional `dimension`, `zones[]` and `bindings[]` as
  SNBT strings of each entry's `save()` tag (exact tag types, new fields carry through), `audio[]` sha256 list. Positions
  inside every shape (box corners, sphere/cylinder centre and Y range, flood-room origin and bounds) and block bindings are
  relative to `origin`. Bindings to one entity uuid are never exported (entity-rule bindings are). Placing a pack gives
  every entry a fresh UUID, so importing twice never collides.
- `/acoustic export <name> <radius>` (op): zones within radius plus block bindings within radius and all entity-rule
  bindings of the dimension, origin = the player's block, written off-thread to `<world>/acoustic_architect/packs/<name>.zip`
  (`pack.json` + `audio/<sha>.<ogg|wav>`). Names are `[a-z0-9_-]{1,32}`.
- `/acoustic import <name> [pos]` (op): reads the zip off-thread, accepting only the entry names `pack.json` and
  `audio/<sha>.<ogg|wav>` (so zip-slip paths are refused, nothing is extracted by name), at most 64 MiB expanded, every
  audio file checked by `AudioValidator` and its sha256, none unlisted. New audio is stored through `AudioService`
  (charged to the importer's quota unless an op); then zones and bindings are placed on the server thread via
  `ZoneService.placeZone/placeBinding` (sanitize, chunk-column and per-chunk limits, custom-audio check, client sync).
  Reach and claim checks are skipped: the command is op-only.
- Datapacks: `data/<ns>/acoustic_zones/<name>.json` in the same format (`origin` is where relative positions land, default
  0,0,0; `dimension` default overworld; custom audio must already be stored). Applied after server start and every `/reload`
  with ids `UUID.nameUUIDFromBytes("<ns>:<path>#<index>")` (bindings `#b<index>`) and the nil "datapack" owner: reloads update
  in place, entries dropped from the datapack are removed, and no player or op can edit or delete them (`DATAPACK_OWNED`).

### Wave I data additions (protocol 2)
Zone packs and datapack zones store each zone/binding as SNBT of its `save()` tag, so the new data rides along as optional keys and older files still load with today's behavior: cue `scatterRadius` (default 8) and `tempo` (`bpm`, `beats`, `quantize`; absent = off), clip `delay` (ticks, default 0), conditions `biomes` (list of ids or `#tags`, max 8; absent = any), zone/binding `falloff` (LINEAR | SMOOTH | FLAT; unknown or absent = LINEAR), binding `directivity` (`enabled`, `followFacing`, `yaw`, `pitch`, `inner`, `outer`, `outerGain`; absent = off). Playback modes SCATTER and SEQUENCE are appended after LAYERED.

Conditions also take two server-evaluated kinds, optional keys in the conditions tag: `score` (`objective` up to 16 chars, `holder` empty = the listening player's own score or a fixed holder name such as `#global`, `min`, `max`; true when the score exists and is in range) and `advancement` (id) with `advancementDone` (default true; false = the player has not completed it). The server numbers the distinct ones per dimension (`PredicateIndex`), sends the table (`PredicateTableSync`) when it changes, and sends a bitset of the true ids (`PredicateBitsSync`) only when it changes: advancement events and login/respawn/dimension change re-read advancements, a budgeted pass every 10 ticks re-reads scores.

### Wave J data additions (protocol 3)
`AANetwork.PROTOCOL_VERSION` is "3". Every new field is appended (record components, buffer order, NBT keys); NBT keys are written only when not the default, and a missing key loads as today's behavior, so older saves, zone packs and datapacks load unchanged. Older record constructors stay as secondary ones; every `withX` goes through the canonical constructor (`CopyMethodsKeepFieldsTest`).
- **Trigger chance** — cue `chance` 0..1 (key `chance`, default 1 = always; NaN sanitizes to 1). Rolled once per fire of a binding, once per ON_ENTER/ON_EXIT sting of a zone, once per voice of the SHUFFLE_PLAYLIST/SCATTER gaps; LOOP and LAYERED continuous playback ignore it. `SoundCueProfile.passesChance(roll)`.
- **Moving sounds** — `core.spatial.MotionPath(points ≤16 PathPoint, speed 0.1..40 blocks/s default 2, mode ONCE|LOOP|PING_PONG)` on zones and bindings (key `motion`; `MotionPath.NONE` = stationary). Points are relative to the owner's anchor: a zone's shape minimum corner (`AcousticZone.motionAnchor`), a block binding's block, an entity binding's entity, a world binding's event position. `positionAt(seconds, double[3])` / `velocityAt` are allocation-free (segment lengths are precomputed in the path's immutable point list); ONCE stops at the last point with zero velocity, LOOP travels the closing segment, PING_PONG reverses. Coordinates clamp to ±512, NaN to 0. Runtime (client, `client.audio.MotionDriver` over the pure `core.spatial.MovingSource`): every POSITIONAL_3D instance that is not a SCATTER voice plays at anchor + `positionAt(t)`, t = game ticks since the instance started / 20 (a paused game pauses the route), updated each tick with no allocation; UI_2D ignores motion. Anchors: a zone route from `motionAnchor` (a zone without a route stays at its centre), a binding from the position its trigger fired at, an entity binding from the followed entity (re-read every tick). An in-place edit (`replaceSource`) takes the new route and factor and keeps t.
- **Doppler** — `doppler` 0 (off)..4 on zones and bindings (key `doppler`); 1 is physical. Runtime (`core.spatial.Doppler`, `client.audio.DopplerEffect`): the OpenAL listener stays at rest and vanilla sources never get a velocity, so vanilla is never shifted. Each of our Doppler sources gets AL_VELOCITY = (route velocity + anchor velocity − listener velocity) × factor, length capped at half the speed of sound (pitch about 0.67x..2x); velocities come from per-tick position changes (`VelocityTracker`, a jump over 8 blocks in a tick reads as at rest). AL_DOPPLER_FACTOR 1 and AL_SPEED_OF_SOUND 343 (a block is a metre) are set once. The velocity is queued to the sound thread only when it changes by over 0.05 blocks/s; after an AL error the instance multiplies the pitch estimate into its own pitch instead. The debug HUD shows route speed/mode, factor and pitch shift.
- **Echo and tone filter** — `ZoneAcoustics` gains `echo` (`core.zone.Echo`: delay 0..0.207 s, lrDelay 0..0.404 s, damping 0..0.99, feedback 0..1, spread -1..1, mix 0..1 — the OpenAL EFX echo ranges; `Echo.OFF` has mix 0; key `echo`), `filter` (`ToneFilter` NONE | MUFFLED low-pass | RADIO band-pass | THIN high-pass, saved by name, unknown = NONE; key `filter`) and `filterAmount` 0..1 (key `filterAmount`). Filter gains are linear in dB over the amount: MUFFLED gainHF to -26 dB, RADIO gainLF to -24 dB and gainHF to -18 dB, THIN gainLF to -30 dB; overall gain stays 1. Runtime (client, `ZoneFxRouting`): each effect is picked like reverb but on its own — the sound's own zone's, else the first zone around a 3D emitter that has one, else the first zone around the listener that has one; only the mod's own sounds get them (as with reverb). Echo goes on auxiliary send 1 (reverb keeps send 0) to a pooled `AL_EFFECT_ECHO` slot (≤4, shared by equal echoes, least recently used one reconfigured), send gain = mix; it is off when the device has fewer than 2 sends. The tone filter and the occlusion low-pass share the source's one direct filter (`DirectFilterMix`: HF gains multiply; a high-pass tone plus occlusion becomes a band-pass). One shared effect and filter object per OpenAL context, never per tick; without EFX both are off with one log line.
- **Groups** — `group` on zones and bindings (key `group`; "" = none; lower-case `[a-z0-9_-]`, max 32, spaces become `_`). `core.group.GroupState` holds the DISABLED group names of a dimension (`AcousticSavedData.groups()`, key `groups` only when any is off; client home `ClientZoneCache.groups()`); groups are enabled by default; `isEnabled(group)` is allocation-free.
- **World event triggers** — `BindingTarget.World(center BlockPos.asLong, radius 0 = whole dimension else 1..512, advancement id or null)` (NBT kind `world`, buffer kind 3). Triggers RAID_START, RAID_END, THUNDER_START, THUNDER_END, PLAYER_DEATH, PLAYER_RESPAWN, NIGHT_SKIPPED, ADVANCEMENT_EARNED are appended after ENTITY_PROXIMITY. `AcousticBinding.sanitized()` keeps world triggers only on world targets and nothing else on them; the advancement filter is cleared unless the binding has ADVANCEMENT_EARNED. The server narrows every edit with `ZoneRules.allowedTriggers(mask, target)` and world bindings need permission level 2 (`WORLD_BINDING_NEEDS_OP`). World bindings are not in the chunk index: `BindingIndex.worldBindings()` (saved with the other bindings), synced whole per dimension by `WorldBindingsSync` (login, respawn, dimension change; replace + append, 128 per message) and by the usual binding deltas to every player of the dimension; client home `ClientZoneCache.worldBindings()`. Zone packs carry them (an area target's centre moves with the pack origin).
- **Synced playback** — zone `syncedStart` + `syncAnchorTick` (keys `synced`, `syncAnchor`). `ZoneService` sets the anchor to the level's game time on every save while synced (0 when off); clients never choose it.
- **Shared editing** — `core.access.Editor(UUID id, String name ≤16)` and `editors` (max 16, first of each id kept) on zones and bindings (key `editors`). `isOwnerOrEditor(uuid)` is allocation-free; the permission rules that use it come later.

### Wave J for players (summary; the in-game tutorial has a chapter for each)
- **Custom music discs** — Blank Disc (`acoustic_architect:blank_disc`): 4 coal or charcoal around 1 iron nugget makes 2, stacks to 16. A stored custom sound is burned onto one with "Burn to disc" in the clip editor header (toast "Disc burned") or `/acoustic disc burn <track>` (any player holding a blank; `<track>` is a name or a hash prefix of 6+ hex digits), and `/acoustic disc give <player> <track>` (operators, no blank needed). Needs `allowCustomUploads`. The Custom Disc plays in any vanilla jukebox, positional, 64 blocks, fades out when ejected or broken, is heard from the right point by late arrivals, follows the Jukebox/Note Blocks slider, and gives a comparator level 1..15 fixed by the track. It stores only the track hash.
- **Sound around corners** — client config `soundAroundCorners` (default true): an occluded sound whose straight line is blocked looks for a short path of open cells to the listener and is muffled less (`PathOcclusion`). Shut doors, trapdoors and fence gates block like walls; open ones let sound through. Only zones with Occlusion on.
- **Studio** — Cue: Chance 0..100%. Zone: Synced start. Motion (3D only): route points, Speed, At the end, Doppler. Acoustics: Tone filter + Filter amount; Echo section. Group & editors (Group, trusted editors, owner or op only). Fourth tab World Events for operators. Clip editor: Burn to disc.
- **Commands** — `/acoustic group <name> on|off` and `group list` (operators); `/acoustic editors <id> list|add <player>|remove <name>` (owner or operator); `/acoustic disc burn|give`.

## 8. Phases (compile + test after each)
1. Core data & spatial indexing (+ JUnit: containment for all shapes, priority sorting, NBT and ByteBuf round-trips).
2. Network sync & security/quotas (+ JUnit: chunked assembly, hash mismatch rejection, quota enforcement).
3. Audio engine & mixins (+ JUnit with a fixture `.ogg`: exact sample counts across start/end/loopStart transitions).
4. Items, world triggers & wireframe renderer.
5. Studio GUI & waveform clipper, import, Bake Slice, `/acoustic` commands, `en_us.json`, item models/textures.
`./gradlew build` and tests pass with zero warnings or stubbed methods before concluding.
