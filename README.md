# FlashbackNH

Record your gameplay, play it back and create cinematic shots in **GT New Horizons** (Minecraft 1.7.10, Forge).

FlashbackNH is an **unofficial, independent reimplementation** of the feature set of
[Flashback](https://github.com/Moulberry/Flashback) (a replay mod for modern Fabric versions) for the 1.7.10 / GTNH
ecosystem. It is written from scratch and contains **no code from Flashback**: Flashback's source code is
"all rights reserved", so it cannot be ported or redistributed. FlashbackNH is not affiliated with or endorsed by
Flashback or its author. Please do not report FlashbackNH issues to the Flashback project.

FlashbackNH is client-side only. It works in singleplayer and on servers; the server does not need it.

## Features

### Recording
- Start, pause, unpause, finish or cancel a recording from the pause menu (or with keybinds).
- Optional automatic start when joining a world/server and automatic finish when leaving.
- Works in singleplayer and multiplayer. On servers the exact network stream is recorded, including all mod packets
  (GregTech machines, cables, etc. look exactly like they did).
- Starting mid-session records a snapshot of the current world (chunks, tile entities, entities, player list,
  scoreboard, weather and time). In singleplayer, tile entities that sync through their own mod packets are refreshed
  from the integrated server so they are captured too.
- The recording player is reconstructed from the client (smooth movement, head rotation, arm swings, equipment,
  sneaking/sprinting/item use, riding, sleeping, hurt/death animations and block breaking progress).
- The recording player's own sounds are recorded: footsteps, swimming and splashing, eating and drinking, the hurt and
  death sounds, falling, and hitting and breaking blocks (with the break particles). The server sends a player's own
  sounds to everyone but that player, so a replay would otherwise be silent where the recording player does something.
  Everything else the server sends, such as other players, mobs, machines, doors and explosions, was already recorded.
- First-person HUD (hotbar, health, food, armor, XP) is recorded and shown while spectating the recording player.
- Up to four marker keybinds; dimension changes are marked automatically.
- Crash safe: recordings are written continuously and can be recovered after a crash.
- The block/item id mapping (which differs per world in 1.7.10) is stored and restored for playback.
- Forge Multipart microblocks that are already in the world when a recording starts are recorded too (Forge Multipart
  only sends them when a chunk is first seen), and replays from older versions rebuild them from their saved data.
- Capes from mods (GregTech, Galacticraft, Galaxy Space and others that change the player's cape texture) are recorded
  with each player and shown in the replay, even though the mod packets or downloads that gave them out are not
  replayed. Capes that only exist as a download are stored in the replay as an image.
- What players wear or hold through other mods is recorded with each player and shown on them in the replay: Baubles
  (including Botania's cosmetic items, Extra Utilities' angel ring wings and other baubles drawn on the player), the
  Backhand offhand item, Galacticraft's oxygen gear and parachute, worn
  Adventure Backpacks and Backpacks, and Cosmetic Armor Reworked's cosmetic and hidden armor. Servers do not always send this to the player it belongs to, and a recording that
  starts mid-session missed what they sent earlier, so FlashbackNH stores it itself.

### Replay viewer & editor
- Free camera (hold right mouse over the world, WASD/Space/Shift, scroll for speed, Ctrl to boost) with optional
  momentum, axis locks and horizontal/camera-relative movement.
- Play, pause, slow motion and fast forward (0.05x to 64x), skip forwards/backwards, frame stepping, and seeking to any
  point on the timeline. Pausing and slow motion are perfectly smooth (the world's partial tick follows the replay clock).
- Timeline with markers, in/out points, zoom and scroll.
- Keyframe tracks with Smooth, Linear, Ease In/Out, Ease In, Ease Out and Hold interpolation. Smooth movement never
  changes speed suddenly: the path starts and ends at rest, and next to a Linear or eased segment it takes that
  segment's speed. Each keyframe's **Ease in** and **Ease out** set how long the camera takes to slow into it and speed
  away from it, and the inspector shows a graph of the speed around the keyframe.
  - **Camera** (position, rotation and roll)
  - **FOV**
  - **Time of Day**
  - **Speed** (playback/export speed, for speed ramps and timelapses)
  - **Camera Shake**
  - **Weather** (rain and thunder strength, 0 to 1)
- Keyframe editing: select, multi-select, drag, copy/paste, delete, per-keyframe interpolation and easing, numeric
  inspector, "set to current camera", camera path preview in the world.
- Undo and redo (Ctrl+Z, Ctrl+Y or Ctrl+Shift+Z, and the Edit menu) for keyframes, easing, in/out points, markers,
  visuals and camera presets. Dragging a keyframe or a slider is one step.
- Camera presets that follow a moving player or mob while the replay plays, without keyframes:
  - **Orbit** circles the target at a set radius, height and speed.
  - **Follow** moves with the target at a set offset, which can turn with the target's heading.
  - **Look At** stays in one place and turns to keep the target in view.

  Each preset covers a range of ticks on the camera track, starts from where the camera is when you make it, can
  smooth out the target's movement, and blends into the camera keyframes at both ends. They show in exports.
- **Tracking markers** for attaching text or graphics to something in a video editor (*Window > Tracking Markers*). Point
  the middle of the view at a block, player or mob and press T: the marker stays on that spot, or moves and turns with
  the player or mob. Shape, color and size can be set, and *Show in exports* turns it off in the video. Optionally, what you attach
  in DaVinci Resolve shrinks with distance and hides while the marker is covered. See
  [Tracking markers in a video editor](#tracking-markers-in-a-video-editor).
- Number inputs: drag a number sideways or click it to type a value. Values with a natural range (FOV, time of day,
  roll, pitch, weather, shake, preset radius and angles) use sliders; double-click or right-click a slider to type.
  Playback speed and flying speed can be typed in too.
- Player list: spectate any player (first person, including the recorder's HUD), hide/show players, teleport the
  camera to them; spectate nearby mobs.
- Hide armor: per player, and per mob while you spectate it, the helmet, chestplate, leggings and boots can each be
  hidden in the Player List. It counts for the editor view and exports, and covers what Cosmetic Armor Reworked shows in
  their place. A pumpkin or head worn as a helmet is not armor and stays.
- Visuals: toggle chat (which also covers Server Utilities notifications such as backups and claimed chunks), scoreboard, player list, boss bar, entities, players, particles, sky, clouds and nametags;
  override FOV, time of day and weather; night vision; camera roll; camera shake; rule-of-thirds and center guides.
- Editor state (keyframes, in/out points, visuals, export settings) is saved inside the replay file.

### Export
- Renders the replay frame by frame at any resolution and framerate, independent of your real FPS.
- The export screen (Ctrl+E) is laid out like the deliver page of a video editor, in the editor's own style:
  - **Render Settings** on the left: a strip of preset tiles, then Video (format, encoder, resolution, frame rate,
    quality), File (file name, export range, speed keyframes) and Advanced tabs.
  - **Viewer** in the middle: the replay as the export frames it, cropped to the export's aspect ratio.
  - **Output** on the right: the estimated file size and export time, length, frame count, encoder and bitrate, and
    the Render button (Ctrl+Enter).
  - **Timeline** at the bottom: drag the yellow handles to set the range, click to move the playhead, play/pause.
- **Presets**: YouTube 1080p, YouTube 4K, Shorts / TikTok (vertical), Quick Preview, Editing (ProRes), PNG Frames and
  GIF come built in. *Save as* saves the current settings as your own preset; right-click a tile to use, update,
  rename, duplicate or delete it. When the settings no longer match the chosen preset it says *(modified)*. Your
  presets are kept in `.minecraft/flashbacknh/export-presets.json` and shared by all replays. Presets hold how a video
  is made, not which part of which replay.
- **Estimates**: size and time start from FlashbackNH's own measured exports (see the 0.3.0 release notes) scaled to
  your settings. After each finished export of at least 5 seconds, the real time per frame and size per frame are
  stored for that encoder (`export-stats.json`), and later estimates use them. Size depends mostly on how much moves
  on screen, so it is shown with a range. *Reset estimates* in the Advanced tab forgets what was learned.
- Formats: MP4/MKV (H.264), WebM (VP9), MOV (ProRes 422 HQ), GIF (via ffmpeg) and PNG image sequences (built in, no
  external tools needed).
- Waits for chunk building before saving each frame (vanilla renderer and Angelica 2.1.16). The Angelica 1.0.0-beta66b
  in GT New Horizons 2.8.4 is not recognised by this wait, so the first second or so of an export can still show chunks
  loading in.
- **Sound**: videos get the replay's sound, as it sounds at the camera, in step with the frames (*Export sound* in the
  Video tab, on by default). Sounds are placed the way the game places them: they fade out with distance and are
  panned left and right by where they are relative to the camera, and moving sounds such as minecarts follow their
  source. Each sound is decoded from the game's own sound files (resource packs and mods' sounds included) and mixed by
  FlashbackNH frame by frame, so the sound stays in sync however slowly the export runs, and nothing plays on your
  speakers while exporting. Music is left out. The volume sliders in *Music & Sounds* apply, except *Master*, so a game
  muted while exporting still exports with sound. MP4 and MKV get AAC, WebM gets Opus and ProRes MOV gets uncompressed
  sound; a PNG sequence gets an `audio.wav` next to its images, and GIF has no sound. With speed keyframes, sounds play
  at normal speed where they happen. If ffmpeg cannot add the sound, the video is kept without it and the sound is left
  next to it as a WAV file.
- Optional extra frames per saved frame for shader packs that use temporal accumulation (TAA).
- Speed keyframes, optional hidden nametags, progress display, ESC to cancel.
- Exports run as fast as the encoder allows: vsync and the frame limit are turned off while exporting and restored
  afterwards (your `options.txt` keeps your own values), frames are read back from the GPU without waiting for it, and
  frame memory is reused instead of allocated per frame.
- **Encoder** (MP4 and MKV): *Auto* (default) uses the graphics card's or processor's video encoder when ffmpeg can use
  one, else x264 on the CPU. You can also pick x264, NVENC H.264, NVENC HEVC, Intel QSV, AMD AMF or VideoToolbox. Which
  hardware encoders work is checked once per session by encoding a test frame with each. If the chosen hardware encoder
  fails its test at the start of an export, the export uses x264 and says so. Quality follows the CRF setting; the
  hardware encoders' quality settings are matched to x264 at the same CRF (see Known limits below). The x264 preset
  only applies to x264.
- **MP4 index** (MP4 only): *Standard* (default) puts the index at the end of the file, which every player and editor
  reads and which needs no extra work when the export ends. *Fragmented* also finishes at once and leaves a playable file
  if the game crashes mid-export, but some older editors read fragmented MP4 badly. *Fast start (web)* puts the index at
  the start for playback in a browser before the file has downloaded; ffmpeg rewrites the whole file once to do that.
- PNG sequences are written by all CPU cores but one. `pngCompression` in the config sets the zlib level (0 to 9,
  default 4); the images are identical at every level, only file size and speed change.
- The game log gets a timing summary after each export (time per frame in rendering, readback, handing frames to the
  encoder, and the encoder's own wait), which helps to see what limits an export on your machine.

## Shaders and rendering compatibility

FlashbackNH never replaces any renderer. Everything visual goes through the normal camera setup and render loop:

- FOV, roll and shake are applied in the regular camera transform, so shader packs see the same view.
- Exports read the finished frame (after shader composite passes) from the main framebuffer. The framebuffer is
  resized to the export resolution the same way a window resize does it, which Angelica/Iris already handle.
- Entity hiding is applied at the entity render call, so it is consistent in shadow passes too.
- The camera path preview is never drawn into exports.

If something looks wrong with a specific shader pack, try a few "extra frames" in the export settings first.

## Distant Horizons

If [Distant Horizons for 1.7.10](https://github.com/GTNewHorizons/DistantHorizons) is installed, replays and exports
show the LODs of the recorded world. It is optional, and there is nothing to set up.

Recordings store which DH folder each dimension used. Opening a replay copies that dimension's LOD database to
`flashbacknh/cache/dh` and DH reads the copy with updates turned off, so a replay never changes your real LOD data or
adds replayed chunks to it. The copy is deleted when you exit the replay, or on the next game start at the latest.

Limitations:

- LODs come from the database on your computer as it is when you open the replay, not as it was when you recorded. Areas
  explored later appear in the replay, and changes to the terrain since then show in the distance.
- A replay shows no LODs if that database is missing, for example on another computer or after deleting the world, and
  neither do recordings made before this support was added.
- The first load of each dimension in a replay briefly needs disk space and time for the copy. If there is less free
  space than the database needs, the replay plays without LODs and says why in the log. Very large databases may cause a
  short pause, and this has only been tested with a database of about 150 MB.
- DH has no signal for "LODs finished loading", so exports wait a fixed time after a level loads. If the first frames
  lack LODs, raise `dhLodWaitSeconds` (default 6) in the export section of the config.
- Keeping LODs after a backward seek calls DH internals, as its public API can't do this. If a later DH version changes
  them, a warning is logged and LODs disappear after backward seeks until you reopen the replay; the rest keeps working.
- Shader packs need their own DH support. Complementary Reimagined r5.7.1 and r5.9.3 show LODs in replays and exports.
  Complementary Shaders 4.7.2 does not support DH and shows no LODs, in replays or while playing.
- With a shader pack on, Angelica 2.1.16 and DH stop drawing LODs after any window resize, even in normal play, until the
  shaders are reloaded. Exports handle this themselves by reloading the shaders when the export size differs from the
  window, and again afterwards. If you resize the window during a replay, reload the shaders with Angelica's key.

## What has been tested

Everything below was run in the real game, driven by the test harness described under [Building](#building), with the
results read from screenshots, exported files and logs.

**Environments**

- Forge dev client on Java 8, plain and with Angelica 1.0.0-beta66b and GT5-Unofficial 5.09.51.482.
- The built jar in a copy of the GT New Horizons 2.8.4 pack (311 mods, lwjgl3ify) on Java 25, launched through Prism.
- A local dedicated server (`runServer`, with GT5-Unofficial) for the server tests.
- Shaders: Angelica with no pack and with Complementary Shaders 4.7.2. With Distant Horizons, also Complementary
  Reimagined r5.7.1 and r5.9.3, without Euphoria Patches.
- That same pack with Distant Horizons alpha18, Angelica 2.1.16, lwjgl3ify 3.0.15 and GTNHLib 0.9.47, as DH needs a newer
  Angelica than the pack ships.

**Verified**

- Recording: start, pause, unpause, finish and cancel from the pause menu, the save screen, markers, auto-start on join,
  auto-finish on leaving, and recovery after killing the game mid-recording.
- Server recording: from join and mid-session, including GT machines placed before and during the recording.
- Dimension changes during a recording: playing and seeking across them, with the camera following the player.
- Playback: the *Replays* button (also on the GTNH main menu), the recording player's skin, movement and animations,
  entities, tile entities, play, pause, speed, seeking both ways, and spectating.
- Exit: returns to the replay list and the main menu, and singleplayer and servers work normally afterwards, including
  an existing GTNH world.
- Editor: adding, moving, copying, pasting and deleting keyframes, in/out points, markers, the camera path following
  keyframes, and the visuals panel (FOV, roll, time, weather, hidden entities, guides).
- Export at 1920x1080 and 60 FPS: MP4 and PNG sequences with the expected frame counts and no editor GUI or HUD, with
  and without shaders. On the pack's own Angelica the first second can show chunks loading in (see [Export](#export)).
- Distant Horizons, singleplayer overworld: LODs at replay open, after seeking both ways, in an MP4 export, and live
  again afterwards. A checksum of the real LOD database did not change between opening and exiting the replay. The same
  with Complementary Reimagined r5.7.1 and r5.9.3, the latter also with exports at the window size.
- Export screen (0.3.0): the layout at GUI scales 2 and 4, dropdowns, tabs, typing a preset name and an end tick,
  saving, renaming, duplicating and deleting presets, starting an export with the Render button, and the estimate
  switching to the learned numbers after that export. Before learning, it estimated 1.8 GB and 1 min 56 s for the
  10-minute NVENC export, which took 1.6 GB and 1 min 53 s.
- Export speed (0.3.0), 10-minute replay at 1920x1080, 60 FPS, MP4, CRF 18, with vsync on in the game options: 113 s
  (318 FPS) with Auto (NVENC H.264) against 602 s before, all 36,000 frames in order and the right way up. x264 1-minute
  exports ran at 175-185 FPS. The hardware encoder fallback (AMF chosen on an NVIDIA machine) exported with x264; vsync
  and the frame limit in `options.txt` were unchanged afterwards; PNG sequences had every frame.
- GregTech and AE2 in recordings started mid-session (0.3.1), singleplayer: an LV input hatch kept its machine and
  texture, and a row of fluix cables stayed connected in the replay.
- 0.2.0 features: a GregTech cape (given the way GregTech gives it) and a downloaded cape on the recording player in
  replays and an MP4 export; weather keyframes (rain and thunder strength in between keyframes); orbit and follow
  presets during playback (orbit radius within 0.02 blocks, camera aimed at the target) and in an MP4 export; the
  presets panel and its timeline bars; typing into a number box and into a slider.
- Forge Multipart: pillar and face microblocks placed before a mid-session recording show in its replay, also in a replay
  recorded the old way, and one removed during the recording disappears in the replay without ending it.
- GregTech: machine hulls, basic machines, wires and pipes in replays and exports. Live and replayed views match under
  shaders.
- Worn items (0.4.0), singleplayer, recording started mid-session: a Botania cosmetic, an Extra Utilities angel ring,
  Galacticraft oxygen gear and tanks, an Adventure Backpack, and a Backhand offhand item put on after the recording
  started all show on the player in the replay as they did live. So does a worn backpack from the Backpacks mod, in
  its colour when the recording started and in a new colour after it was swapped during the recording. Galacticraft draws the oxygen mask only on your own
  player, so it shows live in third person but not in the replay, the same as other players see you on a server.
- Cosmetic armor, singleplayer in GTNH 2.8.4 with Cosmetic Armor Reworked 1.0.7-GTNH (the version in GTNH 2.9.2) added,
  recording started mid-session: a cosmetic helmet and hidden chestplate and leggings show in the replay as they did
  live, as does the real armor once they were turned off during the recording, and the first state again after
  rewinding. Replays recorded before this support show the real armor.
- `ffmpegPath` edited in the config file while the game runs, with and without quotes: the export screen uses it at
  once, and it stays in the file after leaving the export screen, changing another setting and restarting.
- Settings after restarting the game: the mod settings screen, export settings chosen for one replay and then used for
  another, flying speed, the replay list's order, and edits to a replay that was open when the game was closed.
- Camera easing and undo (0.4.0): unit tests for speed without jumps at keyframes and next to Linear segments, starting
  and ending at rest, ease settings, and the default ease giving the same curve as before; in the editor, the ease
  sliders and speed graph, undo and redo of adding keyframes and of easing through the editor's own undo and redo.
- Sound (0.5.0), singleplayer in the pack: a recording in which the player hits and breaks a dirt block and walks on
  stone. The replay plays the hits, the break and the footsteps, none of which the server sends to the player who
  makes them. MP4 and MKV exports have an AAC stereo track exactly as long as the video, with the hits and break at 2-3.3
  seconds and the footsteps at 6.5-7.5 seconds as the recording had them, and silence in between; a PNG sequence of
  150 images got an `audio.wav` of exactly 150 frames; an export with sound turned off has no sound track, and no
  temporary files were left. With the camera 5 blocks to the side, facing so the player was on its right, the right
  channel peaked at -4.6 dB and the left at -33 dB. Unit tests cover distance, panning, pitch, resampling, looping and the WAV file.
- Tracking markers (`tools/scenarios/tracking.txt`), with and without Complementary Shaders: one on a walking player and
  one on a block, with the camera moving, zooming, rolling and shaking, at 16:9 and 9:16. In 165 images each, the middle of
  the drawn marker was 0.4 pixels or less from the exported position on average, 1.1 at most. An MP4 with speed keyframes
  had a position for each of its frames, 0.6 pixels off on average or less.
  In DaVinci Resolve 21, text attached to both markers of that MP4 was on them in all five frames looked at, first to last.
- Tracking markers that shrink and hide (`tools/scenarios/tracking_depth.txt`), with and without Complementary Shaders:
  on a block, a walking player and a pig, seen past pillars of stone, leaves and glass, in 165 images each. Except for a
  few images where leaves or an edge covered about half of a marker, the file hid the ones that were covered in the
  picture and no others. In DaVinci Resolve 21, the attached text shrank, went away and came back in the six frames
  looked at.
- Hidden armor (`tools/scenarios/armor.txt`): the recorder and a zombie in full iron armor. With the recorder's helmet
  and boots and the zombie's chestplate and leggings hidden, those were gone in the editor and in a PNG export, and
  everything came back when shown again. The Player List showed the four checkboxes as set. A unit test covers saving,
  undo and redo, and bad values in a replay's file.
- No crashes and no failed replay packets in the final runs.

**Not tested**

- Clicks with a real mouse and keyboard. The harness sends input to the screens directly, so holding the right mouse
  button to fly and the Ctrl shortcuts themselves have not been exercised, although the actions behind them have.
- Dragging number boxes and sliders with a real mouse (typing into them was tested), Look At presets, presets on
  mobs, and capes of other players on a server.
- Export formats other than MP4 and PNG, cancelling an export with ESC, and other shader packs.
- The export screen with a real mouse and keyboard (the harness clicks and types into it directly), and estimates on
  other machines before they have learned from an export there.
- The AMD AMF and Apple VideoToolbox encoders: their quality settings are an estimate, not measured. NVENC and Intel
  QSV were measured on one machine (RTX 4070 Ti SUPER, i7-13700K).
- Export speed with shader packs and with Distant Horizons since the 0.3.0 speed work.
- Long recordings, large bases, public servers and other versions of the pack.
- Distant Horizons on servers, across dimension changes, with other DH or Angelica versions, or with large databases.
- Tracking markers in another dimension, and dragging the `.setting` file into DaVinci Resolve (its text was
  pasted instead).
- Sound: WebM and ProRes exports, sounds that move or loop (minecarts, jukeboxes, machines), mods' own sounds, the
  recording player's sounds on a server, and exports with speed keyframes. How the export's sound compares with what
  the game plays was checked by its timing and levels, not by listening.
- Hidden armor with shader packs, together with Cosmetic Armor Reworked, on other players on a server, and by clicking
  the checkboxes with a real mouse (the harness set them).
- Worn items and cosmetic armor on a server, and of other players. Cosmetic armor mods other than Cosmetic Armor
  Reworked are not supported.
- Other addons. FalseTweaks 4.4.5 crashed at startup in the pack with FlashbackNH installed; the cause was not determined.

## Installation

1. Install GT New Horizons (or any Forge 1.7.10 setup with [UniMixins](https://github.com/LegacyModdingMC/UniMixins)).
2. Drop the FlashbackNH jar into your `mods` folder (client only). Use `flashbacknh-<version>.jar`, not the `-dev` or
   `-sources` jar.
3. For video export, install [ffmpeg](https://ffmpeg.org/download.html) and make sure it is on your `PATH`, or set its
   full path as `ffmpegPath` in `config/flashbacknh.cfg` (also editable from the Mods menu). Either works while the game
   is running; open the export screen again afterwards. PNG export works without
   ffmpeg.

## Usage

- **Record**: open the pause menu and click *Start Recording*. Use *Pause*/*Finish*/*Cancel* from the same menu.
  Enable *autoStart* in the config to record every session automatically. Finished recordings ask for a name.
- **Watch**: click *Replays* in the top-left corner of the main menu, pick a replay and click *Open Replay*.
- **Edit**: in the editor, hold the right mouse button over the world to fly. *Help → Controls* lists every shortcut.

| Key | Action |
| --- | --- |
| Right mouse (hold) | Look around / fly |
| WASD, Space, Shift | Move the camera (Ctrl to boost, scroll to change speed) |
| Space | Play / pause |
| Left / Right | Step one tick (Shift: one second) |
| Up / Down | Next / previous keyframe |
| I / O | Set in / out point |
| K | Add a camera keyframe |
| M | Add a marker |
| T | Add a tracking marker |
| Delete | Delete selected keyframes |
| Ctrl+C / Ctrl+V / Ctrl+A | Copy / paste / select all keyframes |
| Ctrl+Z / Ctrl+Y (or Ctrl+Shift+Z) | Undo / redo |
| Ctrl + drag playhead | Preview the camera path |
| Scroll over the timeline | Zoom |
| F1 | Hide the editor UI |
| Ctrl+E | Export video |
| Esc | Replay menu (exit replay) |

Files live in `.minecraft/flashbacknh/`: `replays/` (replay archives), `exports/` (videos), `recording/` (in-progress
recordings).

## Tracking markers in a video editor

An export of a replay with tracking markers gives you two ways to use them:

- **The markers in the picture**, for the tracker of any video editor. Cover them with what you attach.
- **Their exact positions** for DaVinci Resolve, in a `.setting` file next to the video (`tracking.setting` in the folder
  of a PNG sequence). Nothing has to be tracked, so you can turn off *Show in exports* for a clean picture. Drag the file
  into the node area of the Fusion page, or open it in a text editor, copy everything and paste it
  there. Each marker is a Transform node with its name: connect your text or graphic to it, and merge that over the clip.

Two options of each marker change that file. Both are off until you turn them on, and need a new export after a change:

- **Shrink with distance**: what you attach has the size you gave it where the marker is closest, and is smaller
  elsewhere. Zooming counts too.
- **Hide when covered**: what you attach disappears while more than half of the marker is behind something, be it a
  block, a player or a mob. It disappears as a whole, not bit by bit. Behind leaves it can come and go, as the marker
  does, and glass hides it only where the glass is not clear.

The positions are per frame, starting with the first. The clip must not be trimmed at its start, and the timeline needs
the export's frame rate. Markers on a player or mob are placed on its hitbox, which is a little larger than the model.

## Sharing replays

**Before you share a replay**, know that it holds what the server sent to you while recording, not only what is on
screen:

- the server's name and address, your player name and UUID, and your list of mods;
- all chat you received, private messages included, even when chat is hidden in the replay;
- coordinates, the world around you, and the contents of your inventory and of every container you opened.

An exported video has none of this beyond what it shows.

**Only open replays from people you trust.** A replay plays recorded network packets and block data back into the game
and all installed mods, as a server would. FlashbackNH limits what it does with a replay's own data, but it cannot
protect against a flaw in another mod that a made-up packet could use. Opening a replay is about as safe as joining its
maker's server.

## Differences from Flashback

Minecraft 1.7.10 and Forge are very different from modern Fabric, so some things work differently or are missing:

- Exported sound is mixed by FlashbackNH from the game's sound files, because 1.7.10's sound engine (Paulscode) has no
  way to capture its output. Placement and distance follow the game's rules, but the result is not a recording of what
  OpenAL plays: there is no Doppler effect, and how a sound is panned may differ slightly from your sound driver.
- Video export uses an external ffmpeg instead of bundled native libraries.
- The editor UI is built with Minecraft's own GUI system instead of ImGui.
- Jumping backwards keeps the world and restores only what differs, by replaying the recording from its last world
  snapshot before that point, without rendering. The further that point is from the snapshot, the longer this takes.
  Going back past a pause or dimension change in the recording reloads the world instead, which is slower.
- Replays are not compatible with Flashback's file format (the network protocol is completely different).
- Standing in a nether portal closes any open screen in vanilla, including the save screen. The recording is not lost:
  it can be recovered from the *Recover* button in the replay list.
- Mod HUD elements such as the JourneyMap minimap and WAILA stay visible in the editor view. They do not appear in
  exports.
- Not (yet) implemented: combining replays, export queue, skin replacement, Simple Voice Chat/Bobby integration,
  depth-map/transparent-sky exports.

## Building

Requires JDK 25 for Gradle (the build targets Java 8 bytecode, like every GTNH mod):

```
./gradlew build          # jar in build/libs
./gradlew runClient      # dev client
./gradlew test           # unit tests
```

`dependencies.gradle` pulls Angelica and GT5-Unofficial into the dev client, at the versions used by GTNH 2.8.4.

`./gradlew runClient -PfbnhDev` enables a test harness (`dev/DevDriver`, inactive unless `-Dflashbacknh.dev=true` is set).
It runs commands from `fbnh-dev/commands.txt` in the game directory and writes results and screenshots next to it, so
the game can be tested without a person at the keyboard.

## License

FlashbackNH's code is licensed under the MIT license (see `LICENSE`). Flashback is © Moulberry; its name is used here
only to describe the feature set this mod reimplements.
