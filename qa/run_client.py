"""Launch an isolated Fabric 26.4 test client on a private Xvfb display and run one Joinery QA scenario.

Usage: python3 -I qa/run_client.py <label> <scenario> [--with-mod] [--mod-jar PATH] [--helper]
                                   [--address HOST:PORT] [--server LABEL] [--username NAME]
                                   [--extra-jar PATH ...] [--resource-pack ZIP] [--select-pack NAME] [--prop KEY=VALUE ...]

Scenarios are listed in src/clientqa/.../JoineryQa.java. Without --with-mod the client has only Fabric API and the QA
driver, which uses no Joinery code: it stands in for a player without the mod. --helper adds the
read-only QA helper, for singleplayer worlds. --server names the qa/servers folder of the dedicated server, where
the helper writes its counts and where console commands go.

The client starts its own Xvfb on a free display (:120 and up) with an environment that has no Wayland variables,
X11 forced for SDL and GLFW, and a private empty XDG_RUNTIME_DIR, so no window can open on the desktop session.
The first check after launch reads /proc/<pid>/environ to confirm it. Results go to qa/runs/<label>: console.log,
joinery-qa-result.json, run-summary.json and screenshots/.
"""
import argparse
import hashlib
import json
import os
import shutil
import subprocess
import time
import zipfile
from pathlib import Path

QA = Path(__file__).resolve().parent
PROJECT = QA.parent
META = Path.home() / ".local/share/ModrinthApp/meta"
MODULES = Path.home() / ".gradle/caches/modules-2/files-2.1"
JAVA = Path.home() / ".gradle/jdks/microsoft-25-amd64-linux.2/bin/java"
VERSION = (PROJECT / "gradle.properties").read_text().split("mod_version=")[1].split()[0]
FORBIDDEN = ("WAYLAND_DISPLAY", "WAYLAND_SOCKET", "EGL_PLATFORM")

parser = argparse.ArgumentParser()
parser.add_argument("label")
parser.add_argument("scenario")
parser.add_argument("--with-mod", action="store_true")
parser.add_argument("--mod-jar", default=str(PROJECT / f"build/libs/joinery-{VERSION}.jar"))
parser.add_argument("--helper", action="store_true")
parser.add_argument("--address", default="127.0.0.1:25583")
parser.add_argument("--server", default="main")
parser.add_argument("--username", default="JoineryTester")
parser.add_argument("--extra-jar", action="append", default=[])
parser.add_argument("--resource-pack", action="append", default=[], help="a pack ZIP to install and enable")
parser.add_argument("--select-pack", action="append", default=[], help="a pack a mod brings along, by its name in the pack list")
parser.add_argument("--prop", action="append", default=[])
parser.add_argument("--game", default="26.4", help="the game version to run, from the launcher's files")
parser.add_argument("--fabric-api", help="a Fabric API jar for that game version, in place of the one built against")
args = parser.parse_args()


def artifact(group, name, version):
    return next((MODULES / group / name / version).glob(f"*/{name}-{version}.jar"))


profile = f"{args.game}-0.20.1"
info = json.loads((META / "versions" / profile / f"{profile}.json").read_text())
# The launcher keeps the game jar under the bare version, or only beside the Fabric profile.
game_jar = META / "versions" / args.game / f"{args.game}.jar"
classpath = [game_jar if game_jar.is_file() else META / "versions" / profile / f"{profile}.jar"]
for library in info["libraries"]:
    download = library.get("downloads", {}).get("artifact", {})
    if download.get("path"):
        path = META / "libraries" / download["path"]
    else:
        group, name, version = library["name"].split(":")[:3]
        path = META / "libraries" / group.replace(".", "/") / name / version / f"{name}-{version}.jar"
    if path.is_file() and "-natives-" not in path.name:
        classpath.append(path)

game = QA / "runs" / args.label
# "data" holds Fabric's record of default packs it already switched on; a fresh profile needs it gone too.
for folder in ("config", "saves", "screenshots", "mods", "resourcepacks", "qa-out", "data"):
    if (game / folder).exists():
        shutil.rmtree(game / folder)
(game / "mods").mkdir(parents=True)
mods = [PROJECT / "build/qa/joinery-clientqa-1.jar",
        Path(args.fabric_api) if args.fabric_api else artifact("net.fabricmc.fabric-api", "fabric-api", "0.169.2+26.4"),
        artifact("net.fabricmc.fabric-api", "fabric-client-gametest-api-v1", "6.0.25+fae1020b72")]
if args.with_mod:
    mods.append(Path(args.mod_jar))
if args.helper:
    mods.append(PROJECT / "build/qa/joinery-qahelper-1.jar")
mods += [Path(extra) for extra in args.extra_jar]
for mod in mods:
    shutil.copy2(mod, game / "mods" / mod.name)
options = ("guiScale:2\npreferredGraphicsBackend:\"vulkan\"\npauseOnLostFocus:false\nrenderDistance:4\nsimulationDistance:5\nmaxFps:60\n"
           "onboardAccessibility:false\nrenderClouds:\"false\"\nfov:0.0\nskipMultiplayerWarning:true\n"
           "joinedFirstServer:true\ntutorialStep:none\n")
if args.resource_pack or args.select_pack:
    (game / "resourcepacks").mkdir()
    for pack in args.resource_pack:
        shutil.copy2(pack, game / "resourcepacks" / Path(pack).name)
    selected = ["vanilla", "fabric"] + args.select_pack + [f"file/{Path(pack).name}" for pack in args.resource_pack]
    options += "resourcePacks:" + json.dumps(selected) + "\n"
(game / "options.txt").write_text(options)
for stale in ("joinery-qa-result.json", "run-summary.json"):
    (game / stale).unlink(missing_ok=True)


def extract_natives():
    """Unpacks the Linux natives listed for the game version into qa/runs/natives-<version>, from the launcher's library files."""
    target = QA / "runs" / f"natives-{args.game}"
    target.mkdir(parents=True, exist_ok=True)
    for library in info["libraries"]:
        path = library.get("downloads", {}).get("artifact", {}).get("path", "")
        if not path.endswith("-natives-linux.jar"):
            continue
        with zipfile.ZipFile(META / "libraries" / path) as archive:
            for name in archive.namelist():
                # The x64 libraries, which LWJGL keeps under linux/x64/ (other jars put theirs at the top).
                if name.endswith(".so") and not name.startswith("META-INF/") and "arm" not in name:
                    data = archive.read(name)
                    place = target / Path(name).name
                    if not place.exists() or place.read_bytes() != data:
                        fresh = place.with_suffix(f".{os.getpid()}")
                        fresh.write_bytes(data)
                        fresh.replace(place)
    return target


server_dir = QA / "servers" / args.server
natives = extract_natives()
command = ["choom", "-n", "500", "--", str(JAVA), "-Xmx2G", "-XX:ActiveProcessorCount=4", "-Dfabric.client.gametest",
           "-Dfabric.client.gametest.timeout=12000",
           f"-Djoinery.qa.scenario={args.scenario}", f"-Djoinery.qa.address={args.address}", f"-Djoinery.qa.serverDir={server_dir}",
           f"-Djoinery.qa.syncDir={QA / 'runs' / 'sync'}",
           *[f"-Djoinery.qa.{prop}" for prop in args.prop],
           f"-Dorg.lwjgl.librarypath={natives}", f"-Djava.library.path={natives}", "-Dfabric.log.disableAnsi=true",
           "-cp", os.pathsep.join(map(str, dict.fromkeys(classpath))), "net.fabricmc.loader.impl.launch.knot.KnotClient",
           "--gameDir", str(game), "--version", args.game, "--accessToken", "0", "--username", args.username,
           "--assetsDir", str(META / "assets"), "--assetIndex", info["assetIndex"]["id"]]


def start_display():
    """An Xvfb of our own. Clients started together find the same number free; the one whose server can't have it tries the next."""
    for number in range(120, 200):
        socket = Path(f"/tmp/.X11-unix/X{number}")
        if Path(f"/tmp/.X{number}-lock").exists() or socket.exists():
            continue
        server = subprocess.Popen(["Xvfb", f":{number}", "-screen", "0", "1920x1080x24", "-nolisten", "tcp"],
                                  stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        for _ in range(100):
            time.sleep(0.1)
            if server.poll() is not None or socket.exists():
                break
        # A server that lost the number to another ends a moment later.
        time.sleep(1)
        if server.poll() is None and socket.exists():
            return number, server
        server.terminate()
        server.wait(timeout=30)
    raise SystemExit("no free X display between :120 and :199")


def client_environment(display):
    """Only what the client needs: X11 on our Xvfb and nothing that reaches the desktop session."""
    env = {key: value for key, value in os.environ.items()
           if key not in FORBIDDEN + ("QT_QPA_PLATFORM", "GDK_BACKEND", "SDL_VIDEODRIVER", "SDL_VIDEO_DRIVER",
                                      "XAUTHORITY", "DISPLAY")
           and not key.startswith("QT_WAYLAND")}
    env["DISPLAY"] = f":{display}"
    env["XDG_SESSION_TYPE"] = "x11"
    runtime = game / "runtime"
    if runtime.exists():
        shutil.rmtree(runtime)
    runtime.mkdir(mode=0o700)
    env["XDG_RUNTIME_DIR"] = str(runtime)
    env["SDL_VIDEO_DRIVER"] = "x11"
    # Xvfb has no DRI3, so Vulkan on the real GPU presents its frames through Mesa's software path instead.
    env["MESA_VK_WSI_DEBUG"] = "sw"
    env["SDL_VIDEO_X11_FORCE_EGL"] = "1"
    env["SDL_VIDEODRIVER"] = "x11"
    return env


display, xvfb = start_display()
env = client_environment(display)
if any(key in env for key in FORBIDDEN) or env["DISPLAY"] != f":{display}" or any(Path(env["XDG_RUNTIME_DIR"]).iterdir()):
    xvfb.terminate()
    raise SystemExit("refusing to launch: the client environment could reach the desktop session")

environ_check = {}
outcome = None
try:
    with (game / "console.log").open("w") as log:
        client = subprocess.Popen(command, cwd=game, env=env, stdout=log, stderr=subprocess.STDOUT)
        # Confirm from the running Java process itself (choom execs into it) that it has no Wayland variables.
        time.sleep(3)
        environ = Path(f"/proc/{client.pid}/environ")
        if environ.exists():
            entries = environ.read_bytes().split(b"\0")
            names = {entry.split(b"=", 1)[0].decode(errors="replace") for entry in entries if entry}
            found = sorted(name for name in names if name in FORBIDDEN or name.startswith("WAYLAND"))
            display_entry = next((entry.decode() for entry in entries if entry.startswith(b"DISPLAY=")), None)
            exe = os.readlink(f"/proc/{client.pid}/exe")
            environ_check = {"pid": client.pid, "exe": exe, "waylandEntries": found, "display": display_entry}
            if found:
                client.kill()
                raise SystemExit(f"client environment has Wayland entries {found}; killed it")
        try:
            outcome = client.wait(timeout=5400)
        except subprocess.TimeoutExpired:
            client.kill()
            outcome = client.wait()
finally:
    xvfb.terminate()
    xvfb.wait(timeout=30)

summary = {"label": args.label, "scenario": args.scenario, "withMod": args.with_mod, "display": f":{display}",
           "username": args.username, "exit": outcome, "environCheck": environ_check,
           "mods": [{"file": mod.name, "sha256": hashlib.sha256(mod.read_bytes()).hexdigest()} for mod in mods]}
result = game / "joinery-qa-result.json"
if result.exists():
    data = json.loads(result.read_text())
    summary["passed"] = data.get("passed")
    summary["failures"] = data.get("failures")
    summary["checks"] = len(data.get("checks", []))
(game / "run-summary.json").write_text(json.dumps(summary, indent=2))
print(json.dumps(summary, indent=1))
