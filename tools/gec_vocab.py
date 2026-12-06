"""Exports the grammar model's SentencePiece vocabulary and tokenizer test cases.

Usage (needs the `tokenizers` package for the reference cases only):
    python tools/gec_vocab.py <path to tokenizer.json>

Writes:
    app/src/main/assets/models/gec_spiece.tsv   one "piece<TAB>score" line per token id
    engine/src/test/resources/gec_tokenizer_cases.json   reference ids from HF tokenizers
"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
src = Path(sys.argv[1])
tok = json.loads(src.read_text(encoding='utf-8'))
model = tok['model']
assert model['type'] == 'Unigram', model['type']
assert model.get('unk_id') == 2 and not model.get('byte_fallback')

out = ROOT / 'app/src/main/assets/models/gec_spiece.tsv'
with out.open('w', encoding='utf-8', newline='\n') as f:
    for piece, score in model['vocab']:
        assert '\t' not in piece and '\n' not in piece
        f.write(f'{piece}\t{score:.6f}\n')
print('wrote', out, len(model['vocab']), 'pieces')

CASES = [
    "gec: I like to swimming",
    "gec: He go to school yesterday.",
    "gec: She dont like apples",
    "gec: Yesterday I goed to the market and buyed some fruits.",
    "gec: I have went to Hanoi two times.",
    "gec: My mother is teacher.",
    "gec: I am agree with you!",
    "gec: Can you tell me where is the station?",
    "gec: I'm 25 years old, I live in Ho Chi Minh City.",
    "gec: It was amazing, the food was delicious.",
    "gec: I enjoy cooking for my family every weekend.",
    "gec: Café, naïve résumé – “quoted” text…",
    "gec:   Lots   of    spaces\there ",
    "gec: Pho and bánh mì are my favourite foods 😀",
    "gec: Today is 3rd of May 2025, $100.",
    "gec: What do you think about it???",
]
try:
    from tokenizers import Tokenizer
except ImportError:
    print('tokenizers not installed: skipped reference cases')
    sys.exit(0)
t = Tokenizer.from_file(str(src))
t.no_padding()
t.no_truncation()
cases = []
for text in CASES:
    enc = t.encode(text)
    cases.append({'text': text, 'ids': enc.ids, 'decoded': t.decode(enc.ids, skip_special_tokens=True)})
res = ROOT / 'engine/src/test/resources/gec_tokenizer_cases.json'
res.parent.mkdir(parents=True, exist_ok=True)
res.write_text(json.dumps(cases, ensure_ascii=False, indent=1), encoding='utf-8')
print('wrote', res, len(cases), 'cases')
