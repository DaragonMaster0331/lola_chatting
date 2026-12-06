"""Validates app/src/main/assets/content/intents.json against the engine's NLU rules (not shipped).

  python tools/check_intents.py [-v]

Ports TextNormalizer and NluPipeline.actRules/ruleApplies (keep in sync with the Kotlin) to check:
ids and kinds, every DialogAct covered, answer topics/entities exist, no duplicate examples,
act examples usable by the semantic fallback (no "?", within the act's word limit, not
already claimed by a *different* regex rule), answer examples not swallowed by meta-act rules,
and that every "int:<id>" routing key in the question bank names an answer intent.
-v lists which act examples the regex rules already catch.
"""
import glob
import json
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from morph import ASSETS, TOKEN, words  # noqa: E402

DIALOG_ACTS = ["GREETING", "FAREWELL", "AFFIRM", "DENY", "THANKS", "ASK_BACK", "CLARIFY", "DONT_KNOW",
               "ASK_MEANING", "CHANGE_TOPIC", "ASK_WHY", "USER_QUESTION", "STATEMENT"]
META_ACTS = {"CLARIFY", "ASK_MEANING", "CHANGE_TOPIC", "FAREWELL", "THANKS", "ASK_WHY"}
SEMANTIC_LIMIT = {"FAREWELL": 8, "GREETING": 4, "THANKS": 6, "DONT_KNOW": 10, "CLARIFY": 12, "ASK_BACK": 8,
                  "ASK_WHY": 6, "AFFIRM": 5, "DENY": 5}
RULE_LIMIT = {"FAREWELL": 8, "GREETING": 4, "THANKS": 6, "DONT_KNOW": 10, "CLARIFY": 12, "ASK_BACK": 8, "ASK_WHY": 6}

ACT_RULES = [
    ("FAREWELL", r"^((ok(ay)?|no|well|alright|all right|sorry|thanks|thank you|um+|hmm+)[,.!]? )*(bye|goodbye|good bye|bye bye|see you( later| soon| tomorrow| next time)?|see ya|good night|talk to you (later|soon|tomorrow)|i (have|need|must|got) to go( now)?|i gotta go|let us (stop|finish|end|call it a day)( here| now| for today)?|let's (stop|finish|end|call it a day)|i want to (stop|finish|end)|i would like to (stop|finish|end)|stop|quit|end( the)? (conversation|chat|session)|i have to leave|i need to leave)\b|^((ok(ay)?|no|well|alright|all right)[,.!]? )*((that is|that's) (all|enough|it)( for (today|now))?|enough for today|(i am|i'm) (done|finished)( for (today|now))?)([,.!]? (thanks|thank you|bye)( so much| very much)?)?\s*$"),
    ("CLARIFY", r"\b(what do you mean|i do not understand|i did not understand|i can not understand|i do not get it|i did not get (it|that)|i did not catch (it|that)|can you repeat|could you repeat|please repeat|repeat (that|it|please|the question)|say (that|it) again|pardon|more slowly|speak slower|i am confused|what is the question|can you explain( the question)?|explain (it|that)( again)?|what was the question|easier question|too difficult|too hard)\b|^(sorry|what|huh|eh)\s*\?*$"),
    ("ASK_MEANING", r"\b(what does|what do) [\"']?[a-z][a-z' -]{0,30}[\"']? mean\b|\bwhat is the meaning of\b|\bthe meaning of\b|^define\b|\bwhat is [\"'][a-z]+[\"']"),
    ("CHANGE_TOPIC", r"\b(change (the )?(topic|subject)|another topic|different topic|new topic|next topic|something else|talk about something|switch (the )?topic|can we talk about|could we talk about|let us talk about|let's talk about|i want to talk about|i would like to talk about|i would rather talk about)\b"),
    ("ASK_BACK", r"^(and )?(what|how) about you\b|\b(and you|you too|what about you|how about you|what about yours|and yours|what do you think|do you|have you|are you)\s*\?*$|^you\s*\?+$"),
    ("DONT_KNOW", r"^(um+ |uh+ |hmm+ |well,? )?(i do not know|i don't know|dunno|no idea|i have no idea|not sure|i am not sure|i'm not sure|hard to say|difficult question|i can not (say|think)|i do not remember|i forgot|i can not remember)\b"),
    ("THANKS", r"^(ok(ay)?,? )?(thank you|thanks|thank u|thx|ty|many thanks)\b"),
    ("GREETING", r"^(hi|hello|hey|hiya|good (morning|afternoon|evening)|howdy|yo)\b"),
    ("ASK_WHY", r"^(why|why is that|why not|how come|why do you (say|think) (that|so))\s*\?*$"),
    ("DENY", r"^(no|nope|nah|not really|not at all|not much|not very|never|no way|i do not|i did not|i have not|i am not|i can not|i would not|i will not|i have never|neither)\b"),
    ("AFFIRM", r"^(yes|yeah|yep|yup|ya|sure|of course|definitely|absolutely|certainly|i do|i did|i have|i am|i can|i would|i will|right|correct|exactly|ok|okay|sounds good|let us (continue|keep going)|let's (continue|keep going)|continue|keep going|go on|why not|true|totally|indeed|probably|maybe|sometimes|a little|kind of)\b"),
]
ACT_RULES = [(a, re.compile(r)) for a, r in ACT_RULES]
PRONOUN_AUX = re.compile(r"^i (do|did|have|am|can|would|will)\b")
BARE_AUX = re.compile(r"i (do|did|have|am|can|would|will)( not| never)?( really| actually| too| so| sometimes| often| always| a lot| of course| yes| no)*")
MEANING = [re.compile(r) for r in [
    r"what (?:does|do) (?:the word |the phrase )?[\"']?([a-z][a-z' -]{0,30}?)[\"']? mean",
    r"meaning of (?:the word |the phrase )?[\"']?([a-z][a-z' -]{0,30}?)[\"']?(?:\?|$)",
    r"^define [\"']?([a-z][a-z' -]{0,30}?)[\"']?$",
    r"what is [\"']([a-z]+)[\"']",
]]


class Normalizer:
    def __init__(self):
        lex = json.load(open(os.path.join(ASSETS, "lexicon.json"), encoding="utf-8"))
        self.contractions = {k.lower(): v for k, v in lex["contractions"].items()}
        self.misspellings = {k.lower(): v for k, v in lex.get("misspellings", {}).items()}

    def normalize(self, text):
        t = text.replace("’", "'").replace("‘", "'").replace("“", '"').replace("”", '"').lower()
        t = re.sub(r"\s+", " ", t).strip()
        out = []
        for m in TOKEN.finditer(t):
            w = m.group(0)
            if w in self.contractions: w = self.contractions[w]
            elif w.endswith("n't"): w = w[:-3] + " not"
            elif w.endswith("'re"): w = w[:-3] + " are"
            elif w.endswith("'ve"): w = w[:-3] + " have"
            elif w.endswith("'ll"): w = w[:-3] + " will"
            elif w.endswith("'m"): w = w[:-2] + " am"
            elif w.endswith("'d"): w = w[:-2] + " would"
            elif w.endswith("'s"): w = w[:-2] + " 's"
            elif w in self.misspellings: w = self.misspellings[w]
            out.append(w)
        # Rejoin like the Kotlin normalizer: punctuation attaches to the previous word.
        s = ""
        for w in out:
            s += w if (s == "" or re.fullmatch(r"[^\sA-Za-z\d]", w)) else " " + w
        return s


def meaning_word(text):
    for r in MEANING:
        m = r.search(text)
        if m: return m.group(1).strip()
    return None


def rule_act(norm):
    stripped = norm.strip().rstrip(".! ")
    ws = words(norm)
    for a, r in ACT_RULES:
        if not r.search(stripped) or (a in RULE_LIMIT and len(ws) > RULE_LIMIT[a]):
            continue
        if a in ("AFFIRM", "DENY") and PRONOUN_AUX.search(stripped) and not BARE_AUX.fullmatch(" ".join(ws)):
            continue
        return a
    return None


def main():
    verbose = "-v" in sys.argv
    n = Normalizer()
    data = json.load(open(os.path.join(ASSETS, "intents.json"), encoding="utf-8"))["intents"]
    topics = {t["id"] for t in json.load(open(os.path.join(ASSETS, "topics.json"), encoding="utf-8"))["topics"]}
    entities = {e["id"] for e in json.load(open(os.path.join(ASSETS, "entities.json"), encoding="utf-8"))["entities"]}
    errors, warnings, info = [], [], []
    ids, seen_examples = set(), {}
    covered = set()
    for it in data:
        iid = it["id"]
        if iid in ids: errors.append(f"duplicate intent id {iid}")
        ids.add(iid)
        if it["kind"] not in ("act", "answer"): errors.append(f"{iid}: bad kind {it['kind']}")
        if not it["examples"]: errors.append(f"{iid}: no examples")
        for ex in it["examples"]:
            key = ex.lower().strip(" .!?")
            if key in seen_examples and seen_examples[key] != iid:
                errors.append(f"example '{ex}' is in both {seen_examples[key]} and {iid}")
            seen_examples[key] = iid
        if it["kind"] == "act":
            if not iid.startswith("act."): errors.append(f"{iid}: act ids start with 'act.'")
            name = iid[4:].upper()
            if name not in DIALOG_ACTS: errors.append(f"{iid}: no DialogAct named {name}"); continue
            covered.add(name)
            if it.get("entity") or it.get("topic"): errors.append(f"{iid}: act intents take no topic/entity")
            for ex in it["examples"]:
                norm = n.normalize(ex)
                wc = len(words(norm))
                if ex.rstrip().endswith("?"): errors.append(f"{iid}: '{ex}' ends with '?' (routed to USER_QUESTION before semantics)")
                if wc > 12: errors.append(f"{iid}: '{ex}' has {wc} words; semantic acts need <= 12")
                lim = SEMANTIC_LIMIT.get(name)
                if lim and wc > lim: errors.append(f"{iid}: '{ex}' has {wc} words; semantic {name} needs <= {lim}")
                if name == "ASK_MEANING" and meaning_word(norm.strip().rstrip(".! ")) is None:
                    errors.append(f"{iid}: '{ex}' has no extractable word (semantic ASK_MEANING is rejected)")
                r = rule_act(norm)
                if r and r != name and name != "STATEMENT":
                    warnings.append(f"{iid}: '{ex}' is caught by the {r} rule first")
                elif r and name == "STATEMENT":
                    info.append(f"statement example caught by {r} rule: '{ex}'")
                elif r:
                    info.append(f"{iid}: rule already catches '{ex}'")
        else:
            if not iid.startswith("ans."): errors.append(f"{iid}: answer ids start with 'ans.'")
            if it.get("topic") and it["topic"] not in topics: errors.append(f"{iid}: unknown topic {it['topic']}")
            if it.get("entity") and it["entity"] not in entities: errors.append(f"{iid}: unknown entity {it['entity']}")
            if len(it["examples"]) < 3: warnings.append(f"{iid}: only {len(it['examples'])} examples")
            for ex in it["examples"]:
                r = rule_act(n.normalize(ex))
                if r in META_ACTS: warnings.append(f"{iid}: '{ex}' is a {r} message, so answer intents are never checked")
    for a in DIALOG_ACTS:
        if a not in covered: errors.append(f"no act intent for DialogAct {a}")
    answer_ids = {i["id"] for i in data if i["kind"] == "answer"}
    for f in glob.glob(os.path.join(ASSETS, "questions", "*.json")):
        for q in json.load(open(f, encoding="utf-8"))["questions"]:
            for k in q.get("n", {}):
                if k.startswith("int:") and k[4:] not in answer_ids:
                    errors.append(f"question {q['id']}: routing key {k} names no answer intent")
    acts = sum(1 for i in data if i["kind"] == "act")
    print(f"act intents={acts} answer intents={len(data) - acts} examples={sum(len(i['examples']) for i in data)}")
    if verbose:
        for x in info: print("INFO ", x)
    else:
        print(f"({len(info)} examples are also caught by regex rules; -v lists them)")
    for w in warnings: print("WARN ", w)
    for e in errors: print("ERROR", e)
    print("OK" if not errors else f"{len(errors)} error(s)")
    sys.exit(1 if errors else 0)


if __name__ == "__main__":
    main()
