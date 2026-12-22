# What has been tested

Everything below was run in the real game, driven by the test harness in `tools/` (see the README's Building section), with the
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
  and without shaders.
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
- Fixes in 0.6.3 (`tools/scenarios/fixes.txt`), singleplayer with Angelica 2.1.16: the recorded HUD showed hearts and
  food while the player was in survival and only the hotbar after switching to creative during the recording. With F5
  set to third person before opening the replay, the free camera still looked from its own position. An export waited
  for the chunks before its first image.
- Personal Space 1.0.33 (`tools/scenarios/personal_space.txt`), singleplayer: a recording started inside a personal
  dimension opens in that dimension, and the game enters it normally after leaving the replay. A replay recorded before
  this fix, which used to fail at its start, opens with an overworld sky in the dimension.
- Thirds and center guides at 1920x1080, GUI scale 3: in the same place with no panel open, with the Player List open
  and with the UI hidden.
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
- Exports waiting for chunks with Angelica 1.0.0-beta66b (the version in GTNH 2.8.4), and with large render distances.
- Pausing sounds while the game is in the background during a replay. The buzz it is meant to stop was not heard here:
  with the window in the background, the game kept 165 FPS and started no sounds.
- Personal Space on a server, and Galacticraft space stations and other dimensions that mods register while playing.
- Other addons. FalseTweaks 4.4.5 crashed at startup in the pack with FlashbackNH installed; the cause was not determined.
