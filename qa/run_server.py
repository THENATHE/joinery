"""Run a local Fabric 26.4 server with Joinery for QA, in the foreground, as its own supervisor.

Usage: python3 -I qa/run_server.py <label> [--port N] [--fresh] [--mod-jar PATH] [--extra-jar PATH ...]

The server lives in qa/servers/<label> (git-ignored): offline mode on 127.0.0.1, a flat world, JoineryOwner as an
operator. Console commands: append lines to console-command.txt in that folder;
"stop" stops the server. Since 26.4 the console refuses commands until start-up has finished, so lines are held
until "Done (". The JVM runs under choom -n 500 so the kernel picks it first if memory runs out.
"""
import argparse
import hashlib
import json
import os
import shutil
import subprocess
import time
import uuid
import zipfile
from pathlib import Path

QA = Path(__file__).resolve().parent
PROJECT = QA.parent
CACHE = Path.home() / ".gradle/caches"
MODULES = CACHE / "modules-2/files-2.1"
JAVA = Path.home() / ".gradle/jdks/microsoft-25-amd64-linux.2/bin/java"
VERSION = (PROJECT / "gradle.properties").read_text().split("mod_version=")[1].split()[0]
OPERATOR = "JoineryOwner"

parser = argparse.ArgumentParser()
parser.add_argument("label")
parser.add_argument("--port", type=int, default=25597)
parser.add_argument("--fresh", action="store_true", help="delete the world and the mod's settings first")
parser.add_argument("--mod-jar", default=str(PROJECT / f"build/libs/joinery-{VERSION}.jar"))
parser.add_argument("--extra-jar", action="append", default=[])
args = parser.parse_args()

run = QA / "servers" / args.label
run.mkdir(parents=True, exist_ok=True)
pid_file = run / "server.pid"
if pid_file.exists():
    pid = int(pid_file.read_text())
    cmdline = Path(f"/proc/{pid}/cmdline")
    if cmdline.exists() and b"KnotServer" in cmdline.read_bytes():
        raise SystemExit(f"test server already running: {pid}")


def artifact(group, name, version):
    return next((MODULES / group / name / version).glob(f"*/{name}-{version}.jar"))


loader = artifact("net.fabricmc", "fabric-loader", "0.20.1")
classpath = [loader]
with zipfile.ZipFile(loader) as archive:
    installer = json.loads(archive.read("fabric-installer.json"))
for library in installer["libraries"]["common"] + installer["libraries"]["server"]:
    classpath.append(artifact(*library["name"].split(":")))
libraries = run / "libraries"
libraries.mkdir(exist_ok=True)
with zipfile.ZipFile(CACHE / "fabric-loom/26.4/minecraft-server.jar") as bundle:
    for kind in ("libraries", "versions"):
        for line in bundle.read(f"META-INF/{kind}.list").decode().splitlines():
            digest, _, path = line.split("\t")
            data = bundle.read(f"META-INF/{kind}/{path}")
            assert hashlib.sha256(data).hexdigest() == digest
            target = libraries / Path(path).name
            target.write_bytes(data)
            classpath.append(target)

mods = run / "mods"
if mods.exists():
    shutil.rmtree(mods)
mods.mkdir()
for source in (artifact("net.fabricmc.fabric-api", "fabric-api", "0.169.2+26.4"), Path(args.mod_jar), *map(Path, args.extra_jar)):
    shutil.copy2(source, mods / source.name)
mod_audit = [{"file": jar.name, "sha256": hashlib.sha256(jar.read_bytes()).hexdigest()} for jar in sorted(mods.glob("*.jar"))]

if args.fresh:
    for stale in ("world", "config"):
        if (run / stale).exists():
            shutil.rmtree(run / stale)

(run / "eula.txt").write_text("eula=true\n")
properties = {
    "server-ip": "127.0.0.1", "server-port": str(args.port), "online-mode": "false",
    "enforce-secure-profile": "false", "view-distance": "4", "simulation-distance": "5",
    "spawn-protection": "0", "level-name": "world", "level-type": "minecraft\\:flat",
    "generate-structures": "false", "spawn-monsters": "false", "difficulty": "peaceful",
    "motd": "Joinery QA", "pause-when-empty-seconds": "0", "sync-chunk-writes": "true",
    "max-players": "4", "white-list": "false", "enforce-whitelist": "false",
}
(run / "server.properties").write_text("".join(f"{key}={value}\n" for key, value in properties.items()))


def offline_uuid(name):
    digest = bytearray(hashlib.md5(b"OfflinePlayer:" + name.encode()).digest())
    digest[6] = (digest[6] & 0x0F) | 0x30
    digest[8] = (digest[8] & 0x3F) | 0x80
    return str(uuid.UUID(bytes=bytes(digest)))


(run / "ops.json").write_text(json.dumps([{"uuid": offline_uuid(OPERATOR), "name": OPERATOR, "level": 4,
                                            "bypassesPlayerLimit": True}], indent=2) + "\n")

command = ["choom", "-n", "500", "--", str(JAVA), "-Xms512M", "-Xmx2G", "-XX:ActiveProcessorCount=4",
           "-cp", os.pathsep.join(map(str, classpath)), "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui"]
(run / "launch-audit.json").write_text(json.dumps({"port": args.port, "mods": mod_audit, 
                                                   "properties": properties, "java": str(JAVA)}, indent=2))
commands = run / "console-command.txt"
commands.write_text("")
(run / "exit-code.txt").unlink(missing_ok=True)
with (run / "console.log").open("a") as log:
    log.write(f"\n===== start {time.strftime('%Y-%m-%d %H:%M:%S')} =====\n")
    log.flush()
    start_offset = log.tell()
    process = subprocess.Popen(command, cwd=run, stdin=subprocess.PIPE, stdout=log, stderr=subprocess.STDOUT, text=True)
    pid_file.write_text(str(process.pid))
    ready = False
    try:
        while process.poll() is None:
            if not ready:
                with (run / "console.log").open("rb") as output:
                    output.seek(start_offset)
                    ready = b"Done (" in output.read()
                    if ready:
                        (run / "ready.txt").write_text("ready\n")
            pending = commands.read_text() if ready else ""
            if pending:
                commands.write_text("")
                for line in pending.splitlines():
                    if line.strip():
                        process.stdin.write(line.strip() + "\n")
                        process.stdin.flush()
            time.sleep(0.3)
    finally:
        pid_file.unlink(missing_ok=True)
        (run / "ready.txt").unlink(missing_ok=True)
(run / "exit-code.txt").write_text(f"{process.returncode}\n")
print("server exited", process.returncode)
