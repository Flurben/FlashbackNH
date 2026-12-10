# FlashbackNH

Record your gameplay, play it back, and turn it into cinematic videos in **GT New Horizons** (Minecraft 1.7.10, Forge).

![The replay editor with the Player List open](docs/images/players.jpg)

> FlashbackNH is an **unofficial, independent reimplementation** of the feature set of
> [Flashback](https://github.com/Moulberry/Flashback), a replay mod for modern Fabric versions. It is written from
> scratch, contains no code from Flashback, and is **not affiliated with or endorsed by Flashback or its author**.
> Please don't report FlashbackNH issues to the Flashback project.

## Features

- **Recording**: client-side only, in singleplayer and on servers (the server doesn't need the mod). It records the
  whole network stream, so GregTech machines, cables and other modded blocks look exactly as they did. Recordings are
  written as they happen and can be recovered after a crash.
- **Replay editor**: a free camera, playback from 0.05x to 64x, smooth slow motion, and seeking in both directions. It
  has a timeline with markers and in/out points, plus keyframe tracks for camera, FOV, time of day, speed, camera shake
  and weather, with easing. Undo and redo work for all of it.
- **Camera presets**: *Orbit*, *Follow* and *Look At* keep a moving player or mob in view without keyframes.
- **Player List**: spectate any player or nearby mob, hide players, and hide armor one piece at a time.
- **Visuals**: hide the chat, HUD, entities, particles, sky or clouds; override FOV, time and weather; add composition
  guides.
- **Export**: render any resolution and frame rate, no matter how fast your game runs. Formats are MP4/MKV (H.264),
  WebM, ProRes, GIF and PNG sequences, with sound mixed from the replay and hardware encoders (NVENC, QSV, AMF).
- **Tracking markers**: pin markers to blocks, players or mobs and export their exact positions for DaVinci Resolve,
  so text and graphics stick to them without motion tracking.
- **Compatible with** Angelica shader packs, Distant Horizons LODs, Forge Multipart, Personal Space dimensions, mod capes, Baubles,
  backpacks and Cosmetic Armor Reworked.

## Screenshots

| Tracking markers | Export |
| --- | --- |
| ![Tracking Markers panel](docs/images/tracking.jpg) | ![Export screen](docs/images/export.jpg) |

![Visuals panel](docs/images/visuals.jpg)

## Installation

1. Install GT New Horizons, or any Forge 1.7.10 setup with [UniMixins](https://github.com/LegacyModdingMC/UniMixins).
2. Download `flashbacknh-<version>.jar` from [Releases](https://github.com/Flurben/FlashbackNH/releases) and put it in
   your `mods` folder. It's client only. Don't use the `-dev` or `-sources` jars.
3. For video export, install [ffmpeg](https://ffmpeg.org/download.html). Put it on your `PATH`, or set `ffmpegPath` in
   `config/flashbacknh.cfg` (also available from the Mods menu). PNG export works without ffmpeg.

## Usage

- **Record**: in the pause menu, click *Start Recording*, then *Finish* when you're done. Set *autoStart* in the
  config to record every session.
- **Watch**: click *Replays* in the top-left corner of the main menu.
- **Edit**: hold the right mouse button over the world to fly. *Help → Controls* lists every shortcut.
- **Export**: Ctrl+E, or *Export* on the timeline.

| Key | Action |
| --- | --- |
| Right mouse (hold) + WASD, Space, Shift | Fly (Ctrl to boost, scroll to change speed) |
| Space | Play / pause |
| Left / Right | Step one tick (Shift: one second) |
| I / O | Set in / out point |
| K / M / T | Add a camera keyframe / marker / tracking marker |
| Ctrl+Z / Ctrl+Y | Undo / redo |
| F1 | Hide the editor UI |
| Ctrl+E | Export |

Replays, exports and unfinished recordings are in `.minecraft/flashbacknh/`.

### Tracking markers in DaVinci Resolve

Open *Window → Tracking Markers*, point the middle of the view at a block, player or mob, and press T. When you
export, FlashbackNH also writes a `.setting` file next to the video. Drag it into the Fusion page's node area: each marker
is a Transform node, so connect your text or graphic to it and merge it over the clip. Markers can optionally shrink
with distance and hide when something covers them. The clip must be untrimmed at its start, on a timeline with the
export's frame rate.

## Before sharing replays

A replay contains more than what's on screen: the server's address, your name and UUID, your mod list, all chat you
received (private messages too), and the contents of containers you opened. Exported videos contain only what they
show.

Only open replays from people you trust. A replay feeds recorded packets into every installed mod, much like a server
does.

## Known limitations

- Replays recorded before 0.6.4 in a dimension the game only learns about from the server, such as a Personal Space
  dimension, open with an overworld sky in that dimension.
- Replays aren't compatible with Flashback's file format.
- Distant Horizons LODs come from your local LOD database as it is now, not as it was when you recorded.
- With the Angelica version in GTNH 2.8.4, the first second of an export can show chunks loading in.
- Mod HUDs such as JourneyMap and WAILA show in the editor view, but not in exports.
- Not implemented: combining replays, an export queue, skin replacement, and depth-map or transparent-sky export.

See [docs/TESTING.md](docs/TESTING.md) for what has been tested, and the
[release notes](https://github.com/Flurben/FlashbackNH/releases) for details.

## Building

Gradle needs JDK 25. The mod targets Java 8, like every GTNH mod.

```
./gradlew build      # jar in build/libs
./gradlew runClient  # dev client
./gradlew test       # unit tests
```

`tools/fb.py` runs builds, scripted in-game tests and releases (see [tools/README.md](tools/README.md)).

## License

MIT, see [LICENSE](LICENSE). Flashback is © Moulberry. Its name is used here only to describe the feature set that this
mod reimplements.
