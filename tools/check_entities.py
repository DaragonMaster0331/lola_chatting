"""Validates app/src/main/assets/content/entities.json against the engine's rules (not shipped).

  python tools/check_entities.py [--dump FILE]

Checks: schema basics, unique ids, known categories/parents/topics, level and tense values,
lemma-key collisions between entities (the extractor would always pick the first one), forms
that collide with function words or common verbs, and that every follow-up/note renders for
singular and plural mentions. --dump writes every rendered sentence for proofreading.
Exit code 1 on errors; warnings don't fail.
"""
import json
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from morph import ASSETS, SLOT, Morph, render  # noqa: E402

LEVELS = ["A1", "A2", "B1", "B2", "C1", "C2"]
TENSES = {"past", "present", "future"}
TAGS = {"recent"}
REQUIRED_CATEGORIES = ["sport", "activity", "hobby", "game", "music", "food", "drink", "dish", "country", "city", "place",
                       "landmark", "item", "clothing", "gadget", "person", "job", "problem", "event", "pet", "media", "subject"]
# Verbs so frequent that a single-word form equal to them would hijack ordinary sentences.
COMMON_VERBS = {"be", "have", "do", "go", "get", "make", "take", "see", "watch", "meet", "book", "break", "come", "give",
                "know", "think", "look", "want", "use", "find", "tell", "ask", "work", "feel", "try", "leave", "call",
                "like", "love", "need", "say", "put", "keep", "let", "begin", "show", "hear", "live", "believe", "bring",
                "happen", "sit", "stand", "lose", "pay", "learn", "change", "lead", "understand", "speak", "spend",
                "open", "walk", "win", "buy", "wait", "send", "stay", "fall", "cut", "reach", "kill", "remain", "study"}
# Single-word keys that are acceptable even though they are verbs (the activity itself).
ALLOWED_VERB_KEYS = {"cook", "read", "draw", "paint", "run", "swim", "bake", "dance", "sing", "knit", "sew", "travel", "ski",
                     "surf", "jog", "hike", "skateboard", "garden", "exercise", "walk", "study"}


def level_ok(lv):
    if lv in ("", "*"):
        return True
    parts = lv.split("-")
    return 1 <= len(parts) <= 2 and all(p in LEVELS for p in parts) and LEVELS.index(parts[0]) <= LEVELS.index(parts[-1])


def main():
    dump = None
    if "--dump" in sys.argv:
        dump = sys.argv[sys.argv.index("--dump") + 1]
    m = Morph()
    data = json.load(open(os.path.join(ASSETS, "entities.json"), encoding="utf-8"))
    topics = {t["id"] for t in json.load(open(os.path.join(ASSETS, "topics.json"), encoding="utf-8"))["topics"]}
    lex = json.load(open(os.path.join(ASSETS, "lexicon.json"), encoding="utf-8"))
    stop = {w.lower() for w in lex["stopwords"]}
    errors, warnings, lines = [], [], []

    cats = {c["id"]: c for c in data["categories"]}
    if len(cats) != len(data["categories"]):
        errors.append("duplicate category ids")
    for need in REQUIRED_CATEGORIES:
        if need not in cats:
            errors.append(f"required category missing: {need}")
    for c in data["categories"]:
        if c.get("parent") and c["parent"] not in cats:
            errors.append(f"category {c['id']}: unknown parent {c['parent']}")
        seen, cur = set(), c
        while cur and cur.get("parent"):
            if cur["id"] in seen:
                errors.append(f"category cycle at {c['id']}"); break
            seen.add(cur["id"]); cur = cats.get(cur["parent"])

    def chain(cid):
        out, cur = [], cats.get(cid)
        while cur:
            out.append(cur); cur = cats.get(cur.get("parent"))
        return out

    def check_fq(owner, f):
        if not level_ok(f.get("lv", "*")): errors.append(f"{owner}: bad lv {f.get('lv')}")
        if f.get("tense") and f["tense"] not in TENSES: errors.append(f"{owner}: bad tense {f['tense']}")
        if f.get("tag") and f["tag"] not in TAGS: errors.append(f"{owner}: bad tag {f['tag']}")
        if f.get("tag") == "recent" and f.get("tense") not in (None, "present"):
            errors.append(f"{owner}: 'recent' follow-ups are requested with present tense: {f['t']}")
        if not f["t"].rstrip().endswith("?"): errors.append(f"{owner}: follow-up must be a question: {f['t']}")

    def check_note(owner, n):
        if not level_ok(n.get("lv", "*")): errors.append(f"{owner}: bad lv {n.get('lv')}")
        if n["t"].rstrip().endswith("?"): errors.append(f"{owner}: note must be a statement: {n['t']}")

    for c in data["categories"]:
        for f in c.get("fq", []): check_fq(f"category {c['id']}", f)
        for n in c.get("notes", []): check_note(f"category {c['id']}", n)

    ids, keys = set(), {}
    stats = {"entities": 0, "forms": 0, "fq_rendered": 0}
    per_cat = {}
    for e in data["entities"]:
        stats["entities"] += 1
        eid = e["id"]
        if eid in ids: errors.append(f"duplicate entity id {eid}")
        ids.add(eid)
        if not re.fullmatch(r"[a-z0-9_]+", eid): errors.append(f"entity id should be snake_case: {eid}")
        if e["c"] not in cats: errors.append(f"{eid}: unknown category {e['c']}")
        per_cat[e["c"]] = per_cat.get(e["c"], 0) + 1
        for t in e.get("topics", []):
            if t not in topics: errors.append(f"{eid}: unknown topic {t}")
        for f in e.get("fq", []): check_fq(eid, f)
        for n in e.get("notes", []): check_note(eid, n)
        for tip in e.get("tips", []):
            if tip[:1].isupper() or tip.endswith((".", "!", "?")):
                errors.append(f"{eid}: tips are lowercase base-form phrases without final punctuation: {tip}")
        if e.get("act") and e["act"].split(" ")[0] not in m.verbs:
            warnings.append(f"{eid}: act verb '{e['act'].split(' ')[0]}' is not in lexicon verbs (inflection may be wrong)")
        for form in e["forms"]:
            stats["forms"] += 1
            if form != form.lower(): errors.append(f"{eid}: forms must be lowercase: {form}")
            k = m.key(form)
            if not k: errors.append(f"{eid}: empty form key for '{form}'"); continue
            keys.setdefault(k, [])
            if eid not in keys[k]: keys[k].append(eid)
            if " " not in k:
                if k in stop: errors.append(f"{eid}: form '{form}' is a stopword")
                if k in COMMON_VERBS and k not in ALLOWED_VERB_KEYS:
                    errors.append(f"{eid}: form '{form}' (lemma '{k}') is a very common verb")

        # Render follow-ups and notes for singular and plural mentions.
        defs = [(f, "entity") for f in e.get("fq", [])]
        for cc in chain(e["c"]):
            defs += [(f, cc["id"]) for f in cc.get("fq", [])]
        notes = [(n, "entity") for n in e.get("notes", [])] + [(n, cc["id"]) for cc in chain(e["c"]) for n in cc.get("notes", [])]
        variants = [False] if (e.get("pl") or e.get("proper")) else [False, True]
        rendered_any = False
        lines.append(f"## {eid} [{e['c']}] forms={e['forms']}")
        for plural in variants:
            slots = m.slots(e, plural)
            for f, src in defs:
                r = render(f["t"], slots)
                if r is None: continue
                rendered_any = True
                stats["fq_rendered"] += 1
                meta = "/".join(x for x in [f.get("lv", "*"), f.get("tense", ""), f.get("verb", ""), f.get("tag", "")] if x)
                lines.append(f"  Q{'p' if plural else ''} [{meta}] ({src}) {r}")
            for n, src in notes:
                r = render(n["t"], slots)
                if r is not None:
                    lines.append(f"  N{'p' if plural else ''} [{n.get('lv', '*')}] ({src}) {r}")
        for tip in e.get("tips", []):
            lines.append(f"  T  Maybe you could {tip}.")
        if not rendered_any:
            warnings.append(f"{eid}: no follow-up question renders (focus weight drops to 0.2)")
        # Slots used in entity-specific text must exist for this entity.
        for f in e.get("fq", []) + e.get("notes", []):
            missing = {s for s in SLOT.findall(f["t"])} - set(m.slots(e).keys())
            if missing: errors.append(f"{eid}: own text uses unavailable slots {missing}: {f['t']}")

    for k, owners in keys.items():
        if len(owners) > 1:
            errors.append(f"lemma key '{k}' is shared by {owners} (only the first is ever extracted)")

    print(f"categories={len(cats)} entities={stats['entities']} forms={stats['forms']} rendered follow-ups={stats['fq_rendered']}")
    print("per category: " + ", ".join(f"{k}={v}" for k, v in sorted(per_cat.items())))
    for w in warnings: print("WARN ", w)
    for er in errors: print("ERROR", er)
    if dump:
        with open(dump, "w", encoding="utf-8") as fh:
            fh.write("\n".join(lines) + "\n")
        print(f"rendered sentences -> {dump}")
    print("OK" if not errors else f"{len(errors)} error(s)")
    sys.exit(1 if errors else 0)


if __name__ == "__main__":
    main()
