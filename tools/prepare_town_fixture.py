"""Desktop-only read-only dependency discovery, based on the verified CMobs harness."""
import hashlib
import io
import json
import os
from pathlib import Path
import shutil
import zipfile
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "build" / "town-desktop-inputs"
# Core dependencies already pinned by the existing Loom build.
BUILTINS = {"minecraft", "java", "fabricloader"}
OPTIONAL = {"farmersdelight", "farm_and_charm", "bountifulfares", "bountiful", "immersive_weathering", "numismatics", "unloadedactivity", "guardvillagers", "lootintegrations", "mebahelrpgrquest"}

FURNITURE = {"handcrafted", "furniture", "immersive_furniture"}

def sha(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()

def metadata(path):
    try:
        with zipfile.ZipFile(path) as z:
            return json.loads(z.read("fabric.mod.json"))
    except (KeyError, ValueError, zipfile.BadZipFile):
        return {}

def discover():
    configured = os.environ.get("TOWN_MOD_SOURCE", "").strip()
    override = os.environ.get("ADADV_INSTANCE_PATH", "").strip()
    roots = [Path(configured)] if configured else []
    if not configured:
        if override:
            roots.append(Path(override))
        else:
            # DevHub background service may run under a different Windows account.
            drive = Path(os.environ.get("SystemDrive", "C:") + "/")
            profiles = {Path.home(), Path(os.environ.get("PUBLIC", drive / "Users/Public")).parent}
            try:
                profiles.update(p for p in (drive / "Users").iterdir() if p.is_dir())
            except OSError:
                pass
            parents = {drive / "CurseForge/Minecraft/Instances"}
            for profile in profiles:
                parents.update(profile / part for part in (
                    "curseforge/minecraft/Instances", "Documents/Curse/Minecraft/Instances",
                    "Documents/CurseForge/Minecraft/Instances", "CurseForge/Minecraft/Instances"))
            matches = set()
            for parent in parents:
                try:
                    matches.update(p.resolve() for p in parent.iterdir()
                                   if p.name.casefold() == "adadv-2.0" and (p / "mods").is_dir())
                except OSError:
                    continue
            if len(matches) > 1:
                raise RuntimeError("Multiple ADADV-2.0 instances; set TOWN_MOD_SOURCE to the intended instance.")
            roots.extend(matches)
    jars = {}
    for root in roots:
        if not root.is_dir():
            continue
        dirs = [root] if root.name.lower() in {"mods", "jars"} else [root / "mods"]
        for folder in ("automodpack", ".automodpack"):
            base = root / folder
            dirs.append(base / "mods")
            try:
                dirs.extend(p / "mods" for p in (base / "modpacks").iterdir())
            except OSError:
                pass
        # A separately configured dependency directory may contain JARs directly.
        if configured and root == Path(configured):
            dirs.append(root)
        for directory in dirs:
            try:
                for p in directory.glob("*.jar"):
                    jars[str(p.resolve())] = p
            except OSError:
                continue
    print("TOWN_DISCOVERY", len(roots), "source roots,", len(jars), "candidate JARs")
    return list(jars.values())


def ids_in(jar):
    def walk(z):
        try:
            meta = json.loads(z.read("fabric.mod.json"))
        except KeyError:
            return set()
        ids = {meta["id"], *meta.get("provides", [])}
        for entry in meta.get("jars", []):
            with zipfile.ZipFile(io.BytesIO(z.read(entry["file"]))) as nested:
                ids.update(walk(nested))
        return ids
    with zipfile.ZipFile(jar) as z:
        return walk(z)


def resolve_closure(records, roots):
    required = set(roots)
    provided = set(BUILTINS)
    chosen = {}
    while required - provided:
        mid = min(required - provided, key=lambda x: (x != "fabric-api", x))
        matches = [(p, m) for p, m in records if mid == m["id"] or mid in m.get("provides", [])]
        if not matches:
            matches = [(p, m) for p, m in records if m.get("jars") and mid in ids_in(p)]
        if not matches or len({sha(p) for p, _ in matches}) != 1:
            raise RuntimeError("Missing or ambiguous fixture dependency: " + mid)
        p, m = matches[0]
        if p.name in chosen and sha(chosen[p.name]) != sha(p):
            raise RuntimeError("Conflicting fixture filename: " + p.name)
        chosen[p.name] = p
        provided.update(ids_in(p))
        required.update(m.get("depends", {}))
    return chosen


def pinned_modernfix():
    # Shared ADADV approved reduced fixture version. Cache immutable download
    # outside the live pack; verify Modrinth SHA-512 and exact Fabric metadata.
    version_id = "rPmgLeZC"
    request = urllib.request.Request("https://api.modrinth.com/v2/version/" + version_id,
            headers={"User-Agent": "ToxicSlash/ADADV-town-fixture"})
    with urllib.request.urlopen(request, timeout=45) as response:
        version = json.load(response)
    if (version["id"] != version_id or version["project_id"] != "nmDcB62a"
            or "fabric" not in version["loaders"] or "1.20.1" not in version["game_versions"]):
        raise RuntimeError("Unexpected pinned ModernFix version metadata")
    entry = next(f for f in version["files"] if f["primary"])
    cache = Path(os.environ["RUNNER_TEMP"]) / "adadv-pinned-mods" / version_id
    cache.mkdir(parents=True, exist_ok=True)
    jar = cache / Path(entry["filename"]).name
    def valid(path):
        if not path.is_file():
            return False
        with path.open("rb") as f:
            return hashlib.file_digest(f, "sha512").hexdigest() == entry["hashes"]["sha512"]
    if not valid(jar):
        temp = jar.with_suffix(".download")
        with urllib.request.urlopen(entry["url"], timeout=90) as response, temp.open("wb") as output:
            shutil.copyfileobj(response, output)
        if not valid(temp):
            temp.unlink(missing_ok=True)
            raise RuntimeError("ModernFix SHA-512 mismatch")
        temp.replace(jar)
    meta = metadata(jar)
    if meta.get("id") != "modernfix" or meta.get("version") != "5.25.2+mc1.20.1":
        raise RuntimeError("Unexpected ModernFix jar metadata: " + str(meta.get("version")))
    return jar

def main():
    records = [(p, metadata(p)) for p in discover()]
    # Read only plausible quest provider metadata and archive resources.
    for path, meta in records:
        label = (str(meta.get("name", "")) + " " + str(meta.get("id", "")) + " " + path.name).lower()
        if not meta or not any(word in label for word in ("knight", "quest", "mebahel")):
            continue
        with zipfile.ZipFile(path) as archive:
            matches = [name for name in archive.namelist()
                       if "great_essence" in name.lower() or "greatessence" in name.lower()]
            lang_hits = {}
            for name in archive.namelist():
                if name.startswith("assets/") and name.endswith("/lang/en_us.json"):
                    try:
                        translations = json.loads(archive.read(name))
                    except (ValueError, UnicodeError):
                        continue
                    if isinstance(translations, dict):
                        lang_hits.update({key: value for key,value in translations.items()
                                          if isinstance(value,str) and "great essence" in value.lower()})
            print("TOWN_SPECIALIST_PROVIDER", json.dumps({"id":meta["id"],"version":meta["version"],
                    "sha256":sha(path),"essence_resources":matches[:50],"essence_lang":lang_hits}))
    modernfix = pinned_modernfix()
    records = [(p, m) for p, m in records if m.get("id") != "modernfix"]
    records.append((modernfix, metadata(modernfix)))
    records = [(p, m) for p, m in records if m and m.get("environment") != "client"
               and m.get("id") not in {"automodpack", "mcatowns"}]
    roots = {"mca", "fabric-api", "modernfix"} | {m["id"] for _, m in records if m["id"] in OPTIONAL | FURNITURE}
    for required in ("unloadedactivity", "guardvillagers"):
        if required not in roots:
            raise RuntimeError("Installed " + required + " is required for the compatibility fixture")
    # Preserve the farming baseline; connected gameplay exercises the native
    # Numismatics and Bountiful provider closure from the installed pack.
    if "bountiful" not in roots:
        raise RuntimeError("Installed Bountiful (not Bountiful Fares) is required for the bounty redemption fixture")
    if "lootintegrations" not in roots:
        raise RuntimeError("Installed Loot Integrations required for temporary Towns loot witness")
    # The roadmap's native assignment contract is specific to these exact jars.
    for mod_id, expected in {
        "mca": "5dc3ee1f2f74221b3b7b73456451bf9a3f0cc87c8378a64233680f051dbc3d19",
        "mebahelrpgrquest": "73613ca79e5790b844ca8b84bf152aeb87d2d9dd1ba5e8e71ee851313e3f849d",
    }.items():
        matches = [(p,m) for p,m in records if m["id"] == mod_id]
        if not matches or any(sha(p) != expected for p,m in matches):
            raise RuntimeError("Native specialist contract pin mismatch: " + mod_id)
    if FURNITURE - roots:
        raise RuntimeError("Missing installed furniture providers: " + ", ".join(sorted(FURNITURE - roots)))
    baseline = resolve_closure(records, roots - {"numismatics", "bountiful", "lootintegrations", "mebahelrpgrquest"} - FURNITURE)
    chosen = resolve_closure(records, roots)
    if OUT.exists():
        shutil.rmtree(OUT)
    (OUT / "jars").mkdir(parents=True)
    manifest = {"roots": sorted(roots), "baseline_jars": sorted(baseline), "jars": {}}
    for name, src in chosen.items():
        target = OUT / "jars" / name
        shutil.copy2(src, target)
        manifest["jars"][name] = {"sha256": sha(target), "id": metadata(target)["id"], "version": metadata(target)["version"]}
        if metadata(target)["id"] in FURNITURE:
            with zipfile.ZipFile(target) as z:
                prefix = "assets/" + metadata(target)["id"] + "/blockstates/"
                print("TOWN_FURNITURE_ARCHIVE", metadata(target)["id"], json.dumps(sorted(n[len(prefix):-5] for n in z.namelist() if n.startswith(prefix) and n.endswith(".json"))))
                if metadata(target)["id"] == "immersive_furniture":
                    # Read only the provider's own archive names; never read worlds,
                    # player data or resource packs from the installed instance.
                    names = z.namelist()
                    relevant = [n for n in names if n.endswith(".class") and "$" not in n and
                                any(k in n.lower() for k in ("furniture", "definition", "registry", "placement"))]
                    definitions = [n for n in names if n.endswith(".json") and
                                   (n.startswith("data/") or "/furniture/" in n or "/furnitures/" in n)]
                    print("TOWN_DYNAMIC_FURNITURE_CLASSES", json.dumps(sorted(relevant)[:200]))
                    print("TOWN_DYNAMIC_FURNITURE_RESOURCES", json.dumps(sorted(definitions)[:200]))
                if metadata(target)["id"] == "handcrafted":
                    name = prefix + "oak_fancy_bed.json"
                    if name in z.namelist():
                        print("TOWN_FANCY_BED_BLOCKSTATE", z.read(name).decode("utf-8")[:2500])
    # Preserve exact method descriptors for the next hook implementation.
    # Bounded provider-only disassembly; no live config or save reads.
    import subprocess
    targets = {
        "mca": ("SpawnQueue.class", "VillagerFactory.class", "MixinProtoChunk.class", "MixinServerWorld.class", "BabyItem.class"),
        "mebahelrpgrquest": ("QuestManager.class", "QuestEvents.class", "QuestDialogueNetworking.class", "QuestGiver.class", "PlayerQuestProgress.class", "VillagerEntityMixin.class"),
    }
    audit = OUT / "specialist-contract"
    audit.mkdir()
    for name, src in chosen.items():
        mid = metadata(src)["id"]
        if mid not in targets:
            continue
        with zipfile.ZipFile(src) as z:
            names = [n for n in z.namelist() if n.rsplit("/",1)[-1] in targets[mid]]
        if not names:
            raise RuntimeError("Missing specialist contract classes: " + mid)
        for entry in sorted(names):
            class_name = entry[:-6].replace("/", ".")
            result = subprocess.run(["javap", "-p", "-s", "-c", "-classpath", str(src), class_name],
                                    capture_output=True, text=True, timeout=30, check=True)
            (audit / (class_name + ".txt")).write_text(result.stdout, encoding="utf-8")
            print("TOWN_SPECIALIST_CONTRACT_CLASS", mid, class_name)
            # Log signatures of decision-relevant methods for easy review.
            lines = result.stdout.splitlines()
            for i, line in enumerate(lines[:-1]):
                if any(key in line for key in ("parseQuestForValidation(", "getRandomQuest(", "assignRandomQuest(",
                          "handleClaimReward(", "registerVillagerQuestRoll(", "copyPastaIntensifies(", "build(", "spawn(")):
                    print("TOWN_SPECIALIST_CONTRACT_METHOD", line.strip(), lines[i+1].strip())
    (OUT / "manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    print(json.dumps(manifest, indent=2))
    print("TOWN_DESKTOP_INPUTS_READY")

if __name__ == "__main__":
    main()
