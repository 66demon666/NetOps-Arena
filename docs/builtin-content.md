# Built-in content format

One file per topic, `<topic id>.txt`, listed in `index.txt`. Blocks start with `=== `.

    === topic            domain, tier (1..3), title, short, about, needs (topic ids), protocol
    === intro            the situation the lesson starts from
    === step 2 Title     lesson step; the number is its level (1 Junior, 2 Middle, 3 Senior)
    markdown body        headings, lists, tables, code, callouts and the diagrams of LessonVisuals.kt
    @q question => answer | another accepted answer ## explanation
    @pair left == right
    @order question :: first ;; second ;; third ## explanation
    === points           key points, one per line
    === cli              command cheat sheet
    === sources          one per line
    === guide man_id sc  cheat sheet: article id, optional device anatomy scenario, then a summary line
    @fault symptom => command => what it means
    @num a fact worth remembering
    === task id 2 3      task id, difficulty (1..3), optional lesson step it checks
    title: / text: / cli: / hint: / why: / ref:
    answer: a | b        typed answer with its accepted forms
    order:               steps in the right order, one per line (shown shuffled)
    pairs:               left == right, one per line
    hops:                label / role, one per line; `!` marks the faulty one

Languages: `builtin` holds Russian, `builtin-en` English. Both have the same files, blocks, ids and lines in the same order;
only the texts differ. `TranslationTest` compares them.

Rules:
- Change both languages at once.
- Never change or reuse a topic or task id: progress, bookmarks and user edits are stored by id.
- Add new lesson steps at the end or accept that a passed step keeps its mark for the new text.
- A task gives symptoms and evidence; its text, hint and title must not name the answer.
