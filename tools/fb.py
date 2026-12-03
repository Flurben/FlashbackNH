#!/usr/bin/env python3
"""Development helper for FlashbackNH: does the repeated jobs and prints only what matters.

Full output always goes to a file under run/fb/, so a short summary never loses anything. Standard library only.
See tools/README.md, or `fb.py <command> -h`.
"""
import argparse
import array
import json
import math
import os
import re
import shutil
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "run" / "fb"
MC_SRC = ROOT / "build/rfg/minecraft-src/java"
DRIVER = ROOT / "src/main/java/com/flurben/flashbacknh/dev/DevDriver.java"
INSTANCE = os.environ.get("FB_INSTANCE", "FBNH_Control")
PRISM = Path(os.environ.get("FB_PRISM", Path(os.environ.get("APPDATA", "~")).expanduser() / "PrismLauncher"))
PRISM_EXE = Path(os.environ.get("LOCALAPPDATA", "~")).expanduser() / "Programs/PrismLauncher/prismlauncher.exe"
TEST_JAR = "flashbacknh-test.jar"


def die(msg):
    print("FAIL " + msg)
    sys.exit(1)


def sh(*cmd, check=True, **kw):
    r = subprocess.run([str(c) for c in cmd], cwd=ROOT, capture_output=True, text=True, encoding="utf-8",
                       errors="replace", stdin=subprocess.DEVNULL, **kw)
    if check and r.returncode:
        die(f"{' '.join(map(str, cmd))[:150]}\n{(r.stderr or r.stdout).strip()[-1500:]}")
    return r


def cap(lines, limit, where="", width=240):
    """Prints at most limit lines, and says so when some are left out."""
    for line in lines[:limit]:
        print(line if len(line) <= width else line[:width] + "...")
    if len(lines) > limit:
        print(f"... {len(lines) - limit} more lines{' in ' + str(where) if where else ', use -n'}")


def java_home():
    if os.environ.get("FB_JAVA_HOME"):
        return Path(os.environ["FB_JAVA_HOME"])
    base = Path(os.environ.get("ProgramFiles", "C:/Program Files")) / "Eclipse Adoptium"
    found = sorted(base.glob("jdk-25*"))
    if found:
        return found[-1]
    if os.environ.get("JAVA_HOME"):
        return Path(os.environ["JAVA_HOME"])
    die("no JDK 25 found, set FB_JAVA_HOME")


def game_dir(instance):
    for name in (".minecraft", "minecraft"):
        d = PRISM / "instances" / instance / name
        if d.is_dir():
            return d
    die(f"no Prism instance {instance} in {PRISM / 'instances'}")


# ---------------------------------------------------------------- build


def build(args):
    OUT.mkdir(parents=True, exist_ok=True)
    log = OUT / "build.log"
    cmd = [str(ROOT / "gradlew.bat" if os.name == "nt" else ROOT / "gradlew"), "--no-daemon", "-q"]
    cmd += ["spotlessApply", "test", "--tests", args.test] if args.test else ["spotlessApply", "build"]
    start = time.time()
    with open(log, "w", encoding="utf-8") as f:
        code = subprocess.run(cmd, cwd=ROOT, stdout=f, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL,
                              env=dict(os.environ, JAVA_HOME=str(java_home()))).returncode
    if code:
        lines = log.read_text(encoding="utf-8", errors="replace").splitlines()
        keep = []
        for i, line in enumerate(lines):
            if re.search(r"\.java:\d+: error|^error:", line):
                keep += lines[i:i + 3]
            elif re.search(r" FAILED$|^\* What went wrong|AssertionFailedError|Violation|Could not ", line):
                keep += lines[i:i + 2]
        print(f"BUILD FAILED in {time.time() - start:.0f}s")
        cap([s.replace(str(ROOT) + os.sep, "") for s in dict.fromkeys(keep or lines[-25:])], 40, log)
    failed, total = [], 0
    for x in (ROOT / "build/test-results/test").glob("TEST-*.xml"):
        if x.stat().st_mtime < start and (args.test or code):
            continue
        suite = ET.parse(x).getroot()
        total += int(suite.get("tests"))
        for case in suite.iter("testcase"):
            f = case.find("failure")
            if f is not None:
                at = re.search(r"\((\w+Test\.java:\d+)\)", f.text or "")
                failed.append(f"  {case.get('classname').split('.')[-1]}.{case.get('name')} "
                              f"{at.group(1) if at else ''}: {(f.get('message') or '').strip()[:200]}")
    cap(failed, 20, log)
    if code:
        sys.exit(1)
    jar = None if args.test else newest_jar()
    print(f"ok {time.time() - start:.0f}s, {total} tests passed" + (f", {jar.name}" if jar else ""))
    if args.deploy:
        if args.test:
            die("--deploy needs a full build, not --test")
        deploy(args.deploy)


def newest_jar():
    jars = [j for j in (ROOT / "build/libs").glob("flashbacknh-*.jar") if not re.search(r"-(dev|sources)\.jar$", j.name)]
    if not jars:
        die("no jar in build/libs")
    return max(jars, key=lambda j: j.stat().st_mtime)


def deploy(instance):
    mods = game_dir(instance) / "mods"
    other = [j.name for j in mods.glob("*.jar") if j.name.lower().startswith("flashbacknh") and j.name != TEST_JAR]
    if other:
        die(f"{instance} already has {other}; remove it first")
    if game_pids(instance):
        die(f"{instance} is running")
    jar = newest_jar()
    shutil.copyfile(jar, mods / TEST_JAR)
    print(f"deployed {jar.name} to {instance}")


# ---------------------------------------------------------------- game runs


def game_pids(instance):
    """Only this instance's game: other Minecraft windows that happen to be open do not count."""
    ps = ("Get-CimInstance Win32_Process -Filter \"Name='javaw.exe' or Name='java.exe'\" | "
          "ForEach-Object { \"$($_.ProcessId) $($_.CommandLine)\" }")
    out = sh("powershell", "-NoProfile", "-Command", ps).stdout.replace("\\", "/")
    return [int(line.split()[0]) for line in out.splitlines() if f"/instances/{instance}/" in line]


def expand(path, seen=()):
    """Reads a scenario and expands the macros: comments, include, boot, fill and end."""
    path = path.resolve()
    if path in seen:
        die(f"{path} includes itself")
    out = []
    for n, raw in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        line = raw.strip()
        a = line.split()
        if not a or line.startswith("#"):
            continue
        try:
            if a[0] == "include":
                out += expand(path.parent / a[1], (*seen, path))
            elif a[0] == "boot":
                out += ["until gui:GuiCustom 600000", "wait 2000"]
                if len(a) > 1:
                    out += [f"world {a[1]} default creative", "until world 240000", "wait 3000", "srv time set 6000",
                            "srv weather clear"]
            elif a[0] == "fill":
                c = [int(v) for v in a[1:7]]
                block = " ".join(a[7:]) or "minecraft:stone"
                out += [f"srv setblock {x} {y} {z} {block}" for x in span(c[0], c[3]) for y in span(c[1], c[4])
                        for z in span(c[2], c[5])]
            elif a[0] == "save":
                out += ["rec finish", "until gui:GuiSaveReplay 15000", "gui press Save Replay", "wait 15000"]
            elif a[0] == "replay":
                out += [f"open {a[1] if len(a) > 1 else 'newest'}", "until replay 240000", "gui close", "wait 3000"]
            elif a[0] == "render":
                out += ["export " + " ".join(a[1:]), "until noexport 600000", "wait 5000"]
            elif a[0] == "end":
                out += ["wait 2000", "quit"]
            else:
                out.append(line)
        except (IndexError, ValueError) as e:
            die(f"{path.name}:{n}: {line}: {e}")
    return out


def span(a, b):
    return range(min(a, b), max(a, b) + 1)


def changed(path):
    """Overwriting the images of a PNG sequence does not change the time of their folder."""
    return max([path.stat().st_mtime, *(f.stat().st_mtime for f in path.glob("*"))] if path.is_dir()
               else [path.stat().st_mtime])


def game(args):
    lines = expand(Path(args.scenario))
    known = set(driver_cases("run"))
    bad = [line for line in lines if line.split()[0] not in known]
    if bad:
        die("unknown commands (see `fb.py cmds`): " + "; ".join(bad[:5]))
    if "quit" not in lines:
        die("the scenario never quits; finish it with `end`")
    if args.dry:
        return print(f"scenario ok, {len(lines)} commands")
    mc = game_dir(args.instance)
    if game_pids(args.instance):
        die(f"{args.instance} is already running")
    if args.deploy:
        deploy(args.instance)
    d, dest = mc / "fbnh-dev", OUT / args.label
    d.mkdir(exist_ok=True)
    if dest.exists():
        shutil.rmtree(dest)
    dest.mkdir(parents=True)
    for f in [d / "results.log", *d.glob("*.png")]:
        f.unlink(missing_ok=True)
    (d / "commands.txt").write_text("")
    start = time.time()
    subprocess.Popen([str(PRISM_EXE), "--launch", args.instance], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                     stdin=subprocess.DEVNULL)
    results = d / "results.log"
    while not (results.exists() and "driver ready" in results.read_text(encoding="utf-8", errors="replace")):
        if time.time() - start > 600:
            die("the driver never started; is -Dflashbacknh.dev=true in the instance's Java arguments?")
        time.sleep(1)
    with open(d / "commands.txt", "a", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines) + "\n")
    timed_out = False
    while pids := game_pids(args.instance):
        if time.time() - start > args.timeout * 60:
            timed_out = True
            for p in pids:
                subprocess.run(["taskkill", "/F", "/PID", str(p)], capture_output=True)
            break
        time.sleep(3)
    for f in [results, *d.glob("*.png"), *d.glob("*.txt"), mc / "logs/fml-client-latest.log"]:
        if f.exists():
            shutil.copy2(f, dest)
    for f in (mc / "crash-reports").glob("*.txt"):
        if f.stat().st_mtime > start:
            shutil.copy2(f, dest)
    print(f"{args.label}: {time.time() - start:.0f}s" + (f", KILLED after {args.timeout} minutes" if timed_out else ""))
    ok = summary(dest)
    exports = mc / "flashbacknh/exports"
    new = [f for f in exports.glob("*") if changed(f) > start] if exports.is_dir() else []
    for f in sorted(new):
        describe(f)
    print(f"full logs: {dest.relative_to(ROOT).as_posix()}")
    sys.exit(0 if ok and not timed_out else 1)


# setblock also "fails" when the block is there already; real failures have another reply
NOISE = re.compile(r"^(srv setblock .* -> 0|srv reply: The block couldn't be placed|> |reached |driver ready|long frame|srv .* -> [1-9]|srv reply: (Block placed|Set the time|"
                   r"Changing to|Teleported|Game rule|Set own game|Set .* game mode))")
BAD = re.compile(r"TIMEOUT|unknown command|no button|Exception|Error|failed|no player|cannot|-> 0$", re.I)


def read_results(dest):
    """Result lines with the time since the driver started, instead of a 13 digit timestamp."""
    out, base = [], None
    for line in (dest / "results.log").read_text(encoding="utf-8", errors="replace").splitlines():
        t, _, text = line.partition(" ")
        if t.isdigit() and len(t) == 13:
            base = base or int(t)
            out.append(((int(t) - base) / 1000, text))
        else:
            out.append((None, line))
    return out


def summary(dest):
    if not (dest / "results.log").exists():
        die(f"no results.log in {dest}")
    res = read_results(dest)
    cmds = [text for _, text in res if text.startswith("> ")]
    finished = bool(cmds) and cmds[-1] == "> quit"
    bad = [text for _, text in res if not NOISE.match(text) and BAD.search(text)]
    frames = [int(m.group(1)) for _, text in res if (m := re.match(r"long frame (\d+)", text))]
    crash = list(dest.glob("crash-*.txt"))
    print(("finished" if finished else f"DID NOT FINISH, last: {cmds[-1] if cmds else 'nothing ran'}")
          + f", {len(cmds)} commands, {len(bad)} problems, {len(frames)} long frames"
          + (f" (max {max(frames)} ms)" if frames else ""))
    for c in crash:
        cap([s for s in c.read_text(encoding="utf-8", errors="replace").splitlines() if s.strip()][3:15], 12, c)
    shown = [f"{'' if t is None else f'{t:7.1f}'} {'!! ' if BAD.search(text) else ''}{text}"
             for t, text in res if not NOISE.match(text)]
    cap(shown, 40, dest / "results.log")
    errs = log_errors(dest / "fml-client-latest.log")
    if errs:
        print("game log, warnings and errors of or through FlashbackNH:")
        cap(errs, 15, dest / "fml-client-latest.log")
    shots = [f.name for f in dest.glob("*.png")]
    if shots:
        print("screenshots: " + " ".join(shots))
    return finished and not bad and not crash


def log_errors(path):
    """Warnings and errors by or about this mod, with their first stack frames, repeats counted."""
    if not path.exists():
        return ["(no game log)"]
    entries = re.split(r"\n(?=\[\d\d:\d\d:\d\d\])", path.read_text(encoding="utf-8", errors="replace"))
    seen = {}
    for e in entries:
        head = e.split("\n", 1)[0]
        level = re.search(r"/(WARN|ERROR|FATAL)\]", head)
        # a trace through DevDriver alone only says that a test command ran the code
        ours = "[FlashbackNH" in head or "flashbacknh" in re.sub(r".*DevDriver.*", "", e).lower()
        if not ours or not (level or "[FlashbackNH" in head and "Exception" in e):
            continue
        rows = e.split("\n")
        frames = [r.strip() for r in rows[1:] if "flashbacknh" in r and "DevDriver" not in r][:2]
        cause = [r.strip() for r in rows[1:] if r and not r[0].isspace()][:1]
        key = re.sub(r"^\[[\d:]+\] ", "", head)[:220]
        # another mod's error that only passed through this one: its first line is enough
        if "[FlashbackNH" not in head:
            key, cause, frames = key[:150], [], []
        for extra in cause + frames:
            key += "\n    " + extra[:200]
        seen[key] = seen.get(key, 0) + 1
    out = []
    for k, n in seen.items():
        rows = k.split("\n")
        out += [(f"{n}x " if n > 1 else "") + rows[0], *rows[1:]]
    return out


def log_cmd(args):
    dest = OUT / args.label
    if not dest.is_dir():
        die("no such run; there are: " + " ".join(p.name for p in sorted(OUT.glob("*")) if p.is_dir()))
    if not args.pattern:
        sys.exit(0 if summary(dest) else 1)
    rx = re.compile(args.pattern, re.I)
    hits = []
    for name in ("results.log", "fml-client-latest.log"):
        f = dest / name
        if not f.exists():
            continue
        text = f.read_text(encoding="utf-8", errors="replace")
        # the driver repeats its results in the game log, and the mod loader's traces are most of it
        hits += [f"{name[:3]}:{i} {s}" for i, s in enumerate(text.splitlines(), 1) if rx.search(s) and "[dev]" not in s
                 and "/TRACE]" not in s]
    cap(hits, args.n)


def driver_cases(method):
    text = DRIVER.read_text(encoding="utf-8")
    body = next(text[m["start"]:m["end"]] for m in members(text) if m["name"] == method and m["kind"] == "method")
    return re.findall(r'^            case "(\w+)"', body, re.M)


def cmds(args):
    text = DRIVER.read_text(encoding="utf-8")
    print("conditions for until: the names after `check`, gui:<class>, tick:<n>, rec:<ticks>, file:<path>")
    print("macros: boot [world] | include <file> | fill <x1 y1 z1 x2 y2 z2> [block] | save | replay [name] | "
          "render <export args> | end | # comment")
    for m in members(text):
        if m["kind"] != "method" or "switch (" not in text[m["start"]:m["end"]]:
            continue
        body = text[m["start"]:m["end"]]
        names = re.findall(r'^            case "(\w+)"', body, re.M)
        if m["name"] != "run" and names:
            print(f"{m['name']}: {' '.join(names)}")
        for block in re.split(r'^            (?=case ")', body, flags=re.M)[1:] if m["name"] == "run" else []:
            name = re.match(r'case "(\w+)"', block).group(1)
            note = re.search(r"//\s*(.+)", block)
            argc = max([int(i) for i in re.findall(r"\ba\[(\d)\]", block)] or [0])
            sub = re.search(r"^\s+(\w+)\((?:h, )?a(?:, line)?\);", block, re.M)
            print("  " + (note.group(1) if note and note.group(1).startswith(name) else name
                          + (f" ({argc} args)" if argc else "") + (f" -> {sub.group(1)}" if sub else "")))


# ---------------------------------------------------------------- exported videos and sound


def describe(path, interval=0.0):
    if path.is_dir():
        frames = sorted(path.glob("*.png"))
        print(f"{path.name}/: {len(frames)} images, {sum(f.stat().st_size for f in frames) >> 10} KB")
        for wav in path.glob("*.wav"):
            describe(wav, interval)
        return
    if path.suffix == ".setting":
        print(f"{path.name}: tracking data, {path.stat().st_size >> 10} KB")
        return
    r = sh("ffprobe", "-v", "error", "-show_format", "-show_streams", "-of", "json", path, check=False)
    if r.returncode:
        print(f"{path.name}: UNREADABLE {r.stderr.strip()[-200:]}")
        return
    info = json.loads(r.stdout)
    parts, audio = [], False
    for s in info["streams"]:
        d = f" {float(s['duration']):.3f}s" if "duration" in s else ""
        if s["codec_type"] == "video":
            n = f" {s['nb_frames']}f" if "nb_frames" in s else ""
            num, _, den = s["r_frame_rate"].partition("/")
            parts.append(f"{s['codec_name']} {s['width']}x{s['height']} {s['pix_fmt']} {int(num) / int(den or 1):g}fps{n}{d}")
        elif s["codec_type"] == "audio":
            audio = True
            parts.append(f"{s['codec_name']} {s['channels']}ch {s['sample_rate']}Hz{d}")
    print(f"{path.name}: {float(info['format'].get('duration', 0)):.3f}s {path.stat().st_size >> 10} KB | "
          + " | ".join(parts) + ("" if audio else " | no sound"))
    if audio:
        levels(path, interval)


def db(peak):
    return f"{20 * math.log10(peak):.1f}" if peak > 1e-5 else "-inf"


def levels(path, interval):
    rate = 48000
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", str(path), "-map", "0:a:0", "-ac", "2", "-ar", str(rate), "-f",
                          "f32le", "-"], capture_output=True, stdin=subprocess.DEVNULL).stdout
    data = array.array("f")
    data.frombytes(raw[:len(raw) // 8 * 8])
    left, right = data[0::2], data[1::2]
    if not left:
        return print("  sound track is empty")

    def peak(c):
        return max(max(c), -min(c)) if c else 0

    # when there is sound, in tenths of a second, to compare with what happened in the recording
    step, spans = rate // 10, []
    for i in range(0, len(left), step):
        if max(peak(left[i:i + step]), peak(right[i:i + step])) > 0.003:
            t = i / rate
            if spans and t - spans[-1][1] < 0.35:
                spans[-1][1] = t + 0.1
            else:
                spans.append([t, t + 0.1])
    print(f"  peak dB L {db(peak(left))} R {db(peak(right))} | sound at "
          + (" ".join(f"{a:.1f}-{b:.1f}" for a, b in spans[:25]) or "never (silent)")
          + (f" ... {len(spans) - 25} more" if len(spans) > 25 else "") + " s")
    if interval:
        step = max(1, int(rate * interval))
        for i in range(0, len(left), step):
            print(f"  {i / rate:6.2f}s L {db(peak(left[i:i + step])):>6} R {db(peak(right[i:i + step])):>6}")


def media(args):
    for f in args.files:
        p = Path(f)
        if not p.exists():
            p = game_dir(args.instance) / "flashbacknh/exports" / f
        if not p.exists():
            die(f"no file {f}, also not in the exports of {args.instance}")
        describe(p, args.interval)
        if args.frames:
            strip(p, args.frames.split(","), args.height)


def strip(path, times, height):
    """One small image with the frames side by side: much cheaper to look at than full size frames."""
    OUT.mkdir(parents=True, exist_ok=True)
    out = OUT / f"strip_{path.stem}.png"
    cmd = ["ffmpeg", "-v", "error", "-y"]
    for t in times:
        if path.is_dir():
            images = sorted(path.glob("*.png"))
            if not 0 <= int(t) < len(images):
                die(f"{path.name} has images 0 to {len(images) - 1}")
            cmd += ["-i", str(images[int(t)])]
        else:
            cmd += ["-ss", t, "-i", str(path)]
    graph = "".join(f"[{i}:v]scale=-2:{height}[v{i}];" for i in range(len(times)))
    graph += "".join(f"[v{i}]" for i in range(len(times)))
    graph += f"hstack={len(times)}[o]" if len(times) > 1 else "copy[o]"
    sh(*cmd, "-filter_complex", graph, "-map", "[o]", "-frames:v", "1", out)
    print(f"  frames {','.join(times)}: {out.relative_to(ROOT).as_posix()}")


# ---------------------------------------------------------------- reading code


def mask(src):
    """The source with comments, strings and characters blanked out, at the same positions."""
    return re.sub(r'//[^\n]*|/\*.*?\*/|"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])+\'',
                  lambda m: re.sub(r"[^\n]", " ", m.group()), src, flags=re.S)


def members(src):
    """Types, methods and fields of a Java file, with their character ranges."""
    m, out, stack = mask(src), [], []
    head, paren = 0, 0
    for i, c in enumerate(m):
        if c == "(":
            paren += 1
        elif c == ")":
            paren -= 1
        elif paren:
            continue
        elif c in "{;":
            in_type = not stack or stack[-1]["kind"] == "type"
            text = strip_annotations(m[head:i]) if in_type else ""
            item = {"kind": "block", "name": "", "start": head + len(m[head:i]) - len(m[head:i].lstrip()),
                    "depth": len(stack), "sig": " ".join(text.split())}
            t = re.search(r"\b(?:class|interface|enum)\s+(\w+)", text)
            if c == "{":
                if t:
                    item.update(kind="type", name=t.group(1))
                elif in_type and (f := re.search(r"(\w+)\s*\(", text.split("=")[0])):
                    item.update(kind="method", name=f.group(1))
                elif in_type and "=" in text:
                    item.update(kind="field", name=(re.findall(r"\w+", text.split("=")[0]) or [""])[-1])
                stack.append(item)
                if item["kind"] != "block":
                    out.append(item)
            elif in_type and stack and text.strip():
                f = re.search(r"(\w+)\s*\(", text.split("=")[0])
                item.update(kind="method" if f else "field",
                            name=f.group(1) if f else (re.findall(r"\w+", text.split("=")[0]) or [""])[-1], end=i + 1)
                out.append(item)
            head = i + 1
        elif c == "}":
            if stack:
                stack.pop()["end"] = i + 1
            head = i + 1
    for item in out:
        item.setdefault("end", len(src))
    return out


def strip_annotations(text):
    out, i = "", 0
    while i < len(text):
        a = re.compile(r"@(?!interface)[\w.]+\s*").match(text, i)
        if not a:
            out += text[i]
            i += 1
            continue
        i = a.end()
        if i < len(text) and text[i] == "(":
            depth = 0
            while i < len(text):
                depth += (text[i] == "(") - (text[i] == ")")
                i += 1
                if not depth:
                    break
        out += " "
    return out


def src_cmd(args):
    """Class[.member]: this mod's sources first, then Minecraft's and Forge's."""
    cls, _, member = args.name.replace("#", ".").partition(".")
    found = [f for base in (ROOT / "src", MC_SRC) if base.is_dir() for f in base.rglob(cls + ".java")]
    if not found:
        die(f"no {cls}.java in src or Minecraft's sources; for a mod's class use `fb.py cls {cls}`")
    if len(found) > 1:
        print("also: " + " ".join(f.relative_to(ROOT).as_posix() for f in found[1:]))
    path = found[0]
    text = path.read_text(encoding="utf-8", errors="replace")
    items = members(text)

    def line(pos):
        return text.count("\n", 0, pos) + 1

    print(f"{path.relative_to(ROOT).as_posix()} ({line(len(text))} lines)")
    if not member:
        return cap([f"{line(m['start'])}-{line(m['end'])} {'  ' * (m['depth'] - 1)}{m['sig'].split(' = ')[0]}"
                    for m in items if m["kind"] != "field" or args.fields], args.n)
    hits = [m for m in items if m["name"] == member]
    if not hits:
        near = sorted({m["name"] for m in items if member.lower() in m["name"].lower()})
        die(f"no {member} in {cls}" + (f"; similar: {' '.join(near)}" if near else ""))
    out, rows = [], text.split("\n")
    for m in hits:
        out += [f"{i}\t{rows[i - 1]}" for i in range(line(m["start"]), line(m["end"]) + 1)]
    cap(out, args.n)


def mcp_names():
    """Minecraft's readable names, which mods' bytecode does not have."""
    conf = Path.home() / ".gradle/caches/minecraft/net/minecraftforge/forge/1.7.10-10.13.4.1614-1.7.10/unpacked/conf"
    names = {}
    for f in (conf / "methods.csv", conf / "fields.csv"):
        if f.exists():
            names.update(re.findall(r"^((?:func|field)_\w+),(\w+),", f.read_text(encoding="utf-8"), re.M))
    return names


def cls_cmd(args):
    """Class[.member] of a mod in the instance: its members, or one member's bytecode, without writing files."""
    name, _, member = args.name.partition("#")
    want = name.replace(".", "/") + ".class"
    hits = []
    for jar in sorted((game_dir(args.instance) / "mods").rglob("*.jar")):
        try:
            with zipfile.ZipFile(jar) as z:
                hits += [(jar, n) for n in z.namelist() if n == want or n.endswith("/" + want)
                         or n.endswith("$" + want)]
        except zipfile.BadZipFile:
            continue
    if not hits:
        die(f"no class {name} in the mods of {args.instance}")
    if len(hits) > 1:
        cap([f"also: {n[:-6].replace('/', '.')} in {j.name}" for j, n in hits[1:]], 10)
    jar, entry = hits[0]
    full = entry[:-6].replace("/", ".")
    print(f"{full} in {jar.name}")
    out = sh(java_home() / "bin/javap", *(["-c"] if member else []), "-p", "-cp", jar, full).stdout
    names = mcp_names()
    out = re.sub(r"\b(?:func|field)_\w+", lambda m: names.get(m.group(), m.group()), out)
    out = re.sub(r"\bjava([./])lang\1", "", out)
    out = re.sub(r"\bnet([./])minecraft\1", r"nm\1", out)
    if not member:
        return cap([s.strip() for s in out.splitlines()[1:] if s.strip() not in ("", "}")], args.n)
    blocks = [b for b in out.split("\n\n") if re.search(rf"[ .]{re.escape(member)}\(", b.strip().split("\n")[0])
              or (b.startswith("Compiled") or "{" in b.split("\n")[0])
              and re.search(rf"[ .]{re.escape(member)}\([^\n]*;\n\s+Code:", b)]
    if not blocks:
        die(f"no method {member} in {full}")
    rows = []
    for b in blocks:
        for s in b.split("\n"):
            # "12: invokevirtual #34 // Method x" -> "12: invokevirtual x"
            s = re.sub(r"#\d+,\s*0\s*// InvokeDynamic ", "", s)
            s = re.sub(r"#\d+(?:,\s*\d+)?\s*// (?:Interface)?(?:Method|Field|class|String|float|double|int|long) ?", "", s)
            if s.strip() and s.strip() != "Code:" and not s.startswith("Compiled"):
                rows.append(re.sub(r"^(\s*\d+: \w+)\s+", r"\1 ", s).strip())
    cap(rows, args.n)


# ---------------------------------------------------------------- GitHub


def wait_ci(sha, name=None, minutes=30, ref=None):
    """Waits for the workflow runs of a commit; prints one line each, and the errors of a failed one."""
    start, runs = time.time(), []
    while time.time() - start < minutes * 60:
        r = sh("gh", "run", "list", "--commit", sha, "--json", "databaseId,name,status,conclusion,headBranch,url",
               check=False)
        runs = json.loads(r.stdout) if r.returncode == 0 and r.stdout.strip() else []
        runs = [x for x in runs if (not name or x["name"] == name) and (not ref or x["headBranch"] == ref)]
        if runs and all(x["status"] == "completed" for x in runs):
            break
        if not runs and time.time() - start > 180:
            die(f"no workflow run for {sha[:7]}" + (f" named {name}" if name else ""))
        time.sleep(10)
    else:
        die(f"still running after {minutes} minutes: " + ", ".join(x["url"] for x in runs))
    ok = True
    for x in runs:
        print(f"{x['conclusion']}: {x['name']} ({x['headBranch']})")
        if x["conclusion"] not in ("success", "skipped"):
            ok = False
            log = sh("gh", "run", "view", x["databaseId"], "--log-failed", check=False).stdout.splitlines()
            log = [s.split("\t")[-1] for s in log]
            keep = [re.sub(r"^\S+Z ", "", s) for s in log if re.search(r"error|FAILED|went wrong|Exception", s, re.I)]
            cap(keep or log[-20:], 20, x["url"])
    return ok


def ci(args):
    sha = sh("git", "rev-parse", args.ref + "^{commit}").stdout.strip()
    sys.exit(0 if wait_ci(sha) else 1)


def release(args):
    v = args.version
    notes = ROOT / ".changelogs" / f"{v}.md"
    sh("git", "fetch", "-q", "--tags", "origin")
    problems = []
    if not re.fullmatch(r"\d+\.\d+\.\d+", v):
        problems.append("the version is not like 1.2.3")
    if not notes.exists():
        problems.append(f"no {notes.relative_to(ROOT).as_posix()}")
    elif f"flashbacknh-{v}.jar" not in notes.read_text(encoding="utf-8"):
        problems.append(f"the notes do not name flashbacknh-{v}.jar (copied from an older version?)")
    if sh("git", "tag", "-l", v).stdout.strip():
        problems.append("the tag exists already")
    if sh("git", "branch", "--show-current").stdout.strip() != "master":
        problems.append("not on master")
    if sh("git", "rev-list", "HEAD..origin/master").stdout.strip():
        problems.append("origin/master has commits that are not here")
    status = sh("git", "status", "--porcelain", "-uall").stdout.splitlines()
    dirty = [s for s in status if s[3:].strip('"') != f".changelogs/{v}.md"]
    if dirty:
        problems.append("uncommitted changes: " + ", ".join(s[3:] for s in dirty[:8]))
    if problems:
        die("not ready to release:\n  " + "\n  ".join(problems))
    last = sh("git", "describe", "--tags", "--abbrev=0", check=False).stdout.strip()
    print(f"ready: {v}, commits since {last}:")
    cap(sh("git", "log", "--format=  %h %s", f"{last}..HEAD").stdout.splitlines(), 30)
    if not args.go:
        return print("nothing was changed; add --go to commit the notes, push, tag and publish")
    if status:
        sh("git", "add", notes)
        sh("git", "commit", "-q", "-m", f"Add release notes for {v}",
           *(["-m", args.trailer] if args.trailer else []))
    sh("git", "push", "-q", "origin", "master")
    sha = sh("git", "rev-parse", "HEAD").stdout.strip()
    if not wait_ci(sha, ref="master"):
        die("master does not build, so nothing was tagged")
    sh("git", "tag", v)
    sh("git", "push", "-q", "origin", f"refs/tags/{v}")
    if not wait_ci(sha, ref=v):
        die("the tag is pushed but its release workflow failed")
    r = json.loads(sh("gh", "release", "view", v, "--json", "url,isDraft,isPrerelease,assets").stdout)
    names = {a["name"] for a in r["assets"]}
    missing = {f"flashbacknh-{v}{s}.jar" for s in ("", "-dev", "-sources")} - names
    print(f"{r['url']} from {sha[:7]}, draft={r['isDraft']} prerelease={r['isPrerelease']}, {len(names)} files")
    if missing or r["isDraft"]:
        die(f"check the release, missing: {sorted(missing)}")


# ---------------------------------------------------------------- command line


def main():
    for s in (sys.stdout, sys.stderr):
        s.reconfigure(encoding="utf-8", errors="replace", line_buffering=True)
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="cmd", required=True)

    def add(name, fn, text):
        c = sub.add_parser(name, help=text, description=text)
        c.set_defaults(fn=fn)
        return c

    def inst(c):
        c.add_argument("-i", "--instance", default=INSTANCE, help="Prism instance, default %(default)s")

    c = add("build", build, "format, build and test; prints one line, or the errors")
    c.add_argument("--test", metavar="PATTERN", help="only run these tests, e.g. *MixerTest*")
    c.add_argument("--deploy", nargs="?", const=INSTANCE, metavar="INSTANCE", help="then copy the jar to its mods")
    c = add("game", game, "run a scenario in the game and summarize the results, logs and exports")
    c.add_argument("scenario")
    c.add_argument("label", help="name of the results folder in run/fb")
    c.add_argument("--deploy", action="store_true", help="copy the newest built jar there first")
    c.add_argument("--dry", action="store_true", help="only check the scenario")
    c.add_argument("--timeout", type=int, default=60, metavar="MINUTES")
    inst(c)
    c = add("log", log_cmd, "summarize a game run again, or search its logs")
    c.add_argument("label")
    c.add_argument("pattern", nargs="?")
    c.add_argument("-n", type=int, default=40, help="most lines to print")
    add("cmds", cmds, "list the scenario commands")
    c = add("media", media, "streams, length, levels and times of sound of exported files")
    c.add_argument("files", nargs="+", help="paths, or names in the instance's exports folder")
    c.add_argument("--frames", metavar="T,T", help="also save these seconds (image numbers for a PNG sequence) side by side")
    c.add_argument("--height", type=int, default=270, help="height of those frames")
    c.add_argument("--interval", type=float, default=0, metavar="S", help="also print the levels every S seconds")
    inst(c)
    c = add("src", src_cmd, "outline of a Java class, or the source of one member (Class or Class.member)")
    c.add_argument("name")
    c.add_argument("--fields", action="store_true", help="fields in the outline too")
    c.add_argument("-n", type=int, default=250, help="most lines to print")
    c = add("cls", cls_cmd, "members of a mod's class, or the bytecode of one method (Class or Class#method)")
    c.add_argument("name")
    c.add_argument("-n", type=int, default=150, help="most lines to print")
    inst(c)
    c = add("ci", ci, "wait for a commit's workflows and print the results")
    c.add_argument("ref", nargs="?", default="HEAD")
    c = add("release", release, "check that a version can be released; with --go, release it")
    c.add_argument("version")
    c.add_argument("--go", action="store_true", help="commit the notes, push master, wait for CI, tag, verify the release")
    c.add_argument("--trailer", help="last paragraph of the commit message")
    args = p.parse_args()
    args.fn(args)


if __name__ == "__main__":
    try:
        main()
    except OSError as e:
        # the reader of a pipe, such as head, closed it
        if not isinstance(e, BrokenPipeError) and e.errno != 22:
            raise
        os._exit(1)
