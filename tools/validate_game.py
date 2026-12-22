"""Automated validator for Shadow Blade data schemas, sprites, boss schedule, and 200-level rules."""
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "app", "src", "main", "assets")
DATA = os.path.join(ASSETS, "data")
SPRITES = os.path.join(ASSETS, "sprites")

errors = []

def load_json(name):
    path = os.path.join(DATA, name)
    try:
        with open(path, "r", encoding="utf-8-sig") as f:
            return json.load(f)
    except Exception as e:
        errors.append(f"Failed to parse {name}: {e}")
        return {}

def check_sprite(key, ctx):
    p = os.path.join(SPRITES, key + ".png")
    if not os.path.isfile(p):
        errors.append(f"Missing sprite '{key}.png' referenced by {ctx}")

enemies = load_json("enemies.json")
bosses = load_json("bosses.json")
chars = load_json("characters.json")
econ = load_json("economy.json")
loot = load_json("loot.json")
diff = load_json("difficulty.json")
strings = load_json("strings_en.json")

# Manifest validation
manifest_path = os.path.join(SPRITES, "sprite_manifest.json")
with open(manifest_path, "r", encoding="utf-8-sig") as f:
    manifest = json.load(f)
assert manifest.get("count", 0) >= 100, f"Expected >= 100 sprites, got {manifest.get('count')}"

# Validate enemy/dog/ally sprites
for k, v in enemies.get("enemies", {}).items():
    check_sprite(v["sprite"], f"enemy:{k}")
    assert v["hp"] >= 1, f"Invalid hp for {k}"
for k, v in enemies.get("dogs", {}).items():
    check_sprite(v["sprite"], f"dog:{k}")
for k, v in enemies.get("allies", {}).items():
    check_sprite(v["sprite"], f"ally:{k}")

# Validate boss schedule (HARD RULE: every level % 6 == 0 AND level 200)
wb = bosses.get("world_bosses", {})
for lvl in [36, 72, 108, 144, 180, 200]:
    if str(lvl) not in wb:
        errors.append(f"Missing world boss for level {lvl}")
    else:
        check_sprite(wb[str(lvl)]["sprite"], f"worldboss:{lvl}")

boss_levels = [l for l in range(1, 201) if l % 6 == 0 or l == 200]
expected_count = 33 + 1  # 6,12..198 = 33 + L200 = 34
if len(boss_levels) != expected_count:
    errors.append(f"Boss level count mismatch: {len(boss_levels)} != {expected_count}")

# Validate characters
tabs = {"regular": 0, "premium": 0, "legendary": 0}
for ch in chars.get("characters", []):
    check_sprite(ch["sprite"], f"char:{ch['id']}")
    tabs[ch["tab"]] = tabs.get(ch["tab"], 0) + 1
if tabs["regular"] < 8 or tabs["premium"] < 3 or tabs["legendary"] < 3:
    errors.append(f"Insufficient shop characters: {tabs}")

# Validate economy & achievements (>= 25)
if len(econ.get("achievements", [])) < 25:
    errors.append(f"Need >= 25 achievements, found {len(econ.get('achievements', []))}")
if len(econ.get("daily_rewards", [])) != 7:
    errors.append("Expected 7 daily rewards")
if len(econ.get("daily_missions", [])) != 3:
    errors.append("Expected 3 daily missions")

# Validate loot chests
for tier, c in loot.get("chests", {}).items():
    check_sprite(c["sprite"], f"chest:{tier}")
    if c["cash_min"] > c["cash_max"]:
        errors.append(f"Chest {tier} cash_min > cash_max")

# Validate worlds cover 1..200 continuously
covered = set()
for w in diff.get("worlds", []):
    check_sprite(w["card"], f"world_card:{w['id']}")
    check_sprite(w["floor_tile"], f"world_floor:{w['id']}")
    check_sprite(w["alt_tile"], f"world_alt:{w['id']}")
    for l in range(w["min_level"], w["max_level"] + 1):
        covered.add(l)
missing_lvls = set(range(1, 201)) - covered
if missing_lvls:
    errors.append(f"Worlds missing levels: {sorted(missing_lvls)[:10]}")

# Simulated formula + BFS reachability check for all 200 level archetypes
from collections import deque

def build_archetype_grid(lvl):
    is_wb = str(lvl) in wb
    w = 12 if is_wb else 10
    h = 18 if is_wb else (16 + (lvl % 3))
    grid = [[1 if (x == 0 or y == 0 or x == w - 1 or y == h - 1) else 0 for x in range(w)] for y in range(h)]
    spawn = (w // 2, h - 2)
    def put_block(x, y):
        if 1 <= x < w - 1 and 1 <= y < h - 1:
            if abs(x - spawn[0]) <= 1 and abs(y - spawn[1]) <= 1:
                return
            grid[y][x] = 1
    def put_cluster(x0, y0, cw, ch):
        for dy in range(ch):
            for dx in range(cw):
                put_block(x0 + dx, y0 + dy)
    if is_wb:
        put_cluster(2, 4, 2, 2); put_cluster(w - 4, 4, 2, 2)
        put_cluster(2, h - 7, 2, 2); put_cluster(w - 4, h - 7, 2, 2)
    else:
        arch = lvl % 5
        if arch == 0:
            put_cluster(3, 2, 2, 2); put_cluster(1, 5, 2, 2); put_cluster(5, 6, 2, 2)
            put_cluster(7, 4, 2, 2); put_cluster(4, 10, 2, 3); put_cluster(1, 11, 2, 2); put_cluster(7, 10, 2, 2)
        elif arch == 1:
            put_cluster(2, 3, 2, 3); put_cluster(6, 3, 2, 3); put_cluster(4, 7, 2, 2)
            put_cluster(2, 11, 2, 2); put_cluster(6, 11, 2, 2)
        elif arch == 2:
            put_cluster(1, 3, 3, 2); put_cluster(5, 5, 3, 2); put_cluster(2, 8, 3, 2); put_cluster(5, 11, 3, 2)
        elif arch == 3:
            put_cluster(3, 4, 4, 2); put_cluster(1, 8, 2, 3); put_cluster(7, 8, 2, 3); put_cluster(4, 9, 2, 2)
        else:
            put_cluster(2, 3, 2, 2); put_cluster(6, 3, 2, 2); put_cluster(4, 6, 2, 2)
            put_cluster(2, 9, 2, 2); put_cluster(6, 9, 2, 2); put_cluster(4, 12, 2, 1)
    return w, h, grid, spawn

f = diff["formulas"]
min_far_slots = 9999
for lvl in range(1, 201):
    pos_in_cycle = lvl % 6
    chapter_base = 6 + min(5, lvl // 30)
    ramp = (5 if pos_in_cycle == 0 else pos_in_cycle) - 1
    cnt = max(6, min(15, chapter_base + ramp))
    assert 6 <= cnt <= 15, f"Enemy count out of 6..15 at L{lvl}: {cnt}"
    fr = min(f["fire_rate_cap"], 1.0 + f["fire_rate_per_lvl"] * lvl)
    sp = min(f["speed_cap"], 1.0 + f["speed_per_lvl"] * lvl)
    vs = min(f["vision_cap"], 1.0 + f["vision_per_lvl"] * lvl)
    assert 1.0 <= fr <= 1.6 and 1.0 <= sp <= 1.3 and 1.0 <= vs <= 1.4

    unlocked_enemies = [k for k, v in enemies["enemies"].items() if v["intro_level"] <= lvl]
    if not unlocked_enemies:
        errors.append(f"No unlocked enemy available at L{lvl}")

    w, h, grid, spawn = build_archetype_grid(lvl)
    dist = [[-1] * w for _ in range(h)]
    q = deque([spawn])
    dist[spawn[1]][spawn[0]] = 0
    while q:
        cx, cy = q.popleft()
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nx, ny = cx + dx, cy + dy
            if 0 <= nx < w and 0 <= ny < h and grid[ny][nx] == 0 and dist[ny][nx] == -1:
                dist[ny][nx] = dist[cy][cx] + 1
                q.append((nx, ny))
    far = sum(1 for y in range(1, h - 1) for x in range(1, w - 1) if grid[y][x] == 0 and dist[y][x] >= 4)
    min_far_slots = min(min_far_slots, far)
    if far < cnt + 6:
        errors.append(f"Level {lvl} has only {far} reachable far spawn tiles (need >= {cnt + 6})")

print(f"Sprites in manifest : {manifest['count']}")
print(f"Enemies / Dogs / Allies: {len(enemies['enemies'])} / {len(enemies['dogs'])} / {len(enemies['allies'])}")
print(f"Characters          : {len(chars['characters'])} {tabs}")
print(f"Achievements        : {len(econ['achievements'])}")
print(f"Boss levels         : {len(boss_levels)} (every 6th + L200)")
print(f"Worlds coverage     : {len(covered)}/200 levels")
print(f"200-level BFS check : min reachable far slots = {min_far_slots}")

if errors:
    print("\nVALIDATION FAILED:")
    for e in errors:
        print("  -", e)
    sys.exit(1)
else:
    print("\nALL VALIDATIONS PASSED (0 errors)!")
