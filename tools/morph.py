"""Python port of the engine's Lexicon/Morphology/Tokenizer/SlotBuilder (content authoring aid).

Mirrors engine/src/main/kotlin/com/lolaspeak/engine/nlp/{Lexicon,Morphology,Tokenizer}.kt and
generation/TemplateEngine.kt (SlotBuilder, render, finalize) closely enough to validate content
files without a JVM. Keep in sync when the Kotlin rules change. Not shipped with the app.
"""
import json
import os
import re

ASSETS = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "content")
DOUBLING = {"begin", "prefer", "refer", "occur", "admit", "commit", "forget", "permit", "regret",
            "control", "upset", "submit", "equip", "omit", "transfer", "compel", "propel", "patrol"}
TOKEN = re.compile(r"[A-Za-z]+(?:'[A-Za-z]+)*|\d+(?:[.,:]\d+)*|[^\sA-Za-z\d]")
SLOT = re.compile(r"\{([A-Za-z_]+)\}")


def is_vowel(c):
    return c.lower() in "aeiou"


def syllables(word):
    count, prev = 0, False
    for c in word.lower():
        v = is_vowel(c) or c == "y"
        if v and not prev:
            count += 1
        prev = v
    if word.endswith("e") and count > 1 and not word.endswith("le"):
        count -= 1
    return max(count, 1)


def words(text):
    out = []
    for m in TOKEN.finditer(text):
        t = m.group(0)
        if t[0].isalpha() or t[0].isdigit() or (len(t) > 1 and t[0] == "'" and t[1].isalpha()):
            out.append(t.lower())
    return out


class Morph:
    def __init__(self, lexicon_path=None):
        d = json.load(open(lexicon_path or os.path.join(ASSETS, "lexicon.json"), encoding="utf-8"))
        low = lambda xs: {x.lower() for x in xs}
        self.verbs = low(d["verbs"]) | {r[0].lower() for r in d["irregular"]}
        self.countable = low(d["nouns"] + d.get("jobs", []))
        self.uncountable = low(d["uncountable"])
        self.nouns = self.countable | self.uncountable
        self.adjectives = low(d["adjectives"])
        self.irregular_plurals = {k.lower(): v for k, v in d.get("irregularPlurals", {}).items()}
        self.plural_to_singular = {v: k for k, v in self.irregular_plurals.items()}
        self.an_exc = low(d.get("anExceptions", []))
        self.a_exc = low(d.get("aExceptions", []))
        self.irr_past, self.irr_pp, self.past_to_base, self.pp_to_base = {}, {}, {}, {}
        for row in d["irregular"]:
            if len(row) < 3:
                continue
            base, past, pp = [x.lower() for x in row[:3]]
            self.irr_past[base] = past.split("/")[0]
            self.irr_pp[base] = pp.split("/")[0]
            for p in past.split("/"):
                self.past_to_base.setdefault(p, base)
            for p in pp.split("/"):
                self.pp_to_base.setdefault(p, base)

    # conjugation
    def third(self, b):
        if b == "be": return "is"
        if b == "have": return "has"
        if b == "do": return "does"
        if b == "go": return "goes"
        if b.endswith("y") and len(b) > 1 and not is_vowel(b[-2]): return b[:-1] + "ies"
        if b.endswith(("s", "x", "z", "ch", "sh", "o")): return b + "es"
        return b + "s"

    def _double(self, b):
        if b in DOUBLING: return True
        if len(b) < 3: return False
        c = b[-1]
        if is_vowel(c) or c in "wxy": return False
        if not is_vowel(b[-2]) or is_vowel(b[-3]): return False
        return syllables(b) == 1

    def _reg_past(self, b):
        if b.endswith("e"): return b + "d"
        if b.endswith("y") and len(b) > 1 and not is_vowel(b[-2]): return b[:-1] + "ied"
        if self._double(b): return b + b[-1] + "ed"
        return b + "ed"

    def past(self, b):
        return "was" if b == "be" else self.irr_past.get(b) or self._reg_past(b)

    def pp(self, b):
        return self.irr_pp.get(b) or self._reg_past(b)

    def ing(self, b):
        if b == "be": return "being"
        if b.endswith("ie"): return b[:-2] + "ying"
        if b.endswith(("ee", "ye", "oe")): return b + "ing"
        if b.endswith("e") and len(b) > 2: return b[:-1] + "ing"
        if self._double(b): return b + b[-1] + "ing"
        return b + "ing"

    @staticmethod
    def phrase(p, f):
        parts = p.strip().split(" ", 1)
        return f(parts[0]) if len(parts) == 1 else f(parts[0]) + " " + parts[1]

    # nouns
    def plural(self, n):
        n = n.lower()
        if n in self.irregular_plurals: return self.irregular_plurals[n]
        if n in self.uncountable: return n
        if n.endswith("y") and len(n) > 1 and not is_vowel(n[-2]): return n[:-1] + "ies"
        if n.endswith(("s", "x", "z", "ch", "sh")): return n + "es"
        if n.endswith("fe") and n not in ("cafe", "safe"): return n[:-2] + "ves"
        if n in ("leaf", "wolf", "half", "shelf", "loaf", "thief"): return n[:-1] + "ves"
        if n in ("potato", "tomato", "hero", "echo"): return n + "es"
        return n + "s"

    def singular(self, w):
        w = w.lower()
        if w in self.plural_to_singular: return self.plural_to_singular[w]
        if len(w) < 3 or not w.endswith("s") or w.endswith(("ss", "us", "is")): return None
        cands = []
        if w.endswith("ies"): cands.append(w[:-3] + "y")
        if w.endswith("ves"): cands += [w[:-3] + "f", w[:-3] + "fe"]
        if w.endswith("es"): cands.append(w[:-2])
        cands.append(w[:-1])
        return next((c for c in cands if c in self.nouns), None)

    def verb_lemma(self, w):
        w = w.lower()
        if w in {"am", "is", "are", "was", "were", "been", "being", "be"}: return "be"
        if w in ("has", "had", "having"): return "have"
        if w in ("does", "did", "done"): return "do"
        if w in self.verbs: return w
        if w in self.past_to_base: return self.past_to_base[w]
        if w in self.pp_to_base: return self.pp_to_base[w]
        c = []
        if w.endswith("ying"):
            c += [w[:-4] + "ie", w[:-3]]
        elif w.endswith("ing"):
            s = w[:-3]; c += [s, s + "e"]
            if len(s) > 2 and s[-1] == s[-2]: c.append(s[:-1])
        elif w.endswith("ied"):
            c.append(w[:-3] + "y")
        elif w.endswith("ed"):
            s = w[:-2]; c += [s, w[:-1]]
            if len(s) > 2 and s[-1] == s[-2]: c.append(s[:-1])
        elif w.endswith("ies"):
            c.append(w[:-3] + "y")
        elif w.endswith("es"):
            c += [w[:-2], w[:-1]]
        elif w.endswith("s"):
            c.append(w[:-1])
        return next((x for x in c if x in self.verbs), None)

    def lemma(self, w):
        w = w.lower()
        if w in self.nouns or w in self.adjectives:
            return self.singular(w) or w
        v = self.verb_lemma(w)
        if v: return v
        s = self.singular(w)
        if s: return s
        if len(w) > 4 and w.endswith("s") and not w.endswith(("ss", "us", "is")):
            return w[:-3] + "y" if w.endswith("ies") else w[:-1]
        return w

    def key(self, form):
        return " ".join(self.lemma(x) for x in words(form))

    def article(self, word):
        w = word.lower().lstrip()
        first = ""
        for ch in w:
            if ch.isalnum(): first += ch
            else: break
        if not first: return "a"
        if any(first.startswith(x) for x in self.a_exc): return "a"
        if any(first.startswith(x) for x in self.an_exc): return "an"
        if len(first) == 1 or first.isupper():
            return "an" if first[0] in "aefhilmnorsx" else "a"
        return "an" if is_vowel(first[0]) else "a"

    # SlotBuilder.entity
    def slots(self, e, plural_use=None):
        pl_flag = e.get("pl", False)
        if plural_use is None: plural_use = pl_flag
        proper = e.get("proper", False)
        base = e.get("name") or e["forms"][0]
        last = base.split(" ")[-1]
        unc = last.lower() in self.uncountable
        plural = (not proper) and (not unc) and (pl_flag or plural_use)
        if proper or unc: x = base
        elif plural and not pl_flag: x = base[: len(base) - len(last)] + self.plural(last)
        else: x = base
        s = {
            "x": x, "X": x[:1].upper() + x[1:],
            "a_x": x if (plural or unc or proper) else self.article(x) + " " + x,
            "it": "they" if plural else "it", "It": "They" if plural else "It",
            "them": "them" if plural else "it", "is": "are" if plural else "is",
            "was": "were" if plural else "was", "this": "these" if plural else "this", "x_sg": base,
        }
        act = e.get("act")
        if act:
            s["do"] = act
            s["do_ing"] = self.phrase(act, self.ing)
            s["Do_ing"] = s["do_ing"][:1].upper() + s["do_ing"][1:]
            s["do_past"] = self.phrase(act, self.past)
            s["do_pp"] = self.phrase(act, self.pp)
            s["do_3s"] = self.phrase(act, self.third)
        return s


def finalize(text):
    s = re.sub(r"\s+", " ", text)
    s = re.sub(r"\s+([,.!?;:])", r"\1", s).strip()
    s = re.sub(r"(^|[.!?]\s+)([a-z])", lambda m: m.group(1) + m.group(2).upper(), s)
    return s


def render(text, slots):
    missing = []
    out = SLOT.sub(lambda m: slots.get(m.group(1)) if m.group(1) in slots else missing.append(m.group(1)) or "", text)
    return None if missing else finalize(out)
