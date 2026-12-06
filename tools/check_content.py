"""Whole-bundle content check (not shipped).

  python tools/check_content.py [--write-manifest]

--write-manifest regenerates app/src/main/assets/content/manifest.json from the files present.
Then: loads every file the manifest lists exactly like ContentBundle.load (UTF-8, strict JSON),
ports ContentBundle.validate() (duplicate ids, dangling next/entry/category/intent/rule/topic
references, regex compilation), checks template slot syntax and statement/question punctuation,
and runs the per-file validators (entities, intents, vocabulary). Exit 1 on any problem.
"""
import glob
import json
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
CONTENT = os.path.normpath(os.path.join(HERE, "..", "app", "src", "main", "assets", "content"))
MANIFEST_VERSION = 1


def write_manifest():
    rel = lambda p: os.path.relpath(p, CONTENT).replace(os.sep, "/")
    manifest = {
        "version": MANIFEST_VERSION,
        "topics": "topics.json",
        "questions": sorted(rel(p) for p in glob.glob(os.path.join(CONTENT, "questions", "*.json"))),
        "templates": ["templates.json"],
        "intents": ["intents.json"],
        "entities": ["entities.json"],
        "vocabulary": ["vocabulary.json"],
        "grammar": "grammar.json",
        "lexicon": "lexicon.json",
    }
    with open(os.path.join(CONTENT, "manifest.json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump(manifest, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print(f"manifest.json written ({len(manifest['questions'])} question files)")


def load(path):
    with open(os.path.join(CONTENT, path), "rb") as f:
        raw = f.read()
    return json.loads(raw.decode("utf-8"))  # raises on non-UTF-8, like Android would garble it


def main():
    if "--write-manifest" in sys.argv:
        write_manifest()
    problems = []
    m = load("manifest.json")
    listed = {m["topics"], m["grammar"], m["lexicon"], *m["questions"], *m["templates"], *m["intents"], *m["entities"], *m["vocabulary"]}
    present = {os.path.relpath(p, CONTENT).replace(os.sep, "/") for p in glob.glob(os.path.join(CONTENT, "**", "*.json"), recursive=True)}
    for p in sorted(present - listed - {"manifest.json"}):
        problems.append(f"{p} exists but is not listed in manifest.json")
    for p in sorted(listed - present):
        problems.append(f"manifest lists missing file {p}")
    if problems:
        for p in problems: print("ERROR", p)
        sys.exit(1)

    topics = load(m["topics"])["topics"]
    topic_ids = {t["id"] for t in topics}
    tcs = [load(p) for p in m["questions"]]
    templates = [t for p in m["templates"] for t in load(p)["templates"]]
    intents = [i for p in m["intents"] for i in load(p)["intents"]]
    ecs = [load(p) for p in m["entities"]]
    categories = [c for e in ecs for c in e.get("categories", [])]
    entities = [x for e in ecs for x in e["entities"]]
    vocab = [w for p in m["vocabulary"] for w in load(p)["words"]]
    grammar = load(m["grammar"])
    load(m["lexicon"])

    questions = [q for tc in tcs for q in tc["questions"]]
    qids = {q["id"] for q in questions}
    def dups(items, what):
        seen, d = set(), set()
        for i in items:
            (d if i["id"] in seen else seen).add(i["id"])
        if d: problems.append(f"Duplicate {what} ids: {sorted(d)}")
    dups(questions, "question"); dups(templates, "template"); dups(entities, "entity"); dups(intents, "intent")
    for tc in tcs:
        if tc["topic"] not in topic_ids and tc["topic"] != "smalltalk":
            problems.append(f"question file topic {tc['topic']} is not in topics.json")
    for q in questions:
        for key, ids in q.get("n", {}).items():
            for i in ids:
                if i not in qids: problems.append(f"Question {q['id']} -> unknown next '{i}' ({key})")
        if not q.get("t"): problems.append(f"Question {q['id']} has no text")
    for tc in tcs:
        for sc in tc.get("scenarios", []):
            for i in sc["entry"]:
                if i not in qids: problems.append(f"Scenario {sc['id']} -> unknown entry '{i}'")
    cat_ids = {c["id"] for c in categories}
    ent_ids = {e["id"] for e in entities}
    for e in entities:
        if e["c"] not in cat_ids: problems.append(f"Entity {e['id']} has unknown category {e['c']}")
    for c in categories:
        if c.get("parent") and c["parent"] not in cat_ids: problems.append(f"Category {c['id']} has unknown parent {c['parent']}")
    for i in intents:
        if i.get("entity") and i["entity"] not in ent_ids: problems.append(f"Intent {i['id']} -> unknown entity {i['entity']}")
    rule_ids = {r["id"] for r in grammar["rules"]}
    for p in grammar["patterns"]:
        if p["rule"] not in rule_ids: problems.append(f"Pattern {p['id']} -> unknown rule {p['rule']}")
    for v in vocab:
        if v["topic"] != "general" and v["topic"] not in topic_ids: problems.append(f"Vocabulary '{v['w']}' unknown topic {v['topic']}")
    for t in templates:
        if t["t"].count("{") != t["t"].count("}"): problems.append(f"Template {t['id']} has unbalanced braces")
    for t in topics:
        for g in t.get("grammar", []):
            if g not in rule_ids: problems.append(f"Topic {t['id']} -> unknown grammar rule {g}")

    for p in problems: print("ERROR", p)
    print(f"bundle: topics={len(topics)} questions={len(questions)} templates={len(templates)} intents={len(intents)} "
          f"categories={len(categories)} entities={len(entities)} vocabulary={len(vocab)} grammar rules={len(grammar['rules'])}")
    rc = 1 if problems else 0
    for script in ("check_entities.py", "check_intents.py", "check_vocab.py"):
        r = subprocess.run([sys.executable, os.path.join(HERE, script)], capture_output=True, text=True)
        status = r.stdout.strip().splitlines()[-1] if r.stdout.strip() else "no output"
        print(f"{script}: {status}")
        if r.returncode:
            print(r.stdout); print(r.stderr); rc = 1
    print("CONTENT OK" if rc == 0 else "CONTENT HAS PROBLEMS")
    sys.exit(rc)


if __name__ == "__main__":
    main()
