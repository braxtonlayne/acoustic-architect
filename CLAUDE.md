# Acoustic Architect (`acoustic_architect`)

Spatial audio zones, music routing and event-triggered sounds for **Minecraft 1.20.1 Forge**. The full spec is
@docs/SPEC.md. A piece is done only when `./gradlew build` (which runs the JUnit tests) passes with no compiler
warnings from our code and no stubbed methods, TODOs or placeholder logic.

## Versions and commands
- Minecraft 1.20.1, Forge 47.4.29, ModDevGradle **legacyforge** 2.0.148, Gradle 9.2.1 wrapper, Java 17 toolchain,
  Parchment 2023.09.03 (same setup as `../pneumatic-logistics-1.20.1`).
- **Always build through the shared gate** (it limits Gradle runs across agents and waits while the user's game is open):
  `bash /c/Users/braxt/Desktop/Minecraft/.agent-locks/gate.sh "$PWD" <your-slug> build`
  Run it from your own checkout/worktree root. Do not edit `gate.sh`. Do not run `./gradlew` directly.
- Unit tests: JUnit 5 in `src/test/java`. The test classpath has Minecraft, Forge, fastutil, Netty and LWJGL
  (including the native `STBVorbis`), so tests may use `CompoundTag`, `FriendlyByteBuf`, `BlockPos`, `AABB`,
  `Long2ObjectOpenHashMap`, `STBVorbis`, `MemoryUtil`. Tests must **not** boot the game: no `Minecraft`,
  `Level`, registries, `SoundEngine`. Put logic that needs testing behind small interfaces (see `BlockProbe`).
- `ffmpeg` is installed (with libvorbis) for generating **test fixtures only**; commit fixtures under
  `src/test/resources/fixtures/`. Keep each fixture under 200 KB.
- Commits: local git identity is already set. End commit messages with
  `Co-Authored-By: Claude Fable 5.2 <noreply@anthropic.com>` (or your own model's line).

## 1.20.1 Forge equivalents of the spec's NeoForge terms
- `CustomPacketPayload` / `StreamCodec` → one Forge `SimpleChannel` (`network/AANetwork.CHANNEL`) with message
  classes that have `encode(FriendlyByteBuf)`, `static decode(FriendlyByteBuf)`, `handle(Supplier<NetworkEvent.Context>)`.
  Core data types serialize themselves with `void write(FriendlyByteBuf)` + `static X read(FriendlyByteBuf)`
  (this *is* the "StreamCodec" the spec's tests ask for) and `CompoundTag save()` + `static X load(CompoundTag)`.
- Item "DataComponents" → item NBT (`ItemStack#getOrCreateTag()`), one sub-tag per item (`"AcousticReel"`).
- `Screen#onFilesDrop(List<Path>)` exists in 1.20.1 under the same name.
- Events: `net.minecraftforge.event.*` on `MinecraftForge.EVENT_BUS`; config: `ForgeConfigSpec`.
- Claims: `Level#mayInteract(player, pos)` + post a `BlockEvent.EntityPlaceEvent`-style check via
  `ForgeEventFactory`/`BlockEvent.BreakEvent` (claim mods cancel those) before any zone/binding edit.

## Audio format decisions (made 2026-12-04, there is no trusted pure-Java Vorbis encoder)
- Stored custom audio is `.ogg` (Vorbis) or `.wav` (16-bit PCM, mono/stereo, any common rate). Files are
  content-addressed: `<world>/acoustic_architect/audio/<sha256>.<ogg|wav>`; client cache
  `.minecraft/cache/acoustic_architect/<sha256>.<ext>` (LRU, `maxClientCacheMB`).
- **Bake Trim** = Ogg page-level slicing (`audio/OggPageSlicer`): copy the 3 header packets' pages plus only the
  audio pages that cover `[startSample, endSample]`, rewrite page sequence numbers/CRCs, then store the residual
  sample-exact offsets, `normalizeGainDb` (for `-1 dBFS`) and `edgeFadeMs = 5` in the cue's `ClipRange`. WAV bake
  slices PCM exactly and applies the gain/fades into the samples. No re-encode, no new dependency.
- Every PCM buffer handed to OpenAL goes through `audio/PcmLimiter` (peak ≤ `0.944f`, i.e. -0.5 dBFS) after gain.

## Package layout (net.acousticarchitect)
- `core.*` — platform-agnostic data, **no client classes**. May use `net.minecraft.nbt`, `FriendlyByteBuf`,
  `BlockPos`, `Vec3`, `ResourceLocation`, fastutil.
  - `core.zone`: `AcousticZone`, `ZoneShape` (sealed: `Box`, `Sphere`, `Cylinder`, `FloodRoom`), `Channel`
    (MUSIC, AMBIENT, SFX), `SpatialMode` (UI_2D, POSITIONAL_3D), `ZoneTrigger` (ON_ENTER, ON_EXIT, WHILE_INSIDE).
  - `core.binding`: `AcousticBinding` (target kind BLOCK pos / ENTITY uuid / ENTITY_RULE type+name), `BindingTrigger`
    (BLOCK_OPEN, BLOCK_CLOSE, BLOCK_INTERACT, BLOCK_STEP, REDSTONE_RISING, REDSTONE_FALLING, REDSTONE_ANALOG,
    ENTITY_AGGRO, ENTITY_HURT, ENTITY_DEATH, ENTITY_PROXIMITY), `AnalogMapping` (NONE, PITCH, VOLUME).
  - `core.cue`: `SoundCueProfile`, `PlaybackMode`, `AudioSourceRef` (sealed: `Vanilla(ResourceLocation)`,
    `Custom(sha256, displayName, AudioFormat, sampleRate, channels, totalSamples)`), `ClipRange`
    (startSample, endSample(-1=EOF), loopStartSample, normalizeGainDb, edgeFadeMs), `Conditions`
    (TimeOfDay, Weather, maxSkyLight, maxBlockLight, dimension, minY, maxY; AND-combined).
  - `core.spatial`: `ChunkSpatialIndex<T>` (chunk-bucketed, keyed by `ChunkPos.asLong`), `FloodRoomSolver`
    (BFS over a `BlockProbe` interface, cap 4096, result `FloodRoom` = bounds + `long[]` bitset).
- `audio.*` — pure PCM/Ogg code over `ByteBuffer`/`ShortBuffer`/`float[]` + `STBVorbis`: `PcmSource`,
  `ClippedVorbisStream`, `ClippedWavStream`, `PcmLimiter`, `Downmix`, `PeakExtractor`, `WavReader`,
  `OggPageSlicer`, `EdgeFades`. No Minecraft client classes, so it is all unit-testable.
- `storage.*` — pure: `Sha256`, `OggValidator`, `WavValidator`, `ChunkedTransferAssembler` (uploads and downloads), `TokenBucket`, `QuotaLedger`,
  `AudioFileStore` (server disk), `ClientAudioCache` (LRU). Uses `java.nio.file` only.
- `server.*` — `AcousticSavedData`, `ZoneService` (validation/permissions/claims), `AAConfig`, `AcousticCommand`,
  upload/download session handling, event hooks (redstone, block use, entity aggro/death).
- `network.*` — `AANetwork` + message classes.
- `client.*` — `ClientZoneCache`, `ZonePresenceTracker`, `AcousticMixer` (fades, priority, crossfade),
  OpenAL playback, `VanillaMuteIndex`, world overlay renderer, `screen.*` (Studio GUI), client config.
- `item.*` — `TuningBatonItem`, `AcousticReelItem`, `AAItems` registry.
- `mixin.*` — mixins (`mixin.client.*` client-only), registered in `acoustic_architect.mixins.json`.

## Performance & Architecture Mandate (the user's, non-negotiable)
1. **Zero-allocation hot paths:** never allocate `BlockPos`, `Vec3`, `ArrayList`, `HashMap`, lambdas or streams in
   `tick()`, `render()`, sound interception, `neighborChanged` lookups or tight loops. Reuse
   `BlockPos.MutableBlockPos`; use fastutil primitive maps/sets keyed by `BlockPos.asLong()` / `ChunkPos.asLong()`.
   Prove it: hot-path tests measure allocations with `com.sun.management.ThreadMXBean#getThreadAllocatedBytes`
   over a warm loop and assert ~0 bytes per call.
2. **No polling / no ticking block entities.** Zones and bindings live in chunk-indexed `SavedData`. A chunk with no
   bindings must early-return from every hook with one primitive-map miss.
3. **Budgeted work:** flood-fill is capped (4096) and runs only on edit; uploads are rate-limited per player;
   large decodes (peaks, imports) run off the render/server thread.
4. **Sodium/FPS safe:** no `BlockEntityRenderer`; the overlay renders only while a Baton/Reel is held, culled to range.
5. **Minimal network/disk:** sync zones only to players tracking the chunk, send deltas on edit, pack bulk data in
   primitive arrays (flood room = `long[]` bitset), not lists of `CompoundTag`s.
6. **Verify:** before calling a feature done, run a headless benchmark/allocation test under stress load.

## Built API notes (read the code for details)
- Make ids with `CoreCodec.parseId("ns:path")` (the `new ResourceLocation(..)` constructors are deprecated-for-removal
  in this Forge and trip `-Xlint`). `Cylinder` components are `bottomY`/`topY`. Time bands partition 0..23999:
  DAY [0,11000), DAWN_DUSK [11000,13000)+[22000,24000), NIGHT [13000,22000).
- Core constructors only reject structural problems; the server MUST call `sanitized()` on everything a client sends.
- `audio.ClipSpec` (frames, gainLinear, edgeFadeFrames) is the playback-side form of `core.cue.ClipRange`
  (samples, normalizeGainDb, edgeFadeMs): map with `Gain.dbToLinear` and `EdgeFades.msToFrames`.
- Storage validators never throw on bad input; file stores reject malformed hashes before touching the filesystem.

## Client contract (on main; wave B agents code against these, do not change their signatures without asking)
- `client.ClientZoneCache.get()` — client mirror of zones/bindings for tracked chunks: `acceptChunk(chunkKey, zones,
  bindings)`, `unloadChunk`, `putZone`, `removeZone`, `putBinding`, `removeBinding`, `clear`, `zones()`, `bindings()`,
  `revision()`, `shouldMuteVanilla(x, y, z, soundSourceOrdinal)` (allocation-free).
- `client.CueSink` — server-fired binding triggers: `fire(binding, trigger, x, y, z, entityId, analogPower)`,
  `stop(bindingId)`. Implemented by the client mixer, installed with `CueSink.install`, called by network handlers.
- `client.AudioFetcher` — custom audio on this client: `cached(sha)`, `request(sha)`, `isDownloading(sha)`.
  Implemented by the network layer, installed with `AudioFetcher.install`, used by the mixer and Studio.
- `client.ClientSelection` — Baton PosA/PosB and selected zone (static, client thread).
- `client.studio.ClipEditors` — Studio audio contract: `open(source, range)` → `ClipEditor` (a `WaveformModel` plus
  load state, preview transport, normalize, bake+upload) and `importer()` → `AudioImporter` (file dialog, drag-and-drop,
  validate/hash/upload with progress). Implemented in `client.studio.impl`, consumed by `client.screen`.

## Network/server notes (wave B)
- Upload chunks are 32 000 bytes (a serverbound custom payload is capped at 32 767). Download chunks are 32 768.
- Client-side network state for screens: `network.client.ClientNetState` (`settings()`, `library()`,
  `libraryRevision()`, `newRequest(callback)` for EditResult, `addUploadListener`).
- Door/lever/button/plate triggers come from `VanillaGameEvent` (those blocks never fire NeighborNotify).
- Every sound goes through Minecraft's streaming channel pool (~8 channels). Keep concurrent cues low.

## Wave I notes (protocol 2)
- New data is described in docs/SPEC.md "Wave I data additions": SCATTER/SEQUENCE modes, `CueClip.delayTicks`,
  `Tempo`, biome/score/advancement conditions (score and advancement are evaluated on the server and synced as a
  predicate bitset, `core.predicate`), `Directivity` on bindings, `Falloff` on zones and bindings, the Speaker block.
- Records keep their older constructors as secondary ones. A `withX` copy must use the canonical constructor, or the
  newer fields silently reset (this lost every zone's falloff once); `CopyMethodsKeepFieldsTest` guards it.
- Studio undo/redo: `client.screen.DraftHistory` (unapplied inspector changes) and `EditHistory` (accepted server
  edits, kept in `StudioSession`). Any field added to `InspectorState` must also go into `copyFrom`/`sameAs`
  (`InspectorSnapshotTest` names a missed one).
- E2E steps are numbered in run order; new steps go before step 11 (the perf step always runs last). Steps create
  zones/bindings only within edit reach of the player, and delete them before leaving.

## Wave J Studio notes
- The inspector has a fourth mode: `StudioContext.Mode.WORLD` (`StudioOpener.openForWorld`), reached from the
  library-mode inspector's "World triggers" picker and "New world trigger" button (operators only).
- Pure helpers behind the wave J controls: `client.screen.RouteEdits` (route points), `EditorEdits` (trusted
  editors), the wave J part of `InspectorRules` and `InspectorState` (`setEcho`, `setToneFilter`, `setGroup`,
  `setWorld*`). Which route point is selected is screen state, not draft state.
- Inspector controls live in a scroll pane: e2e drives them by label key through their key handlers
  (`studioControl` in `E2eScenario`), not by clicking at positions.
- The overlay draws the selected zone's route (`OverlayGeometry.route`); bindings have no selection, so no route.

## Wave J notes (protocol 3)
- Data and runtime are described in docs/SPEC.md "Wave J data additions"; the player-facing summary is next to it.
  New fields are appended everywhere (record components, buffer order, NBT keys written only when not default).
- World event bindings (`BindingTarget.World`) live in their own list, `BindingIndex.worldBindings()`, not in the chunk
  index, and are op-only (level 2, `WORLD_BINDING_NEEDS_OP`). They sync to every player of the dimension through
  `WorldBindingsSync`. Raid triggers come from `RaidMixin`, which has not been tested in game yet (no raid in e2e).
- Groups: per dimension, the disabled names are in `AcousticSavedData.groups()` and reach clients through `GroupSync`
  (full on login, respawn and dimension change, a delta when switched). Operators switch them with `/acoustic group`.
- Chance is rolled on the server for bindings (everyone hears the same) and on the client for zones (per sting, per
  playlist or scatter clip). LOOP and LAYERED ignore it; a failed roll still uses up the cooldown.
- Synced start: `ZoneService` writes the zone's `syncAnchorTick` (game time) on every save, so each save restarts the
  shared timeline; clients never choose it. A synced zone's route follows the same timeline.
- Echo goes on aux send 1 (reverb keeps send 0); the tone filter and the occlusion low-pass share one direct filter
  per source (`DirectFilterMix`). Only the mod's own sounds get either.
- Doppler works through the relative velocity of our sources only: the OpenAL listener stays at rest and vanilla
  sources never get a velocity, so vanilla sound is never shifted.
- `AANetwork.register()` assigns message ids in registration order: new messages go at the end, never in the middle.
- Custom discs are vanilla `RecordItem`s whose track plays through our own playback (`DiscPlay`/`DiscStop`); a disc
  stores only the track hash, so deleting the file silences it; `DiscHashes` (saved data on the overworld, filled on burn, `disc give` and first jukebox play) keeps burned tracks out of audio gc until `/acoustic disc forget <hash>`.
- Trusted editors (`core.access.Editor`) edit and delete like the owner but cannot change the editors list or the owner
  (`ZoneRules.checkManageEditors`).
- Tutorial chapters for all of this: custom_discs, sound_corners, echo_and_filter, moving_sounds, synced_playback,
  zone_groups, world_events, sharing; chance in playback_modes, discs in custom_audio, the wave J commands in
  mapmaker_commands and server_admin. Texts quote Studio labels from en_us.json, so rename a label and re-read them.

## Tutorial (`/acousticarchitect tutorial`)
- Chapters are data: `assets/acoustic_architect/tutorial/<id>.json` + an entry in `tutorial/index.json` + `tutorial.acoustic_architect.<id>.*`
  lang keys. The format and every action are documented in `docs/TUTORIAL_FORMAT.md`; `TutorialContentTest` validates all
  chapters. Pure code in `net.acousticarchitect.tutorial`, the screen in `client.tutorial`.
- Block/item/entity/sound ids only resolve in game: e2e step 19 walks every chapter (an `only.txt` in the e2e output dir
  with step numbers, e.g. `1` and `19`, runs just those steps).
- E2E runs resume: rerunning into the same output dir with unchanged `src/main`, fixtures, `build.gradle` and
  `gradle.properties` skips steps and tutorial chapters that already passed (`<dir>/e2e-progress.txt`). The file is
  deleted only when a run ends with everything passed; delete it yourself to force a full run.
- When a feature changes, update its chapter.
