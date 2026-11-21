"""TFR round 1062: the AI regression gate's report. Reads a gate work folder (ai_gate.sh), prints the diff table of the
base build against the new build, and the verdict.

gate_report.py <work dir> [--thresholds thresholds.json] [--wall seconds] [--base-name s] [--new-name s]
Exit: 0 PASS, 1 FAIL, 2 the run itself is broken (a build played under 90% of the games).

What it reads, per build (<work>/<base|new>/runs/<n>.out and runs/<n>/results.tsv, findings.tsv), from round 1058's
hunt (notes/r1058/tools/analyze.py):
- games, draws, mean turns, mean seconds a game, games stopped at the cap
- stock 999-pass loops ("AI looped too much", keyed by the looping ability's text) and [TFR-LoopBreak] lines
- exceptions: every "Caused by:" (and "Exception in thread") keyed by its class, its top frame and the first forge.ai
  frame under it (methods, no line numbers, so a merge's line shifts do not make a "new" kind)
- Flat MC vetoes by kind (reason@site, -Dflatmc.veto=true; a build with no veto log shows none)
- [TFR-AiRule] / [TFR-AiFix] counts
- hold streaks: a castable sorcery-speed card kept at the end of 3 or more own turns in a row
- critic flags after round 1022's false-positive filters (SUICIDE_ATTACK, NO_BLOCK_DIES, MISSED_LETHAL, WEAK_TARGET)
Fails: any exception kind new in the new build, any loop new in the new build, a veto kind or the hold streaks rising past
thresholds.json (holds fail past max(base x factor + abs, floor); past base x factor + abs alone is a warning, round
1071). The rest is shown for the reader, not judged.
"""
import argparse, json, os, re, sys
from collections import Counter, defaultdict

ap = argparse.ArgumentParser()
ap.add_argument('work')
ap.add_argument('--thresholds', default=os.path.join(os.path.dirname(os.path.abspath(__file__)), 'thresholds.json'))
ap.add_argument('--wall', type=int, default=0)
ap.add_argument('--games', type=int, default=0)
ap.add_argument('--base-name', default='base')
ap.add_argument('--new-name', default='new')
args = ap.parse_args()
TH = json.load(open(args.thresholds, encoding='utf-8'))


def read_tsv(p):
    if not os.path.exists(p):
        return []
    lines = open(p, encoding='utf-8', errors='replace').read().splitlines()
    if not lines:
        return []
    head = lines[0].split('\t')
    return [dict(zip(head, l.split('\t'))) for l in lines[1:] if l.strip()]


def frame_key(frame):
    # "\tat forge.ai.ComputerUtilAbility.paysOffFor(ComputerUtilAbility.java:193)" -> "forge.ai.ComputerUtilAbility.paysOffFor"
    m = re.match(r'\s*at (?:[\w.]+/)?([\w.$<>]+)\(', frame)
    return m.group(1) if m else frame.strip()[:80]


class Build:
    def __init__(self, d):
        self.d = d
        self.info = open(os.path.join(d, 'build.txt'), encoding='utf-8', errors='replace').read().strip() \
            if os.path.exists(os.path.join(d, 'build.txt')) else '?'
        self.res, self.fnd = [], []
        self.loops, self.loop_games = Counter(), defaultdict(set)
        self.loopbreak = Counter()
        self.exc, self.exc_games, self.exc_ex = Counter(), defaultdict(set), {}
        self.veto = Counter()
        self.rules = Counter()
        self.stopped = 0
        self.skipped = 0
        self.detector_err = 0
        self.jobs_ok = 0
        runs = os.path.join(d, 'runs')
        outs = sorted(f for f in os.listdir(runs) if f.endswith('.out')) if os.path.isdir(runs) else []
        for o in outs:
            self.res += read_tsv(os.path.join(runs, o[:-4], 'results.tsv'))
            self.fnd += [dict(f, job=o[:-4]) for f in read_tsv(os.path.join(runs, o[:-4], 'findings.tsv'))]
            self.read_out(os.path.join(runs, o))
        self.n = len(self.res)

    def read_out(self, p):
        lines = open(p, encoding='utf-8', errors='replace').read().splitlines()
        gid = '_pre'
        for i, l in enumerate(lines):
            m = re.match(r'=== BEGIN (\S+)', l)
            if m:
                gid = m.group(1)
                continue
            if l.startswith('GATE done'):
                self.jobs_ok += 1
            elif l.startswith('GATE skip'):
                self.skipped += 1
            elif l.startswith('GATE detector error'):
                self.detector_err += 1
            elif ' stopped: ' in l and re.match(r'g\d+ stopped', l):
                self.stopped += 1
            if 'AI looped too much' in l:
                k = l.split('looped too much with:', 1)[-1].strip()[:90]
                self.loops[k] += 1
                self.loop_games[k].add(gid)
            if '[TFR-LoopBreak]' in l:
                k = re.sub(r'\d+', 'N', l.split('[TFR-LoopBreak]', 1)[1].strip())
                k = re.split(r'[:(]', k, maxsplit=1)[0].strip()[:40]
                self.loopbreak[k] += 1
            if l.startswith('Caused by:') or l.startswith('Exception in thread'):
                cls = re.search(r'([\w.$]+(?:Exception|Error))\b', l)
                cls = cls.group(1) if cls else l[:60]
                top, via = '(no frame)', ''
                for f in lines[i + 1:i + 60]:
                    if not f.startswith('\tat '):
                        break
                    if 'java.base/' in f or '\tat java.' in f or '\tat jdk.' in f:
                        continue
                    if top == '(no frame)':
                        top = frame_key(f)  # the key: class + top frame, no line number
                    if frame_key(f).startswith('forge.ai.'):
                        via = frame_key(f)  # which AI code asked: part of the key, so a new caller is a new kind
                        break
                k = f'{cls} @ {top}' + (f' via {via}' if via and via != top else '')
                self.exc[k] += 1
                self.exc_games[k].add(gid)
                self.exc_ex.setdefault(k, l.strip()[:200])
            m = re.match(r'\[veto\] .*? \| (?:spell|ability|\w+) \| reason=(\S+) \| at=(\S+)', l)
            if m:
                self.veto[f'{m.group(1)}@{m.group(2)}'] += 1
            m = re.match(r'\[TFR-AiRule\] (\S+)( \(shadow\)| stays out| not applied)?', l)
            if m and 'loaded' not in l and 'difficulty=' not in l:
                self.rules['rule ' + m.group(1) + (m.group(2) or ' fired')] += 1
            m = re.match(r'\[TFR-AiFix\] (\S+)', l)
            if m:
                self.rules['fix ' + m.group(1)] += 1

    def per100(self, v):
        return 100.0 * v / max(1, self.n)

    def holds(self, minlen=3):
        seen = defaultdict(list)
        for f in self.fnd:
            if f['kind'] != 'HELD':
                continue
            for c in f['detail'].split('castable: ', 1)[1].split('; '):
                seen[(f['job'], f['game'], f['player'], re.sub(r' \(\d+\).*$', '', c))].append(int(f['turn']))
        streaks = Counter()
        for (j, g, p, name), ts in seen.items():
            ts.sort()
            run = 1
            for a, b in zip(ts, ts[1:] + [None]):
                if b is not None and b - a == 2:
                    run += 1
                    continue
                if run >= minlen:
                    streaks[name] += 1
                run = 1
        return streaks

    def critic(self):
        out = Counter()
        for f in self.fnd:
            k, d = f['kind'], f['detail']
            if k not in ('SUICIDE_ATTACK', 'NO_BLOCK_DIES', 'MISSED_LETHAL', 'WEAK_TARGET'):
                continue
            if k == 'SUICIDE_ATTACK' and re.search(r'\[[^\]]*(token|deathtrigger|undying|mustattack|infect|regen|indestructible|combattrigger)[^\]]*\] dies', d):
                continue
            if k == 'MISSED_LETHAL' and re.search(r'fp \[.+\]', d):
                continue
            if k == 'NO_BLOCK_DIES' and 'menace' in d:
                continue
            out[k] += 1
        return out


B = Build(os.path.join(args.work, 'base'))
N = Build(os.path.join(args.work, 'new'))
fails, warns = [], []
row = lambda *c: print('| ' + ' | '.join(str(x) for x in c) + ' |')

print(f'# AI gate report\n')
print(f'- base: `{args.base_name}` ({B.info})')
print(f'- new: `{args.new_name}` ({N.info})')
if args.wall:
    print(f'- wall time: {args.wall // 60} min {args.wall % 60} s for both builds')
print()

broken = []
for name, b in (('base', B), ('new', N)):
    want = (args.games or TH['games']) - 2 * b.skipped
    if b.n < 0.9 * want:
        broken.append(f'{name} played {b.n} of {want} games ({b.jobs_ok} of 8 jobs finished; see {b.d}\\runs\\*.out)')

print('## Games\n')
row('', 'base', 'new')
row('---', '---', '---')
mean = lambda b, k: sum(float(g[k]) for g in b.res) / max(1, b.n)
row('games', B.n, N.n)
row('pairs skipped (deck missing)', B.skipped, N.skipped)
row('draws', sum(g['winner'] == 'draw' for g in B.res), sum(g['winner'] == 'draw' for g in N.res))
row('games stopped at the cap', B.stopped, N.stopped)
row('mean turns', f'{mean(B, "turns"):.1f}', f'{mean(N, "turns"):.1f}')
row('mean s/game', f'{mean(B, "ms") / 1000:.1f}', f'{mean(N, "ms") / 1000:.1f}')
row('stock 999-pass loops (lines / games)', f'{sum(B.loops.values())} / {len(set().union(*B.loop_games.values()) if B.loop_games else set())}',
    f'{sum(N.loops.values())} / {len(set().union(*N.loop_games.values()) if N.loop_games else set())}')
row('[TFR-LoopBreak] lines', sum(B.loopbreak.values()), sum(N.loopbreak.values()))
row('exception traces (Caused by)', sum(B.exc.values()), sum(N.exc.values()))
row('Flat MC vetoes /100 games', f'{B.per100(sum(B.veto.values())):.0f}', f'{N.per100(sum(N.veto.values())):.0f}')
row('[TFR-AiRule]/[TFR-AiFix] lines', sum(B.rules.values()), sum(N.rules.values()))
hb, hn = B.holds(), N.holds()
row('hold streaks (3+ own turns)', sum(hb.values()), sum(hn.values()))
cb, cn = B.critic(), N.critic()
row('critic flags after the FP filters', sum(cb.values()), sum(cn.values()))
row('detector errors', B.detector_err, N.detector_err)
print()

# --- loops: a looping ability the base never looped on is a fail
print('## Stock 999-pass loops\n')
keys = sorted(set(B.loops) | set(N.loops))
if not keys:
    print('none on either build\n')
else:
    row('ability', 'base lines (games)', 'new lines (games)', '')
    row('---', '---', '---', '---')
    for k in keys:
        new = k in N.loops and k not in B.loops
        row(k, f'{B.loops[k]} ({len(B.loop_games[k])})', f'{N.loops[k]} ({len(N.loop_games[k])})', '**NEW**' if new else '')
        if new:
            fails.append(f'new loop: "{k}" ({N.loops[k]} lines in {len(N.loop_games[k])} games)')
    print()
if B.loopbreak or N.loopbreak:
    print('[TFR-LoopBreak] by kind: ' + ', '.join(f'{k} {B.loopbreak[k]} -> {N.loopbreak[k]}' for k in sorted(set(B.loopbreak) | set(N.loopbreak))) + '\n')

# --- exceptions: a kind the base never threw is a fail (min lines in thresholds)
print('## Exceptions (Caused by, by top frame)\n')
keys = sorted(set(B.exc) | set(N.exc), key=lambda k: -(N.exc[k] + B.exc[k]))
if not keys:
    print('none on either build\n')
else:
    row('exception @ top frame via the first forge.ai frame', 'base (games)', 'new (games)', '', 'first line')
    row('---', '---', '---', '---', '---')
    for k in keys:
        new = k not in B.exc and N.exc[k] >= TH['exception_new_min_lines']
        row(k, f'{B.exc[k]} ({len(B.exc_games[k])})', f'{N.exc[k]} ({len(N.exc_games[k])})', '**NEW**' if new else '',
            (N.exc_ex.get(k) or B.exc_ex.get(k, ''))[:140].replace('|', '/'))
        if new:
            fails.append(f'new exception: {k} ({N.exc[k]} traces in {len(N.exc_games[k])} games)')
        elif k in B.exc and N.exc[k] > TH['exception_rise_factor'] * B.exc[k] + TH['exception_rise_abs']:
            warns.append(f'exception up: {k} {B.exc[k]} -> {N.exc[k]}')
    print()

# --- vetoes: per kind, per 100 games; fail past both the factor and the absolute rise
print('## Flat MC vetoes by kind (per 100 games)\n')
vt = TH['veto']
if not B.veto:
    print('The base build has no veto log (before round 1052): vetoes are shown, not judged.\n')
keys = sorted(set(B.veto) | set(N.veto), key=lambda k: -(N.veto[k] + B.veto[k]))
if keys:
    row('reason@site', 'base', 'new', '')
    row('---', '---', '---', '---')
    for k in keys:
        b, n = B.per100(B.veto[k]), N.per100(N.veto[k])
        bad = bool(B.veto) and n > b * vt['factor'] + vt['abs_per100'] and n - b >= vt['abs_per100']
        row(k, f'{b:.1f}', f'{n:.1f}', '**UP**' if bad else '')
        if bad:
            fails.append(f'veto {k} up: {b:.1f} -> {n:.1f} per 100 games (limit {b * vt["factor"] + vt["abs_per100"]:.1f})')
    print()

# --- holds
print('## Hold streaks (a castable sorcery-speed card kept 3+ own turns in a row)\n')
ht = TH['holds']
sb, sn = sum(hb.values()), sum(hn.values())
# Round 1071: one 400-game run of a single build reads anywhere from 36 to 73 streaks (round 1064's seed check), so
# base x factor + abs alone fails on noise. Fail only past max(base x factor + abs, floor); past base x factor + abs
# but under the floor, warn.
rise = sb * ht['factor'] + ht['abs']
limit = max(rise, ht.get('floor', 0))
mark = ' **UP**' if sn > limit else (' (warning: past base x factor + abs)' if sn > rise else '')
print(f'base {sb}, new {sn} (fail limit {limit:.0f} = max(base x{ht["factor"]} + {ht["abs"]}, '
      f'{ht.get("floor", 0)}))' + mark + '\n')
if sn > limit:
    fails.append(f'hold streaks up: {sb} -> {sn} (limit {limit:.0f})')
elif sn > rise:
    warns.append(f'hold streaks up: {sb} -> {sn} (past base x{ht["factor"]} + {ht["abs"]} = {rise:.0f}, '
                 f'under the fail limit {limit:.0f})')
for name in sorted(set(hb) | set(hn), key=lambda k: -(hn[k] + hb[k]))[:15]:
    print(f'- {name}: {hb[name]} -> {hn[name]}')
print()

# --- the rest: shown, not judged
print('## TFR rule and fix lines (shown, not judged)\n')
row('line', 'base', 'new')
row('---', '---', '---')
for k in sorted(set(B.rules) | set(N.rules)):
    row(k, B.rules[k], N.rules[k])
print()
print('## Critic flags after round 1022\'s false-positive filters (shown, not judged)\n')
row('kind', 'base', 'new')
row('---', '---', '---')
for k in ('SUICIDE_ATTACK', 'NO_BLOCK_DIES', 'MISSED_LETHAL', 'WEAK_TARGET'):
    row(k, cb[k], cn[k])
    if cn[k] > cb[k] * TH['critic_warn_factor'] + TH['critic_warn_abs']:
        warns.append(f'critic {k} up: {cb[k]} -> {cn[k]}')
print()

print('## Verdict\n')
for w in warns:
    print(f'- warning: {w}')
if broken:
    for b in broken:
        print(f'- **BROKEN**: {b}')
    print('\n**GATE BROKEN** - the run did not finish; no verdict.')
    sys.exit(2)
for f in fails:
    print(f'- **FAIL**: {f}')
if fails:
    print('\n**GATE FAIL** - report each line to the user with the merge conflicts, before packaging.')
    sys.exit(1)
print('\n**GATE PASS**')
sys.exit(0)
