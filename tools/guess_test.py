#!/usr/bin/env python3
"""Can the bank be passed without knowing system design? Trains a bag-of-words guesser on all other problems and
plays it on the one held out. Accuracy well above chance means wording gives answers away.
This covers wording only. CoreTest.answersFollowNoPattern covers position and order."""
import glob, math, re, random, collections as C
rows = C.defaultdict(list)  # kind -> [(problem, [(text, right)])]
for f in glob.glob('content/*.txt'):
    pid = None; multi = C.defaultdict(list)
    for l in open(f):
        l = l.strip()
        if l.startswith('@'): pid = l.split(' ', 1)[1].split('|')[0].strip()
        k, _, v = l.partition(': '); t = v.split(' :: ')[0]
        if k in ('ask+', 'ask-', 'fr+', 'fr-', 'nfr+', 'nfr-', 'bn+', 'bn-', 'crux', 'crux-'): multi[pid, k.rstrip('+-')].append((t, k in ('crux',) or k.endswith('+')))
        if k == 'break': q = t.split(' | '); rows['break'].append((pid, [(x, i == 0) for i, x in enumerate(q[1:])]))
        if k == 'pivot': fact, a = t.split(' | '); rows['pivot'].append((pid, [(fact + ' @' + x, x == a) for x in ('keep', 'patch', 'backtrack')]))
    for (p, k), o in multi.items(): rows[k].append((p, o))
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
