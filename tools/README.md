# Development tools

`python tools/fb.py <command>` does the repeated jobs of working on FlashbackNH and prints a few lines instead of full
logs. The full output is kept in `run/fb/`, which git ignores. It needs Python 3.10+ and nothing else installed for it;
`media` uses ffmpeg, `ci` and `release` use the GitHub CLI, `build` and `cls` a JDK 25. None of this is part of the mod.

| Command | What it does |
| --- | --- |
| `build [--test '*MixerTest*'] [--deploy]` | Formats, builds and tests. Prints one line, or only the compile errors and failed tests. `--deploy` copies the jar to the test instance as `flashbacknh-test.jar`. |
| `game <scenario> <label> [--deploy]` | Starts the Prism test instance, runs a scenario, waits for the game to close. Prints problems, what the scenario logged, the mod's warnings and errors, and the new exports. Exits with 1 if something failed. |
| `log <label> [regex]` | That summary again, or a search in the run's logs. |
| `cmds` | The scenario commands, read from `DevDriver.java`. |
| `media <export>... [--frames 1,4,7] [--interval 0.5]` | Streams, length, sound levels and when there is sound. `--frames` puts frames side by side in one small image. |
| `src Class[.member]` | Outline of a class with line numbers, or one member. Looks in this mod, then in Minecraft and Forge. |
| `cls Class[#method]` | Members of a class of another mod, or one method's bytecode, with Minecraft's names made readable. |
| `ci [ref]` | Waits for a commit's workflows; prints the results and a failed one's errors. |
| `release <version> [--go]` | Checks that the version can be released. With `--go`: commits `.changelogs/<version>.md`, pushes master, waits for CI, tags, waits for the release and checks its files. |

A game run takes a few minutes, and `release --go` can take longer, so run them in the background.

## Scenarios

One `DevDriver` command per line; see [scenarios/sound.txt](scenarios/sound.txt). `fb.py` adds comments (`#`) and these:

| Macro | Meaning |
| --- | --- |
| `boot [world]` | Wait for the main menu, then open the world at noon in clear weather |
| `fill x1 y1 z1 x2 y2 z2 [block]` | Fill a box, which 1.7.10 has no command for |
| `save` | Finish the recording and save it |
| `replay [name]` | Open a replay (the newest one by default) and close its first screen |
| `render <export arguments>` | Export and wait for it |
| `include <file>` | Another scenario, relative to this one |
| `end` | Close the game; every scenario needs it |

## Setup

The instance needs `-Dflashbacknh.dev=true` in its Java arguments. Its name is `FBNH_Control` unless `-i` or the
`FB_INSTANCE` variable says otherwise. `FB_PRISM` (Prism's data folder) and `FB_JAVA_HOME` replace the guessed paths.
Running the game works on Windows only.
