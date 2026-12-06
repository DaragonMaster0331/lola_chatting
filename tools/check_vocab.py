"""Validates app/src/main/assets/content/vocabulary.json (not shipped).

  python tools/check_vocab.py

Checks unique words (VocabularyCoach indexes single words by lowercase form), CEFR levels,
parts of speech, known topics, coverage of every topic at every level (pickIntroduction draws
from the learner's level and the one above), definition/example formatting for the templates,
and that each example really uses its word (any inflection).
"""
import json
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from morph import ASSETS, Morph  # noqa: E402

LEVELS = ["A1", "A2", "B1", "B2", "C1", "C2"]
POS = {"noun", "verb", "adjective", "adverb", "phrase", "phrasal verb", "idiom", "preposition", "conjunction"}


def main():
    m = Morph()
    words = json.load(open(os.path.join(ASSETS, "vocabulary.json"), encoding="utf-8"))["words"]
    topics = {t["id"] for t in json.load(open(os.path.join(ASSETS, "topics.json"), encoding="utf-8"))["topics"]} - {"free"}
    topics.add("general")
    errors, warnings = [], []
    seen = {}
    coverage = {(t, lv): 0 for t in topics for lv in LEVELS}
    for v in words:
        w = v["w"]
        key = w.lower()
        if key in seen: errors.append(f"duplicate word '{w}' ({seen[key]} and {v['topic']})")
        seen[key] = v["topic"]
        if v["lv"] not in LEVELS: errors.append(f"{w}: bad level {v['lv']}")
        if v["pos"] not in POS: errors.append(f"{w}: unknown pos {v['pos']}")
        if v["topic"] not in topics: errors.append(f"{w}: unknown topic {v['topic']}")
        else: coverage[(v["topic"], v["lv"])] = coverage.get((v["topic"], v["lv"]), 0) + 1
        d = v["d"]
        if not d or d[0].isupper() and not re.match(r"^[A-Z]{2}", d): errors.append(f"{w}: definition should start lowercase: {d}")
        if d.endswith((".", "!", "?")): errors.append(f"{w}: definition must not end with punctuation: {d}")
        ex = v["ex"]
        if not ex[:1].isupper() or not ex.endswith((".", "!", "?")): errors.append(f"{w}: example should be a sentence: {ex}")
        if '"' in ex or '"' in d: errors.append(f"{w}: no double quotes in definition/example (templates quote them)")
        for s in v.get("syn", []):
            if s.lower() == key: errors.append(f"{w}: synonym equals the word")
        # The example must use the word.
        low = ex.lower()
        if " " in w or "-" in w:
            first, rest = (w.lower().split(" ", 1) + [""])[:2] if " " in w else (w.lower(), "")
            variants = {first, m.ing(first), m.past(first), m.pp(first), m.third(first), m.plural(first)}
            if first in ("be",):
                variants |= {"am", "is", "are", "was", "were", "'m", "'re", "'s", "being", "been"}
            ok = any(re.search(r"\b" + re.escape(f + (" " + rest if rest else "")).replace("someone's", r"\w+'?s?") + r"\b", low) for f in variants)
            if not ok and rest:  # separable phrasal verbs ("back up your photos", "tidy up my room")
                ok = any(re.search(r"\b" + re.escape(f) + r"\b", low) for f in variants) and all(
                    re.search(r"\b" + re.escape(p) + r"\b", low) for p in rest.split() if p not in ("someone's", "yourself", "something"))
            if not ok: warnings.append(f"{w}: example does not seem to use the phrase: {ex}")
        else:
            base = w.lower()
            variants = {base, m.plural(base), m.ing(base), m.past(base), m.pp(base), m.third(base)}
            toks = re.findall(r"[a-z]+(?:'[a-z]+)?", low)
            if not any(t in variants or m.lemma(t) == base for t in toks):
                errors.append(f"{w}: example does not use the word: {ex}")
    for (t, lv), n in sorted(coverage.items()):
        if n < 2: errors.append(f"topic {t} has only {n} word(s) at {lv}")
    print(f"words={len(words)} topics={len({v['topic'] for v in words})} "
          f"per level: " + ", ".join(f"{lv}={sum(1 for v in words if v['lv'] == lv)}" for lv in LEVELS))
    for w in warnings: print("WARN ", w)
    for e in errors: print("ERROR", e)
    print("OK" if not errors else f"{len(errors)} error(s)")
    sys.exit(1 if errors else 0)


if __name__ == "__main__":
    main()
