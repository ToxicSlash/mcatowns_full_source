"""Run remapped Towns and its probe with unmodified installed dependency jars."""
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import urllib.request
import zipfile
import socket
import time

sys.path.insert(0, str(Path(__file__).resolve().parent))
from prepare_town_fixture import ROOT, metadata, sha

OUT = ROOT / "build" / "town-runtime-evidence"

def gradle():
    # Reuse the verified CMobs production tooling version and checksum.
    temp = Path(os.environ["RUNNER_TEMP"])
    root = temp / "town-production-gradle"
    binary = root / "gradle-8.12.1/bin/gradle.bat"
    if not binary.is_file():
        archive = temp / "town-gradle-8.12.1.zip"
        with urllib.request.urlopen("https://services.gradle.org/distributions/gradle-8.12.1-bin.zip", timeout=120) as r, archive.open("wb") as f:
            shutil.copyfileobj(r, f)
        if sha(archive) != "8d97a97984f6cbd2b85fe4c60a743440a347544bf18818048e611f5288d46c94":
            raise RuntimeError("Gradle checksum mismatch")
        with zipfile.ZipFile(archive) as z:
            z.extractall(root)
    return binary

def execute(command, cwd, log, timeout):
    with log.open("w", encoding="utf-8") as output:
        proc = subprocess.Popen(command, cwd=cwd, stdout=output, stderr=subprocess.STDOUT)
        try:
            deadline = time.monotonic() + timeout
            while proc.poll() is None:
                remaining = deadline - time.monotonic()
                if remaining <= 0:
                    raise subprocess.TimeoutExpired(command, timeout)
                try:
                    proc.wait(timeout=min(15, remaining))
                except subprocess.TimeoutExpired:
                    print("TOWN_FIXTURE_HEARTBEAT", log.name, "seconds remaining", int(remaining), flush=True)
            if proc.returncode:
                raise RuntimeError("Fixture process failed")
        finally:
            if proc.poll() is None:
                subprocess.run(["taskkill", "/PID", str(proc.pid), "/T", "/F"],
                               stdout=output, stderr=subprocess.STDOUT, timeout=30)
                proc.wait(timeout=30)

def connected_probe(root, mods, binary, project):
    # A disposable server and client on the same interactive runner; no external access.
    shared = root / "connected"
    shared.mkdir()
    server_dir = root / "server"
    server_dir.mkdir()
    shutil.copytree(mods, server_dir / "mods")
    launcher = server_dir / "server.jar"
    with urllib.request.urlopen("https://meta.fabricmc.net/v2/versions/loader/1.20.1/0.19.5/1.0.3/server/jar", timeout=90) as r, launcher.open("wb") as f:
        shutil.copyfileobj(r, f)
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        port = listener.getsockname()[1]
    (server_dir / "eula.txt").write_text("eula=true\n")
    (server_dir / "server.properties").write_text(
        f"server-ip=127.0.0.1\nserver-port={port}\nonline-mode=false\nlevel-type=minecraft:flat\ngenerate-structures=false\nview-distance=3\nsimulation-distance=3\nspawn-protection=0\n")
    live = root / "live"
    live.mkdir()
    paired = bool(os.environ.get("TOWN_COZY_BUILD"))
    if paired:
        for directory in (server_dir, live):
            (directory / "config").mkdir(exist_ok=True)
            (directory / "config" / "adadv-cozy-addons.json").write_text(
                json.dumps({"farmingIntegrationEnabled": True, "fishingIntegrationEnabled": False,
                            "duplicateSpawnControlEnabled": False, "wildlifeAuditEnabled": False}), encoding="utf-8")
    (live / "options.txt").write_text("version:3465\nonboardAccessibility:false\npauseOnLostFocus:false\n", encoding="utf-8")
    server_log = OUT / "connected-server.log"
    client_log = OUT / "connected-client.log"
    with server_log.open("w", encoding="utf-8") as output:
        server = subprocess.Popen(["java", "-Xmx3G", "-Dtown.test.profile=true",
                                   "-Dtown.test.pairedCozy=" + str(paired).lower(), "-Dtown.test.connected=" + str(shared),
                                   "-jar", str(launcher), "nogui"], cwd=server_dir,
                                  stdin=subprocess.PIPE, stdout=output, stderr=subprocess.STDOUT)
        try:
            for _ in range(180):
                if "Done (" in server_log.read_text(encoding="utf-8", errors="replace"):
                    break
                if server.poll() is not None:
                    raise RuntimeError("Connected fixture server exited")
                time.sleep(1)
            else:
                raise RuntimeError("Connected fixture startup timeout")
            command = [str(binary), "-p", str(project), "--no-daemon", "--console=plain",
                       "-PtownRuntimeMods=" + str(mods), "-PtownRunDir=" + str(live),
                       "-PtownConnectedDir=" + str(shared), "-PtownServerAddress=127.0.0.1:" + str(port),
                       "runTownClient"]
            # Retry only an explicitly observed pre-join login timeout; never
            # replay a failed gameplay phase or a partially mutated world.
            for attempt in (1, 2):
                try:
                    execute(command, root, client_log, 360)
                    break
                except (subprocess.TimeoutExpired, RuntimeError):
                    server_text = server_log.read_text(encoding="utf-8", errors="replace")
                    client_text = client_log.read_text(encoding="utf-8", errors="replace")
                    if (attempt == 2 or server.poll() is not None
                            or "TownVisualCI joined the game" in server_text
                            or (shared / "phase").exists()
                            or "ReadTimeoutException" not in client_text):
                        raise
                    shutil.copy2(client_log, OUT / "connected-client-first-attempt.log")
                    print("TOWN_CONNECTED_RETRY pre-join read timeout", flush=True)
            server_text = server_log.read_text(encoding="utf-8", errors="replace")
            if "TOWN_CONNECTED_PHASE owner_complete" not in server_text:
                raise RuntimeError("Owner client did not complete before visitor")
            visitor_dir = root / "visitor"
            visitor_dir.mkdir()
            if paired:
                shutil.copytree(live / "config", visitor_dir / "config")
            (visitor_dir / "options.txt").write_text("version:3465\nonboardAccessibility:false\npauseOnLostFocus:false\n", encoding="utf-8")
            visitor_log = OUT / "connected-visitor.log"
            visitor_command = [str(binary), "-p", str(project), "--no-daemon", "--console=plain",
                               "-PtownRuntimeMods=" + str(mods), "-PtownRunDir=" + str(visitor_dir),
                               "-PtownConnectedDir=" + str(shared), "-PtownServerAddress=127.0.0.1:" + str(port),
                               "-PtownProbePlayer=TownVisitorCI", "runTownClient"]
            for attempt in (1, 2):
                try:
                    execute(visitor_command, root, visitor_log, 360)
                    break
                except (subprocess.TimeoutExpired, RuntimeError):
                    server_text = server_log.read_text(encoding="utf-8", errors="replace")
                    visitor_text = visitor_log.read_text(encoding="utf-8", errors="replace")
                    if (attempt == 2 or server.poll() is not None or "TownVisitorCI joined the game" in server_text
                            or "TOWN_CONNECTED_PHASE visitor_" in server_text or "ReadTimeoutException" not in visitor_text):
                        raise
                    shutil.copy2(visitor_log, OUT / "connected-visitor-first-attempt.log")
                    print("TOWN_CONNECTED_VISITOR_RETRY pre-join read timeout", flush=True)
            server_text = server_log.read_text(encoding="utf-8", errors="replace")
            if "TOWN_CONNECTED_VISITOR_MAP_OK" not in visitor_log.read_text(encoding="utf-8", errors="replace"):
                raise RuntimeError("Visitor read-only UI proof missing")
            for marker in ("FOUND_DENIED", "FOUNDED", "MCA_BOUND", "INFRASTRUCTURE_DENIED", "CAMPFIRE", "REGISTER", "DUPLICATE", "NATIVE_HOUSE", "RESIDENCE", "DUPLICATE_HOME", "SERVER", "VISITOR", "RESEARCH_OWNER", "RESEARCH_VISITOR", "RECRUITMENT", "STARTER_TOKENS", "REQUEST_OVERFLOW", "BOUNTIFUL_REDEMPTION", "EARNED_HAMLET", "FURNITURE_RULES", "FURNITURE_SCREEN", "RESIDENCE_UPGRADE", "WORKPLACE_UPGRADE", "STORAGE_UPGRADE", "BLACKSMITH_REPAIR", "SCHOLAR_STUDY", "TOWN_LOOT", "QUEST_CONTRACT"):
                if "TOWN_CONNECTED_" + marker + "_OK" not in server_text:
                    raise RuntimeError("Missing connected server marker: " + marker)
            for marker in ("TOWN_UA_NATURAL_UNLOADED", "TOWN_UA_NATURAL_RETURN_OK",
                           "TOWN_NATIVE_VILLAGE_FARM_BOOTSTRAP_OK"):
                if marker not in server_text:
                    raise RuntimeError("Missing natural Unloaded Activity proof: " + marker)
            if server_text.count("TOWN_FARM_CACHE_PROFILE trial=") < 3:
                raise RuntimeError("Missing three fixed-workload farm cache profiles")
            for marker in ("TOWN_FARM_CACHE_SCOPE_OK", "TOWN_FARM_CACHE_CLEANUP_OK"):
                if marker not in server_text:
                    raise RuntimeError("Missing farm cache scope proof: " + marker)
            if paired and "TOWN_COZY_NATURAL_HISTORY_OK" not in server_text:
                raise RuntimeError("Missing native Cozy historical growth odds proof")
            if "TOWN_BLUEPRINT_PACKET compact=true" not in server_text:
                raise RuntimeError("Compact blueprint channel not negotiated in live client")
            if "TOWN_BUSY_HAMLET_CLIENT_OK" not in client_log.read_text(encoding="utf-8", errors="replace"):
                raise RuntimeError("Full Hamlet Blueprint response missing")
            if "TOWN_BUSY_HAMLET_BEGIN" not in server_text or "TOWN_BUSY_HAMLET_END" not in server_text or "TOWN_BUSY_HAMLET_CLEANUP_OK" not in server_text:
                raise RuntimeError("Busy Hamlet fixture lifecycle missing")
            busy = server_text.split("TOWN_BUSY_HAMLET_BEGIN", 1)[1].split("TOWN_BUSY_HAMLET_END", 1)[0]
            if busy.count("TOWN_TICK_PROFILE towns=") < 4 or "TOWN_BLUEPRINT_PACKET compact=true" not in busy:
                raise RuntimeError("Busy Hamlet live cycle or compact packet evidence missing")
            if "TOWN_TICK_PROFILE towns=" not in server_text:
                raise RuntimeError("Live town cycle profiler evidence missing")
            if "TOWN_CONNECTED_FURNITURE_CLIENT_OK" not in client_log.read_text(encoding="utf-8", errors="replace"):
                raise RuntimeError("Furniture sidebar client interaction proof missing")
            if not (shared / "town-connected-furniture.png").is_file() or not (shared / "ack-furniture_screen").is_file():
                raise RuntimeError("Furniture sidebar framebuffer evidence missing")
            if not (shared / "town-connected-map.png").is_file() or not (shared / "ack-map").is_file():
                raise RuntimeError("No server-fed map evidence")
            print("TOWN_CONNECTED_END_TO_END_OK")
        finally:
            if server.poll() is None:
                try:
                    server.communicate(b"stop\n", timeout=45)
                except subprocess.TimeoutExpired:
                    subprocess.run(["taskkill", "/PID", str(server.pid), "/T", "/F"], timeout=30)
                    server.wait(timeout=30)
            for name in ("town-connected-map.png", "town-connected-furniture.png"):
                if (shared / name).is_file():
                    shutil.copy2(shared / name, OUT)
            for log in (server_log, client_log, OUT / "connected-visitor.log"):
                if log.is_file():
                    value = log.read_text(encoding="utf-8", errors="replace")
                    print(log.name, value[:4000], "\n--- tail ---\n", value[-20000:])
            for name, directory in (("connected-client-crashes", live), ("connected-server-crashes", server_dir)):
                if (directory / "crash-reports").is_dir():
                    shutil.copytree(directory / "crash-reports", OUT / name, dirs_exist_ok=True)
    if server.returncode != 0:
        raise RuntimeError("Connected fixture server did not stop cleanly")
    # Reopen exactly the world containing the actual native claim givers.
    # No second client or recreated candidate; retain the first launch evidence.
    for marker in ("TOWN_SPECIALIST_TRAVEL_49_50_OK", "TOWN_SPECIALIST_REGISTER_AND_TRADE_OK",
                   "TOWN_SPECIALIST_SOURCE_UNLOADED_OK", "TOWN_SPECIALIST_UNLOADED_TRAVEL_OK",
                   "TOWN_SPECIALIST_SHARED_OWNER_CLAIM_OK", "TOWN_SPECIALIST_SHARED_VISITOR_DENIED_OK",
                   "TOWN_SPECIALIST_LIVE_CATALOGUE_OK count=9", "TOWN_SPECIALIST_INVITE_UI_OK",
                   "TOWN_SPECIALIST_REGISTER_UI_OK", "TOWN_SPECIALIST_EMPLOYED_SERVICE_OK",
                   "TOWN_SPECIALIST_DIMENSION_RECEIPT_OK"):
        if marker not in server_log.read_text(encoding="utf-8", errors="replace"):
            raise RuntimeError("Missing specialist lifecycle witness: " + marker)
    client_text = client_log.read_text(encoding="utf-8", errors="replace")
    for marker in ("TOWN_SPECIALIST_ENTITY_INTERACT phase=specialist_invite_ui sneak=true",
                   "TOWN_SPECIALIST_ENTITY_INTERACT phase=specialist_register_ui sneak=true",
                   "TOWN_SPECIALIST_ENTITY_INTERACT phase=specialist_repair_ui sneak=false",
                   "TOWN_SPECIALIST_REPAIR_CLIENT_OK"):
        if marker not in client_text:
            raise RuntimeError("Missing direct specialist interaction witness: " + marker)
    receipt_manifest = shared / "specialist-restart.properties"
    if not receipt_manifest.is_file():
        raise RuntimeError("Native specialist restart manifest missing")
    receipt_log = OUT / "connected-specialist-restart.log"
    try:
        execute(["java", "-Xmx3G", "-Dtown.test.specialistRestart=" + str(receipt_manifest),
                 "-jar", str(launcher), "nogui"], server_dir, receipt_log, 240)
        if "TOWN_NATIVE_SPECIALIST_WORLD_RESTART_OK roles=3 born=1" not in receipt_log.read_text(encoding="utf-8", errors="replace"):
            raise RuntimeError("Native specialist restart proof absent")
        if "TOWN_SPECIALIST_REGISTERED_RESTART_OK" not in receipt_log.read_text(encoding="utf-8", errors="replace"):
            raise RuntimeError("Registered specialist restart proof absent")
        for marker in ("TOWN_SPECIALIST_EXPIRY_CLEANUP_OK", "TOWN_SPECIALIST_UNLOADED_EXPIRY_OK",
                       "TOWN_SPECIALIST_EXPIRED_RELOAD_OK"):
            if marker not in receipt_log.read_text(encoding="utf-8", errors="replace"):
                raise RuntimeError("Specialist expiry proof absent: " + marker)
    finally:
        if receipt_log.is_file():
            print(receipt_log.read_text(encoding="utf-8", errors="replace")[-16000:])
        shutil.copy2(receipt_manifest, OUT / receipt_manifest.name)

def main():
    mode = sys.argv[1]
    if mode not in ("server", "client"):
        raise ValueError(mode)
    OUT.mkdir(parents=True, exist_ok=True)
    selected = []
    for mid in ("mcatowns", "mcatowns_gametest"):
        matches = [p for p in (ROOT / "build/libs").glob("*.jar")
                   if not p.name.endswith(("-dev.jar", "-sources.jar")) and metadata(p).get("id") == mid]
        if len(matches) != 1:
            raise RuntimeError("Expected one remapped jar for " + mid)
        selected.extend(matches)
    fixture = ROOT / "build/town-desktop-inputs"
    manifest = json.loads((fixture / "manifest.json").read_text(encoding="utf-8"))
    installed = list((fixture / "jars").glob("*.jar"))
    if mode == "server":
        names = set(manifest["baseline_jars"])
        assert names and names <= {p.name for p in installed}, "Missing baseline dependency"
        installed = [p for p in installed if p.name in names]
        print("TOWN_BASELINE_RUNTIME", sorted(names))
    elif "numismatics" not in manifest["roots"]:
        raise RuntimeError("Connected founding requires installed Numismatics")
    selected.extend(installed)
    if mode == "client" and os.environ.get("TOWN_COZY_BUILD"):
        cozy = [p for p in Path(os.environ["TOWN_COZY_BUILD"]).glob("*.jar")
                if not p.name.endswith(("-dev.jar", "-sources.jar")) and metadata(p).get("id") == "adadv_cozy_addons"]
        if len(cozy) != 1:
            raise RuntimeError("Expected one pinned Cozy production jar")
        selected = [p for p in selected if metadata(p).get("id") != "adadv_cozy_addons"] + cozy
        print("TOWN_PAIRED_COZY", cozy[0].name, sha(cozy[0]))
    if mode == "server":
        game_test_jars = [p for p in (ROOT / "build/town-test-runtime").glob("*.jar")
                          if metadata(p).get("id") == "fabric-gametest-api-v1"]
        if len(game_test_jars) != 1:
            raise RuntimeError("Expected standalone production Fabric GameTest module")
        selected.extend(game_test_jars)
        print("TOWN_GAMETEST_RUNTIME_STAGED", game_test_jars[0].name, sha(game_test_jars[0]))
    (OUT / "runtime.json").write_text(json.dumps({p.name: sha(p) for p in selected}, indent=2))
    with tempfile.TemporaryDirectory(prefix="town-", dir=os.environ["RUNNER_TEMP"], ignore_cleanup_errors=True) as tmp:
        root = Path(tmp)
        run = root / "game"
        mods = run / "mods"
        mods.mkdir(parents=True)
        for p in selected:
            shutil.copy2(p, mods / p.name)
        log = OUT / (mode + ".log")
        try:
            if mode == "server":
                (run / "eula.txt").write_text("eula=true\n")
                (run / "server.properties").write_text("server-ip=127.0.0.1\nserver-port=0\nonline-mode=true\n")
                launcher = run / "server.jar"
                with urllib.request.urlopen("https://meta.fabricmc.net/v2/versions/loader/1.20.1/0.19.5/1.0.3/server/jar", timeout=90) as r, launcher.open("wb") as f:
                    shutil.copyfileobj(r, f)
                report = run / "gametest-results.xml"
                execute(["java", "-Xmx3G", "-Dfabric-api.gametest", "-Dtown.test.mca=true",
                         "-Dfabric-api.gametest.report-file=" + str(report), "-jar", str(launcher), "nogui"], run, log, 600)
                import xml.etree.ElementTree as ET
                if not report.is_file():
                    raise RuntimeError("No production GameTest report")
                xml = ET.parse(report)
                cases = xml.findall(".//testcase")
                if len(cases) < 29 or xml.findall(".//failure") or xml.findall(".//error"):
                    raise RuntimeError("Production GameTest failure or incomplete report")
                if "TOWN_MCA_WORLD_OK" not in log.read_text(encoding="utf-8", errors="replace"):
                    raise RuntimeError("MCA world marker absent")
                if "TOWN_UA_CATCHUP_OK" not in log.read_text(encoding="utf-8", errors="replace"):
                    raise RuntimeError("Real UA catch-up proof absent")
                if "TOWN_NATIVE_GUARD_OK" not in log.read_text(encoding="utf-8", errors="replace"):
                    raise RuntimeError("Installed Guard Villagers proof absent")
                if "TOWN_STANDALONE_WEED_OK" not in log.read_text(encoding="utf-8", errors="replace"):
                    raise RuntimeError("Standalone weed maintenance proof absent")
                if "TOWN_FARM_SCOPE_LIFECYCLE_OK" not in log.read_text(encoding="utf-8", errors="replace"):
                    raise RuntimeError("Farm scope persistence and lifecycle proof absent")
                print("TOWN_PRODUCTION_SERVER_OK", len(cases))
                # Separate normal server world, same remapped production jars; two genuine launches.
                restart = root / "restart"
                (restart / "mods").mkdir(parents=True)
                for p in selected:
                    if metadata(p).get("id") != "fabric-gametest-api-v1":
                        shutil.copy2(p, restart / "mods" / p.name)
                shutil.copy2(launcher, restart / "server.jar")
                (restart / "eula.txt").write_text("eula=true\n")
                (restart / "server.properties").write_text("server-ip=127.0.0.1\nserver-port=0\nonline-mode=true\nlevel-type=minecraft:flat\ngenerate-structures=false\nview-distance=3\nsimulation-distance=3\n")
                for phase in ("create", "verify"):
                    phase_log = OUT / ("restart-" + phase + ".log")
                    try:
                        execute(["java", "-Xmx3G", "-Dtown.test.restart=" + phase, "-jar",
                                 str(restart / "server.jar"), "nogui"], restart, phase_log, 240)
                        if "TOWN_RESTART_" + phase.upper() + "_OK" not in phase_log.read_text(encoding="utf-8", errors="replace"):
                            raise RuntimeError("Missing restart marker " + phase)
                    finally:
                        if phase_log.is_file():
                            print(phase_log.read_text(encoding="utf-8", errors="replace")[-12000:])
                restart_text = (OUT / "restart-verify.log").read_text(encoding="utf-8", errors="replace")
                if "TOWN_RESTART_NATIVE_CREATED_OK" not in (OUT / "restart-create.log").read_text(encoding="utf-8", errors="replace"):
                    raise RuntimeError("Missing native village creation proof")
                for marker in ("TOWN_RESTART_UNLOADED_FOOTPRINT_OK", "TOWN_RESTART_UNLOADED_DERIVED_OK",
                               "TOWN_RESTART_NATIVE_SCOPE_OK"):
                    if marker not in restart_text:
                        raise RuntimeError("Missing restart proof: " + marker)
                print("TOWN_PRODUCTION_RESTART_OK")
                # Actual native structure generation in a separate bounded snowy
                # flat world (not command-spawned villagers or assigned origin).
                origin = root / "origin"
                shutil.copytree(restart / "mods", origin / "mods")
                shutil.copy2(launcher, origin / "server.jar")
                (origin / "eula.txt").write_text("eula=true\n")
                snowy = {"biome": "minecraft:snowy_plains", "features": False, "lakes": False,
                         "layers": [{"block": "minecraft:bedrock", "height": 1},
                                    {"block": "minecraft:stone", "height": 100},
                                    {"block": "minecraft:dirt", "height": 3},
                                    {"block": "minecraft:grass_block", "height": 1}],
                         "structure_overrides": ["minecraft:villages", "minecraft:igloos"]}
                (origin / "server.properties").write_text(
                    "server-ip=127.0.0.1\nserver-port=0\nonline-mode=true\nlevel-type=minecraft:flat\n"
                    "level-seed=492071\ngenerate-structures=true\nview-distance=3\nsimulation-distance=3\n"
                    "generator-settings=" + json.dumps(snowy, separators=(",", ":")) + "\n")
                origin_log = OUT / "generated-specialist-origin.log"
                try:
                    execute(["java", "-Xmx3G", "-Dtown.test.generatedOrigin=true", "-jar",
                             str(origin / "server.jar"), "nogui"], origin, origin_log, 420)
                    proof = origin_log.read_text(encoding="utf-8", errors="replace")
                    for marker in ("TOWN_GENERATED_VILLAGE_ORIGIN_OK", "TOWN_GENERATED_IGLOO_ORIGIN_OK"):
                        if marker not in proof:
                            raise RuntimeError("Missing generated origin proof: " + marker)
                finally:
                    if origin_log.is_file():
                        print(origin_log.read_text(encoding="utf-8", errors="replace")[-20000:])
            else:
                (run / "options.txt").write_text("version:3465\nonboardAccessibility:false\npauseOnLostFocus:false\n", encoding="utf-8")
                project = root / "probe"
                shutil.copytree(ROOT / "tools/production-client", project)
                binary = gradle()
                command = [str(binary), "-p", str(project), "--no-daemon", "--console=plain",
                           "-PtownRuntimeMods=" + str(mods), "-PtownRunDir=" + str(run), "runTownClient"]
                execute(command, root, log, 600)
                marker = run / "town-title-ready.txt"
                if not marker.is_file() or not (run / "town-title.png").is_file():
                    raise RuntimeError("Client title evidence missing")
                if not marker.read_text().startswith("TOWN_MCA_CLIENT_TITLE_OK"):
                    raise RuntimeError("Invalid client marker")
                map_marker = run / "town-map-ready.txt"
                if not map_marker.is_file() or not (run / "town-map.png").is_file():
                    raise RuntimeError("Blueprint map screenshot evidence missing")
                if not map_marker.read_text().startswith("TOWN_BLUEPRINT_MAP_OK"):
                    raise RuntimeError("Invalid blueprint map marker")
                print(marker.read_text())
                print(map_marker.read_text())
                connected_probe(root, mods, binary, project)
        finally:
            for name in ("gametest-results.xml", "town-title-ready.txt", "town-title.png", "town-map-ready.txt", "town-map.png", "logs/latest.log"):
                src = run / name
                if src.is_file():
                    shutil.copy2(src, OUT / src.name)
            if (run / "crash-reports").is_dir():
                shutil.copytree(run / "crash-reports", OUT / "crash-reports", dirs_exist_ok=True)
            if log.is_file():
                value = log.read_text(encoding="utf-8", errors="replace")
                print(value[:5000], "\n--- tail ---\n", value[-20000:])

if __name__ == "__main__":
    main()
