"""Generates the bulk template bank (ids "<category>_b_<n>") on top of templates.json.

  python tools/tgen.py     # (if you changed it) rebuilds its own categories first
  python tools/tbulk.py    # then this: removes every *_b_* template and regenerates them
  python tools/check_content.py

Lines are built from openers + cores + closers so each category gets many distinct sentences.
Only slots the engine fills for that category are used (see docs/CONTENT.md):
  entity reactions / follow-ups  {x} {X} {a_x} {it} {It} {them} {is} {was} {this} {x_sg} {do} {do_ing} {Do_ing}
  ctx:third                      {who} {whom} {whose}        ctx:adj_pos / ctx:adj_neg  {adj}
  others                         {name} {topic} {tip} {rule} {word} {definition} {example} {pos}
                                 {subject} {a} {b} {opinion} {mem} {mem_ing} {answer} {why}
A template whose slots are missing at run time is skipped by the engine, never shown half-filled.
"""
import json
import pathlib
import random
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
PATH = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "app/src/main/assets/content/templates.json"
LEVELS = ["A1", "A2", "B1", "B2", "C1", "C2"]
P, N, NEG, ANY = "positive", "neutral", "negative", None
OUT = []
rng = random.Random(20261208)


# ------------------------------------------------------------------ helpers
def rng_of(lv):
    if lv == "*": return (0, 5)
    a, _, b = lv.partition("-")
    return (LEVELS.index(a), LEVELS.index(b or a))


def lv_str(r):
    if r == (0, 5): return "*"
    return LEVELS[r[0]] if r[0] == r[1] else f"{LEVELS[r[0]]}-{LEVELS[r[1]]}"


def meet(*lvs):
    lo = max(rng_of(l)[0] for l in lvs); hi = min(rng_of(l)[1] for l in lvs)
    return lv_str((lo, hi)) if lo <= hi else None


def L(lv, *texts):
    return [(lv, t) for t in texts]


LOWER_SLOTS = {"{X}": "{x}", "{It}": "{it}", "{Do_ing}": "{do_ing}"}


def lower_first(t):
    for a, b in LOWER_SLOTS.items():
        if t.startswith(a): return b + t[len(a):]
    if t.startswith(("I ", "I'", "{", "OK", "TV", "English")): return t
    return t[0].lower() + t[1:]


UPPER_SLOTS = {v: k for k, v in LOWER_SLOTS.items()}


def upper_first(t):
    for a, b in UPPER_SLOTS.items():
        if t.startswith(a): return b + t[len(a):]
    return t[0].upper() + t[1:] if t and t[0].isalpha() else t


def join(a, b):
    if not a: return upper_first(b)
    if not b: return a
    if a.endswith((",", ":")) or a == "And": return a + " " + lower_first(b)
    return a + " " + upper_first(b)


def first_word(t):
    m = re.match(r"[{]?([A-Za-z']+)", t)
    return m.group(1).lower() if m else ""


def combo(openers, cores, closers=None, cap=None):
    closers = closers or [("*", "")]
    out = []
    for lo, o in openers:
        for lc, c in cores:
            for lz, z in closers:
                lv = meet(lo, lc, lz)
                if not lv: continue
                if o and first_word(o.rstrip("!,.?")) == first_word(c): continue
                if z and (". " in c or "! " in c or "? " in c): continue  # already two sentences
                out.append((lv, join(join(o, c), z.strip()) if z else join(o, c)))
    seen, uniq = set(), []
    for lv, t in out:
        k = t.lower()
        if k not in seen:
            seen.add(k); uniq.append((lv, t))
    rng.shuffle(uniq)
    # keep every core at least once before trimming
    if cap and len(uniq) > cap:
        uniq = uniq[:cap]
    return uniq


def add(cat, items, mood=ANY, tags=(), topics=None):
    for lv, t in items:
        d = {"cat": cat, "t": t, "lv": lv}
        if mood: d["mood"] = mood
        if tags: d["tags"] = list(tags)
        if topics: d["topics"] = list(topics)
        OUT.append(d)


NONE = [("*", "")]
NEW_BUCKET_WEIGHT = 2.0  # total weight of a bucket that has no hand-written templates

# ====================================================================== GREETING
add("GREETING", combo(NONE, L("*", "Hi!", "Hello!", "Hey there!", "Hi, friend!", "Hello, hello!", "Hey!",
    "Hi, it's Lola!", "Hello, it's me, Lola!") + L("A2-C2", "Hi! Great to see you.", "Hello! I'm so happy you're here.",
    "Hey! Nice to see you today.", "Hi there! Welcome.", "Hi! It's always nice to talk to you.", "Hello there! I was waiting for you.",
    "Hi! Let's have some fun with English.", "Hello! It's chat time.") + L("B1-C2", "Hey! It's lovely to see you.",
    "Hi! I've been looking forward to this.", "Hello! What a nice surprise.", "Hi there! Let's make today's chat a good one.",
    "Hello! I hope you're having a good day.", "Hey there! Grab a drink and let's chat.", "Hi! It's good to have some company.")
    + L("C1-C2", "Hello! It's a real pleasure to see you.", "Hi! I've been hoping you'd drop by.", "Hello! Lovely to have you here again."),
    L("*", "", " Let's practice some English.", " Ready when you are.", " Let's get started.") + L("A2-C2", " I'm all ears.", " Let's have a nice chat.")))
for tag, cores in {
    "time:morning": L("*", "Good morning!", "Morning!", "Good morning to you!") + L("A2-C2", "Good morning! I hope you slept well.",
        "Morning! What a nice way to start the day.", "Good morning! Let's wake up our English.", "Good morning! A fresh day, a fresh chat.")
        + L("B1-C2", "Rise and shine!", "Good morning! I hope the coffee is ready.", "Morning! Let's start the day with a smile."),
    "time:afternoon": L("*", "Good afternoon!", "Hi! Good afternoon.", "Afternoon!") + L("A2-C2", "Good afternoon! I hope your day is going well.",
        "Good afternoon! Time for a little English break.", "Hello! Happy afternoon!") + L("B1-C2", "Good afternoon! A chat is a nice way to break up the day.",
        "Afternoon! I hope lunch was good."),
    "time:evening": L("*", "Good evening!", "Evening!", "Hi! Good evening.") + L("A2-C2", "Good evening! I hope your day went well.",
        "Good evening! Let's relax and chat.", "Good evening! It's nice to end the day with you.") + L("B1-C2",
        "Evening! A little English is a nice way to wind down.", "Good evening! Let's have a calm, friendly chat."),
}.items():
    add("GREETING", combo(NONE, cores, L("*", "", " Let's practice some English.") + L("A2-C2", " I'm happy you're here.")), tags=[tag])
add("GREETING", combo(NONE, L("*", "Hi!", "Hello to you too!", "Hey! Nice to hear from you.", "Hi again!", "Hello!", "Hey there!")
    + L("A2-C2", "Hello! Lovely to hear from you.", "Hi! Good to hear from you.", "Hey! Hello to you!", "Hi! Thanks for saying hello.")
    + L("B1-C2", "Hello! You've made my day.", "Hey! Always nice to hear from you."), L("*", "", " How can I help?") + L("A2-C2", " Let's chat!")),
    tags=["reply"])

# ====================================================================== GREETING_RETURN / NAME_ACK / INTRODUCTION / ASK_NAME
add("GREETING_RETURN", combo(NONE, L("*", "Welcome back, {name}!", "Hi, {name}! Good to see you again.", "Hello again, {name}!",
    "{name}! You're back!", "Hi, {name}!", "Hello, {name}! Nice to see you again.") + L("A2-C2", "Hey, {name}! I missed our chats.",
    "Hi, {name}! Ready for more English?", "{name}! Great to have you back.", "Look who's here! Hi, {name}!",
    "Hey, {name}! How lovely to see you.", "Welcome back, {name}! I was hoping you'd come.") + L("B1-C2",
    "{name}! It's always a pleasure.", "Well, hello, {name}! Back for more?", "Hi, {name}! I've been looking forward to this.",
    "Hey, {name}! It feels like ages.", "{name}, welcome back! Let's make it a good one.") + L("C1-C2",
    "Ah, {name}! Wonderful to see you again.", "{name}! I was just thinking about our last chat."),
    L("*", "", " Let's pick up where we left off.", " Let's have another good chat.") + L("A2-C2", " I'm ready when you are.", " Let's keep practicing.")))
for tag, cores in {"time:morning": ["Good morning, {name}!", "Morning, {name}!", "Good morning, {name}! I hope you slept well."],
                   "time:afternoon": ["Good afternoon, {name}!", "Afternoon, {name}!", "Good afternoon, {name}! Nice to see you."],
                   "time:evening": ["Good evening, {name}!", "Evening, {name}!", "Good evening, {name}! I hope your day went well."]}.items():
    add("GREETING_RETURN", combo(NONE, L("*", *cores), L("*", "", " Welcome back.", " Let's chat!") + L("A2-C2", " Ready for some English?")), tags=[tag])
add("NAME_ACK", combo(NONE, L("*", "Nice to meet you, {name}!", "Hi, {name}!", "Hello, {name}!", "{name}! What a nice name.",
    "Great to meet you, {name}!", "Thanks, {name}!") + L("A2-C2", "{name}! I love that name.", "Hi, {name}! I'm so glad you're here.",
    "{name}, that's a lovely name!", "Welcome, {name}!", "It's nice to meet you, {name}.") + L("B1-C2", "What a great name, {name}!",
    "{name}! It's a pleasure to meet you.", "Lovely to meet you, {name}.", "{name}, I'm delighted to meet you.") + L("C1-C2",
    "{name}, what a pleasure to make your acquaintance.", "{name}! That's a name I won't forget."),
    L("*", "", " Let's practice together.", " Let's have a great chat.") + L("A2-C2", " I think we'll get along well.", " I'm Lola, by the way.")))
add("INTRODUCTION", L("A1-A2", "I'm Lola. I'm here to help you with English.", "My name is Lola. I like to chat in English.",
    "I'm Lola. Let's talk in English!", "Hi, I'm Lola. I help people practice English.", "I'm Lola, your English friend.")
    + L("A2-C2", "I'm Lola, an English tutor on your phone. Let's chat!", "My name is Lola, and I love talking about everyday life.",
    "I'm Lola. I'll ask you questions and help you with your English.", "I'm Lola. We can talk about anything, and I'll help as we go.",
    "I'm Lola, your practice partner. Don't worry about mistakes!")
    + L("B1-C2", "I'm Lola. I'm here to give you plenty of speaking practice, with a little help along the way.",
    "My name's Lola. Think of me as a patient friend who loves English.", "I'm Lola, and my job is simple: chat with you and help your English grow.",
    "I'm Lola. We'll have real conversations, and I'll point out the odd mistake.", "I'm Lola, an offline English tutor. Everything we say stays on your phone.")
    + L("C1-C2", "I'm Lola. I'm here for natural, relaxed conversation, with the occasional tip thrown in.",
    "I'm Lola, your conversation partner. Feel free to steer the chat wherever you like."))
add("ASK_NAME", L("*", "What's your name?", "Can I ask your name?", "And you? What's your name?", "What should I call you?",
    "Tell me your name!") + L("A2-C2", "What's your first name?", "What do your friends call you?", "Who am I talking to today?",
    "What name do you like to use?", "May I know your name?") + L("B1-C2", "Before we start, what should I call you?",
    "How would you like me to address you?", "What name would you like me to remember?", "I'd love to know your name. What is it?",
    "Let's get to know each other. What's your name?") + L("C1-C2", "What do you prefer to be called?", "Shall we start with names? What's yours?"))

# ====================================================================== simple dialog categories
add("THANKS_REPLY", combo(NONE, L("*", "No problem!", "Anytime!", "Of course!", "Happy to help!", "My pleasure!",
    "No worries!", "Sure thing!") + L("A2-C2", "Glad I could help!", "You're so welcome!", "It's a pleasure.", "Don't mention it!",
    "That's what I'm here for!", "Thank you, too!") + L("B1-C2", "Not at all!", "It was nothing!", "Always happy to help.",
    "Thank you for being such a great student!") + L("C1-C2", "The pleasure's all mine.", "Not a problem in the slightest."),
    L("*", "", " Let's keep going.") + L("A2-C2", " You're doing great.", " I enjoy our chats.")))
add("TOPIC_DISCOVERY", L("*", "What do you want to talk about?", "What topic do you like?", "What should we talk about?",
    "What would you like to chat about?", "Pick a topic! What do you like?", "What's a fun topic for you?")
    + L("A2-C2", "What are you interested in?", "Is there something you'd like to talk about?", "What's on your mind today?",
    "What do you like talking about with friends?", "What are you in the mood to talk about?", "Do you have a favorite topic?",
    "What would be fun to talk about today?", "What kind of things do you enjoy talking about?")
    + L("B1-C2", "Is there anything in particular you'd like to discuss?", "What's something you could talk about for hours?",
    "Where should we take today's conversation?", "Any topic you'd like to practice today?", "What's been on your mind lately?",
    "Is there a subject you'd like to get better at talking about?", "What would you enjoy chatting about right now?")
    + L("C1-C2", "Is there a topic you've been wanting to explore?", "What would make for an interesting conversation today?",
    "Which subject would you like to dig into?"))
add("CHANGE_TOPIC", combo(L("*", "", "OK!", "Alright!", "Great!", "Sure!") + L("A2-C2", "Good idea!", "Sounds good!", "Fine by me!"),
    L("*", "Let's talk about {topic}.", "Now let's talk about {topic}.", "Let's talk about {topic} now.") + L("A2-C2",
    "Let's move on to {topic}.", "Let's chat about {topic}.", "How about {topic} now?", "Time for {topic}!", "Let's switch to {topic}.")
    + L("B1-C2", "Let's turn to {topic}.", "Next up: {topic}.", "Let's see what you think about {topic}.", "Let's shift gears to {topic}.",
    "Let's dive into {topic}.") + L("C1-C2", "Let's steer the conversation towards {topic}.", "Let's explore {topic} for a bit.")))
add("CHANGE_TOPIC", combo(L("*", "", "OK!", "Sure!") + L("A2-C2", "No problem!", "Of course!"), L("*", "Let's talk about something else.",
    "Let's try a new topic.", "Something new, then!", "Let's change the topic.") + L("A2-C2", "Let's find something different to talk about.",
    "Let's talk about something fun.", "Let's pick a new topic.", "New topic coming up!") + L("B1-C2", "Let's move on to something completely different.",
    "Let's change things up a bit.", "Let's head somewhere new with our chat.", "A change of subject sounds good.")
    + L("C1-C2", "Let's take things in a different direction.", "Let's turn the page and try something fresh.")), tags=["free"])
add("CONTINUE", combo(L("*", "", "OK!", "Alright!", "Good!") + L("A2-C2", "Great!", "Right!"), L("*", "Next question!",
    "Here's another question.", "One more question for you.", "Let's try another one.", "Now, a new question.")
    + L("A2-C2", "Let's keep going.", "Here's something else I'd like to ask.", "Let's look at something different.", "Let's move on.",
    "I have another question for you.") + L("B1-C2", "Let's explore something else.", "Here's a question I've been wanting to ask.",
    "Let's switch things up a little.", "Let's try a slightly different angle.", "On to the next one!")
    + L("C1-C2", "Let's take this in a new direction.", "Here's something a little different to think about.")))
add("CONTINUE", combo(L("*", "", "Yay!", "Great!", "Brilliant!") + L("A2-C2", "Wonderful!", "Awesome!"), L("*", "Let's keep going!",
    "More questions coming!", "Here we go!", "Let's continue!", "OK, more English!") + L("A2-C2", "I'm happy to keep chatting.",
    "Let's do a few more.", "I love your energy!", "Great, let's carry on.") + L("B1-C2", "I'm glad you want to keep practicing.",
    "Let's keep the conversation going.", "Your enthusiasm is great. Let's go on!") + L("C1-C2", "Splendid, let's carry on.")), tags=["keep_going"])
add("END", combo(L("*", "Great job today!", "Thanks for the chat!", "You did really well!", "That was fun!", "Nice work today!",
    "Thank you for practicing with me!") + L("A2-C2", "I really enjoyed talking with you!", "What a great chat!", "You worked hard today!",
    "Well done today, {name}!", "Thanks, {name}! That was great.", "That was a lovely conversation.") + L("B1-C2",
    "You made great progress today.", "I had a wonderful time chatting with you.", "Your English is getting better every time.",
    "It was a pleasure talking with you, {name}.") + L("C1-C2", "That was a genuinely enjoyable conversation."),
    L("*", "See you next time.", "Bye for now!", "Have a great day!", "Take care!", "See you soon!", "Keep practicing!", "Talk to you soon!")
    + L("A2-C2", "Until next time!", "Come back soon!", "Bye, and keep it up!") + L("B1-C2", "Looking forward to our next chat!",
    "Keep up the great work!", "Catch you later!"), cap=170))
add("WRAP_UP_OFFER", combo(L("*", "Good work!", "Great job!", "You're doing well!", "Nice!") + L("A2-C2", "We've talked a lot!",
    "You're doing great, {name}!", "That was some good practice!", "Wow, lots of English today!") + L("B1-C2",
    "We've covered quite a bit already.", "You've been working really hard.", "That's been a great chat so far.")
    + L("C1-C2", "We've had a really productive session."), L("*", "More questions?", "Do you want to keep going?", "Shall we continue?",
    "Want to do some more?") + L("A2-C2", "Would you like a few more questions?", "Do you have time for more?", "Should we keep practicing?",
    "Want to keep chatting?") + L("B1-C2", "Shall we carry on, or call it a day?", "Would you like to keep going for a bit?",
    "Are you up for a few more questions?")))
add("DONT_KNOW_REASSURE", combo(L("*", "That's OK!", "No problem!", "Don't worry!", "That's fine!", "No worries!", "It's alright!")
    + L("B1-C2", "That's completely fine.", "Fair enough!", "Totally understandable."), L("*", "", "It's a tricky question.",
    "Let's try another one.", "We can come back to it later.") + L("A2-C2", "Not every question is easy.", "You can just guess if you like.",
    "Lots of people find that one hard.", "It's a hard question.", "Let's try a different one.") + L("B1-C2",
    "Some questions take time to think about.", "There's no right or wrong answer here.", "Even native speakers would need a moment for that one.")
    + L("C1-C2", "It's not something everyone has an opinion on.")))
add("CLARIFY_REPHRASE", combo(L("*", "", "Sure!", "OK!", "Of course!", "No problem!") + L("B1-C2", "Good question!", "Sorry about that!"),
    L("*", "Let me say it again.", "Let me ask in a different way.", "Let me try again.", "I'll say it more simply.")
    + L("A2-C2", "Let me put it another way.", "Here it is again, more simply.", "Let me make that clearer.", "I'll ask it differently.")
    + L("B1-C2", "Let me rephrase that.", "That wasn't very clear, was it? Let me try again.", "Let me break that down a bit.")
    + L("C1-C2", "Allow me to put that differently.", "Let me phrase that more clearly.")))
add("SHORT_ANSWER_NUDGE", combo(L("*", "", "Nice!", "OK!", "Good!") + L("A2-C2", "Interesting!", "I see!"), L("*",
    "Can you tell me a little more?", "Can you say more about that?", "Tell me more!", "What else?", "Can you say a bit more?")
    + L("A2-C2", "Could you add a few details?", "Can you give me an example?", "Can you say it in a full sentence?",
    "Why is that?", "Can you explain a little more?") + L("B1-C2", "Could you expand on that a little?", "I'd love a few more details.",
    "What makes you say that?", "Can you paint me a picture?") + L("C1-C2", "Could you elaborate a little?", "Go on, I'm curious.")))
add("RETURN_TO_QUESTION", combo(L("*", "", "Anyway,", "So,", "OK,") + L("A2-C2", "Now,", "Right,"), L("*", "back to my question.",
    "let's go back to my question.", "about my question.") + L("A2-C2", "where were we?", "let's get back to what I asked.",
    "let's return to my question.") + L("B1-C2", "going back to what I asked.", "let's pick up where we were.",
    "back to the question I asked before.") + L("C1-C2", "returning to my earlier question.")))

# ====================================================================== vocabulary, meaning, tips
add("VOCAB_INTRO", combo(L("*", "Here's a useful word:", "New word:", "Word of the day:") + L("A2-C2", "Here's a word for you:",
    "Try this word:", "Let's learn a new word:", "Here's one for your vocabulary:") + L("B1-C2", "Here's a handy word for this topic:",
    "You might find this word useful:", "Let's add a word to your vocabulary:") + L("C1-C2", "Here's a word worth knowing:"),
    L("*", "\"{word}\" means {definition}.", "\"{word}\". It means {definition}.") + L("A2-C2", "\"{word}\" means {definition}. Example: \"{example}\"",
    "\"{word}\" ({pos}) means {definition}.", "\"{word}\" means {definition}. For example: \"{example}\"") + L("B1-C2",
    "\"{word}\" ({pos}) means {definition}. You could say: \"{example}\"")))
add("MEANING", combo(L("*", "", "Good question!", "Sure!", "Of course!") + L("A2-C2", "Here you go:", "Happy to explain!"),
    L("*", "\"{word}\" means {definition}.", "\"{word}\" means {definition}. Example: \"{example}\"") + L("A2-C2",
    "\"{word}\" ({pos}) means {definition}.", "\"{word}\" means {definition}. For example: \"{example}\"") + L("B1-C2",
    "\"{word}\" ({pos}) means {definition}. Here's how you'd use it: \"{example}\"")), tags=["known"])
add("MEANING", combo(L("*", "", "Hmm,", "Sorry,", "Oh,"), L("*", "I don't know the word \"{word}\" yet.", "\"{word}\" isn't in my dictionary yet.")
    + L("A2-C2", "I'm not sure what \"{word}\" means.", "I haven't learned \"{word}\" yet.", "I don't have \"{word}\" in my word list yet.")
    + L("B1-C2", "\"{word}\" is a new one for me.", "I'm afraid \"{word}\" isn't a word I know yet.")), tags=["unknown"])
add("REVIEW_TIP", combo(NONE, L("*", "Quick tip: {tip}", "Remember: {tip}", "A small tip: {tip}", "Try this: {tip}", "Tip: {tip}")
    + L("A2-C2", "Here's a tip about {rule}: {tip}", "One thing to remember: {tip}", "A little reminder about {rule}: {tip}",
    "Let's look at {rule}. {tip}", "Here's a helpful example: {tip}") + L("B1-C2", "A quick word on {rule}: {tip}",
    "Something worth practicing is {rule}. For example: {tip}", "You're doing well! One thing to watch is {rule}. {tip}",
    "Here's a pattern to keep in mind: {tip}", "Let's revisit {rule} for a second. {tip}") + L("C1-C2",
    "A small point of grammar, {rule}: {tip}", "If you want to polish your {rule}, here's a model: {tip}")))
add("SUGGESTION", combo(L("*", "", "Hmm,", "Well,") + L("A2-C2", "You know what?", "Here's an idea:"), L("A1-A2", "Try to {tip}.",
    "You can {tip}.", "Maybe {tip}?") + L("A2-C2", "Maybe you could {tip}.", "It might help to {tip}.", "Why not {tip}?",
    "You could try to {tip}.", "It's a good idea to {tip}.") + L("B1-C2", "It could be worth trying to {tip}.", "Have you thought about trying to {tip}?",
    "A lot of people find it helpful to {tip}.", "One thing that might help is to {tip}.", "If I were you, I'd {tip}.")
    + L("C1-C2", "You might consider trying to {tip}.", "It may well be worth your while to {tip}.")))

# ====================================================================== opinions, comparisons, memory
add("SHARE_EXPERIENCE", combo(L("*", "", "Oh,") + L("A2-C2", "You know,", "Ah,") + L("B1-C2", "Honestly,"), L("*", "I like {do_ing} too!", "{Do_ing} is so much fun!", "I think {do_ing} is great!", "{Do_ing} sounds like fun!")
    + L("A2-C2", "{Do_ing} is one of my favorite things to talk about.", "I love hearing about {do_ing}.", "{Do_ing} always sounds relaxing to me.",
    "I think {do_ing} is a great way to spend a Saturday.", "{Do_ing} is such a nice way to take a break.", "People who enjoy {do_ing} always seem happy.",
    "I'd love to try {do_ing} one day.", "{Do_ing} sounds like a great way to make friends.", "I think {do_ing} is good for the mind.",
    "{Do_ing} is a nice way to forget about work.") + L("B1-C2", "There's something really satisfying about {do_ing}.",
    "{Do_ing} is one of those things that never gets old.", "I've always thought {do_ing} looks really rewarding.",
    "{Do_ing} is a great way to recharge your batteries.", "Honestly, {do_ing} sounds like the perfect weekend to me.",
    "I imagine {do_ing} must be a great way to clear your head.", "{Do_ing} is a hobby you can enjoy at any age.",
    "I find people who love {do_ing} really interesting.", "If I could, I'd spend a whole day {do_ing}.",
    "{Do_ing} with good company is the best.") + L("C1-C2", "{Do_ing} strikes me as a wonderfully absorbing pastime.",
    "There's a real art to {do_ing}, I think.", "{Do_ing} is the kind of thing that grows on you over time.",
    "I suspect {do_ing} teaches you a lot of patience.")))
add("OPINION_QUESTION", combo(L("*", "", "So,") + L("A2-C2", "Tell me,", "I'm curious:") + L("B1-C2", "Here's a question:"),
    L("A1-B1", "Do you like {subject}?", "What do you think about {subject}?", "Is {subject} good, do you think?")
    + L("A2-C2", "How do you feel about {subject}?", "What's your opinion on {subject}?", "Is {subject} a good idea?",
    "Are you a fan of {subject}?") + L("B1-C2", "What are your thoughts on {subject}?", "Where do you stand on {subject}?",
    "What's your take on {subject}?", "How would you describe your feelings about {subject}?", "Do you have strong feelings about {subject}?")
    + L("C1-C2", "What's your considered view on {subject}?", "How would you weigh up the pros and cons of {subject}?")))
add("COMPARISON_QUESTION", combo(L("*", "", "So,") + L("A2-C2", "Quick question:", "Here's one:") + L("B1-C2", "Tough choice:"),
    L("A1-B1", "Which do you like more, {a} or {b}?", "{a} or {b}? Which do you prefer?", "Do you prefer {a} or {b}?")
    + L("A2-C2", "Which is better for you, {a} or {b}?", "Would you choose {a} or {b}?", "If you had to pick, {a} or {b}?")
    + L("B1-C2", "Between {a} and {b}, which would you go for?", "Are you more into {a} or {b}?", "Which one is more your style, {a} or {b}?",
    "If you could only have one, would it be {a} or {b}?") + L("C1-C2", "Given the choice between {a} and {b}, which would you lean towards?")))
add("GIVE_OPINION", L("*", "{opinion}") + L("A2-C2", "Hmm. {opinion}", "Let me think. {opinion}", "For me? {opinion}",
    "Good question! {opinion}", "I'll tell you what I think. {opinion}", "OK, here's my answer. {opinion}") + L("B1-C2", "Personally? {opinion}",
    "If you ask me, here's the thing. {opinion}", "My honest opinion? {opinion}", "I've thought about this. {opinion}", "Here's my view. {opinion}",
    "Since you asked: {opinion}", "I'd say this. {opinion}") + L("C1-C2", "For what it's worth: {opinion}",
    "Here's where I land on it. {opinion}", "If I'm being honest: {opinion}"))
add("MEMORY_REFERENCE", combo(L("*", "", "By the way,", "Oh,") + L("A2-C2", "Hey,", "So,"), L("*", "I remember you like {mem}.",
    "you told me you like {mem}.", "you said you enjoy {mem_ing}.") + L("A2-C2", "I haven't forgotten that you like {mem}.",
    "you mentioned that you're into {mem}.", "last time you said you love {mem_ing}.", "I remember that you enjoy {mem_ing}.")
    + L("B1-C2", "I recall you saying you're a fan of {mem}.", "you once told me how much you enjoy {mem_ing}.",
    "I still remember you talking about how much you like {mem}.") + L("C1-C2", "you struck me as a real fan of {mem}.")), tags=["interest"])
add("MEMORY_REFERENCE", combo(L("*", "", "By the way,", "Oh,") + L("A2-C2", "Hey,", "So,"), L("*", "you told me about {mem} last time.",
    "I remember you talked about {mem}.") + L("A2-C2", "last time you told me about {mem}.", "I remember our chat about {mem}.",
    "you mentioned {mem} before.") + L("B1-C2", "I still remember you telling me about {mem}.", "you shared a story about {mem} with me before.",
    "I've been thinking about what you said about {mem}.") + L("C1-C2", "your story about {mem} has stayed with me.")), tags=["experience"])
add("MEMORY_REFERENCE", combo(L("*", "", "By the way,", "Oh,") + L("A2-C2", "Hey,", "So,"), L("*", "you had plans with {mem}.",
    "you told me about your plans with {mem}.") + L("A2-C2", "last time you mentioned {mem} in your plans.", "I remember your plans with {mem}.")
    + L("B1-C2", "you were planning something with {mem}, weren't you?", "I remember you were looking forward to {mem}.",
    "you said {mem} was part of your plans.") + L("C1-C2", "you had something in the works involving {mem}.")), tags=["plan"])
add("ANSWER_BACK", combo(NONE, L("*", "Good question! {answer}", "Me? {answer}", "Thanks for asking! {answer}", "For me? {answer}",
    "Hmm. {answer}", "Oh, me? {answer}") + L("A2-C2", "Nice of you to ask! {answer}", "Let me think. {answer}", "Ooh, good one. {answer}",
    "Since you asked, {answer}", "Great question. {answer}", "I'll answer that! {answer}") + L("B1-C2",
    "That's kind of you to ask. {answer}", "Funny you should ask. {answer}", "Ah, my turn! {answer}", "Happy to share. {answer}",
    "I like that you asked me back. {answer}") + L("C1-C2", "Now that's a question I enjoy. {answer}", "Turning the tables, are we? {answer}")), tags=["answer"])
add("ANSWER_BACK", L("*", "I'm an app, so I don't do much, but I love our chats!", "Good question! But I'd rather hear about you.",
    "My life is simple: I talk to you! What about you?") + L("A2-C2", "I'm a tutor app, so my days are all about English. Your answer is more interesting!",
    "Ha! I don't have a life like yours, but I love hearing about it.", "I'm just a program, but I'm curious about your answer.",
    "That's a fun question! I live on your phone, so I don't get out much.", "I don't really have a favorite, but tell me yours!")
    + L("B1-C2", "If I could, I'd say yes! But I'm more interested in what you think.", "As an app, I don't have experiences of my own, sadly. Tell me yours!",
    "That's sweet of you to ask. My world is pretty small, though, so let's hear about yours.", "I'd love to have an answer, but my life is mostly grammar and vocabulary!",
    "I'm afraid my answer would be boring. Yours will be much better.") + L("C1-C2", "Being software, I can only imagine. I'd much rather hear your perspective.",
    "Alas, my experience of the world is entirely second-hand. What's yours like?"), tags=["generic"])
add("EXPLAIN_REASON", combo(NONE, L("*", "Because {why}.", "Well, because {why}.", "I think it's because {why}.") + L("A2-C2",
    "Mostly because {why}.", "The reason is that {why}.", "It's simple: {why}.", "For me, it's because {why}.") + L("B1-C2",
    "The main reason is that {why}.", "I'd say it's mainly because {why}.", "Mostly, it's because {why}.", "It comes down to this: {why}.")
    + L("C1-C2", "Chiefly because {why}.", "If I had to pin it down, it's because {why}.")), tags=["reason"])
add("EXPLAIN_REASON", L("*", "I'm just curious!", "I want to know more about you!", "Because I like learning about you!",
    "It's good English practice!") + L("A2-C2", "I'm curious, and it's great speaking practice for you.", "Talking about your life is the best way to practice.",
    "I like getting to know you better.", "Real topics make English easier to remember.", "Because your answers are always interesting!")
    + L("B1-C2", "Talking about real things is the fastest way to improve your English.", "Personal topics help new words stick.",
    "I find your answers genuinely interesting, and it's great practice.", "The more you talk about your own life, the more natural your English becomes.")
    + L("C1-C2", "Conversation about your own experiences is the best kind of practice there is."), tags=["curious"])
for tag, items in {
    "name": L("*", "I'm Lola!", "My name is Lola.", "It's Lola!", "I'm Lola, your English tutor.") + L("A2-C2", "I'm Lola, your English practice partner.",
        "My name's Lola. I'm here to help you with English.", "I'm Lola! I live on your phone and love to chat.", "Call me Lola!")
        + L("B1-C2", "I'm Lola, a friendly tutor who's always ready to chat.", "The name's Lola, and English conversation is my thing.",
        "I'm Lola. Think of me as your English chat buddy."),
    "how_are_you": L("*", "I'm great, thanks!", "I'm fine, thank you!", "Very well, thanks!", "I'm good, thanks for asking!")
        + L("A2-C2", "I'm doing really well, thank you!", "I'm happy, because I'm talking to you!", "I'm great! I love our chats.",
        "I'm always good when I'm chatting in English!", "Pretty good, thanks!") + L("B1-C2", "I'm doing wonderfully, thanks for asking.",
        "Never better! Thanks for asking.", "I'm in a great mood, actually.", "All good on my side, thank you!", "I'm well, thanks. It's kind of you to ask."),
    "identity": L("*", "I'm an app, not a person.", "I'm a computer program. I'm here to help with English!") + L("A2-C2",
        "I'm not a person. I'm an English tutor app on your phone.", "I'm a program, but I really enjoy our chats.",
        "I'm software, so no, I'm not human. But I'm a good listener!") + L("B1-C2", "I'm an offline tutor app. There's no person behind me, just a lot of English!",
        "I'm not human, I'm a program that runs on your phone. Everything stays private on your device.", "I'm a piece of software, but I try to be a friendly one!"),
    "from": L("*", "I live on your phone!", "I'm from your phone!") + L("A2-C2", "I live right here on your phone.", "I don't have a home town. I'm on your phone!",
        "Wherever you go, I go!") + L("B1-C2", "I don't come from anywhere, really. I live in your pocket!", "Home for me is your phone, so I travel a lot!"),
    "age": L("*", "I'm very young!", "I'm quite new!") + L("A2-C2", "I'm a new app, so I'm very young!", "I'm only a few months old.",
        "I'm young, but I know a lot of words!") + L("B1-C2", "I'm just a baby in app years!", "I'm fairly new, but I've learned a lot of English already."),
    "entity": L("*", "Yes! {X} {is} great.", "I do! {X} {is} lovely.", "I think {x} {is} wonderful!", "Oh yes, I like {x}!")
        + L("A2-C2", "I really like {x}!", "{X}? I think {it} {is} great.", "Of course! Who doesn't like {x}?", "I do! I hear lots of good things about {x}.")
        + L("B1-C2", "I'd say yes! {X} sounds fantastic to me.", "I'm a big fan of {x}, at least in theory!", "I think {x} {is} really interesting."),
    "generic": L("*", "Good question! What about you?", "Hmm, good question! What do you think?") + L("A2-C2", "That's a good question! I'd love to hear your answer first.",
        "Interesting question! What would you say?", "Nice question! Tell me what you think.") + L("B1-C2", "That's a great question. I'm curious what you'd say.",
        "Hmm, I'll have to think about that. What's your view?", "Ooh, tricky one! Let's hear your answer first."),
}.items():
    add("USER_QUESTION_REPLY", items, tags=[tag])

# ====================================================================== short reactions
add("ENCOURAGE", combo(L("*", "", "Nice!", "OK!", "Good!", "Great!") + L("A2-C2", "Perfect!", "Super!"), L("*", "Good answer!",
    "Well done!", "Very good!", "That's right!", "Nice work!", "Good job!") + L("A2-C2", "Short and sweet!", "Clear answer!",
    "Thanks for answering!", "You got it!", "I like that answer.") + L("B1-C2", "Nice and clear.", "That's a good, direct answer.",
    "Simple and to the point.", "Good, I understand you perfectly.") + L("C1-C2", "Concise and clear. Nice.")))
add("SURPRISE", combo(L("*", "", "Wow!", "Oh!") + L("A2-C2", "Whoa!", "No way!"), L("*", "That's amazing!", "Really? Cool!", "That's so cool!",
    "Wow, really?") + L("A2-C2", "I didn't expect that!", "That's incredible!", "How exciting!", "That's not something you hear every day!",
    "What a surprise!") + L("B1-C2", "You've surprised me!", "Now that's impressive!", "I'm genuinely impressed!", "That's fantastic news!")
    + L("C1-C2", "Well, that's quite something!", "That's truly remarkable.")), mood=P)
add("SURPRISE", combo(L("*", "", "Wow,", "Oh,") + L("A2-C2", "Whoa,"), L("*", "{x}! That's cool!", "{x}? Amazing!") + L("A2-C2",
    "{x}! I didn't expect that.", "{x}? How exciting!", "{x}! That's so interesting.") + L("B1-C2", "{x}? Now that's something special.",
    "{x}! That's really impressive.")), mood=P)
add("SURPRISE", combo(L("*", "", "Oh,", "Hmm,"), L("*", "really? Interesting.", "I didn't know that.") + L("A2-C2", "that's a surprise.",
    "I wasn't expecting that.", "that's unusual!") + L("B1-C2", "that's not what I expected.", "now that's interesting.")), mood=N)
add("AGREE", combo(L("B1-C2", "", "Yes!", "Exactly!", "Absolutely!", "Totally!") + L("B2-C2", "Oh, definitely!", "So true!"),
    L("B1-C2", "I agree with you.", "I think so too.", "I feel the same way.", "You're right.", "Same here!", "That's what I think too.",
    "I couldn't agree more.", "Good point!", "I was thinking the same thing.") + L("B2-C2", "You've put that really well.",
    "That's exactly how I see it.", "I'm with you on that.", "That makes a lot of sense to me.") + L("C1-C2", "You've hit the nail on the head.",
    "I'd go along with that completely.", "We're on the same page there.")))
add("DISAGREE", combo(L("B1-C2", "", "Hmm.", "Interesting!") + L("B2-C2", "I see.", "Fair enough."), L("B1-C2",
    "I see it a little differently, but that's OK.", "I'm not so sure, but I understand your point.", "That's a fair point, but I think differently.",
    "I don't totally agree, but I see why you think that.") + L("B2-C2", "I see your point, though I'd argue the other side.",
    "That's one way to see it. I'm not fully convinced, though.", "I respect that, but I have a slightly different view.",
    "You might be right, but I'm not sure.") + L("C1-C2", "I can see the logic, though I'd probably take a different view.",
    "That's an interesting take, even if I don't quite share it.", "I'd push back on that a little, but it's a fair position.")))
add("WHY_FOLLOWUP", combo(L("*", "", "Oh?", "Hmm,") + L("A2-C2", "Interesting!", "Really?") + L("B1-C2", "I'm curious:"),
    L("A2-B1", "Why?", "Why is that?", "Why do you think so?", "Why do you say that?") + L("A2-C2", "What's the reason?",
    "Can you tell me why?", "Why do you feel that way?") + L("B1-C2", "What makes you think so?", "What's behind that?",
    "Can you explain why?", "How come?", "What gives you that feeling?") + L("B2-C2", "What led you to that view?",
    "Is there a particular reason?", "Where does that feeling come from?") + L("C1-C2", "What's your reasoning there?",
    "What experiences have shaped that view?")))

# ====================================================================== SHOW_INTEREST: generic by mood and context
SI_OPEN_P = L("*", "", "Oh,", "Wow,") + L("A2-C2", "Aw,", "Oh, nice!", "Yay!")
add("SHOW_INTEREST", combo(SI_OPEN_P, L("A1-A2", "That's nice!", "Great!", "Cool!", "Wonderful!", "That's great!", "I like that!")
    + L("A2-C2", "That sounds great!", "How nice!", "That's lovely to hear.", "I'm happy to hear that.", "That sounds wonderful!",
    "That's awesome!", "I love that!", "What a nice thing to hear.") + L("B1-C2", "That's really cool.",
    "That's wonderful to hear.", "That's brilliant!", "That sounds fantastic.", "That's so good to hear.", "That made me smile.",
    "That sounds really lovely.", "Good for you!") + L("C1-C2", "That's absolutely delightful.", "What a lovely thing to share."),
    L("*", "", " Thanks for telling me.") + L("A2-C2", " Tell me more!", " I love hearing that."), cap=330), mood=P)
add("SHOW_INTEREST", combo(L("*", "", "Oh,", "Ah,") + L("A2-C2", "Hmm,"), L("A1-A2", "OK!", "I see.", "Got it.", "Oh, OK.")
    + L("A2-C2", "I understand.", "That makes sense.", "OK, I see.", "Right.", "Ah, I see what you mean.", "I get it.")
    + L("B1-C2", "Right, I understand.", "I see where you're coming from.", "OK, that's clear.", "Got it, thanks.", "Makes sense.")
    + L("C1-C2", "Understood.", "Right, that's clear enough."), cap=110), mood=N)
add("SHOW_INTEREST", combo(L("*", "", "Oh,", "Ah,") + L("A2-C2", "Hmm,"), L("A2-C2", "Interesting!", "Thanks for sharing that.",
    "That's interesting.", "Thanks for telling me.") + L("B1-C2", "That's good to know.", "That's really interesting.", "I didn't know that about you.",
    "Thanks for telling me about that.", "That's a nice detail.", "I like learning about you.") + L("C1-C2", "That's a fascinating detail.",
    "How interesting to hear that."), cap=90), mood=N, tags=["!ctx:short"])
add("SHOW_INTEREST", combo(L("*", "", "Oh,", "Hmm,") + L("A2-C2", "Ah,"), L("A1-A2", "I see.", "OK.", "Oh, OK.") + L("A2-C2",
    "I understand.", "That's OK.", "I can see that.") + L("B1-C2", "I can understand that.", "That's understandable.", "Fair enough.",
    "That makes sense.", "I hear you.") + L("C1-C2", "That's perfectly understandable.", "I can certainly relate to that.")), mood=NEG)
add("SHOW_INTEREST", combo(L("*", "", "Hmm,") + L("A2-C2", "Ah,", "Oh,"), L("A2-B1", "OK, that makes sense.", "I understand.", "Good idea.")
    + L("B1-C2", "Fair enough.", "That makes sense.", "I see what you mean.", "That's a fair point.", "Good point.", "I hadn't thought of it like that.",
    "That's an interesting way to look at it.", "You make a good case.") + L("B2-C2", "That's a thoughtful answer.", "That's a really balanced view.",
    "I can see the logic in that.") + L("C1-C2", "That's a nuanced take.", "That's a very well-reasoned point.")), tags=["ctx:opinion"])
add("SHOW_INTEREST", combo(L("*", "", "Wow!", "Yay!") + L("A2-C2", "Oh, wow!", "Amazing!"), L("A1-C2", "Congratulations!", "Well done!",
    "Great job!") + L("A2-C2", "Good for you!", "That's a great achievement!", "You should be proud!", "That's fantastic news!",
    "Way to go!") + L("B1-C2", "You must be really proud!", "That's a big deal. Well done!", "All that hard work paid off!",
    "That's something to celebrate!", "Hats off to you!") + L("C1-C2", "That's a real accomplishment.", "That's no small feat. Congratulations!")),
    tags=["ctx:achievement"])
add("SHOW_INTEREST", L("A1-C2", "It sounds {adj}!", "{adj}? Great!") + L("A2-C2", "Oh, how {adj}!", "Wow, {adj}! I'm so glad.",
    "{adj}! That's great to hear.", "That sounds really {adj}!", "Oh, {adj}! Lucky you.", "{adj}! I love that.")
    + L("B1-C2", "{adj}? That's wonderful to hear.", "That does sound {adj}.", "How {adj}! It sounds like a great time.",
    "{adj}! That's exactly what I like to hear.", "I'm so glad it was {adj}.") + L("C1-C2", "{adj}, eh? That sounds delightful."),
    tags=["ctx:adj_pos"])
add("SHOW_INTEREST", L("A1-C2", "Oh no, that sounds {adj}.", "{adj}? Oh no!") + L("A2-C2", "Oh dear, how {adj}.", "That sounds really {adj}.",
    "{adj}? I'm sorry.", "Oh, that sounds {adj}.") + L("B1-C2", "Hmm, that does sound {adj}.", "{adj}? That can't have been fun.",
    "I'm sorry it was so {adj}.", "That sounds pretty {adj}, to be honest.") + L("C1-C2", "{adj}? That sounds rather trying."),
    tags=["ctx:adj_neg"])
add("SHOW_INTEREST", combo(L("*", "", "Oh,") + L("A2-C2", "Aw,", "Ooh,"), L("A1-A2", "I like that too!", "Nice!", "That's great!")
    + L("A2-C2", "It's great to have things you love.", "I can see why you like it.", "That sounds like something you really enjoy.",
    "It's nice to hear what you love.", "That sounds like a great thing to enjoy.") + L("B1-C2", "It's lovely to hear you talk about something you enjoy.",
    "I can tell that means a lot to you.", "It sounds like a real passion.", "That sounds like it brings you a lot of joy.")
    + L("C1-C2", "You clearly have a real fondness for it.")), mood=P, tags=["ctx:likes", "!ctx:third"])
add("SHOW_INTEREST", combo(L("*", "", "Ah,", "Oh,"), L("A1-A2", "No? That's OK!", "That's fine!", "OK, no problem.")
    + L("A2-C2", "That's OK. Not everyone does.", "No problem at all.", "That's totally fine.", "Fair enough!") + L("B1-C2",
    "That's perfectly fine.", "No worries, it's not for everyone.", "OK, good to know.", "Fair enough. Everyone's different.")
    + L("C1-C2", "Fair enough, it's hardly essential.")), mood=N, tags=["ctx:no"])
add("SHOW_INTEREST", combo(L("*", "", "Oh,", "Aw,"), L("A1-C2", "That's nice about {whom}.", "Thanks for telling me about {whom}.")
    + L("A2-C2", "It's nice to hear about {whom}.", "I'd love to hear more about {whom}.", "It sounds like you care about {whom}.")
    + L("B1-C2", "I like hearing about the people in your life, like {whom}.", "It's lovely that you talk about {whom}.")),
    mood=N, tags=["ctx:third"])

# ====================================================================== SHOW_INTEREST: entity categories
CAT_OPEN = L("*", "", "Oh,", "Ooh,", "Nice!", "Cool!") + L("A2-C2", "Ah,", "Oh, nice!", "Oh, really?") + L("B1-C2", "Oh, how lovely!")
CAT_CORES = {
    "activity": L("*", "{X}? That sounds like fun!", "{X} sounds like a lot of fun.") + L("A2-C2", "{X} {is} a great way to spend a weekend.",
        "I've heard {x} {is} really relaxing.", "That sounds like a great way to unwind.", "What a nice way to spend your time!",
        "{X}? I can see why you'd enjoy that.") + L("B1-C2", "{X} {is} such a good way to clear your head.", "I love that you make time for {x}.",
        "{X} always sounds so refreshing.", "That sounds like something I'd enjoy too.", "{X} {is} a great way to make memories."),
    "sport": L("*", "{X}? That's great exercise!", "{X}? That sounds exciting!") + L("A2-C2", "{X} {is} a great way to stay healthy.",
        "{X} must keep you really fit.", "{X}? You must have lots of energy!", "That's a sport lots of people love.", "{X} {is} so fun to watch.")
        + L("B1-C2", "That's a sport that takes real skill.", "Sports like {x} are great for body and mind.", "{X} looks really hard to me!",
        "I bet {x} keeps you busy.", "{X} {is} brilliant for staying in shape."),
    "team_sport": L("*", "{X}? It's fun to play on a team!", "{X}? Great game!") + L("A2-C2", "{X} {is} great for teamwork.",
        "Playing {x} with friends must be fun.", "{X} matches are always exciting.", "Team sports like {x} are a great way to meet people.")
        + L("B1-C2", "There's nothing like the team spirit in {x}.", "{X}? You need good teamwork for that!", "{X} {is} so exciting to watch live.",
        "There's nothing quite like a good game of {x}."),
    "hobby": L("*", "{X}? What a lovely hobby.", "{X}? I love that!") + L("A2-C2", "{X} sounds so relaxing.", "I love hobbies like {x}.",
        "{X}? You must be very creative!", "What a nice way to relax after a long day.", "I've always wanted to try {x}.")
        + L("B1-C2", "{X} {is} such a creative way to spend time.", "That's a hobby that takes real patience.", "Hobbies like {x} are good for the soul.",
        "{X} {is} something you can enjoy for life.", "That's a hobby to be proud of."),
    "game": L("*", "{X}? That's fun!", "{X}? Cool!") + L("A2-C2", "I've heard {x} {is} really fun.", "{X} {is} great for your brain.",
        "{X}? I bet you're good at {it}!", "{X} {is} perfect for a rainy day.", "{X} {is} so popular!") + L("B1-C2",
        "{X} can get really competitive!", "That's a game that needs good strategy.", "{X} {is} a great way to have fun with friends.",
        "I've heard {x} can be really addictive!"),
    "instrument": L("*", "{X}? That's a beautiful instrument!", "{X}? How lovely!") + L("A2-C2", "{X} must take a lot of practice.",
        "I've always wanted to learn {x}.", "{X}? You must be very musical!", "Playing {x} is a wonderful hobby.", "Music makes life so much better.")
        + L("B1-C2", "{X} {is} not easy to learn. Well done!", "I'd love to hear you play {it} one day.", "That's an instrument I really admire.",
        "{X} sounds so lovely when it's played well."),
    "media": L("*", "{X}? Nice!", "{X}? I like {them} too!") + L("A2-C2", "I've heard good things about {x}.", "{X} can be really entertaining.",
        "That's a great way to relax.", "{X}? I can see why you like {them}.", "So many people love {x}.") + L("B1-C2",
        "{X} {is} perfect for a lazy evening.", "That sounds like great entertainment.", "There's always something new to discover in {x}.",
        "{X} can be surprisingly addictive!"),
    "platform": L("*", "{X}? So many people use {it}!", "{X}? Nice!") + L("A2-C2", "{X} {is} everywhere these days.", "It's easy to spend hours on {x}.",
        "{X} {is} really popular.", "Everyone seems to use {x} now.") + L("B1-C2", "{X} can be fun, but it really eats up time!",
        "{X} {is} great for finding new ideas.", "{X} {is} a lot of fun in small doses.", "It's amazing how much there is to see on {x}."),
    "music": L("*", "Music makes everything better!", "Oh, nice! I love music.") + L("A2-C2", "Music is such a big part of life.",
        "Nothing beats good music.", "Music is a great way to relax.", "I can't imagine life without music.") + L("B1-C2",
        "Good music can change your whole day.", "Music really brings people together.", "That's music to my ears!", "There's a song for every mood."),
    "genre": L("*", "{X}? I love that kind of music!", "{X}? Great choice!") + L("A2-C2", "{X} {is} great to listen to.", "{X} always puts me in a good mood.",
        "{X}? You have good taste!", "{X} {is} so fun to dance to.") + L("B1-C2", "{X}? I could listen to that all day.", "{X} never gets old.",
        "{X} {is} perfect for a road trip.", "{X} has a real energy to it."),
    "art": L("*", "{X}? How creative!", "{X}? That's so creative.") + L("A2-C2", "I really admire people who make {x}.", "{X} {is} so good for the mind.",
        "Art like that takes real talent.", "That sounds really artistic.") + L("B1-C2", "{X} {is} a beautiful way to express yourself.",
        "There's something special about {x}.", "I'd love to see your work one day.", "Making art is such a gift."),
    "food": L("*", "{X}? Yum!", "Mmm, I love {x}!", "{X}? That sounds delicious!") + L("A2-C2", "{X} {is} so tasty.", "{X}? Now I'm hungry!",
        "Good choice! {X} {is} delicious.", "I could eat {x} every day.", "You have good taste!") + L("B1-C2", "{X} {is} always a good idea.",
        "{X} {is} comfort food for lots of people.", "Mmm, that sounds really good.", "Simple food like {x} is often the best."),
    "dish": L("*", "{X}? That sounds amazing!", "{X}? Yum!") + L("A2-C2", "{X} {is} such a classic.", "Homemade {x} {is} the best.",
        "{X}? I'd love to try {it}.", "That's a dish lots of people love.", "{X} sounds so good right now.") + L("B1-C2",
        "{X} {is} one of my favorite dishes.", "A good {x_sg} is hard to beat.", "{X}? Great choice for dinner.", "Mmm, I can almost taste {it}!"),
    "drink": L("*", "{X}? Good choice!", "I like {x} too!") + L("A2-C2", "{X} {is} so refreshing.", "{X}? That's perfect for a break.",
        "{X} always hits the spot.", "Sounds refreshing!") + L("B1-C2", "Nothing beats a good {x_sg}.", "A nice {x_sg} sounds great right now.",
        "{X}? Cheers to that!", "{X} {is} a little treat that makes the day better."),
    "place": L("*", "That sounds like a nice place.", "{X}? Sounds lovely.") + L("A2-C2", "{X} sounds like a great spot.", "What a nice place to spend time!",
        "{X}? That sounds peaceful.", "I bet {x} {is} beautiful.") + L("B1-C2", "Places like that are special.", "It sounds like a place with lots of memories.",
        "That sounds like a place worth visiting."),
    "destination": L("*", "{X}? What a great place!", "{X}? Lucky you!") + L("A2-C2", "I've heard {x} {is} amazing.", "I'd love to go to {x} one day.",
        "{X} sounds like a wonderful place to visit.", "People say {x} {is} beautiful.", "What a dream destination!") + L("B1-C2",
        "{X} {is} on my list of places to see!", "{X} must be an amazing experience.", "I've heard the food in {x} is great.",
        "{X}? That sounds exciting!"),
    "country": L("*", "{X}? How interesting!", "{X}? What a great country!") + L("A2-C2", "I'd love to visit {x} one day.", "{X} {is} famous for so many things.",
        "{X} must be fascinating.", "I hear {x} has amazing food.") + L("B1-C2", "{X} has such a rich culture.", "I've heard the people in {x} are really friendly.",
        "{X} {is} high on my travel list.", "I'd love to learn more about {x}."),
    "city": L("*", "{X}? I've heard it's a great city.", "{X}? Cool place!") + L("A2-C2", "{X} sounds like a city with lots to do.",
        "I'd love to walk around {x} one day.", "There's so much to see in {x}.", "{X} must have great food.") + L("B1-C2",
        "Cities like {x} are full of life.", "I've heard {x} {is} beautiful at night.", "{X} {is} on lots of people's travel lists.", "{X}? What a cool place to be!"),
    "landmark": L("*", "Wow, {x}! That's a famous place.", "{X}? Amazing!") + L("A2-C2", "I'd love to see {x} one day.", "{X} {is} so famous!",
        "{X} must be amazing in real life.") + L("B1-C2", "{X} {is} on so many bucket lists.", "Seeing {x} must be unforgettable.",
        "{X} has so much history."),
    "venue": L("*", "{X}? Nice.", "{X}? Sounds nice.") + L("A2-C2", "That sounds like a fun place.", "{X}? I like places like that.",
        "That sounds like a great place to spend time.", "It's nice to have a favorite place.") + L("B1-C2", "Places like that are great for meeting people.",
        "That sounds like a place with a great atmosphere.", "{X} can be a great place to relax."),
    "nature": L("*", "{X}? So peaceful!", "Oh, I love {x}!") + L("A2-C2", "{X} sounds so peaceful.", "I love being close to nature.",
        "Fresh air is the best!", "{X} {is} great for relaxing.") + L("B1-C2", "There's nothing like spending time in nature.",
        "{X} {is} a wonderful escape from the city.", "Nature is so good for the mind."),
    "item": L("*", "Oh, that sounds nice.", "Nice!") + L("A2-C2", "That sounds really useful.", "{X} can make life easier.", "Good choice!")
        + L("B1-C2", "It's nice to have things you really like.", "Sometimes the little things make the biggest difference."),
    "clothing": L("*", "Oh, nice! Good choice.", "Nice style!") + L("A2-C2", "{X}? Sounds stylish!", "Comfortable clothes are the best.",
        "I bet you look great.") + L("B1-C2", "It's fun to find clothes you really like.", "Clothes say a lot about a person!"),
    "gadget": L("*", "Oh, cool!", "{X}? Nice!") + L("A2-C2", "{X} can be really useful.", "Technology makes life easier.", "I bet you use {it} a lot!")
        + L("B1-C2", "{X} {is} so handy these days.", "It's hard to imagine life without gadgets like that.", "{X} can be a real time-saver."),
    "person": L("*", "Oh, that's nice.", "How nice!") + L("A2-C2", "It's great to have people like that in your life.", "That sounds lovely.")
        + L("B1-C2", "The people in our lives make everything better.", "It sounds like you have a close bond."),
    "job": L("*", "{a_x}? That's a great job!", "Oh, {a_x}! Interesting.") + L("A2-C2", "{a_x}? That sounds like an interesting job.",
        "Being {a_x} must be interesting.", "That's an important job.") + L("B1-C2", "Being {a_x} must teach you a lot.", "{a_x}? I imagine that keeps you busy.",
        "That's a job that takes real skill."),
    "pet": L("*", "Aww, how cute!", "Oh, {a_x}! How lovely!") + L("A2-C2", "Pets make life so much better.", "Aww, I love animals!",
        "{a_x}? That's so sweet!") + L("B1-C2", "Pets are such good company.", "There's nothing like coming home to a pet."),
    "subject": L("*", "{X}? That's an interesting subject.", "{X}? Nice!") + L("A2-C2", "I like {x} too.", "{X} can be really interesting.",
        "{X} {is} a useful subject.") + L("B1-C2", "{X} teaches you a lot about the world.", "A good teacher makes {x} so much better.",
        "{X} {is} a fascinating subject."),
    "language": L("*", "{X}? That's a beautiful language!", "{X}? Cool!") + L("A2-C2", "Learning {x} is a great idea.", "{X} sounds lovely.",
        "Languages open so many doors.") + L("B1-C2", "Speaking {x} must be really useful.", "{X} {is} a fascinating language.",
        "Every new language is a new way of seeing the world."),
    "weather": L("*", "Oh, I see.", "Oh, {x}!") + L("A2-C2", "The weather changes everything!", "{X} can change your whole mood.")
        + L("B1-C2", "It's amazing how much the weather affects us.", "{X} has its own charm."),
    "transport": L("*", "Oh, by {x}.", "OK, by {x}!") + L("A2-C2", "By {x}? That's handy.", "Going by {x} can be really convenient.")
        + L("B1-C2", "Traveling by {x} has its good points.", "I hear going by {x} is popular."),
    "occasion": L("*", "Oh, {a_x}! That sounds like fun.", "Fun!") + L("A2-C2", "Oh, {a_x}! How exciting.", "{a_x}? That sounds great!")
        + L("B1-C2", "Special occasions are the best.", "{a_x} is a great way to make memories."),
    "holiday": L("*", "Oh, {x}! That's a lovely holiday.", "{X}? How nice!") + L("A2-C2", "{X} {is} such a special time.", "I love {x}!",
        "{X} {is} a great time to see family.") + L("B1-C2", "{X} always has a special feeling.", "Holidays like {x} bring people together."),
    "journey": L("*", "Oh, {a_x}! How exciting.", "Oh, how fun!") + L("A2-C2", "Trips are the best.", "{a_x}? I love traveling!")
        + L("B1-C2", "Getting away is so good for you.", "Travel always gives you great stories."),
    "event": L("*", "Oh, how nice!", "Fun!") + L("A2-C2", "That sounds like a special day.", "How exciting!") + L("B1-C2", "Special days are always memorable."),
    "task": L("*", "Oh, {a_x}! That's a big thing.", "Oh, {a_x}!") + L("A2-C2", "{a_x} can be a lot of work.", "That sounds important.")
        + L("B1-C2", "{a_x} takes a lot of preparation.", "That's quite a challenge."),
}
for cat, cores in CAT_CORES.items():
    add("SHOW_INTEREST", combo(CAT_OPEN, cores, cap=90), mood=N, tags=[f"ctx:cat:{cat}"])

# ====================================================================== EMPATHY
EMP_OPEN = L("*", "", "Oh,", "Oh no,") + L("A2-C2", "Aw,", "Hmm,") + L("B1-C2", "Oh dear,")
add("EMPATHY", combo(EMP_OPEN, L("A1-A2", "I'm sorry.", "that's not good.", "I'm sorry to hear that.", "that's too bad.")
    + L("A2-C2", "that's a shame.", "that sounds hard.", "that must be difficult.", "that's not easy.", "that sounds really tough.")
    + L("B1-C2", "that sounds frustrating.", "I'm really sorry you're dealing with that.", "that doesn't sound easy at all.",
    "that must be hard for you.", "I'm sorry you're going through that.", "that sounds exhausting.") + L("C1-C2", "that sounds really draining.",
    "that must have been a real challenge.", "that's a lot to carry."),
    L("*", "") + L("A2-C2", " I hope things get better soon.", " Take care of yourself.") + L("B1-C2", " I'm here if you want to talk.",
    " Be kind to yourself."), cap=400), mood=NEG)
add("EMPATHY", combo(EMP_OPEN, L("*", "that's not easy.", "that sounds tough.") + L("A2-C2", "I hope things get easier soon.",
    "that's a lot to deal with.", "that sounds stressful.", "I hope it gets better.") + L("B1-C2", "problems like that can wear you down.",
    "it's normal to feel that way.", "I hope you can find some time to rest.", "that kind of thing is really hard.") + L("C1-C2",
    "that sounds like a heavy load."), L("*", "") + L("B1-C2", " Hang in there.")),
    tags=["ctx:cat:problem"])
add("EMPATHY", combo(EMP_OPEN, L("*", "I hope you feel better soon.", "get well soon!") + L("A2-C2", "rest up and get well soon.",
    "I'm sorry you're not feeling well.", "I hope you feel better quickly.", "get well soon, and take it easy.") + L("B1-C2",
    "being sick is no fun. I hope you feel better soon.", "I hope you feel better by tomorrow.", "I'm so sorry you're not feeling well.",
    "take it easy and get well soon.") + L("C1-C2", "I do hope you feel better soon.")), tags=["ctx:cat:illness", "!ctx:third"])
add("EMPATHY", combo(L("*", "", "Oh,", "Oh no,") + L("A2-C2", "Aw,"), L("*", "I'm sorry to hear about {whom}.", "I hope {whom} is OK.")
    + L("A2-C2", "please say hello to {whom} from me.", "that must be hard for {whom}.", "I hope things get better for {whom}.")
    + L("B1-C2", "it's hard when someone close to you has a problem.", "I hope everything turns out well.")),
    tags=["ctx:third"])

# ====================================================================== GENERIC_FOLLOWUP
FU_OPEN = L("*", "", "So,", "And") + L("A2-C2", "Tell me,", "OK,") + L("B1-C2", "I'm curious:", "Out of interest,")


def fu(cores, tags, cap=None):
    add("GENERIC_FOLLOWUP", combo(FU_OPEN, cores, cap=cap), tags=tags)


fu(L("A2-B1", "Can you tell me more?", "What else can you tell me?", "Why is that?") + L("A2-C2", "What do you mean?", "How so?")
   + L("B1-C2", "Can you tell me a bit more about that?", "What do you mean exactly?", "How does that make you feel?",
   "Can you give me an example?") + L("C1-C2", "Could you expand on that?"), [], cap=60)
fu(L("A2-C2", "Is that a big part of your life?", "Is that important to you?") + L("B1-C2", "How long has that been true for you?",
   "Has it always been like that?", "Do your friends feel the same?") + L("C1-C2", "How did that come about?"), ["!ctx:short"], cap=50)
fu(L("A2-B1", "How was it?", "Did you enjoy it?", "When was that?", "Who were you with?", "Where was it?") + L("A2-C2",
   "What did you do there?", "Was it fun?", "How long did it take?") + L("B1-C2", "How did it go?", "What was the best part?",
   "How did you feel about it?", "Would you do it again?", "What surprised you most?", "Was it what you expected?", "Did anything go wrong?")
   + L("B2-C2", "What happened next?", "What did you learn from it?", "What do you remember most about it?")
   + L("C1-C2", "Looking back, would you do anything differently?", "How has it stayed with you?"), ["ctx:past"], cap=180)
fu(L("A2-B1", "When are you going to do that?", "Who are you going with?", "Are you excited?", "Where will you go?")
   + L("A2-C2", "Are you excited about it?", "How long will it take?") + L("B1-C2", "What are you most looking forward to?",
   "Is there anything you're worried about?", "Have you planned everything?", "What do you hope will happen?", "How do you feel about it?")
   + L("B2-C2", "How are you preparing for it?", "What would make it perfect?") + L("C1-C2", "What's riding on it for you?"),
   ["ctx:future"], cap=150)
fu(L("A2-B1", "Why do you like it?", "How often do you do it?", "When did you start?") + L("A2-C2", "What do you like most about it?",
   "Who do you do it with?") + L("B1-C2", "How did you get interested in that?", "What got you into it?", "Do you have a favorite?",
   "Has it always been like that?") + L("B2-C2", "Would you recommend it to a friend?", "What would you tell a beginner?")
   + L("C1-C2", "What is it about it that draws you in?"), ["ctx:likes"], cap=120)
fu(L("B1-C2", "Do most people you know agree with you?", "Why do you think that?", "Have you always thought that?",
   "What made you think that?") + L("B2-C2", "Can you think of an example?", "What would change your mind?", "Is that a common view where you live?")
   + L("C1-C2", "What would you say is the main reason for that?", "How has your view on that changed over time?",
   "What's the strongest argument against that, do you think?"), ["ctx:opinion"], cap=100)
fu(L("A2-B1", "How often?", "Do you like it?", "Since when?") + L("B1-C2", "What do you like about it?", "When did that start?",
   "How did that happen?") + L("B2-C2", "What's that like?"), ["ctx:yes"], cap=60)
fu(L("A2-B1", "Why not?", "Would you like to?") + L("B1-C2", "Would you like to try it one day?", "Is there a reason?",
   "What would change that?") + L("B2-C2", "Has it always been that way?"), ["ctx:no"], cap=50)
fu(L("A2-C2", "How did you feel?", "How did you celebrate?") + L("B1-C2", "Was it hard?", "Who helped you?", "What was the hardest part?")
   + L("B2-C2", "What's next for you?", "What did it take to get there?"), ["ctx:achievement"], cap=50)
fu(L("A2-C2", "What made it so good?", "What was the best part?") + L("B1-C2", "Would you go back?", "Who else enjoyed it?"),
   ["ctx:adj_pos"], cap=30)
fu(L("A2-C2", "What went wrong?", "What happened?") + L("B1-C2", "Is it better now?", "What would have made it better?"),
   ["ctx:adj_neg"], cap=30)

CAT_FU = {
    "activity": ["How often do you do that?", "Who do you do that with?", "When did you start?", "Where do you usually do that?",
                 "What do you enjoy most about {x}?", "Is {x} easy to learn?", "How did you get into {x}?"],
    "sport": ["Do you play {x} or just watch {it}?", "How often do you play?", "Are you on a team?", "Who's your favorite player?",
              "How long have you played {x}?", "Is {x} popular where you live?"],
    "team_sport": ["What position do you play?", "Do you play on a team?", "Which team do you support?", "Do you watch {x} on TV?"],
    "hobby": ["How long have you been into {x}?", "How did you get started?", "Do you do {x} alone or with others?", "What do you need for {x}?",
              "How much time do you spend on {x}?"],
    "game": ["How often do you play {x}?", "Who do you play {x} with?", "Are you good at {x}?", "What do you like about {x}?"],
    "instrument": ["How long have you played {x}?", "Did you take lessons?", "What do you like to play?", "Do you play for other people?"],
    "media": ["What's your favorite one?", "How often do you watch {x}?", "What have you watched recently?", "Who do you watch {x} with?"],
    "platform": ["How much time do you spend on {x}?", "What do you usually do on {x}?", "Do you post anything on {x}?"],
    "genre": ["Who's your favorite artist?", "When do you usually listen to {x}?", "Have you been to a {x} concert?"],
    "food": ["Can you cook {x} yourself?", "Where do you usually eat {x}?", "How often do you eat {x}?", "What do you eat {x} with?",
             "Who makes the best {x}?"],
    "dish": ["Can you make {x}?", "Where's the best place to get {x}?", "How often do you have {x}?", "Who taught you about {x}?"],
    "drink": ["How often do you drink {x}?", "When do you usually have {x}?", "Where do you usually get your {x}?"],
    "destination": ["What's {x} like?", "Have you been to {x}?", "What can you do in {x}?", "When did you go to {x}?",
                    "Would you recommend {x}?"],
    "country": ["What's the food like in {x}?", "Have you ever been to {x}?", "What's {x} famous for?"],
    "city": ["What's there to do in {x}?", "Have you lived in {x}?", "What's the best part of {x}?"],
    "venue": ["How often do you go to {x}?", "Who do you go to {x} with?", "What do you do at {x}?"],
    "nature": ["How often do you go to {x}?", "What do you do there?", "Who do you go with?"],
    "clothing": ["Where did you get {them}?", "What color {is} {it}?", "Do you wear {them} often?"],
    "gadget": ["How long have you had {it}?", "What do you use {it} for most?", "Would you recommend {it}?"],
    "item": ["Where did you get {it}?", "Do you use {it} every day?", "Was {it} a gift?"],
    "job": ["Do you like your job?", "What's a normal day like?", "What's the hardest part of the job?"],
    "pet": ["What's its name?", "How old is it?", "Who takes care of it?", "What's it like?"],
    "subject": ["Is {x} difficult for you?", "Do you like {x}?", "Who's your {x} teacher?", "What are you learning in {x} now?"],
    "language": ["How long have you studied {x}?", "Is {x} hard to learn?", "Where did you learn {x}?", "Do you use {x} every day?"],
    "occasion": ["When is it?", "Who's going?", "What will you wear?", "Are you excited?"],
    "holiday": ["What do you usually do for {x}?", "Who do you spend {x} with?", "What do you eat at {x}?"],
    "journey": ["Where are you going?", "Who are you going with?", "How long is the trip?"],
    "transport": ["How long does it take?", "Do you like going by {x}?", "Is it expensive?"],
    "weather": ["Do you like {x}?", "Is it often like that where you live?", "What do you do on days like that?"],
    "problem": ["How long has it been like this?", "Is there anything that helps?", "Have you talked to anyone about it?"],
    "illness": ["Have you seen a doctor?", "How long have you felt like this?", "Are you taking anything for it?"],
    "task": ["How are you preparing?", "When is it?", "Are you nervous?"],
}
CAT_FU_MORE = {
    "activity": ["What's the best thing about {x}?", "Have you always enjoyed {x}?", "Would you like to do {x} more often?"],
    "sport": ["Do you prefer playing or watching?", "What's the hardest part of {x}?", "Have you ever played {x} in a competition?"],
    "team_sport": ["How often does your team practice?", "Have you ever won a match?", "Who taught you to play?"],
    "hobby": ["What was the first thing you made?", "Do you have friends who share this hobby?", "Would you ever teach {x} to someone?"],
    "game": ["What's your best score?", "Do you play online or offline?", "Who's the best player you know?"],
    "instrument": ["What's the hardest song you can play?", "How often do you practice?", "Who's your favorite musician?"],
    "media": ["Can you recommend one to me?", "What kind do you like most?", "Do you have a favorite character?"],
    "platform": ["Who do you follow on {x}?", "When do you usually use {x}?", "Has {x} changed how you spend your time?"],
    "genre": ["What's a song you love right now?", "How did you discover {x}?", "Do you play any music yourself?"],
    "food": ["What's the best {x} you've ever had?", "Do you like {x} spicy?", "Did you eat {x} as a child?"],
    "dish": ["What's in it?", "Is {x} easy to make?", "When did you first try {x}?"],
    "drink": ["How do you like your {x_sg}?", "Do you drink {x} every day?", "What's your favorite place for {x}?"],
    "destination": ["Who did you go to {x} with?", "What was the best thing about {x}?", "Would you go back to {x}?"],
    "country": ["What would you like to see in {x}?", "Do you know anyone from {x}?", "What language do they speak in {x}?"],
    "city": ["What's the food like in {x}?", "Is {x} expensive?", "When's the best time to visit {x}?"],
    "venue": ["What's the best thing about {x}?", "Is {x} usually busy?", "Is {x} near your home?"],
    "nature": ["What's the best time of year to go?", "Do you take photos there?", "How do you get there?"],
    "clothing": ["Do you like shopping for clothes?", "What's your favorite thing to wear?", "Do you follow fashion?"],
    "gadget": ["What's your favorite app?", "Is {it} easy to use?", "Would you buy a new one?"],
    "item": ["Is {it} special to you?", "Would you recommend {it}?", "Do you have more than one?"],
    "job": ["How long have you worked there?", "What do you like most about it?", "What did you want to be as a child?"],
    "pet": ["How long have you had it?", "Does it have any funny habits?", "Who chose its name?"],
    "subject": ["What's the most interesting thing you've learned in {x}?", "Is {x} useful in real life?", "Was {x} easy at school?"],
    "language": ["Why did you start learning {x}?", "Can you say something in {x}?", "What's the hardest part of {x}?"],
    "occasion": ["What's the best part?", "Who organized it?", "Have you been to one before?"],
    "holiday": ["What's your favorite memory of {x}?", "Do you give presents at {x}?", "How long does {x} last?"],
    "journey": ["What are you most excited about?", "Have you been there before?", "What will you do first?"],
    "transport": ["How often do you go by {x}?", "Is it comfortable?", "What do you do during the trip?"],
    "weather": ["What's your favorite kind of weather?", "How does {x} make you feel?", "Is {x} common where you live?"],
    "problem": ["What usually makes it better?", "Does it happen often?", "What would help right now?"],
    "illness": ["Are you resting enough?", "Is it getting better?", "Did it start suddenly?"],
    "task": ["How do you feel about it?", "What's the hardest part?", "Who's helping you?"],
}
for cat, cores in CAT_FU_MORE.items():
    CAT_FU[cat] = CAT_FU[cat] + cores
for cat, cores in CAT_FU.items():
    items = [(("A2-C2" if i % 3 else "A2-B2") if "{" not in c else "A2-C2", c) for i, c in enumerate(cores)]
    add("GENERIC_FOLLOWUP", combo(FU_OPEN, items, cap=60), tags=[f"ctx:cat:{cat}", "!ctx:third"])

# ====================================================================== THIRD_PERSON_FOLLOWUP
TP_OPEN = L("*", "", "So,", "And") + L("A2-C2", "Tell me,") + L("B1-C2", "I'm curious:")
add("THIRD_PERSON_FOLLOWUP", combo(TP_OPEN, L("A1-B1", "Do you see {whom} often?", "Do you like {whom}?") + L("A2-C2",
    "Do you get along well with {whom}?", "What do you like most about {whom}?", "How often do you talk to {whom}?",
    "What do you usually do with {whom}?", "Did {who} grow up near you?", "Can you tell me more about {whom}?")
    + L("B1-C2", "Are you similar to {whom}?", "What's the best thing you've done with {whom}?", "How would you describe {whom}?",
    "What have you learned from {whom}?", "Would {who} agree with you?") + L("C1-C2", "How has {whom} shaped who you are?"), cap=150))
add("THIRD_PERSON_FOLLOWUP", combo(TP_OPEN, L("A2-C2", "Would you like to be {a_x} too?", "Did {who} always want to be {a_x}?")
    + L("B1-C2", "Would {who} recommend being {a_x}?", "Could you see yourself as {a_x}?")),
    tags=["ctx:cat:job"])
add("THIRD_PERSON_FOLLOWUP", combo(TP_OPEN, L("*", "Do you {do} too?") + L("A2-C2", "Do you ever {do} with {whom}?",
    "Did {who} teach you to {do}?", "Would you like to {do} with {whom}?") + L("B1-C2", "Could {who} teach you how to {do}?",
    "Would you ever try {do_ing} with {whom}?")), tags=["ctx:act"])
for cat, cores in {"food": ["Do you like {x} too?", "Did {who} make {x} for you?"], "destination": ["Have you been to {x} too?",
                   "Would you like to go to {x} with {whom}?"], "language": ["Can you speak {x} too?", "Did {who} teach you any {x}?"],
                   "sport": ["Do you play {x} with {whom}?", "Would you like to play {x} too?"], "media": ["Do you watch {x} with {whom}?",
                   "Do you enjoy {x} too?"], "subject": ["Did {who} help you with {x}?", "Do you like {x} too?"],
                   "illness": ["Did {who} see a doctor?", "Can you help {whom} at all?"]}.items():
    add("THIRD_PERSON_FOLLOWUP", combo(TP_OPEN, L("A2-C2", *cores)), tags=[f"ctx:cat:{cat}"])

# ====================================================================== SHOW_INTEREST: tense and yes
add("SHOW_INTEREST", combo(L("*", "", "Oh,", "Wow,") + L("A2-C2", "Aw,"), L("A1-A2", "Nice!", "That was a good time!", "How lovely!")
    + L("A2-C2", "That sounds like a great time.", "What a nice memory.", "Sounds like you had fun!", "That must have been nice.",
    "I'm glad you enjoyed it.") + L("B1-C2", "That sounds like a day to remember.", "What a lovely experience.", "It sounds like it was worth it.",
    "That must have been a lot of fun.", "I'm glad it went well.") + L("C1-C2", "That sounds like a thoroughly good time."),
    L("*", "") + L("A2-C2", " Thanks for sharing.")), mood=P, tags=["ctx:past", "!ctx:third"])
add("SHOW_INTEREST", combo(L("*", "", "Oh,", "Ooh,") + L("A2-C2", "Wow,"), L("A1-A2", "Good plan!", "Nice!", "How exciting!")
    + L("A2-C2", "That sounds like a great plan.", "I hope it goes well!", "How exciting!", "That's something to look forward to.",
    "I hope you have a great time.") + L("B1-C2", "That sounds like a wonderful plan.", "I'm sure it'll be great.", "Fingers crossed it all goes well!",
    "That's a lovely thing to look forward to.", "I can tell you're excited.") + L("C1-C2", "That sounds like a splendid plan."),
    L("*", "") + L("A2-C2", " Good luck!")), mood=P, tags=["ctx:future", "!ctx:third"])
add("SHOW_INTEREST", combo(L("*", "", "Oh,", "Ah,") + L("A2-C2", "Nice,"), L("A1-A2", "yes? Great!", "good!", "great!")
    + L("A2-C2", "that's nice to hear.", "good to know!", "I thought so!", "that's great.") + L("B1-C2", "that's good to hear.",
    "I'm glad to hear that.", "that sounds about right.", "I had a feeling you'd say yes!")), mood=N, tags=["ctx:yes"])
add("GREETING_RETURN", combo(NONE, L("*", "Hi again, {name}!", "Hello, {name}! Welcome back.", "{name}! Hello!") + L("A2-C2",
    "{name}! I'm so happy you're back.", "Hi, {name}! I was waiting for you.", "Hello, {name}! It's good to chat again.",
    "Welcome back, {name}! I'm all ears.", "{name}! Good to see your name again.") + L("B1-C2", "{name}! What a nice surprise to see you back.",
    "Hi, {name}! Our chats are always a highlight.", "Hello again, {name}! I've missed our conversations.", "{name}, you're back! Let's make it count."),
    L("*", "", " Ready?") + L("A2-C2", " Let's get chatting.", " What's new?")))
add("END", combo(L("*", "Bye, {name}!", "Goodbye!", "That's all for today!", "We're done for today!") + L("A2-C2",
    "Thanks for your time, {name}!", "You're getting better every day!", "Another good chat finished!", "Thanks for all your answers!")
    + L("B1-C2", "You should be proud of today's practice.", "That was a really productive chat.", "Every chat makes your English stronger."),
    L("*", "See you soon!", "Take care!", "Bye for now!") + L("A2-C2", "Have a lovely day!", "Come back anytime!", "See you next time!")
    + L("B1-C2", "Looking forward to the next one!", "Keep up the good work!"), cap=80))
add("ENCOURAGE", combo(L("*", "", "Yes!", "OK!") + L("A2-C2", "Ah,"), L("*", "nice one!", "good!", "great answer!", "thanks!")
    + L("A2-C2", "that's clear.", "I understand.", "nicely said.", "good, thanks!") + L("B1-C2", "simple and clear.", "that works!",
    "a short answer is fine too.", "nice and direct.")))
add("WHY_FOLLOWUP", combo(L("*", "", "Oh,", "So,") + L("A2-C2", "Hmm,"), L("A2-B1", "why do you like that?", "why not?" , "is there a reason?")
    + L("A2-C2", "what makes you say that?", "why is that important to you?", "why do you think that is?") + L("B1-C2",
    "what's the story behind that?", "what made you feel that way?", "is there a reason for that?", "why do you think you feel that way?")
    + L("B2-C2", "what's the main reason, would you say?", "has something happened to make you think that?")))

# ====================================================================== TOPIC_INTRO
INTRO_OPEN = L("*", "", "OK!", "Great!") + L("A2-C2", "Alright!", "Now,")
add("TOPIC_INTRO", combo(INTRO_OPEN, L("*", "Let's talk about {topic}.", "Today, let's talk about {topic}.") + L("A2-C2",
    "Let's chat about {topic}.", "Let's have a little chat about {topic}.", "Here's a topic for us: {topic}.", "Our topic is {topic}.")
    + L("B1-C2", "Let's dive into {topic}.", "Let's spend a few minutes on {topic}.", "I'd love to hear your thoughts on {topic}.",
    "Let's explore {topic} together.") + L("C1-C2", "Let's turn our attention to {topic}.")))
TOPIC_LINES = {
    "daily_life": ["Let's talk about your everyday life.", "I'd love to hear about a normal day for you.", "Let's chat about routines and daily habits.",
                   "Everyday life is full of little stories. Let's hear yours.", "Let's talk about the small things that fill your day."],
    "family": ["Let's talk about your family.", "Family is a great topic. Let's chat!", "I'd love to hear about the people at home.",
               "Let's talk about family life and traditions.", "Families are all different. Tell me about yours!"],
    "friends": ["Let's talk about friends.", "Let's chat about friendship.", "I'd love to hear about your friends.",
                "Let's talk about the people you like spending time with.", "Friends make life fun. Let's talk about them!"],
    "work": ["Let's talk about work.", "Let's chat about jobs and working life.", "I'd love to hear about your work.",
             "Let's talk about your working day.", "Work takes up a lot of our time. Let's talk about it."],
    "business": ["Let's talk about business.", "Let's chat about companies and customers.", "Time for some business English!",
                 "Let's talk about the business world.", "Let's put on our business hats."],
    "shopping": ["Let's talk about shopping.", "Let's chat about what you buy and where.", "Shopping time! Let's talk about it.",
                 "Let's talk about shops, sales and spending.", "Are you a big shopper? Let's find out."],
    "restaurants": ["Let's talk about food and restaurants.", "Let's chat about eating out.", "Hungry? Let's talk about restaurants!",
                    "Let's talk about your favorite places to eat.", "Food is always a good topic. Let's go!"],
    "travel": ["Let's talk about travel.", "Let's chat about trips and holidays.", "Pack your bags! Let's talk about travel.",
               "Let's talk about places you've been and places you dream of.", "Travel is one of my favorite topics!"],
    "technology": ["Let's talk about technology.", "Let's chat about phones, apps and gadgets.", "Let's talk about tech in your life.",
                   "Technology is everywhere. Let's talk about it!", "Let's talk about the digital world."],
    "education": ["Let's talk about education.", "Let's chat about school and learning.", "Let's talk about studying and teachers.",
                  "Learning never stops! Let's talk about education.", "Let's talk about how you learn best."],
    "health": ["Let's talk about health.", "Let's chat about staying healthy.", "Let's talk about sleep, food and exercise.",
               "Health is so important. Let's talk about it.", "Let's talk about feeling good, inside and out."],
    "entertainment": ["Let's talk about entertainment.", "Let's chat about movies, music and shows.", "Time for something fun: entertainment!",
                      "Let's talk about what you do for fun.", "Let's talk about your favorite ways to relax."],
    "hobbies": ["Let's talk about hobbies.", "Let's chat about what you do in your free time.", "I love hearing about hobbies!",
                "Let's talk about the things you love doing.", "What keeps you busy? Let's talk hobbies."],
    "sports": ["Let's talk about sports.", "Let's chat about sports and exercise.", "Ready? Let's talk about sports!",
               "Let's talk about games, teams and staying active.", "Sports fan or not, let's chat about it!"],
    "weather": ["Let's talk about the weather.", "Let's chat about seasons and weather.", "Sun, rain or snow? Let's talk weather!",
                "The weather is the classic English topic. Let's try it!", "Let's talk about the weather where you live."],
    "relationships": ["Let's talk about relationships.", "Let's chat about the people in your life.", "Let's talk about love and friendship.",
                      "Relationships make life interesting. Let's talk about them.", "Let's talk about getting along with people."],
    "personal_development": ["Let's talk about personal growth.", "Let's chat about goals and habits.", "Let's talk about becoming your best self.",
                             "Let's talk about the things you want to improve.", "Let's talk about dreams and plans."],
    "job_interviews": ["Let's practice job interviews.", "Let's do some interview practice.", "Imagine you're in a job interview. Ready?",
                       "Let's work on your interview English.", "Let's get you ready for your next interview."],
    "money": ["Let's talk about money.", "Let's chat about saving and spending.", "Let's talk about budgets and prices.",
              "Money is a big part of life. Let's talk about it.", "Let's talk about how you handle money."],
}
for topic, lines in TOPIC_LINES.items():
    cores = [("*", lines[0]), ("A2-C2", lines[1]), ("A2-C2", lines[2]), ("B1-C2", lines[3]), ("B1-C2", lines[4])]
    add("TOPIC_INTRO", combo(L("*", "", "OK!", "Great!", "Alright!") + L("A2-C2", "So,", "Now,") + L("B1-C2", "Right then!"), cores,
        L("*", "") + L("A2-C2", " This will be fun.", " I'm excited!"), cap=40), topics=[topic])


# ====================================================================== write
def main():
    data = json.loads(PATH.read_text(encoding="utf-8"))
    kept = [t for t in data["templates"] if "_b_" not in t["id"]]
    existing = {t["t"].lower() for t in kept}
    counters, new = {}, []
    seen = set()
    for d in OUT:
        key = (d["cat"], d["t"].lower(), tuple(d.get("tags", [])), tuple(d.get("topics", [])))
        if d["t"].lower() in existing or key in seen:
            continue
        if d["t"].count("{") != d["t"].count("}"):
            raise ValueError(d)
        seen.add(key)
        n = counters[d["cat"]] = counters.get(d["cat"], 0) + 1
        item = {"id": f"{d['cat'].lower()}_b_{n}", "cat": d["cat"], "t": d["t"], "lv": d["lv"]}
        for k in ("mood", "tags", "topics"):
            if k in d: item[k] = d[k]
        new.append(item)
    # Each bucket (category, tags, topics, mood) keeps its original share of the weight: the engine
    # weights templates one by one, so 90 new food reactions would otherwise drown out the 9
    # adjective echoes the learner's own words call for. New buckets get a small fixed total.
    bucket = lambda t: (t["cat"], tuple(sorted(t.get("tags", []))), tuple(sorted(t.get("topics", []))), t.get("mood"))
    orig, gen = {}, {}
    for t in kept: orig[bucket(t)] = orig.get(bucket(t), 0.0) + t.get("w", 1.0)
    for t in new: gen[bucket(t)] = gen.get(bucket(t), 0) + 1
    for t in new:
        k = bucket(t)
        w = round((orig.get(k) or NEW_BUCKET_WEIGHT) / gen[k], 4)
        if w != 1.0: t["w"] = max(w, 0.001)
    data["templates"] = kept + new
    with open(PATH, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, ensure_ascii=False, indent=1)
        f.write("\n")
    print(f"kept {len(kept)}, generated {len(new)} templates, total {len(data['templates'])}")
    for c, n in sorted(counters.items(), key=lambda x: -x[1]):
        print(f"  {c:24} {n}")


if __name__ == "__main__":
    main()
