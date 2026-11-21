"""Round 1058: pick deck pairs for the misplay hunt from the decks the TFR plane's enemies use.

pick_pairs.py <res root> <out dir> [seed]
Writes:
  decks.tsv        every enemy deck: path, enemies using it, counterspells (instants that counter a spell) in it
                   (round 1071: a tier-family enemy counts as using its adept tier deck, not its enemies.json deck)
  pairs-wide.txt   200 random pairs (any two enemy decks), seed fixed
  pairs-counter.txt 120 pairs: a deck with 3+ counterspells against a random non-counter deck
Counterspell = a card script with an SP$ Counter (or AB$ Counter) whose TargetType includes Spell.
"""
import json, os, random, re, sys
from collections import defaultdict

res, out = sys.argv[1], sys.argv[2]
seed = int(sys.argv[3]) if len(sys.argv) > 3 else 1058
plane = os.path.join(res, 'adventure', 'The Forsaken Realms')
enemies = json.load(open(os.path.join(plane, 'world', 'enemies.json'), encoding='utf-8'))
# Round 1071: a tier-family enemy (round 642, world/enemy_tiers.json) never plays its enemies.json decks: the game swaps
# in its family's tier decks (EnemyTiers.applyCatalog: the enemy's name is in the table, its deck count matches, its tier
# is Common, Uncommon or Rare). Pick the adept (middle) tier deck in place of each base deck, so every seat is a deck a
# player can meet; before this, about 40% of the gate's seats were base decks no enemy is dealt.
tiers_path = os.path.join(plane, 'world', 'enemy_tiers.json')
tiers = json.load(open(tiers_path, encoding='utf-8')) if os.path.exists(tiers_path) else {}
ADEPT = 1  # the tier columns: apprentice (Common), adept (Uncommon), master (Rare)
users = defaultdict(list)
mapped = 0
for e in enemies:
    decks = e.get('deck', []) or []
    fam = tiers.get(e.get('name'))
    if fam and len(fam['decks']) == len(decks) and str(e.get('tier', '')).lower() in ('common', 'uncommon', 'rare'):
        decks = [row[ADEPT] for row in fam['decks']]
        mapped += 1
    for d in decks:
        if d.endswith('.dck'):
            users[d].append(e.get('name', '?'))

# counterspells in the card pool
counters = set()
cf = os.path.join(res, 'cardsfolder')
for root, _, files in os.walk(cf):
    for f in files:
        if not f.endswith('.txt'):
            continue
        try:
            t = open(os.path.join(root, f), encoding='utf-8', errors='replace').read()
        except OSError:
            continue
        if re.search(r'^A:SP\$ Counter\b.*TargetType\$ [^|]*Spell', t, re.M):
            m = re.search(r'^Name:(.*)$', t, re.M)
            if m:
                counters.add(m.group(1).strip())

def deck_cards(path):
    cards = []
    sec = None
    for line in open(path, encoding='utf-8', errors='replace'):
        line = line.strip()
        if line.startswith('['):
            sec = line.lower()
            continue
        if sec in ('[main]',) and line and line[0].isdigit():
            n, rest = line.split(' ', 1)
            cards.append((int(n), rest.split('|')[0].strip()))
    return cards

rows = []
for d in sorted(users):
    p = os.path.join(plane, d)
    if not os.path.exists(p):
        continue
    cs = deck_cards(p)
    nc = sum(n for n, c in cs if c in counters)
    rows.append((d, users[d], nc, [c for n, c in cs if c in counters]))

os.makedirs(out, exist_ok=True)
with open(os.path.join(out, 'decks.tsv'), 'w', encoding='utf-8') as w:
    w.write('deck\tenemies\tcounters\tcounter_cards\n')
    for d, u, nc, cc in rows:
        w.write(f'{d}\t{len(u)}\t{nc}\t{";".join(sorted(set(cc)))}\n')

rnd = random.Random(seed)
decks = [r[0] for r in rows]
pre = 'The Forsaken Realms/'
with open(os.path.join(out, 'pairs-wide.txt'), 'w', encoding='utf-8') as w:
    for _ in range(200):
        a, b = rnd.sample(decks, 2)
        w.write(f'{pre}{a} | {pre}{b}\n')
cdecks = [r[0] for r in rows if r[2] >= 3]
plain = [r[0] for r in rows if r[2] == 0]
with open(os.path.join(out, 'pairs-counter.txt'), 'w', encoding='utf-8') as w:
    for _ in range(120):
        w.write(f'{pre}{rnd.choice(cdecks)} | {pre}{rnd.choice(plain)}\n')
print(f'{mapped} tier-family enemies mapped to their adept deck; {len(rows)} enemy decks; {len(counters)} counterspells in the pool; '
      f'{sum(1 for r in rows if r[2] > 0)} decks hold one or more, {len(cdecks)} hold 3+')
