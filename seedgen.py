"""Generate a Distant Horizons database in a disposable GTNH 2.9.2 server."""

import argparse
from contextlib import closing
from errno import EINVAL, EPIPE
from getpass import getpass
import math
from pathlib import Path
from queue import Empty, Queue
import re
import shutil
import sqlite3
import subprocess
from threading import Event, Thread
from time import monotonic


WORLD = "SeedGenWorld"
ADDON_JAR_PREFIXES = ("GTNH-SeedGen-", "rwg-rough-experiment-")


def seed_value(text):
    text = text.strip()
    if not re.fullmatch(r"-?[0-9]{1,19}", text):
        raise ValueError("Enter the signed 64-bit seed reported by Minecraft.")
    seed = int(text)
    if not -(1 << 63) <= seed < 1 << 63:
        raise ValueError("Seed is outside the signed 64-bit range.")
    if seed == 0:
        raise ValueError("GTNH treats level-seed=0 as a request for a random seed.")
    return seed


def prepare(args, seed):
    pack = args.pack
    world = pack / WORLD
    required = [pack / "java9args.txt", pack / "lwjgl3ify-forgePatches.jar"]
    for path in required:
        if not path.is_file():
            raise ValueError(f"Required server input is missing: {path}")
    if args.world_type == "rwg":
        addons = [
            path for path in (pack / "mods").glob("*.jar")
            if path.is_file() and path.name.startswith(ADDON_JAR_PREFIXES)
            and not path.stem.endswith(("-dev", "-sources", "-javadoc", "-api"))
        ]
        if len(addons) != 1:
            raise ValueError("Install one GTNH SeedGen release jar in the disposable server's mods folder.")
    dh_jars = [path for path in (pack / "mods").glob("DistantHorizons-forge17-*.jar") if path.is_file()]
    if len(dh_jars) != 1:
        raise ValueError("Install one Distant Horizons Forge 1.7.10 jar in the disposable server's mods folder.")
    if world.exists() or any(pack.glob("*/level.dat")) or any(pack.glob("*/level.dat_old")):
        raise ValueError(f"Use a fresh extracted server pack without a world: {pack}")
    eula = pack / "eula.txt"
    if not eula.is_file() or not re.search(r"(?m)^eula=true\s*$", eula.read_text()):
        raise ValueError("The disposable server needs an accepted Minecraft EULA.")
    config = pack / "config" / "DistantHorizons.toml"
    if config.exists():
        raise ValueError(f"Use a fresh extracted server pack. Already exists: {config}")
    if args.rwg_data:
        if args.world_type != "rwg":
            raise ValueError("--rwg-data applies only to the rwg world type.")
        (world / "data").mkdir(parents=True)
        shutil.copyfile(args.rwg_data, world / "data" / "rwg_data.dat")

    properties = pack / "server.properties"
    settings = {
        "server-ip": "127.0.0.1",
        "server-port": 0,
        "level-name": WORLD,
        "level-seed": seed,
        "level-type": args.world_type,
        "generate-structures": str(not args.no_structures).lower(),
        "view-distance": 3,
        "enable-rcon": "false",
        "enable-query": "false",
        "generator-settings": args.generator_settings.replace("\\", "\\\\"),
    }
    original = properties.read_text(encoding="latin-1").splitlines() if properties.exists() else []
    lines = [line for line in original if line.partition("=")[0].strip() not in settings]
    lines.extend(f"{key}={value}" for key, value in settings.items())
    properties.write_text("\n".join(lines) + "\n", encoding="latin-1")
    config.parent.mkdir(exist_ok=True)
    config.write_text(
        '[common.worldGenerator]\nchunkGeneratorMode = "INTERNAL_SERVER"\n'
        'generatorPlan = "CHUNKS_ONLY"\n\n'
        '[common.multiThreading]\nnumberOfThreads = 2\n',
        encoding="ascii",
    )
    return world


def run_server(args, log_path):
    output = Queue()
    generator_registered = Event()
    database = args.pack / WORLD / "data" / "DistantHorizons.sqlite"
    expected = set(requested_sections(args.x, args.z, args.radius))

    def collect(pipe, log):
        for line in pipe:
            log.write(line)
            if "Registered classic RWG noise generator" in line:
                generator_registered.set()
            output.put(line)
        output.put(None)

    def wait_for(marker, seconds):
        deadline = monotonic() + seconds
        while True:
            remaining = deadline - monotonic()
            if remaining <= 0:
                raise RuntimeError(f"Timed out waiting for {marker!r}. See {log_path}.")
            try:
                line = output.get(timeout=remaining)
            except Empty:
                raise RuntimeError(f"Timed out waiting for {marker!r}. See {log_path}.") from None
            if line is None:
                raise RuntimeError(f"Server exited before {marker!r}. See {log_path}.")
            if ("Pregen failed" in line or "Failed to generate section" in line
                    or "has expired!" in line):
                raise RuntimeError(f"DH generation failed. See {log_path}.")
            if marker in line:
                return

    def wait_for_sections():
        # DH finishes scheduling before its last in-flight section has been saved.
        deadline = monotonic() + args.timeout
        while not expected <= persisted_sections(database):
            remaining = deadline - monotonic()
            if remaining <= 0:
                raise RuntimeError(f"Timed out waiting for DH sections to persist. See {log_path}.")
            try:
                line = output.get(timeout=min(1, remaining))
            except Empty:
                continue
            if line is None or "Failed to generate section" in line or "has expired!" in line:
                raise RuntimeError(f"DH stopped before all sections were saved. See {log_path}.")

    command = [args.java, "-Xms2G", f"-Xmx{args.heap_gb}G", "-Dfml.readTimeout=180", "-Duser.language=en"]
    if args.world_type == "rwg":
        command.append(f"-Dseedgen.roughWorld={args.pack / WORLD}")
    command.extend(("@java9args.txt", "-jar", "lwjgl3ify-forgePatches.jar", "nogui"))
    with log_path.open("w", encoding="utf-8", buffering=1) as log:
        with subprocess.Popen(
            command, cwd=args.pack, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT, encoding="utf-8", errors="replace",
            creationflags=subprocess.CREATE_NO_WINDOW if hasattr(subprocess, "CREATE_NO_WINDOW") else 0,
        ) as server:
            reader = Thread(target=collect, args=(server.stdout, log))
            reader.start()
            try:
                wait_for('! For help, type "help"', args.timeout)
                if args.world_type == "rwg" and not generator_registered.is_set():
                    raise RuntimeError(f"The classic RWG override did not register. See {log_path}.")
                print(f"Generating DH sections around ({args.x}, {args.z})", flush=True)
                server.stdin.write(f"dh pregen start 0 {args.x} {args.z} {args.radius}\n")
                server.stdin.flush()
                wait_for("Pregen is complete", args.timeout)
                wait_for_sections()
            finally:
                if server.poll() is None:
                    try:
                        server.stdin.write("stop\n")
                        server.stdin.flush()
                    except OSError as error:
                        if error.errno not in (EPIPE, EINVAL):
                            raise
                try:
                    server.wait(timeout=180)
                except subprocess.TimeoutExpired:
                    server.terminate()
                    server.wait()
                    raise RuntimeError(f"Disposable server did not shut down. See {log_path}.") from None
                reader.join()
            if server.returncode:
                raise RuntimeError(f"Server exited with status {server.returncode}. See {log_path}.")


def requested_sections(x, z, radius):
    center_x, center_z = x // 64, z // 64
    yield center_x, center_z
    for index in range(((radius + 1) // 2) ** 2):
        # DH starts at the northeast edge of each Chebyshev ring.
        ring = int(math.sqrt(index // 4 + 1) + 0.5)
        edge_index = index - ring * 4 * (ring - 1)
        edge_offset = edge_index % (ring * 4)
        dx = -ring + 1 + min(edge_offset, 2 * ring - 1)
        dz = ring - max(0, edge_offset - 2 * ring + 1)
        sign = -1 if edge_index >= ring * 4 else 1
        yield center_x + sign * dx, center_z + sign * dz


def persisted_sections(database):
    with closing(sqlite3.connect(f"{database.as_uri()}?mode=ro", uri=True)) as db:
        rows = db.execute(
            "SELECT PosX, PosZ FROM FullData WHERE DetailLevel = 0 AND length(Data) > 0"
        )
        return set(rows)


def verify_database(database, args):
    expected = set(requested_sections(args.x, args.z, args.radius))
    missing = expected - persisted_sections(database)
    if missing:
        raise RuntimeError(f"{len(missing)} of {len(expected)} requested DH sections are missing.")
    return len(expected)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("pack", type=Path, help="fresh extracted GTNH 2.9.2 server directory")
    parser.add_argument("--java", default="java")
    parser.add_argument("--world-type", choices=("default", "rwg", "rwg2", "rwg2_continents"),
                        default="rwg")
    parser.add_argument("--generator-settings", default="")
    parser.add_argument("--no-structures", action="store_true")
    parser.add_argument("--rwg-data", type=Path, help="existing classic RWG world's rwg_data.dat")
    parser.add_argument("--seed-file", type=Path, help="text file with the numeric Minecraft seed")
    parser.add_argument("--x", type=int, default=0, help="center block X")
    parser.add_argument("--z", type=int, default=0, help="center block Z")
    parser.add_argument("--radius", type=int, required=True, help="DH pregeneration radius in chunks")
    parser.add_argument("--heap-gb", type=int, default=6)
    parser.add_argument("--timeout", type=int, default=900, help="seconds per startup or generation")
    args = parser.parse_args()
    if not (0 < args.radius <= 65_536 and 2 <= args.heap_gb and 0 < args.timeout):
        parser.error("Use a radius in 1..65536, at least 2 GB of heap and a positive timeout.")
    if any(abs(position) + 16 * args.radius >= 30_000_000 for position in (args.x, args.z)):
        parser.error("The generation area must fit inside the Minecraft world border.")
    if not args.generator_settings.isascii() or any(c in args.generator_settings for c in "\r\n"):
        parser.error("Generator settings must be a single ASCII line.")
    args.pack = args.pack.resolve()
    try:
        seed = seed_value(args.seed_file.read_text() if args.seed_file else getpass("World seed: "))
        world = prepare(args, seed)
        log_path = args.pack / "seedgen.log"
        print(f"Starting isolated GTNH server. Log: {log_path}", flush=True)
        run_server(args, log_path)
        database = world / "data" / "DistantHorizons.sqlite"
        count = verify_database(database, args)
        print(f"Verified {count} requested DH sections in {database}")
    except (OSError, ValueError, RuntimeError, sqlite3.Error) as error:
        parser.exit(1, f"{error}\n")


if __name__ == "__main__":
    main()
