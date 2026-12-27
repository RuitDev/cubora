#!/usr/bin/env python3
"""Starts a Paper server with Cubora and the real Minecraft on a virtual screen, plays a list of steps and takes pictures.

    python3 tools/game-view/view.py <minecraft version> <steps file> <cubora.jar> <folder for the pictures>

Needs Linux with Xvfb, openbox, xdotool, ImageMagick and the Java the version asks for. See README.md for the steps.
"""
import concurrent.futures, hashlib, json, os, pathlib, re, shutil, subprocess, sys, threading, time, urllib.request, zipfile

VERSION, STEPS, JAR, OUT = sys.argv[1], pathlib.Path(sys.argv[2]), pathlib.Path(sys.argv[3]).resolve(), pathlib.Path(sys.argv[4]).resolve()
WORK = pathlib.Path(os.environ.get("GAME_VIEW_WORK", "/tmp/game-view")).resolve() / VERSION
WIDTH, HEIGHT = 1280, 720
AGENT = {"User-Agent": "game-view/1.0"}
PLAYER = os.environ.get("GAME_VIEW_PLAYER", "Viewer")


def fetch(url, sha1=None):
    for attempt in range(4):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=AGENT), timeout=60) as r:
                data = r.read()
            if sha1 and hashlib.sha1(data).hexdigest() != sha1:
                raise IOError("wrong checksum for " + url)
            return data
        except Exception:
            if attempt == 3:
                raise
            time.sleep(2 * (attempt + 1))


def save(url, path, sha1=None):
    if not path.exists():
        path.parent.mkdir(parents=True, exist_ok=True)
        part = path.with_name(path.name + ".part")
        part.write_bytes(fetch(url, sha1))
        part.replace(path)
    return path


def allowed(rules):
    ok = not rules
    for rule in rules or []:
        if "features" in rule:
            continue
        if "os" not in rule or rule["os"].get("name") == "linux" and rule["os"].get("arch") in (None, "x86_64"):
            ok = rule["action"] == "allow"
    return ok


def client():
    """Downloads Minecraft from Mojang; returns the command that starts it."""
    home = WORK / "client"
    versions = json.loads(fetch("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"))["versions"]
    info = json.loads(fetch(next(v["url"] for v in versions if v["id"] == VERSION)))
    jar = save(info["downloads"]["client"]["url"], home / "client.jar", info["downloads"]["client"]["sha1"])
    path, todo = [str(jar)], []
    for lib in info["libraries"]:
        file = lib.get("downloads", {}).get("artifact")
        if file and allowed(lib.get("rules")):
            to = home / "libraries" / file["path"]
            path.append(str(to))
            todo.append((file["url"], to, file["sha1"]))
    index = info["assetIndex"]
    listing = save(index["url"], home / "assets" / "indexes" / (index["id"] + ".json"), index["sha1"])
    for name, one in json.loads(listing.read_text())["objects"].items():
        if name.endswith(".ogg"):
            continue  # nobody listens
        h = one["hash"]
        todo.append((f"https://resources.download.minecraft.net/{h[:2]}/{h}", home / "assets" / "objects" / h[:2] / h, h))
    with concurrent.futures.ThreadPoolExecutor(24) as pool:
        list(pool.map(lambda t: save(*t), todo))
    with zipfile.ZipFile(jar) as z:
        world = json.loads(z.read("version.json")).get("world_version", 0)
    game = home / "game"
    game.mkdir(parents=True, exist_ok=True)
    (game / "options.txt").write_text("\n".join([
        f"version:{world}", "guiScale:2", "skipMultiplayerWarning:true", "onboardAccessibility:false", "tutorialStep:none", "pauseOnLostFocus:false",
        "joinedFirstServer:true", "renderDistance:6", "simulationDistance:5", "maxFps:20", "narrator:0", "rawMouseInput:false", "soundCategory_master:0.0",
        "hideBundleTutorial:true", "notificationDisplayTime:1.0", "enableVsync:false", "graphicsMode:0", "graphicsPreset:\"fast\"", "mipmapLevels:0", "realmsNotifications:false"]) + "\n")
    java = pathlib.Path(os.environ.get("JAVA_HOME", "/usr")) / "bin" / "java"
    return [str(java), "-Xmx2G", "-cp", ":".join(path), info["mainClass"], "--username", PLAYER, "--version", VERSION, "--gameDir", str(game),
            "--assetsDir", str(home / "assets"), "--assetIndex", index["id"], "--uuid", "0" * 32, "--accessToken", "0", "--userType", "legacy",
            "--versionType", "release", "--width", str(WIDTH), "--height", str(HEIGHT), "--quickPlayMultiplayer", "127.0.0.1:25599"], game


class Server:
    def __init__(self):
        home = WORK / "server"
        shutil.rmtree(home, ignore_errors=True)
        (home / "plugins").mkdir(parents=True)
        builds = json.loads(fetch(f"https://fill.papermc.io/v3/projects/paper/versions/{VERSION}/builds"))
        paper = save(builds[0]["downloads"]["server:default"]["url"], WORK / "paper.jar")
        shutil.copy(JAR, home / "plugins" / "cubora.jar")
        (home / "eula.txt").write_text("eula=true\n")
        (home / "server.properties").write_text("online-mode=false\nserver-port=25599\nserver-ip=127.0.0.1\nview-distance=6\nsimulation-distance=5\n"
                                                "level-seed=cubora\nspawn-protection=0\nenforce-secure-profile=false\nallow-nether=true\nwhite-list=false\ndifficulty=peaceful\nmax-tick-time=-1\n")
        java = pathlib.Path(os.environ.get("JAVA_HOME", "/usr")) / "bin" / "java"
        self.log, self.lines = open(OUT / "server.log", "w"), []
        self.process = subprocess.Popen([str(java), "-Xmx3G", "-Dstdout.encoding=UTF-8", "-Dfile.encoding=UTF-8", "-jar", str(paper), "--nogui"], cwd=home,
                                        stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace")
        threading.Thread(target=self.read, daemon=True).start()

    def read(self):
        for line in self.process.stdout:
            self.lines.append(line)
            self.log.write(line)
            self.log.flush()

    def say(self, command):
        self.process.stdin.write(command + "\n")
        self.process.stdin.flush()

    def until(self, pattern, seconds, start=0):
        end = time.time() + seconds
        while time.time() < end:
            if any(re.search(pattern, line) for line in self.lines[start:]):
                return True
            if self.process.poll() is not None:
                raise SystemExit("The server stopped by itself.")
            time.sleep(0.2)
        print(f"  ! waited {seconds} s for: {pattern}", flush=True)
        return False


def x(*args):
    subprocess.run(["xdotool", *map(str, args)], check=False, stdout=subprocess.DEVNULL)


def picture(name):
    subprocess.run(["import", "-window", "root", "-quality", "88", str(OUT / (name + ".jpg"))], check=False)


def play(server):
    """One step per line; what they do is in README.md."""
    mark = 0
    for raw in STEPS.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        word, _, rest = line.partition(" ")
        print(line, flush=True)
        if word == "console":
            mark = len(server.lines)
            server.say(rest)
            time.sleep(0.3)
        elif word == "until":
            seconds, _, pattern = rest.partition(" ")
            if not server.until(pattern, float(seconds), mark):
                raise SystemExit("That did not happen, so the rest makes no sense.")
        elif word == "wait":
            time.sleep(float(rest))
        elif word == "chat":
            x("key", "t")
            time.sleep(0.5)
            x("type", "--delay", 25, rest)
            time.sleep(0.2)
            x("key", "Return")
            time.sleep(1.2)
        elif word == "key":
            x("key", *rest.split())
            time.sleep(0.6)
        elif word == "type":
            x("type", "--delay", 40, rest)
            time.sleep(0.3)
        elif word in ("click", "right", "move"):
            at = rest.split()
            if at:
                x("mousemove", *at[:2])
                time.sleep(0.3)
            if word != "move":
                x("click", 1 if word == "click" else 3)
            time.sleep(0.7)
        elif word == "shot":
            picture(rest)
        elif word == "join":
            join(server)
        else:
            print("  ! unknown step", flush=True)


def join(server):
    mark = len(server.lines)
    command, game = START
    log = open(OUT / "client.log", "a")
    subprocess.Popen(command, cwd=game, stdout=log, stderr=subprocess.STDOUT)
    if not server.until(re.escape(PLAYER) + r" joined the game|" + re.escape(PLAYER) + r"\[.*logged in", 240, mark):
        picture("no-join")
        raise SystemExit("Minecraft did not get in.")
    time.sleep(12)


OUT.mkdir(parents=True, exist_ok=True)
server = None
try:
    START = client()
    print("Minecraft is ready.", flush=True)
    server = Server()
    if not server.until(r"Done \(", 300):
        raise SystemExit("The server did not start.")
    play(server)
finally:
    if server:
        try:
            server.say("stop")
            server.process.wait(60)
        except Exception:
            server.process.kill()
