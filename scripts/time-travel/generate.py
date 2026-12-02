import datetime
import hashlib
import io
import json
import os
import re
import sys
import threading
import urllib.request
import zipfile
from concurrent.futures import ThreadPoolExecutor

CACHE = os.path.expanduser("~/Library/Caches/cuemymusic-time-travel")
MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
RESOURCES = "https://resources.download.minecraft.net/%s/%s"
UA = {"User-Agent": "time-travel-generator/1.0"}
TARGET = "26.3"
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src", "main", "resources", "assets", "cuemymusic", "time_travel.json")

OLD_NAMES = {
    "calm1": "music/game/minecraft",
    "calm2": "music/game/clark",
    "calm3": "music/game/sweden",
    "hal1": "music/game/subwoofer_lullaby",
    "hal2": "music/game/living_mice",
    "hal3": "music/game/haggstrom",
    "hal4": "music/game/danny",
    "nuance1": "music/game/key",
    "nuance2": "music/game/oxygene",
    "piano1": "music/game/dry_hands",
    "piano2": "music/game/wet_hands",
    "piano3": "music/game/mice_on_venus",
    "menu1": "music/menu/mutation",
    "menu2": "music/menu/moog_city_2",
    "menu3": "music/menu/beginning_2",
    "menu4": "music/menu/floating_trees",
    "creative1": "music/game/creative/biome_fest",
    "creative2": "music/game/creative/blind_spots",
    "creative3": "music/game/creative/haunt_muskie",
    "creative4": "music/game/creative/aria_math",
    "creative5": "music/game/creative/dreiton",
    "creative6": "music/game/creative/taswell",
    "nether1": "music/game/nether/concrete_halls",
    "nether2": "music/game/nether/dead_voxel",
    "nether3": "music/game/nether/warmth",
    "nether4": "music/game/nether/ballad_of_the_cats",
    "end": "music/game/end/the_end",
    "boss": "music/game/end/boss",
    "credits": "music/game/end/alpha",
}

OLD_TRACKS_ADDED = [("piano", "a1.0.14"), ("hal", "a1.2.0"), ("nuance", "a1.2.0")]


def fetch(url, key=None, refresh=False):
    key = key or hashlib.sha1(url.encode()).hexdigest()
    path = os.path.join(CACHE, key[:2], key)
    if refresh or not os.path.exists(path):
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=120) as r:
            data = r.read()
        tmp = "%s.%d.%d.tmp" % (path, os.getpid(), threading.get_ident())
        with open(tmp, "wb") as f:
            f.write(data)
        os.replace(tmp, path)
    with open(path, "rb") as f:
        return f.read()


def fetch_json(url, sha1=None, refresh=False):
    return json.loads(fetch(url, sha1, refresh))


def obj(h):
    return fetch_json(RESOURCES % (h[:2], h), h)


def jar_strings(version_json):
    d = version_json["downloads"]["client"]
    found = set()
    with zipfile.ZipFile(io.BytesIO(fetch(d["url"], d["sha1"]))) as z:
        for n in z.namelist():
            if n.endswith(".class"):
                found.update(re.findall(rb"(?:music\.game|newmusic|BgMusic|music)", z.read(n)))
    return found


def sound_prefix(objects):
    return "minecraft/sounds/" if "minecraft/sounds.json" in objects else "sounds/"


def strip_ns(name):
    return name.split(":", 1)[1] if ":" in name else name


def entry_name(entry):
    return entry if isinstance(entry, str) else entry["name"]


def resolve(sounds, event, seen=()):
    files = []
    for e in sounds.get(event, {}).get("sounds", []):
        if isinstance(e, dict) and e.get("type") == "event":
            ref = strip_ns(e["name"])
            if ref not in seen:
                files += resolve(sounds, ref, seen + (event,))
        else:
            files.append(strip_ns(entry_name(e)))
    return files


def music_names(objects):
    prefix = sound_prefix(objects)
    for path, o in objects.items():
        if path.endswith(".ogg") and (path.startswith(prefix + "music/") or path.startswith("music/") or path.startswith("newmusic/")):
            yield (path[len(prefix):] if path.startswith(prefix) else path)[:-4], o["hash"]


class Lineage:
    def __init__(self, all_objects):
        self.parent = {}
        for objs in all_objects:
            for name, h in music_names(objs):
                self.union(("n", name), ("h", h))

    def find(self, x):
        self.parent.setdefault(x, x)
        while self.parent[x] != x:
            self.parent[x] = self.parent[self.parent[x]]
            x = self.parent[x]
        return x

    def union(self, a, b):
        self.parent[self.find(a)] = self.find(b)


class Target:
    def __init__(self, objects, sounds, lineage):
        self.prefix = sound_prefix(objects)
        referenced = set()
        for ev in sounds.values():
            for e in ev.get("sounds", []):
                if not (isinstance(e, dict) and e.get("type") == "event"):
                    referenced.add(strip_ns(entry_name(e)))
        self.names = referenced
        self.by_hash = {}
        for path, o in objects.items():
            if path.startswith(self.prefix) and path.endswith(".ogg"):
                name = path[len(self.prefix):-4]
                if name in referenced:
                    self.by_hash.setdefault(o["hash"], []).append(name)
        self.methods = {}
        self.conflicts = set()
        self.root = lineage.find
        self.lineage = {}
        for name in referenced:
            if name.startswith("music/"):
                self.lineage.setdefault(lineage.find(("n", name)), []).append(name)

    def lineage_root(self, name, h):
        return self.root(("h", h))

    def map(self, name, h):
        base = name.rsplit("/", 1)[-1]
        rename = OLD_NAMES.get(base)
        hit = sorted(self.by_hash.get(h, []))
        if hit:
            if rename and rename not in hit:
                self.conflicts.add((name, rename, ",".join(hit)))
            self.methods[name] = "hash"
            return hit[0]
        chain = sorted(self.lineage.get(self.lineage_root(name, h), []))
        if chain:
            if rename and rename not in chain:
                self.conflicts.add((name, rename, ",".join(chain)))
            self.methods[name] = "lineage" if name not in chain else "name"
            return name if name in chain else chain[0]
        if name in self.names:
            self.methods[name] = "name"
            return name
        if rename and rename in self.names:
            self.methods[name] = "rename"
            return rename
        return None


def main():
    manifest = fetch_json(MANIFEST, refresh="--offline" not in sys.argv)
    versions = manifest["versions"]
    with ThreadPoolExecutor(16) as ex:
        vjson = list(ex.map(lambda v: fetch_json(v["url"], v["sha1"]), versions))
    times = {v["id"]: v["releaseTime"] for v in versions}
    indexes = {}
    for j in vjson:
        ai = j["assetIndex"]
        indexes.setdefault(ai["id"], ai)
    with ThreadPoolExecutor(16) as ex:
        objects = dict(zip(indexes, ex.map(lambda ai: fetch_json(ai["url"], ai["sha1"])["objects"], indexes.values())))
    sounds = {}
    for k, objs in objects.items():
        p = "minecraft/sounds.json" if "minecraft/sounds.json" in objs else "sounds.json"
        if p in objs:
            sounds[k] = obj(objs[p]["hash"])

    target_json = vjson[[v["id"] for v in versions].index(TARGET)]
    tid = target_json["assetIndex"]["id"]
    target = Target(objects[tid], sounds[tid], Lineage(objects.values()))

    old_ids = {"pre-1.6", "legacy"}
    with ThreadPoolExecutor(8) as ex:
        jars = dict(ex.map(lambda vj: (vj[0]["id"], jar_strings(vj[1])),
                           [(v, j) for v, j in zip(versions, vjson) if j["assetIndex"]["id"] in old_ids]))

    unmatched = {}
    pool_sets = []
    pool_index = {}
    out_versions = []

    def place(pools, vid):
        mapped = {}
        for event, files in sorted(pools.items()):
            ids = set()
            for name, h in files:
                t = target.map(name, h) if h else None
                if t:
                    ids.add("minecraft:" + t)
                else:
                    u = unmatched.setdefault((name, h), {"name": name, "hash": h, "first": vid, "last": vid})
                    u["first"] = vid
            mapped[event] = sorted(ids)
        key = json.dumps(mapped, sort_keys=True)
        if key not in pool_index:
            pool_index[key] = len(pool_sets)
            pool_sets.append(mapped)
        return pool_index[key]

    for v, j in zip(versions, vjson):
        aid = j["assetIndex"]["id"]
        objs = objects[aid]
        prefix = sound_prefix(objs)
        strings = jars.get(v["id"], set())
        if aid in sounds and (aid not in old_ids or b"music.game" in strings):
            s = sounds[aid]
            pools = {}
            for event in s:
                if event.startswith("music."):
                    files = []
                    for name in resolve(s, event):
                        o = objs.get(prefix + name + ".ogg")
                        files.append((name, o["hash"] if o else None))
                    pools[event] = files
        elif b"music" not in strings or (b"BgMusic" not in strings and not v["id"].startswith("c0.")):
            pools = {}
        else:
            folders = ["music/"]
            if b"newmusic" in strings:
                folders.append("newmusic/")
            if b"newmusic" not in strings and v["releaseTime"] >= times["13w16a"]:
                folders.append("newmusic/")
            files = []
            for path, o in sorted(objs.items()):
                if any(path.startswith(f) for f in folders) and path.endswith(".ogg") and path.count("/") == 1:
                    base = path.rsplit("/", 1)[-1][:-4]
                    if all(not base.startswith(g) or v["releaseTime"] >= times[a] for g, a in OLD_TRACKS_ADDED):
                        files.append((path[:-4], o["hash"]))
            pools = {"music.game": files}
        out_versions.append({"id": v["id"], "type": v["type"], "time": v["releaseTime"], "pools": place(pools, v["id"])})

    doc = {
        "generated": datetime.date.today().isoformat(),
        "target": TARGET,
        "poolSets": pool_sets,
        "versions": out_versions,
        "unmatched": sorted(unmatched.values(), key=lambda u: (times[u["first"]], u["name"])),
    }
    lines = ['{"generated": %s, "target": %s,' % (json.dumps(doc["generated"]), json.dumps(TARGET)), ' "poolSets": [']
    lines += ["  " + json.dumps(p, separators=(",", ":")) + ("," if i < len(pool_sets) - 1 else "") for i, p in enumerate(pool_sets)]
    lines += [" ],", ' "versions": [']
    lines += ["  " + json.dumps(v, separators=(",", ":")) + ("," if i < len(out_versions) - 1 else "") for i, v in enumerate(out_versions)]
    lines += [" ],", ' "unmatched": ' + json.dumps(doc["unmatched"], separators=(",", ":")), "}"]
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w") as f:
        f.write("\n".join(lines) + "\n")
    methods = {}
    for m in target.methods.values():
        methods[m] = methods.get(m, 0) + 1
    print("versions", len(out_versions), "poolSets", len(pool_sets), "unmatched", len(unmatched), "mapped", methods)
    for name, m in sorted(target.methods.items()):
        if m not in ("hash", "name"):
            print("  by", m, name)
    for c in sorted(target.conflicts):
        print("  conflict", c)


if __name__ == "__main__":
    main()
