"""TFR round 1067: the players' duel decks from shared logs, as .dck files a bench can load.

Since round 1067 a log holds a [TFR-PlayerDeck] line (the player's deck as card names and counts, printed before a
[TFR-Duel] line when the deck is not the one last printed that launch) and every [TFR-Duel] line ends in deck=<hash>.
This script reads any mix of log zips, .log files and folders, writes one player-<hash>.dck per distinct deck, and an
index.tsv with each deck's duels, wins and losses, so a bench (dev-tools/ai-gate/GateHarness.java) can play the AI
against the decks players really bring. Read only on its inputs: it never moves, changes or deletes a log.

Usage:
    python -I player_decks.py OUT_DIR [zips, logs or folders ...]       # default input: Screenshots\\LOG + forge.log
    python -I player_decks.py OUT_DIR ... --since 20261121              # only logs dated on or after (from the name)

The line (forge-gui-mobile/src/forge/adventure/util/PlayerDeckLog.java):
    [TFR-PlayerDeck] deck=1a2b3c4d main=60 sideboard=2 | Main: 4 Lightning Bolt; 20 Mountain | Sideboard: 2 Negate
Sections are separated by " | ", cards by "; ", a section's name is its .dck header. Card names hold ": " and ", "
but never " | " or "; ". The hash is checked again here (SHA-1 of the part after the first " | ", 8 hex digits).

Watched duels (deck=-: the AI played the player's seat) are left out. A duel whose deck line is not in the read logs
(a log that starts mid-launch) counts in index.tsv with no file. The same duel seen in two logs counts once.
"""
import argparse
import hashlib
import os
import re
import sys
import zipfile
from collections import defaultdict

DEFAULT_ZIPS = r"C:\Users\User\Pictures\Screenshots\LOG"
DEFAULT_LOG = os.path.join(os.environ.get("APPDATA", ""), "ForsakenRealms", "forge.log")
DATE = re.compile(r"(20\d{6})")
FIELD = re.compile(r'(\w+)=("[^"]*"|\S+)')
ENTRY = re.compile(r"^(\d+) (.+)$")


def sources(paths):
    """Yields (label, date or None, text) for every log in the given zips, logs and folders."""
    for p in paths:
        if os.path.isdir(p):
            for name in sorted(os.listdir(p)):
                if name.lower().endswith((".zip", ".log")):
                    yield from sources([os.path.join(p, name)])
            continue
        if not os.path.isfile(p):
            print(f"(skipped, not found: {p})", file=sys.stderr)
            continue
        base = os.path.basename(p)
        if p.lower().endswith(".zip"):
            try:
                with zipfile.ZipFile(p) as z:
                    for info in z.infolist():
                        if info.filename.lower().endswith(".log"):
                            m = DATE.search(base) or DATE.search(info.filename)
                            yield (f"{base}:{info.filename}", m.group(1) if m else None,
                                   z.read(info).decode("utf-8", errors="replace"))
            except zipfile.BadZipFile:
                print(f"(skipped, bad zip: {p})", file=sys.stderr)
        else:
            with open(p, encoding="utf-8", errors="replace") as f:
                text = f.read()
            m = DATE.search(base)
            yield base, m.group(1) if m else None, text


def parse_deck_line(line):
    """'[TFR-PlayerDeck] deck=h main=60 | Main: 4 A; ...' -> (hash, {section: [(count, name)]}, hash_ok)."""
    head, sep, body = line.partition(" | ")
    if not sep:
        return None
    h = dict(FIELD.findall(head)).get("deck")
    sections = {}
    for part in body.split(" | "):
        name, sep, cards = part.partition(": ")
        if not sep:
            return None
        entries = []
        for c in cards.split("; "):
            m = ENTRY.match(c.strip())
            if not m:
                return None
            entries.append((int(m.group(1)), m.group(2)))
        sections[name] = entries
    ok = hashlib.sha1(body.encode("utf-8")).hexdigest()[:8] == h
    return h, sections, ok


def dck_text(h, sections):
    out = ["[metadata]", f"Name=player-{h}"]
    for name, entries in sections.items():
        out.append(f"[{name}]")
        out.extend(f"{n} {card}" for n, card in entries)
    return "\n".join(out) + "\n"


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("out", help="folder for the .dck files and index.tsv (created)")
    ap.add_argument("paths", nargs="*", help="zips, .log files or folders (default: the LOG folder and forge.log)")
    ap.add_argument("--since", help="only logs dated on or after YYYYMMDD")
    a = ap.parse_args()
    paths = a.paths or [DEFAULT_ZIPS, DEFAULT_LOG]
    os.makedirs(a.out, exist_ok=True)

    decks = {}  # hash -> sections
    bad = 0
    stats = defaultdict(lambda: {"duels": 0, "won": 0, "lost": 0, "draw": 0, "players": set()})
    seen_text, seen_duel = set(), set()
    for label, date, text in sources(paths):
        if a.since and date and date < a.since:
            continue
        th = hashlib.sha1(text.encode("utf-8", errors="replace")).hexdigest()
        if th in seen_text:
            continue
        seen_text.add(th)
        m = re.match(r"tfr1-([0-9a-f]+)-", label)
        player = m.group(1) if m else "local"
        launch = 0
        for line in text.splitlines():
            i = line.find("[TFR-")
            if i < 0:
                continue
            line = line[i:]
            if line.startswith("[TFR-Session] start "):
                launch += 1
            elif line.startswith("[TFR-PlayerDeck] "):
                p = parse_deck_line(line)
                if p is None or not p[2]:
                    bad += 1
                    continue
                decks.setdefault(p[0], p[1])
            elif line.startswith("[TFR-Duel] ") and line.split(" ", 2)[1] in ("won", "lost", "draw"):
                f = dict(FIELD.findall(line))
                h = f.get("deck")
                if h is None or h == "-":
                    continue  # before round 1067, or a watched duel
                key = (player, launch, line)
                if key in seen_duel:
                    continue
                seen_duel.add(key)
                s = stats[h]
                s["duels"] += 1
                s[line.split(" ", 2)[1]] += 1
                s["players"].add(player)

    for h, sections in decks.items():
        with open(os.path.join(a.out, f"player-{h}.dck"), "w", encoding="utf-8", newline="\n") as f:
            f.write(dck_text(h, sections))
    rows = sorted(set(decks) | set(stats), key=lambda h: (-stats[h]["duels"], h))
    with open(os.path.join(a.out, "index.tsv"), "w", encoding="utf-8", newline="\n") as f:
        f.write("deck\tmain\tduels\twon\tlost\tdraw\tplayers\tfile\n")
        for h in rows:
            s = stats[h]
            main_n = sum(n for n, _ in decks[h].get("Main", [])) if h in decks else ""
            fn = f"player-{h}.dck" if h in decks else ""
            f.write(f"{h}\t{main_n}\t{s['duels']}\t{s['won']}\t{s['lost']}\t{s['draw']}\t{len(s['players'])}\t{fn}\n")
    known = [h for h in rows if h != "?"]
    print(f"{len(decks)} decks written to {a.out}; {len(known)} distinct deck hashes in "
          f"{sum(stats[h]['duels'] for h in known)} duels from {len({p for h in known for p in stats[h]['players']})} "
          f"players; {sum(1 for h in known if h not in decks)} hashes with no deck line in these logs"
          + (f"; {bad} deck lines unreadable or failing the hash check" if bad else ""))


if __name__ == "__main__":
    main()
