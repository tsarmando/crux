#!/usr/bin/env python3
"""Can the multiple-choice cards be passed without knowing system design? Trains a bag-of-words guesser on all other
problems and plays it on the one held out. Accuracy well above chance means wording gives answers away. Run with -v
to see which walkthrough decisions can be solved by matching words.
This covers wording only. CoreTest.answersFollowNoPattern covers position and order."""
import glob, math, re, sys, collections as C
rows = C.defaultdict(list)  # kind -> [(problem, [(text, right)])]
for f in glob.glob('content/*.txt'):
    pid = None
    for l in open(f):
        l = l.strip()
        if l.startswith('@'): pid = l.split(' ', 1)[1].split('|')[0].strip()
        k, _, v = l.partition(': '); t = v.split(' :: ')[0]
        if k == 'break': q = t.split(' | '); rows['break'].append((pid, [(x, i == 0) for i, x in enumerate(q[1:])]))
        if k == 'pivot': fact, a = t.split(' | '); rows['pivot'].append((pid, [(fact + ' @' + x, x == a) for x in ('keep', 'patch', 'backtrack')]))
def feats(t):
    if '@' in t: s, a = t.rsplit(' @', 1); return [w + '@' + a for w in re.findall(r"[a-z']+", s.lower())] + ['@' + a]
    w = re.findall(r"[a-z']+", t.lower()); return w + ['len%d' % (len(t) // 15), 'comma' if ',' in t else 'nocomma']
for kind, qs in sorted(rows.items()):
    ok = n = base = 0
    for pid, opts in qs:
        c = {True: C.Counter(), False: C.Counter()}
        for p2, o2 in qs:
            if p2 != pid:
                for t, r in o2: c[r].update(set(feats(t)))
        tot = {r: sum(c[r].values()) for r in c}
        sc = lambda t: sum(math.log((c[True][w] + .5) / (tot[True] + 200)) - math.log((c[False][w] + .5) / (tot[False] + 200)) for w in set(feats(t)))
        k = sum(r for _, r in opts); top = sorted(opts, key=lambda o: -sc(o[0]))[:k]
        ok += sum(r for _, r in top); n += k; base += k * k / len(opts)
    print(f'{kind:6} guesser {100*ok/n:3.0f}%   chance {100*base/n:3.0f}%   ({len(qs)} cards)')


# --- Guided in stages: guessers that match words, pick the longest option, or learn the writer's habits ---
STOP = set("the a an of to and it is that in for with by so all they them its their be on or if you your do does don't not no what when where how who which are has have was were can may i we us our at as from into than then there this these those one only just about up out any more some it's isn't that's what's".split())
def stems(t): return {w[:5] for w in re.findall(r"[a-z0-9']+", t.lower()) if w not in STOP}
def overlap(a, b): return len(stems(a) & stems(b))
def top(scores, right):  # chance of being right when ties are broken at random
    m = max(scores); best = [i for i, x in enumerate(scores) if x == m]; return sum(i in right for i in best) / len(best)
W = []
for f in sorted(glob.glob('content/walks-*.txt')):
    for l in open(f):
        l = l.strip(); k, _, v = l.partition(': '); v = re.sub(r'( #[a-z0-9-]+)+$', '', v)
        if l.startswith('@walk'): W.append(dict(id=l.split()[1], ask=[], dec=[], chg=[]))
        elif k == 'ask': W[-1]['ask'].append([x.strip() for x in v.split('|')])
        elif k == 'open': x = [x.strip() for x in v.split('|')]; W[-1]['dec'].append(dict(id=x[0], open=x[1], by=x[2].split(), built=x[3], picks=[]))
        elif k == 'pick': t, o = v[2:].split(' :: '); W[-1]['dec'][-1]['picks'].append((t, v[0] == '+'))
        elif k == 'change': t, e = v.split(' :: '); W[-1]['chg'].append((t, [x.split(' = ')[0].strip() for x in e.split(';;')]))
def report(name, hits, chance): print(f'{name:58} {100*sum(hits)/len(hits):3.0f}%   chance {100*sum(chance)/len(chance):3.0f}%   ({len(hits)})')
bad = C.defaultdict(list)
h, c = [], []
for w in W:
    for d in w['dec']:
        r = top([overlap(d['open'], a[3]) for a in w['ask']], [i for i, a in enumerate(w['ask']) if a[0] in d['by']]); h.append(r); c.append(len(d['by']) / len(w['ask']))
        if r == 1: bad['note'].append(f"{w['id']}: {d['open']}")
print(); report('note that settles it, by matching words', h, c)
h, c = [], []
for w in W:
    notes = {a[0]: a[3] for a in w['ask']}
    for d in w['dec']:
        r = top([overlap(notes[d['by'][0]], t) for t, _ in d['picks']], [i for i, x in enumerate(d['picks']) if x[1]]); h.append(r); c.append(1 / len(d['picks']))
        if r == 1: bad['pick'].append(f"{w['id']}: {d['open']} | {notes[d['by'][0]]} | {[t for t, ok in d['picks'] if ok][0]}")
report('option, by matching words with that note', h, c)
D = [(w, d) for w in W for d in w['dec']]
report('option, by taking the longest', [top([len(t) for t, _ in d['picks']], [i for i, x in enumerate(d['picks']) if x[1]]) for w, d in D], [1 / len(d['picks']) for w, d in D])
report('option, by taking the shortest', [top([-len(t) for t, _ in d['picks']], [i for i, x in enumerate(d['picks']) if x[1]]) for w, d in D], [1 / len(d['picks']) for w, d in D])
def learn(sets):  # leave one problem out: [(problem, [(text, right)])]
    hits, base = [], []
    for pid, o in sets:
        n = {True: C.Counter(), False: C.Counter()}
        for p2, o2 in sets:
            if p2 != pid:
                for t, r in o2: n[r].update(set(feats(t)))
        tot = {r: sum(n[r].values()) for r in n}
        sc = lambda t: sum(math.log((n[True][x] + .5) / (tot[True] + 200)) - math.log((n[False][x] + .5) / (tot[False] + 200)) for x in set(feats(t)))
        k = sum(r for _, r in o); best = sorted(o, key=lambda x: -sc(x[0]))[:k]
        hits.append(sum(r for _, r in best) / k); base.append(k / len(o))
    return hits, base
report("option, by learning how right ones are written", *learn([(w['id'], d['picks']) for w, d in D]))
used = [(w['id'], [(a[1], any(a[0] in d['by'] for d in w['dec'])) for a in w['ask']]) for w in W]
report("questions that matter, by learning how they're written", *learn(used))
one = [(w, t, e) for w in W for t, e in w['chg'] if len(e) == 1 and e[0] != 'none']
report('decision that one change breaks, by matching words', [top([overlap(t, d['built']) for d in w['dec']], [i for i, d in enumerate(w['dec']) if d['id'] in e]) for w, t, e in one], [1 / len(w['dec']) for w, t, e in one])
if '-v' in sys.argv:
    for k, v in bad.items(): print(f'\n{k}: given away by words'); print('\n'.join('  ' + x for x in v))
