# Bank format

Plain text, parsed by `core/.../Parser.kt`. `./gradlew :core:test` checks all of it. One `key: value` per line, `//` for comments,
`::` separates text from its explanation, `|` separates options (first option after the question is the right one), and `#tag` links a concept.

    @concept id | Name | group          signal, problem, fix, cost, ask (one line each)
    @quick id | Title | Domain          prompt, crux: answer :: why #tags, crux-: wrong :: why (2+), ask
    @problem id | Title | Domain | 1-3
    prompt: / take: / need: #tags       need lists the problem's concepts, most important first
    crux: right :: why                  crux-: tempting :: why not (3)
    ask+: question :: answer. So ...    ask-: question :: why it changes nothing
    fr+ fr- nfr+ nfr- bn+ bn-           '-' lines and bn+ take ':: why'
    data: API calls :: records and keys :: watch out for
    est: question | right | wrong | wrong | wrong :: working
    break: question | right | wrong | wrong | wrong :: why #tag
    duel: A | B :: situation => A: why ;; situation => B: why #tag
                                        (each situation becomes its own card, answered out loud)
    pivot: new fact | keep, patch or backtrack :: why
    stage: goal | client>service>sql/kv, queue*rep>worker | hint

    @page problem-id                    the one-pager; one per problem
    bg: / cost:                         background, what the design gives up
    hard: a ;; b ;; c                   soft: and how: work the same way
    draw: c=client Label; k=kv*rep Label
    link: c>k                           arrows between those boxes, space separated
    alt: chosen | alternative | why it lost      (3+)
    num: / fail: what | answer          optional extras

    @walk problem-id                    guided in stages (trial)
    goal: / time:                       the interviewer's vague sentence, how many questions fit
    ask: id | question | reply | note   a fact. If no decision uses it, it's a decoy (3+ needed)
    open: id | what's open | fact ids | result as a full sentence #tag
    pick: + option :: what happens      3+ under each 'open', one '+' and the rest '-'
    change: new fact :: decision = what changes ;; decision = ...    or 'none = why everything holds' #tag

Stages: `a>b` means a path of arrows from a to b (other boxes may sit between), `a/b` means either, `*rep` replicated, `*shard` sharded.
Part names are in `Graph.kt`. Changing the text of an est, break, duel or pivot question resets its progress.
