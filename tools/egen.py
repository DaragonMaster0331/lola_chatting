"""Authoring script for app/src/main/assets/content/entities.json (not shipped).

Run:  python tools/egen.py        (writes entities.json, then validates it with tools/check_entities.py)

Follow-up spec strings:  "LV|tense|text"  or  "LV|tense|text|verb=buy"  or  "LV||text|tag=recent"
  LV     CEFR range ("A1-B1", "B1", "*")
  tense  past | present | future | empty (any tense)
Note spec strings:  "LV|text"  (or just "text" for all levels).
Slots available in follow-ups and notes (see SlotBuilder): {x} {X} {a_x} {it} {It} {them} {is} {was}
{this} {x_sg} and, for entities with an activity verb phrase (act), {do} {do_ing} {Do_ing} {do_past}
{do_pp} {do_3s}. A follow-up whose slots are missing for an entity is skipped for that entity.
"""
import json
import os
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "app", "src", "main", "assets", "content", "entities.json")


def fq(spec):
    parts = spec.split("|")
    lv, tense, text = parts[0], parts[1], parts[2]
    d = {"t": text}
    if lv and lv != "*":
        d["lv"] = lv
    if tense:
        d["tense"] = tense
    for extra in parts[3:]:
        k, v = extra.split("=")
        d[k] = v
    return d


def note(spec):
    if "|" in spec:
        lv, text = spec.split("|", 1)
    else:
        lv, text = "*", spec
    d = {"t": text}
    if lv != "*":
        d["lv"] = lv
    return d


CATEGORIES = []


def cat(id, parent=None, fqs=(), notes=()):
    d = {"id": id}
    if parent:
        d["parent"] = parent
    if fqs:
        d["fq"] = [fq(s) for s in fqs]
    if notes:
        d["notes"] = [note(s) for s in notes]
    CATEGORIES.append(d)


ENTITIES = []


def ent(id, c, forms, name=None, act=None, topics=(), notes=(), fqs=(), tips=(), pl=False, proper=False, wow=False):
    if isinstance(forms, str):
        forms = [f.strip() for f in forms.split(",")]
    d = {"id": id, "c": c, "forms": forms}
    if name:
        d["name"] = name
    if pl:
        d["pl"] = True
    if proper:
        d["proper"] = True
    if act:
        d["act"] = act
    if topics:
        d["topics"] = list(topics)
    if notes:
        d["notes"] = [note(s) for s in notes]
    if fqs:
        d["fq"] = [fq(s) for s in fqs]
    if tips:
        d["tips"] = list(tips)
    if wow:
        d["wow"] = True
    ENTITIES.append(d)


# =====================================================================================
# Categories
# =====================================================================================

cat("activity", fqs=[
    "A1-C2|present|How often do you {do}?",
    "A2-C2|present|Who do you usually {do} with?",
    "A2-C2|present|Where do you usually {do}?",
    "B1-C2|present|How long have you been {do_ing}?",
    "B1-C2|present|What do you like most about {do_ing}?",
    "B2-C2|present|What advice would you give to someone who wants to start {do_ing}?",
    "A1-B1|past|Did you enjoy it?",
    "A2-C2|past|Who did you {do} with?",
    "A2-C2|past|Where did you {do}?",
    "B1-C2|past|How long did you {do} for?",
    "A2-C2|future|Who are you going to {do} with?",
    "A2-C2|future|Where are you going to {do}?",
    "A2-C2|future|Are you looking forward to it?",
    "A1-A2||Do you still {do}?|tag=recent",
    "A2-C2||Do you {do} a lot these days?|tag=recent",
    "B1-C2||Have you {do_pp} recently?|tag=recent",
], notes=[
    "A1-A2|{Do_ing} is fun!",
    "A2-C2|{Do_ing} sounds like a lot of fun.",
])

cat("sport", parent="activity", fqs=[
    "A2-C2|present|Do you usually {do} in the morning or in the evening?",
    "A2-C2|present|Are you good at {do_ing}?",
    "B1-C2|present|Do you {do} to stay healthy or just for fun?",
    "B1-C2|present|Have you ever been injured while {do_ing}?",
    "B2-C2|present|Do you think {do_ing} helps you deal with stress?",
    "A2-C2|past|Were you tired afterwards?",
], notes=[
    "A1-A2|{Do_ing} is good for your health.",
    "B1-C2|{Do_ing} is a great way to stay in shape.",
    "B2-C2|Regular exercise like {do_ing} can really boost your mood.",
])

cat("team_sport", parent="sport", fqs=[
    "A2-C2|present|Do you play on a team?",
    "A1-C2|present|Do you watch {x} on TV?",
    "A2-C2|present|Do you have a favorite {x} team?",
    "B1-C2|present|What position do you usually play?",
    "A1-C2|past|Did your team win?",
    "A2-C2|past|What was the score?",
    "B1-C2|future|Who are you going to play against?",
], notes=[
    "B1-C2|Team sports like {x} are a great way to make friends.",
])

cat("hobby", parent="activity", fqs=[
    "A1-A2|present|Do you {do} every day?",
    "A2-C2|present|When did you start {do_ing}?",
    "B1-C2|present|How did you get into {do_ing}?",
    "B1-C2|present|Is {do_ing} an expensive hobby?",
    "B2-C2|present|Has {do_ing} taught you anything about yourself?",
], notes=[
    "A2-C2|{Do_ing} is a great way to relax.",
    "B1-C2|I think {do_ing} is a wonderful hobby.",
    "B2-C2|Having a hobby like {do_ing} is really good for your well-being.",
])

cat("game", parent="activity", fqs=[
    "A2-C2|present|Are you good at {x}?",
    "A2-C2|present|Do you play online or offline?",
    "B1-C2|present|What do you like most about {x}?",
    "A1-C2|past|Did you win?",
], notes=[
    "A2-C2|{X} sounds like fun!",
])

cat("instrument", parent="activity", fqs=[
    "A1-C2|present|Do you have your own {x}?",
    "A2-C2|present|Do you take lessons?",
    "A2-C2|present|Can you read music?",
    "A2-C2|present|What kind of music do you play?",
    "B1-C2|present|Who taught you to {do}?",
    "B1-C2|present|What song would you like to learn next?",
    "A2-C2|past|What song did you play?",
], notes=[
    "A2-C2|{Do_ing} takes a lot of practice.",
    "B1-C2|I've always wanted to learn to {do}.",
    "B2-C2|Learning to {do} is great for your brain.",
])

cat("media", parent="activity", fqs=[
    "A2-C2|present|Do you usually {do} by yourself or with friends?",
    "B1-C2|present|Do you {do} in English?",
    "B2-C2|present|Has {do_ing} helped your English?",
    "A1-B1|past|Was it good?",
    "A2-C2|past|What was it about?",
    "B1-C2|past|Would you recommend it?",
], notes=[
    "A2-C2|{Do_ing} is a nice way to relax.",
    "B1-C2|{Do_ing} in English is a great way to learn new words.",
])

cat("platform", parent="media", fqs=[
    "A2-C2|present|How much time do you spend on {x} every day?",
    "B1-C2|present|What kind of content do you like on {x}?",
    "B2-C2|present|Do you think {x} is good for young people?",
])

cat("music", fqs=[
    "A1-C2|present|When do you usually listen to {x}?",
    "A2-C2|present|Do you listen to {x} when you study or work?",
    "B1-C2|present|How does {x} make you feel?",
    "A1-B1|past|Did you enjoy it?",
    "B1-C2||Have you listened to any good {x} recently?|tag=recent",
], notes=[
    "A2-C2|Music can really change your mood.",
])

cat("genre", parent="music", fqs=[
    "A2-C2|present|Who is your favorite {x} artist?",
    "A2-C2|present|What is your favorite {x} song?",
    "B1-C2|present|Have you ever been to a {x} concert?",
    "B1-C2|present|When did you start listening to {x}?",
], notes=[
    "B1-C2|{X} has a really unique sound.",
])

cat("art", fqs=[
    "A1-C2|present|What kind of {x} do you like?",
    "A2-C2|present|Who is your favorite artist?",
    "B1-C2|present|Do you ever go to art museums or galleries?",
], notes=[
    "B1-C2|Art is a wonderful way to express yourself.",
])

cat("food", fqs=[
    "A1-C2|present|How often do you eat {x}?",
    "A1-C2|present|What kind of {x} do you like?",
    "A2-C2|present|Where do you usually eat {x}?",
    "B1-C2|present|Do you think {x} {is} healthy?",
    "A1-C2|past|{was} {it} good?",
    "A2-C2|past|Where did you eat {them}?",
    "A2-C2|past|Did you make {them} yourself?",
    "A2-C2|future|Who are you going to eat with?",
    "A1-A2||Do you still eat {x} a lot?|tag=recent",
    "B1-C2||Have you had {x} recently?|tag=recent",
], notes=[
    "A2-C2|A lot of people love {x}.",
])

cat("dish", parent="food", fqs=[
    "A2-C2|present|Can you make {x} at home?",
    "A2-C2|present|What do you usually have with {x}?",
    "B1-C2|present|Where can you get really good {x} in your city?",
    "B2-C2|present|What is the secret to making really good {x}?",
])

cat("drink", fqs=[
    "A1-C2|present|How often do you drink {x}?",
    "A2-C2|present|When do you usually drink {x}?",
    "B1-C2|present|Where is the best place to get {x} near you?",
    "A1-C2|past|{was} {it} good?",
    "A2-C2|past|Where did you get {them}?",
    "B1-C2||Have you had any {x} today?|tag=recent",
])

cat("place", fqs=[
    "A2-C2|present|What do you like about {x}?",
    "A1-B1|past|Did you have a good time?",
    "A2-C2|past|Who did you go with?",
    "B1-C2|past|What was the best part?",
    "A1-B1|future|Are you excited?",
    "A2-C2|future|Who are you going with?",
    "B1-C2|future|What are you going to do there?",
    "B1-C2||Have you been to {x} recently?|tag=recent",
])

cat("destination", parent="place", fqs=[
    "A2-C2|present|What is {x} famous for?",
    "A2-C2|present|What is the food like in {x}?",
    "A2-C2|present|What is the weather like in {x}?",
    "B1-C2|present|What is the best time of year to visit {x}?",
    "B1-C2|present|What should a tourist see in {x}?",
    "A2-C2|past|What did you do in {x}?",
    "A2-C2|past|How long did you stay in {x}?",
    "B1-C2|past|What was the food like in {x}?",
    "B1-C2|past|Would you like to go back to {x} one day?",
    "A2-C2|future|What are you going to do in {x}?",
    "A2-C2|future|How long are you going to stay in {x}?",
    "B1-C2|future|Have you been to {x} before?",
], notes=[
    "B1-C2|I've heard {x} is a wonderful place to visit.",
])

cat("country", parent="destination", fqs=[
    "B1-C2|present|What languages do people speak in {x}?",
    "B2-C2|present|What do you think makes {x} different from other countries?",
])

cat("city", parent="destination", fqs=[
    "A2-C2|present|Is {x} a big city?",
    "B1-C2|present|How do people usually get around in {x}?",
    "B1-C2|present|What is the best area to stay in {x}?",
])

cat("venue", parent="place", fqs=[
    "A1-C2|present|How often do you go to {x}?",
    "A2-C2|present|Who do you usually go to {x} with?",
    "A2-C2|present|What do you usually do at {x}?",
    "A2-C2|past|What did you do there?",
])

cat("nature", parent="place", fqs=[
    "A1-C2|present|How often do you go to {x}?",
    "A2-C2|present|What do you like to do in {x}?",
    "B1-C2|present|Do you prefer {x} or the city?",
], notes=[
    "A2-C2|Spending time in nature is so relaxing.",
])

cat("landmark", parent="place", fqs=[
    "A2-C2|present|Have you ever seen {x} in person?",
    "A2-C2|present|Would you like to visit {x} one day?",
    "A2-C2|past|Did you take a lot of photos?",
    "B1-C2|past|Was it very crowded?",
    "B1-C2|past|Was it as amazing as you expected?",
])

buy = ["buy", "get"]
item_fqs = []
for v in buy:
    vp = "buy" if v == "buy" else "get"
    item_fqs += [
        f"A1-B1|past|What kind of {{x}} did you {vp}?|verb={v}",
        f"A2-C2|past|Where did you {vp} {{them}}?|verb={v}",
        f"B1-C2|past|Are you happy with {{them}}?|verb={v}",
    ]
item_fqs += [
    "A2-C2|past|How much did {it} cost?|verb=buy",
    "B1-C2|past|Why did you decide to buy {them}?|verb=buy",
    "A2-C2|future|What kind of {x} are you going to buy?|verb=buy",
    "A2-C2|future|Where are you going to buy {them}?|verb=buy",
    "B1-C2|future|How much are you going to spend?|verb=buy",
]
cat("item", fqs=item_fqs)

cat("clothing", parent="item", fqs=[
    "A2-C2|present|What color {is} your favorite {x}?",
    "A2-C2|present|Where do you usually buy clothes?",
    "B1-C2|present|Do you care a lot about fashion?",
    "A2-C2|past|What color {is} {it}?|verb=buy",
    "A2-C2|past|What color {is} {it}?|verb=get",
])

cat("gadget", parent="item", fqs=[
    "A2-C2|present|What do you use your {x} for?",
    "A2-C2|present|What brand {is} your {x}?",
    "B1-C2|present|How long have you had your {x}?",
    "B1-C2|present|Could you live without your {x}?",
    "A2-C2|past|What brand {is} {it}?|verb=buy",
    "B1-C2|past|{is} {it} better than your old {x}?|verb=buy",
    "B1-C2|past|{is} {it} better than your old {x}?|verb=get",
])

cat("person", fqs=[
    "A1-C2|present|How often do you see your {x}?",
    "A1-C2|present|Do you live with your {x}?",
    "A2-C2|present|What {is} your {x} like?",
    "B1-C2|present|Do you get along well with your {x}?",
    "B1-C2|present|What do you usually do together?",
    "A1-B1|past|Did you have a good time together?",
    "A2-C2|past|What did you do together?",
    "A2-C2|future|What are you going to do together?",
    "B1-C2||Have you talked to your {x} recently?|tag=recent",
])

cat("job", fqs=[
    "A1-C2|present|Do you work every day?",
    "A2-C2|present|Do you like being {a_x}?",
    "A2-C2|present|Where do you work?",
    "B1-C2|present|How long have you been {a_x}?",
    "B1-C2|present|What do you like most about being {a_x}?",
    "B1-C2|present|What is the hardest part of being {a_x}?",
    "B2-C2|present|What skills do you need to be a good {x_sg}?",
    "A2-C2|present|Why do you want to be {a_x}?|verb=want",
    "B1-C2|present|What do you need to do to become {a_x}?|verb=want",
    "A2-C2|future|Why do you want to be {a_x}?",
    "B1-C2|past|Did you enjoy being {a_x}?",
    "B1-C2|past|Why did you change jobs?",
], notes=[
    "A2-C2|Being {a_x} sounds really interesting.",
    "B2-C2|I imagine being {a_x} can be quite demanding.",
])

cat("problem", fqs=[
    "A1-C2||How are you feeling now?",
    "A2-C2|present|Is it getting better?",
    "B1-C2|present|What usually helps you?",
    "A2-C2|past|Is it better now?",
], notes=[
    "A2-C2|I hope things get better soon.",
])

cat("illness", parent="problem", fqs=[
    "A2-C2|present|Have you seen a doctor?",
    "A2-C2|present|How long have you had {a_x}?",
    "A2-C2|present|Are you taking any medicine?",
    "A1-C2|past|Are you feeling better now?",
], notes=[
    "A1-C2|I hope you feel better soon!",
    "B1-C2|Make sure you get plenty of rest.",
])

cat("event", fqs=[
    "B1-C2|future|How are you preparing for it?",
])
FUN = [
    "A1-B1|past|Did you have a good time?",
    "A1-B1|future|Are you excited?",
    "A2-C2|future|Are you looking forward to it?",
]

cat("occasion", parent="event", fqs=[
    "A1-C2|past|How was the {x_sg}?",
    "A2-C2|past|Who did you go with?",
    "B1-C2|past|What was the best part of the {x_sg}?",
    "A1-C2|future|When is the {x_sg}?",
    "A2-C2|future|Who are you going with?",
    "B1-C2|future|What are you going to wear?",
] + FUN)

cat("task", parent="event", fqs=[
    "A2-C2|past|How did it go?",
    "A2-C2|past|Was it difficult?",
    "A1-C2|future|When is the {x_sg}?",
    "A2-C2|future|Are you nervous?",
    "B1-C2|future|How are you preparing for the {x_sg}?",
], notes=[
    "B1-C2|Good preparation always makes a big difference.",
])

cat("journey", parent="event", fqs=[
    "A1-C2|past|How was your {x_sg}?",
    "A2-C2|past|Where did you go?",
    "A2-C2|past|Who did you go with?",
    "B1-C2|past|What was the best part of your {x_sg}?",
    "A2-C2|future|Where are you going?",
    "A2-C2|future|How long are you going to stay?",
    "B1-C2|future|Have you planned everything yet?",
    "B1-C2||Have you taken any trips recently?|tag=recent",
] + FUN)

cat("holiday", parent="event", fqs=[
    "A2-C2|present|How do you usually celebrate {x}?",
    "A2-C2|present|What is your favorite thing about {x}?",
    "B1-C2|present|What special food do people eat at {x}?",
    "B1-C2|present|Do you prefer to spend {x} with family or friends?",
    "A2-C2|past|How did you celebrate {x}?",
    "A2-C2|past|What did you eat?",
    "A2-C2|future|How are you going to celebrate {x}?",
    "A2-C2|future|Who are you going to spend {x} with?",
] + FUN)

cat("pet", fqs=[
    "A1-C2|present|What is your {x_sg}'s name?|verb=have",
    "A1-C2|present|How old {is} your {x}?|verb=have",
    "A2-C2|present|Who takes care of your {x}?|verb=have",
    "B1-C2|present|How long have you had your {x}?|verb=have",
    "A2-C2|present|Is it easy to take care of {a_x}?",
    "B1-C2||How is your {x_sg} doing?|tag=recent",
])

cat("subject", fqs=[
    "A2-C2|present|Is {x} difficult for you?",
    "A2-C2|present|How many hours a week do you study {x}?",
    "B1-C2|present|What do you find most interesting about {x}?",
    "B1-C2|present|Do you think {x} will be useful in your future?",
    "A2-C2|past|Was {x} your favorite subject at school?",
    "A2-C2|past|Did you have a good {x} teacher?",
], notes=[
    "A2-C2|{X} can be really interesting.",
    "B1-C2|A good teacher can make {x} so much more interesting.",
])

cat("weather", fqs=[
    "A1-C2|present|Do you like {x}?",
    "A2-C2|present|What do you usually do in {x}?",
    "B1-C2|present|How does {x} affect your mood?",
    "A1-B1|past|Did you stay at home?",
    "A2-C2|past|What did you do?",
])

cat("transport", fqs=[
    "A2-C2|present|Do you like traveling by {x_sg}?",
    "A2-C2|present|How long does it take you to get to work by {x_sg}?",
    "B1-C2|present|What do you like or dislike about traveling by {x_sg}?",
    "A2-C2|past|How long did the trip take?",
    "A2-C2|future|How long will the trip take?",
])

cat("language", fqs=[
    "A1-C2|present|Can you speak {x}?",
    "A2-C2|present|Is {x} difficult to learn?",
    "A2-C2||Where did you learn {x}?",
    "B1-C2|present|How long have you been learning {x}?",
    "B1-C2||Why did you decide to learn {x}?",
    "B2-C2|present|What is the hardest part of learning {x}?",
], notes=[
    "B1-C2|Learning {x} opens a lot of doors.",
])

# =====================================================================================
# Entities
# =====================================================================================

S = ("sports", "hobbies", "health")
# ---- team sports
ent("football", "team_sport", "football, soccer", act="play football", topics=S, notes=[
    "A2-C2|Football is the most popular sport in the world.",
    "B1-C2|Watching a big football match with friends is so exciting."])
ent("basketball", "team_sport", "basketball", act="play basketball", topics=S, notes=["B1-C2|Basketball is a fast and exciting game."])
ent("volleyball", "team_sport", "volleyball, beach volleyball", act="play volleyball", topics=S, notes=["A2-C2|Volleyball on the beach is so much fun."])
ent("baseball", "team_sport", "baseball", act="play baseball", topics=S)
ent("hockey", "team_sport", "hockey, ice hockey", act="play hockey", topics=S)
ent("rugby", "team_sport", "rugby", act="play rugby", topics=S)
ent("cricket", "team_sport", "cricket", act="play cricket", topics=S)
# ---- individual sports
ent("tennis", "sport", "tennis", act="play tennis", topics=S, fqs=["A2-C2|present|Who is your favorite tennis player?"])
ent("badminton", "sport", "badminton", act="play badminton", topics=S, notes=["A2-C2|Badminton is really popular in Asia."])
ent("table_tennis", "sport", "table tennis, ping pong", act="play table tennis", topics=S)
ent("golf", "sport", "golf", act="play golf", topics=S, notes=["B1-C2|Golf takes a lot of patience."])
ent("swimming", "sport", "swimming, swim", act="swim", topics=S, notes=[
    "A2-C2|Swimming is great exercise for your whole body."],
    fqs=["A2-C2|present|Do you swim in a pool or in the sea?"])
ent("running", "sport", "running, run, jogging, jog", act="run", topics=S, notes=[
    "B1-C2|Running is a great way to clear your mind."],
    fqs=["B1-C2|present|How far do you usually run?", "B2-C2|present|Have you ever run a race?"])
ent("cycling", "sport", "cycling, ride a bike, riding a bike, bike riding", act="ride a bike", topics=S,
    notes=["A2-C2|Cycling is a great way to see the city."])
ent("yoga", "sport", "yoga", act="do yoga", topics=S + ("personal_development",), notes=[
    "A2-C2|Yoga is great for your body and your mind."])
ent("working_out", "sport", "work out, working out, workout, exercise, exercising, go to the gym", act="work out",
    topics=S, notes=["B1-C2|Working out regularly takes real discipline."])
ent("boxing", "sport", "boxing", act="do boxing", topics=S)
ent("martial_arts", "sport", "martial arts, karate, taekwondo, kung fu, judo", name="martial arts", act="do martial arts", topics=S,
    notes=["B1-C2|Martial arts teach you a lot of self-discipline."])
ent("skiing", "sport", "skiing, ski", act="ski", topics=S + ("travel",))
ent("surfing", "sport", "surfing, surf", act="surf", topics=S + ("travel",), wow=True)
ent("climbing", "sport", "climbing, rock climbing, bouldering", act="go climbing", topics=S, wow=True)
ent("skateboarding", "sport", "skateboarding, skateboard", act="go skateboarding", topics=S)
ent("walking", "sport", "walking, go for a walk, going for walks", act="go for a walk", topics=S + ("daily_life",),
    notes=["A2-C2|A walk is a simple way to feel better."])
ent("dancing", "hobby", "dancing, dance", act="dance", topics=("hobbies", "entertainment"), notes=[
    "A2-C2|Dancing is a great way to have fun and stay fit."])
ent("skydiving", "sport", "skydiving, bungee jumping, scuba diving, diving", name="skydiving", act="go skydiving", topics=S, wow=True)
ent("marathon", "task", "marathon, half marathon", topics=("sports", "health"), wow=True,
    fqs=["A2-C2|past|What was your time?", "B1-C2|future|How are you training for it?"])

H = ("hobbies",)
# ---- hobbies
ent("reading", "hobby", "reading, read", act="read", topics=H + ("education",), notes=[
    "A2-C2|Reading is a wonderful way to learn new words.",
    "B1-C2|A good book can take you to another world."],
    fqs=["A2-C2|present|What kind of books do you like to read?", "B1-C2|present|What is the best book you have ever read?"])
ent("cooking", "hobby", "cooking, cook", act="cook", topics=H + ("restaurants",), notes=[
    "A2-C2|Cooking for other people is so nice."],
    fqs=["A2-C2|present|What is your best dish?", "A2-C2|past|What did you cook?", "B1-C2|present|Who taught you to cook?"])
ent("baking", "hobby", "baking, bake", act="bake", topics=H, fqs=["A2-C2|present|What do you like to bake?", "A2-C2|past|What did you bake?"])
ent("drawing", "hobby", "drawing, draw, sketching", act="draw", topics=H, fqs=["A2-C2|present|What do you like to draw?"])
ent("painting", "hobby", "painting, paint", act="paint", topics=H, fqs=["A2-C2|present|What do you like to paint?"])
ent("photography", "hobby", "photography, taking photos, take photos, taking pictures, take pictures", name="photography",
    act="take photos", topics=H + ("travel",), fqs=["A2-C2|present|What do you like to take photos of?"])
ent("gardening", "hobby", "gardening, garden", act="do gardening", topics=H, fqs=["A2-C2|present|What do you grow in your garden?"])
ent("singing", "hobby", "singing, sing, karaoke", act="sing", topics=H + ("entertainment",), notes=[
    "A2-C2|Singing is a great way to practice English pronunciation."],
    fqs=["A2-C2|present|What songs do you like to sing?"])
ent("writing", "hobby", "writing, write stories, writing stories, write poems", name="writing", act="write", topics=H,
    fqs=["A2-C2|present|What do you like to write about?"])
ent("knitting", "hobby", "knitting, knit, sewing, sew", act="knit", topics=H)
ent("fishing", "hobby", "fishing", act="go fishing", topics=H, notes=["B1-C2|Fishing takes a lot of patience."])
ent("camping", "hobby", "camping", act="go camping", topics=H + ("travel",), notes=["A2-C2|Sleeping under the stars sounds amazing."])
ent("hiking", "hobby", "hiking, hike, trekking", act="go hiking", topics=H + ("travel", "health"), notes=[
    "A2-C2|Hiking is a great way to enjoy nature."])
ent("traveling", "hobby", "traveling, travelling, travel", name="traveling", act="travel", topics=("travel", "hobbies"), notes=[
    "A2-C2|Traveling is the best way to learn about other cultures."],
    fqs=["A2-C2|present|Where would you like to travel next?"])
ent("shopping", "hobby", "shopping, go shopping", act="go shopping", topics=("shopping", "hobbies"),
    fqs=["A2-C2|present|What do you usually buy?", "A2-C2|past|What did you buy?"])
ent("collecting", "hobby", "collecting, collect stamps, collecting stamps, collect coins", name="collecting", act="collect things", topics=H)
ent("gaming", "game", "gaming, video games, video game, computer games, games, play games", name="video games", pl=True,
    act="play video games", topics=H + ("technology", "entertainment"), notes=[
    "A2-C2|Video games can be really addictive!"],
    fqs=["A2-C2|present|What is your favorite game?", "A2-C2|present|Do you play on your phone or on a computer?"])
ent("chess", "game", "chess", act="play chess", topics=H, notes=["B1-C2|Chess is great for your brain."])
ent("board_games", "game", "board games, board game, card games, cards", name="board games", pl=True, act="play board games",
    topics=H + ("friends",), notes=["A2-C2|Board games are perfect for a night with friends."])
ent("puzzles", "game", "puzzles, puzzle, jigsaw, sudoku, crosswords, crossword", name="puzzles", pl=True, act="do puzzles", topics=H)
ent("minecraft", "game", "minecraft", name="Minecraft", proper=True, act="play Minecraft", topics=H + ("technology",))
ent("league_of_legends", "game", "league of legends", name="League of Legends", proper=True, act="play League of Legends", topics=H + ("technology",))
ent("pubg", "game", "pubg", name="PUBG", proper=True, act="play PUBG", topics=H + ("technology",))
ent("mobile_legends", "game", "mobile legends", name="Mobile Legends", proper=True, act="play Mobile Legends", topics=H + ("technology",))
ent("fifa", "game", "fifa, ea fc", name="FIFA", proper=True, act="play FIFA", topics=H + ("technology", "sports"))
ent("roblox", "game", "roblox", name="Roblox", proper=True, act="play Roblox", topics=H + ("technology",))
# ---- instruments
I = ("hobbies", "entertainment")
for iid, forms, name, pl in [
    ("guitar", "guitar, guitars", "guitar", False),
    ("piano", "piano, keyboard", "piano", False),
    ("violin", "violin", "violin", False),
    ("drums", "drums, drum", "drums", True),
    ("ukulele", "ukulele", "ukulele", False),
    ("flute", "flute", "flute", False),
    ("saxophone", "saxophone, sax", "saxophone", False),
    ("cello", "cello", "cello", False),
]:
    ent(iid, "instrument", forms, name=name, pl=pl, act=f"play the {name}", topics=I)
# ---- media
E = ("entertainment",)
ent("movies", "media", "movies, movie, films, film, cinema", name="movies", pl=True, act="watch movies", topics=E + ("hobbies",), notes=[
    "B1-C2|A good movie can make you think for days."],
    fqs=["A1-C2|present|What kind of movies do you like?", "A2-C2|present|Who is your favorite actor?",
         "A2-C2|past|What movie did you watch?", "B1-C2|present|What is the best movie you have ever seen?"])
ent("tv_shows", "media", "tv shows, tv show, series, tv series, dramas, drama, sitcom", name="TV shows", pl=True, act="watch TV shows",
    topics=E, fqs=["A2-C2|present|What is your favorite TV show?", "B1-C2|present|Are you watching any good series at the moment?"])
ent("tv", "media", "tv, television", name="TV", proper=True, act="watch TV", topics=E + ("daily_life",),
    fqs=["A2-C2|present|What do you usually watch on TV?"])
ent("k_dramas", "media", "k-dramas, k-drama, kdrama, korean dramas, korean drama", name="K-dramas", pl=True, act="watch K-dramas", topics=E,
    fqs=["A2-C2|present|What is your favorite K-drama?"])
ent("anime", "media", "anime, manga", name="anime", act="watch anime", topics=E + ("hobbies",),
    fqs=["A2-C2|present|What is your favorite anime?"])
ent("cartoons", "media", "cartoons, cartoon", name="cartoons", pl=True, act="watch cartoons", topics=E)
ent("books", "media", "a book, the book, novels, novel, read books, reading books, books about", name="books", pl=True, act="read books", topics=E + ("education", "hobbies"),
    fqs=["A1-C2|present|What kind of books do you like?", "A2-C2|present|Who is your favorite writer?",
         "A2-C2|past|What book did you read?"])
ent("comics", "media", "comics, comic books, comic", name="comics", pl=True, act="read comics", topics=E)
ent("podcasts", "media", "podcasts, podcast", name="podcasts", pl=True, act="listen to podcasts", topics=E + ("education",),
    notes=["B1-C2|Podcasts are a great way to improve your listening skills."],
    fqs=["A2-C2|present|What kind of podcasts do you listen to?"])
ent("news", "media", "news, newspaper, newspapers", name="the news", proper=True, act="read the news", topics=E + ("daily_life",),
    fqs=["B1-C2|present|What kind of news are you most interested in?"])
ent("documentaries", "media", "documentaries, documentary", name="documentaries", pl=True, act="watch documentaries", topics=E + ("education",))
ent("youtube", "platform", "youtube, youtube videos", name="YouTube", proper=True, act="watch YouTube", topics=E + ("technology",),
    fqs=["A2-C2|present|Who is your favorite YouTuber?"])
ent("tiktok", "platform", "tiktok, tik tok", name="TikTok", proper=True, act="watch TikTok", topics=E + ("technology",))
ent("netflix", "platform", "netflix", name="Netflix", proper=True, act="watch Netflix", topics=E + ("technology",))
ent("facebook", "platform", "facebook", name="Facebook", proper=True, act="use Facebook", topics=("technology", "friends"))
ent("instagram", "platform", "instagram", name="Instagram", proper=True, act="use Instagram", topics=("technology", "friends"))
ent("social_media", "platform", "social media", name="social media", act="use social media", topics=("technology", "friends"))
# ---- music
ent("music", "music", "music, songs, listen to music, listening to music", name="music", act="listen to music", topics=E + ("hobbies",),
    fqs=["A1-C2|present|What kind of music do you like?", "A2-C2|present|Who is your favorite singer?"])
for gid, forms, name in [
    ("pop", "pop, pop music", "pop music"), ("rock", "rock, rock music", "rock music"), ("jazz", "jazz", "jazz"),
    ("classical", "classical music, classical", "classical music"), ("hip_hop", "hip-hop, hip hop, rap", "hip-hop"),
    ("kpop", "k-pop, kpop", "K-pop"), ("edm", "edm, electronic music, dance music", "electronic music"),
    ("country_music", "country music", "country music"), ("rnb", "r&b, rnb", "R&B"), ("ballads", "ballads, ballad", "ballads"),
    ("vpop", "v-pop, vpop", "V-pop"), ("indie", "indie, indie music", "indie music"),
]:
    proper = name[0].isupper()
    ent(gid, "genre", forms, name=name, proper=proper, pl=(gid == "ballads"), act=f"listen to {name}", topics=E)
ent("art", "art", "art, modern art, street art, artwork", name="art", topics=("hobbies", "entertainment"))

# ---- food
F = ("restaurants",)
for fid, forms, name, pl, notes in [
    ("rice", "rice", "rice", False, ["A2-C2|Rice goes well with almost everything."]),
    ("noodles", "noodles, noodle", "noodles", True, []),
    ("bread", "bread", "bread", False, []),
    ("fruit", "fruit, fruits", "fruit", False, ["A1-C2|Fruit is very good for you."]),
    ("vegetables", "vegetables, vegetable, veggies", "vegetables", True, ["A1-C2|Vegetables are very good for you."]),
    ("meat", "meat", "meat", False, []),
    ("chicken", "chicken", "chicken", False, []),
    ("beef", "beef", "beef", False, []),
    ("pork", "pork", "pork", False, []),
    ("fish", "fish", "fish", False, ["A2-C2|Fish is really healthy."]),
    ("seafood", "seafood, shrimp, crab, prawns", "seafood", False, ["A2-C2|Fresh seafood is the best!"]),
    ("eggs", "eggs, egg", "eggs", True, []),
    ("cheese", "cheese", "cheese", False, []),
    ("chocolate", "chocolate", "chocolate", False, ["A1-C2|Chocolate always makes people happy."]),
    ("ice_cream", "ice cream", "ice cream", False, ["A1-C2|Ice cream is perfect on a hot day."]),
    ("cake", "cake, cakes", "cake", False, []),
    ("cookies", "cookies, cookie, biscuits", "cookies", True, []),
    ("salad", "salad, salads", "salad", False, []),
    ("soup", "soup", "soup", False, []),
    ("tofu", "tofu", "tofu", False, []),
    ("apples", "apples, apple", "apples", True, []),
    ("bananas", "bananas, banana", "bananas", True, []),
    ("mangoes", "mangoes, mango, mangos", "mangoes", True, ["A2-C2|Mangoes are so sweet in summer."]),
    ("strawberries", "strawberries, strawberry", "strawberries", True, []),
    ("spicy_food", "spicy food", "spicy food", False, ["B1-C2|Some people love spicy food, and some people can't eat it at all!"]),
    ("fast_food", "fast food, junk food", "fast food", False, ["A2-C2|Fast food is tasty, but it isn't very healthy."]),
    ("street_food", "street food", "street food", False, ["A2-C2|Street food is often the most delicious food."]),
    ("sweets", "sweets, candy, desserts, dessert", "sweets", True, []),
    ("snacks", "snacks, snack, chips, french fries, fries", "snacks", True, []),
]:
    ent(fid, "food", forms, name=name, pl=pl, topics=F + ("daily_life", "health"), notes=notes)
for did, forms, name, pl, proper, notes in [
    ("pizza", "pizza, pizzas", "pizza", False, False, ["A1-C2|Pizza is delicious!"]),
    ("sushi", "sushi", "sushi", False, False, ["A2-C2|Sushi is one of my favorite foods."]),
    ("pho", "pho, beef noodle soup", "pho", False, False, ["A2-C2|Pho is famous all over the world.", "B1-C2|The broth is the most important part of a good bowl of pho."]),
    ("burgers", "burgers, burger, hamburger, hamburgers", "burgers", True, False, []),
    ("pasta", "pasta, spaghetti", "pasta", False, False, []),
    ("ramen", "ramen", "ramen", False, False, []),
    ("curry", "curry", "curry", False, False, []),
    ("fried_rice", "fried rice", "fried rice", False, False, []),
    ("banh_mi", "banh mi", "banh mi", False, False, ["A2-C2|Banh mi is a perfect breakfast."]),
    ("spring_rolls", "spring rolls, spring roll", "spring rolls", True, False, []),
    ("steak", "steak", "steak", False, False, []),
    ("sandwiches", "sandwiches, sandwich", "sandwiches", True, False, []),
    ("tacos", "tacos, taco", "tacos", True, False, []),
    ("dumplings", "dumplings, dumpling", "dumplings", True, False, []),
    ("hot_pot", "hot pot, hotpot", "hot pot", False, False, ["A2-C2|Hot pot is perfect for sharing with friends."]),
    ("kimchi", "kimchi", "kimchi", False, False, []),
    ("bun_cha", "bun cha", "bun cha", False, False, []),
    ("fried_chicken", "fried chicken", "fried chicken", False, False, []),
    ("bbq", "bbq, barbecue food, grilled meat", "barbecue", False, False, []),
    ("japanese_food", "japanese food", "Japanese food", False, True, []),
    ("vietnamese_food", "vietnamese food", "Vietnamese food", False, True, []),
    ("korean_food", "korean food", "Korean food", False, True, []),
    ("chinese_food", "chinese food", "Chinese food", False, True, []),
    ("thai_food", "thai food", "Thai food", False, True, []),
    ("italian_food", "italian food", "Italian food", False, True, []),
    ("indian_food", "indian food", "Indian food", False, True, []),
    ("mexican_food", "mexican food", "Mexican food", False, True, []),
    ("french_food", "french food", "French food", False, True, []),
]:
    ent(did, "dish", forms, name=name, pl=pl, proper=proper, topics=F + ("travel",), notes=notes)
for rid, forms, name, pl, notes in [
    ("coffee", "coffee, iced coffee, latte, cappuccino, espresso", "coffee", False, ["A2-C2|Vietnamese coffee is really strong!"]),
    ("tea", "tea, green tea", "tea", False, ["A2-C2|A cup of tea is so relaxing."]),
    ("milk_tea", "milk tea, bubble tea, boba", "milk tea", False, []),
    ("juice", "juice, orange juice", "juice", False, []),
    ("water", "water", "water", False, ["A1-C2|It's important to drink a lot of water."]),
    ("milk", "milk", "milk", False, []),
    ("beer", "beer", "beer", False, []),
    ("wine", "wine", "wine", False, []),
    ("smoothies", "smoothies, smoothie", "smoothies", True, []),
    ("soda", "soda, coke, soft drinks, soft drink", "soda", False, ["A2-C2|Soda is tasty, but it has a lot of sugar."]),
    ("hot_chocolate", "hot chocolate", "hot chocolate", False, []),
    ("coconut_water", "coconut water, coconut", "coconut water", False, []),
]:
    ent(rid, "drink", forms, name=name, pl=pl, topics=F + ("daily_life",), notes=notes)

# ---- countries
T = ("travel",)
for cid, forms, name in [
    ("vietnam", "vietnam, viet nam", "Vietnam"), ("japan", "japan", "Japan"), ("korea", "korea, south korea", "Korea"),
    ("china", "china", "China"), ("thailand", "thailand", "Thailand"), ("malaysia", "malaysia", "Malaysia"),
    ("indonesia", "indonesia", "Indonesia"), ("philippines", "philippines, the philippines", "the Philippines"),
    ("cambodia", "cambodia", "Cambodia"), ("laos", "laos", "Laos"), ("india", "india", "India"),
    ("taiwan", "taiwan", "Taiwan"), ("australia", "australia", "Australia"), ("new_zealand", "new zealand", "New Zealand"),
    ("usa", "usa, the us, america, united states, the united states", "the USA"), ("canada", "canada", "Canada"),
    ("mexico", "mexico", "Mexico"), ("brazil", "brazil", "Brazil"), ("argentina", "argentina", "Argentina"),
    ("uk", "uk, the uk, england, britain, united kingdom", "the UK"), ("france", "france", "France"),
    ("germany", "germany", "Germany"), ("italy", "italy", "Italy"), ("spain", "spain", "Spain"),
    ("portugal", "portugal", "Portugal"), ("netherlands", "netherlands, the netherlands, holland", "the Netherlands"),
    ("switzerland", "switzerland", "Switzerland"), ("sweden", "sweden", "Sweden"), ("norway", "norway", "Norway"),
    ("russia", "russia", "Russia"), ("turkey", "turkey", "Turkey"), ("egypt", "egypt", "Egypt"),
    ("greece", "greece", "Greece"), ("ireland", "ireland", "Ireland"), ("south_africa", "south africa", "South Africa"),
]:
    ent(cid, "country", forms, name=name, proper=True, topics=T)

# ---- cities
for cid, forms, name in [
    ("hanoi", "hanoi, ha noi", "Hanoi"), ("ho_chi_minh_city", "ho chi minh city, saigon, sai gon, hcmc", "Ho Chi Minh City"),
    ("da_nang", "da nang, danang", "Da Nang"), ("hue", "hue", "Hue"), ("hoi_an", "hoi an", "Hoi An"),
    ("nha_trang", "nha trang", "Nha Trang"), ("da_lat", "da lat, dalat", "Da Lat"), ("tokyo", "tokyo", "Tokyo"),
    ("kyoto", "kyoto", "Kyoto"), ("osaka", "osaka", "Osaka"), ("seoul", "seoul", "Seoul"), ("busan", "busan", "Busan"),
    ("beijing", "beijing", "Beijing"), ("shanghai", "shanghai", "Shanghai"), ("hong_kong", "hong kong", "Hong Kong"),
    ("taipei", "taipei", "Taipei"), ("bangkok", "bangkok", "Bangkok"), ("singapore", "singapore", "Singapore"),
    ("kuala_lumpur", "kuala lumpur", "Kuala Lumpur"), ("bali", "bali", "Bali"), ("paris", "paris", "Paris"),
    ("london", "london", "London"), ("new_york", "new york, new york city, nyc", "New York"),
    ("los_angeles", "los angeles", "Los Angeles"), ("san_francisco", "san francisco", "San Francisco"),
    ("rome", "rome", "Rome"), ("venice", "venice", "Venice"), ("barcelona", "barcelona", "Barcelona"),
    ("berlin", "berlin", "Berlin"), ("amsterdam", "amsterdam", "Amsterdam"), ("prague", "prague", "Prague"),
    ("sydney", "sydney", "Sydney"), ("melbourne", "melbourne", "Melbourne"), ("dubai", "dubai", "Dubai"),
    ("istanbul", "istanbul", "Istanbul"), ("toronto", "toronto", "Toronto"),
]:
    ent(cid, "city", forms, name=name, proper=True, topics=T)

# ---- landmarks (wow)
for lid, forms, name in [
    ("eiffel_tower", "eiffel tower", "the Eiffel Tower"), ("great_wall", "great wall, great wall of china", "the Great Wall"),
    ("ha_long_bay", "ha long bay, halong bay, ha long", "Ha Long Bay"), ("angkor_wat", "angkor wat", "Angkor Wat"),
    ("mount_fuji", "mount fuji, mt fuji, fuji", "Mount Fuji"), ("big_ben", "big ben", "Big Ben"),
    ("taj_mahal", "taj mahal", "the Taj Mahal"), ("colosseum", "colosseum", "the Colosseum"),
    ("machu_picchu", "machu picchu", "Machu Picchu"), ("statue_of_liberty", "statue of liberty", "the Statue of Liberty"),
    ("pyramids", "pyramids, the pyramids", "the Pyramids"), ("golden_bridge", "golden bridge", "the Golden Bridge"),
]:
    ent(lid, "landmark", forms, name=name, proper=True, topics=T, wow=True)

# ---- venues and nature
for vid, forms, name, topics in [
    ("beach", "beach, beaches, the sea, seaside", "the beach", T + ("hobbies", "weather")),
    ("park", "park, parks", "the park", ("daily_life", "hobbies")),
    ("gym", "gym, fitness center", "the gym", ("sports", "health")),
    ("library", "library", "the library", ("education",)),
    ("cafe", "cafe, coffee shop, cafes, coffee shops", "the cafe", ("daily_life", "friends")),
    ("mall", "mall, shopping mall, shopping center", "the mall", ("shopping",)),
    ("cinema_venue", "movie theater, movie theatre", "the movie theater", ("entertainment",)),
    ("museum", "museum, museums", "the museum", ("travel", "education")),
    ("market", "market, night market, markets", "the market", ("shopping", "daily_life")),
    ("supermarket", "supermarket, grocery store", "the supermarket", ("shopping", "daily_life")),
    ("zoo", "zoo", "the zoo", ("entertainment", "family")),
    ("theme_park", "theme park, amusement park", "the theme park", ("entertainment", "family")),
    ("pool", "swimming pool, pool", "the pool", ("sports",)),
    ("pagoda", "pagoda, temple, temples, pagodas", "the pagoda", ("travel",)),
]:
    ent(vid, "venue", forms, name=name, topics=topics)
for nid, forms, name in [
    ("mountains", "mountains, mountain", "the mountains"), ("countryside", "countryside", "the countryside"),
    ("forest", "forest, forests, woods", "the forest"), ("lake", "lake, lakes", "the lake"),
]:
    ent(nid, "nature", forms, name=name, pl=(nid == "mountains"), topics=T + ("hobbies",))

# ---- clothing
SH = ("shopping",)
for cid, forms, name, pl in [
    ("clothes", "clothes, clothing, outfit, outfits", "clothes", True), ("shoes", "shoes, shoe", "shoes", True),
    ("sneakers", "sneakers, sneaker, trainers", "sneakers", True), ("jeans", "jeans", "jeans", True),
    ("dress", "dress", "dress", False), ("shirt", "shirt, shirts", "shirt", False), ("t_shirt", "t-shirt, t-shirts, tshirt", "T-shirt", False),
    ("jacket", "jacket, coat", "jacket", False), ("hat", "hat, cap", "hat", False), ("skirt", "skirt", "skirt", False),
    ("sweater", "sweater, hoodie, jumper", "sweater", False), ("boots", "boots", "boots", True), ("suit", "suit", "suit", False),
    ("ao_dai", "ao dai", "ao dai", False),
]:
    ent(cid, "clothing", forms, name=name, pl=pl, topics=SH)
# ---- other items
for iid, forms, name, pl in [
    ("bag", "bag, backpack, handbag", "bag", False), ("watch", "wristwatch", "watch", False),
    ("wallet", "wallet", "wallet", False), ("glasses", "glasses, sunglasses", "glasses", True),
    ("perfume", "perfume", "perfume", False), ("makeup", "makeup, lipstick, cosmetics", "makeup", False),
    ("jewelry", "jewelry, necklace, earrings", "jewelry", False), ("gift", "gift, gifts, presents", "gift", False),
    ("souvenirs", "souvenirs, souvenir", "souvenirs", True), ("furniture", "furniture, sofa, desk", "furniture", False),
    ("umbrella", "umbrella", "umbrella", False), ("toys", "toys, toy", "toys", True),
]:
    ent(iid, "item", forms, name=name, pl=pl, topics=SH)
# ---- gadgets
TE = ("technology", "shopping")
for gid, forms, name, pl, proper in [
    ("phone", "phone, smartphone, mobile phone, cell phone, iphone, samsung", "phone", False, False),
    ("laptop", "laptop, macbook, notebook computer", "laptop", False, False),
    ("computer", "computer, pc, desktop", "computer", False, False),
    ("tablet", "tablet, ipad", "tablet", False, False),
    ("headphones", "headphones, earphones, earbuds, airpods, headset", "headphones", True, False),
    ("smartwatch", "smartwatch, smart watch, apple watch", "smartwatch", False, False),
    ("camera", "camera", "camera", False, False),
    ("game_console", "game console, console, playstation, ps5, xbox, nintendo switch", "game console", False, False),
    ("speaker", "bluetooth speaker, portable speaker", "speaker", False, False),
    ("drone", "drone", "drone", False, False),
    ("e_reader", "e-reader, kindle", "e-reader", False, False),
]:
    ent(gid, "gadget", forms, name=name, pl=pl, proper=proper, topics=TE, wow=(gid == "drone"))

# ---- people
FA = ("family",)
FR = ("friends", "relationships")
sing_person = ["A2-C2|present|What does your {x} do?"]
for pid, forms, pl, topics in [
    ("mother", "mother, mom, mum, mommy", False, FA), ("father", "father, dad, daddy", False, FA),
    ("parents", "parents, parent", True, FA), ("brother", "brother, brothers", False, FA),
    ("sister", "sister, sisters", False, FA), ("siblings", "siblings, sibling", True, FA),
    ("wife", "wife", False, FA + ("relationships",)), ("husband", "husband", False, FA + ("relationships",)),
    ("son", "son, sons", False, FA), ("daughter", "daughter, daughters", False, FA),
    ("children", "children, child, kids, kid", True, FA), ("grandmother", "grandmother, grandma, granny", False, FA),
    ("grandfather", "grandfather, grandpa", False, FA), ("grandparents", "grandparents", True, FA),
    ("cousin", "cousin, cousins", False, FA), ("uncle", "uncle", False, FA), ("aunt", "aunt, auntie", False, FA),
    ("best_friend", "best friend, bestie", False, FR), ("friends", "friends, friend", True, FR),
    ("boyfriend", "boyfriend", False, FR), ("girlfriend", "girlfriend", False, FR), ("partner", "partner", False, FR),
    ("boss", "boss, manager at work", False, ("work",)), ("colleagues", "colleagues, colleague, coworkers, coworker", True, ("work",)),
    ("classmates", "classmates, classmate", True, ("education", "friends")), ("neighbors", "neighbors, neighbor, neighbours", True, ("daily_life",)),
]:
    first = forms.split(",")[0].strip()
    ent(pid, "person", forms, name=first, pl=pl, topics=topics, fqs=[] if pl else sing_person)

# ---- jobs
W = ("work", "job_interviews")
for jid, forms, name, notes in [
    ("teacher", "teacher, teachers, tutor", "teacher", ["A2-C2|Teachers do such important work."]),
    ("doctor", "doctor, doctors", "doctor", ["B1-C2|Doctors have a very important job."]),
    ("nurse", "nurse, nurses", "nurse", []), ("engineer", "engineer, engineers", "engineer", []),
    ("software_engineer", "software engineer, software developer, developer, programmer, coder, it engineer", "software engineer",
     ["B1-C2|Software engineers are needed everywhere these days."]),
    ("student", "student, students, university student", "student", ["A2-C2|Being a student can be busy but fun."]),
    ("accountant", "accountant", "accountant", []), ("designer", "designer, graphic designer", "designer", []),
    ("chef_job", "chef", "chef", []), ("driver", "driver, taxi driver, delivery driver", "driver", []),
    ("lawyer", "lawyer", "lawyer", []), ("police_officer", "police officer, policeman, policewoman", "police officer", []),
    ("farmer", "farmer", "farmer", []), ("manager", "manager, team leader", "manager", []),
    ("salesperson", "salesperson, sales assistant", "salesperson", []), ("receptionist", "receptionist", "receptionist", []),
    ("waiter", "waiter, waitress", "waiter", []), ("pharmacist", "pharmacist", "pharmacist", []),
    ("architect", "architect", "architect", []), ("journalist", "journalist, reporter", "journalist", []),
    ("marketing", "marketing specialist, marketer", "marketing specialist", []),
    ("businessman", "businessman, businesswoman, business owner, entrepreneur", "business owner", []),
    ("freelancer", "freelancer", "freelancer", []), ("office_worker", "office worker, office staff", "office worker", []),
    ("translator", "translator, interpreter", "translator", []), ("dentist", "dentist", "dentist", []),
    ("artist_job", "artist", "artist", []), ("photographer", "photographer", "photographer", []),
    ("pilot", "pilot", "pilot", ["A2-C2|Being a pilot sounds exciting!"]), ("tour_guide", "tour guide", "tour guide", []),
]:
    ent(jid, "job", forms, name=name, topics=W, notes=notes, wow=(jid == "pilot"))

# ---- problems
HE = ("health",)
ent("stress", "problem", "stress, stressed, stressful", name="stress", topics=HE + ("work", "personal_development"), tips=[
    "take a short walk", "try some deep breathing", "talk to a friend about it", "take a break and listen to some music"],
    fqs=["A2-C2|present|What makes you stressed?", "B1-C2|present|How do you usually deal with stress?"])
ent("tired", "problem", "tired, exhausted, sleepy, tiredness", name="tiredness", topics=HE + ("daily_life",), tips=[
    "go to bed a little earlier tonight", "take a short nap", "drink some water and get some fresh air"],
    fqs=["A2-C2|present|Did you sleep well last night?", "A2-C2|present|What time did you go to bed?"])
ent("insomnia", "problem", "insomnia, can not sleep, could not sleep, trouble sleeping", name="insomnia", topics=HE, tips=[
    "stop using your phone an hour before bed", "drink some warm milk", "read a book before bed"])
ent("bored", "problem", "bored, boredom", name="boredom", topics=("hobbies", "daily_life"), tips=[
    "try a new hobby", "call a friend", "go for a walk", "watch a movie in English"],
    fqs=["A2-C2|present|What do you usually do when you are bored?"])
ent("lonely", "problem", "lonely, loneliness", name="loneliness", topics=FR + ("personal_development",), tips=[
    "call a friend or someone in your family", "join a club", "try an online community for your hobby"])
ent("nervous", "problem", "nervous, anxious, anxiety, worried", name="nerves", pl=True, topics=HE + ("personal_development",), tips=[
    "take a few deep breaths", "prepare as much as you can", "write down what you are worried about"],
    fqs=["A2-C2|present|What are you nervous about?"])
ent("busy", "problem", "busy, so busy, too busy", name="being busy", topics=("work", "daily_life"), tips=[
    "make a to-do list", "take a few minutes for yourself", "ask someone for help"],
    fqs=["A2-C2|present|What are you busy with?"])
ent("homework", "problem", "homework, assignment, assignments", name="homework", topics=("education",), tips=[
    "make a study plan", "do a little every day", "take short breaks while you study"],
    fqs=["A2-C2|present|What subject is your homework for?"])
ent("deadline", "problem", "deadline, deadlines", name="deadline", topics=("work",), tips=[
    "break the work into small steps", "start with the most important task", "turn off notifications for a while"])
ent("traffic", "problem", "traffic, traffic jam, traffic jams", name="traffic", topics=("daily_life", "travel"), tips=[
    "leave home a little earlier", "listen to a podcast in the car", "try a different route"],
    fqs=["A2-C2|present|Is the traffic bad where you live?"])
ent("overtime", "problem", "overtime, work late, working late, worked late", name="overtime", topics=("work",), tips=[
    "talk to your manager about your workload", "make sure you get enough rest"])
ent("no_motivation", "problem", "no motivation, lazy, unmotivated, procrastinate, procrastination", name="low motivation", topics=("personal_development",), tips=[
    "set a small goal for today", "reward yourself when you finish something", "find a study buddy"])
ent("money_problems", "problem", "no money, money problems, debt", name="money problems", pl=True, topics=("money",), tips=[
    "make a simple budget", "write down everything you spend for a week", "cook at home more often"])
ent("argument", "problem", "argument, arguments, fight, quarrel", name="argument", topics=FR + ("family",), tips=[
    "give it a little time", "talk about how you feel calmly", "try to see things from their side"])
ent("jet_lag", "problem", "jet lag, jetlag", name="jet lag", topics=T + HE, tips=[
    "get some sunlight in the morning", "try to sleep at the local time"])
ent("sick", "problem", "sick, ill, unwell, not feeling well", name="being sick", topics=HE, tips=[
    "get plenty of rest", "drink lots of water", "see a doctor if it gets worse"],
    fqs=["A2-C2|present|What's wrong?"])
for iid, forms, name, pl, proper, tips in [
    ("headache", "headache, headaches", "headache", False, False, ["drink some water", "rest in a quiet room", "take a break from your screen"]),
    ("cold", "a cold, caught a cold", "cold", False, False, ["drink some warm tea with honey", "get plenty of rest"]),
    ("flu", "flu, the flu", "the flu", False, True, ["stay in bed and rest", "drink lots of water", "see a doctor"]),
    ("fever", "fever, a temperature", "fever", False, False, ["get plenty of rest", "see a doctor if it does not go away"]),
    ("cough", "cough, coughing", "cough", False, False, ["drink some warm water with honey", "rest your voice"]),
    ("sore_throat", "sore throat", "sore throat", False, False, ["drink some warm tea with honey", "gargle with salt water"]),
    ("toothache", "toothache", "toothache", False, False, ["see a dentist soon"]),
    ("stomachache", "stomachache, stomach ache", "stomachache", False, False, ["eat something light", "drink some ginger tea"]),
    ("backache", "backache, back pain, sore back", "backache", False, False, ["do some gentle stretching", "take a short walk", "check how you sit at your desk"]),
    ("allergies", "allergies, allergy, hay fever", "allergies", True, False, ["take some allergy medicine", "keep your windows closed"]),
]:
    ent(iid, "illness", forms, name=name, pl=pl, proper=proper, topics=HE, tips=tips)

# ---- events
for oid, forms, name, topics in [
    ("party", "party, parties, birthday party", "party", ("friends", "entertainment")),
    ("wedding", "wedding, weddings", "wedding", ("family", "relationships")),
    ("concert", "concert, concerts, live show, gig", "concert", ("entertainment",)),
    ("festival", "festival, festivals, music festival", "festival", ("entertainment", "travel")),
    ("picnic", "picnic", "picnic", ("friends", "family")),
    ("barbecue", "barbecue, bbq party", "barbecue", ("friends", "family")),
    ("graduation", "graduation, graduation ceremony", "graduation", ("education", "family")),
    ("reunion", "reunion, family reunion, class reunion", "reunion", ("family", "friends")),
    ("date", "first date, a date, on a date", "date", ("relationships",)),
]:
    ent(oid, "occasion", forms, name=name, topics=topics)
ent("exam", "task", "exam, exams, test, tests, final exam, ielts, toeic", name="exam", topics=("education",), tips=[
    "review a little every day", "get a good night's sleep before the exam", "do some practice tests"],
    fqs=["A2-C2|past|When will you get the results?", "A2-C2|future|What subject is it?"])
ent("job_interview", "task", "job interview, interview, interviews", name="interview", topics=("job_interviews", "work"), tips=[
    "practice answering common questions out loud", "research the company", "prepare a few questions to ask them"],
    fqs=["A2-C2|future|What job is it for?", "B1-C2|past|Do you think you got the job?"])
ent("presentation", "task", "presentation, presentations, speech", name="presentation", topics=("work", "education", "business"), tips=[
    "practice in front of a mirror", "keep your slides simple", "practice with a friend"],
    fqs=["A2-C2|future|What is it about?"])
ent("meeting", "task", "meeting, meetings", name="meeting", topics=("work", "business"),
    fqs=["A2-C2|past|What was it about?"])
ent("project", "task", "project, projects", name="project", topics=("work", "education"),
    fqs=["A2-C2|present|What is the project about?"])
ent("trip", "journey", "trip, trips, journey, business trip, road trip", name="trip", topics=T)
ent("vacation", "journey", "vacation, holiday, holidays, vacations", name="vacation", topics=T)
ent("birthday", "event", "birthday, birthdays", name="birthday", topics=("family", "friends"), fqs=[
    "A2-C2|present|How do you usually celebrate your birthday?",
    "A2-C2|past|How did you celebrate your birthday?",
    "A1-C2|future|When is your birthday?",
    "A2-C2|future|How are you going to celebrate?",
    "B1-C2|past|Did you get any nice presents?"] + FUN)
for hid, forms, name in [
    ("tet", "tet, lunar new year, chinese new year, tet holiday", "Tet"), ("christmas", "christmas, xmas", "Christmas"),
    ("new_year", "new year", "New Year"), ("halloween", "halloween", "Halloween"),
    ("easter", "easter", "Easter"), ("thanksgiving", "thanksgiving", "Thanksgiving"),
    ("valentines_day", "valentine 's day, valentines day, valentine", "Valentine's Day"),
    ("mid_autumn", "mid-autumn festival, mid autumn festival, moon festival", "the Mid-Autumn Festival"),
]:
    ent(hid, "holiday", forms, name=name, proper=True, topics=("family", "daily_life"))

# ---- pets
P = ("family", "hobbies")
for pid, forms, name, notes, extra in [
    ("dog", "dog, dogs, puppy, puppies", "dog", ["A1-C2|Dogs are so loyal!"], ["A2-C2|present|How often do you take your {x} for a walk?|verb=have"]),
    ("cat", "cat, cats, kitten, kittens", "cat", ["A2-C2|Cats are so independent."], []),
    ("pet_fish", "goldfish, pet fish, aquarium", "goldfish", [], []),
    ("bird", "bird, birds, parrot, parrots", "bird", [], ["A2-C2|present|Can your {x_sg} talk?|verb=have"]),
    ("hamster", "hamster, hamsters", "hamster", [], []), ("rabbit", "rabbit, rabbits, bunny", "rabbit", [], []),
    ("turtle", "turtle, turtles", "turtle", [], []),
]:
    ent(pid, "pet", forms, name=name, topics=P, notes=notes, fqs=extra)

# ---- school subjects
ED = ("education",)
for sid, forms, name in [
    ("math", "math, maths, mathematics", "math"), ("history", "history", "history"), ("science", "science", "science"),
    ("physics", "physics", "physics"), ("chemistry", "chemistry", "chemistry"), ("biology", "biology", "biology"),
    ("geography", "geography", "geography"), ("literature", "literature", "literature"),
    ("computer_science", "computer science, information technology, coding, programming", "computer science"),
    ("economics", "economics", "economics"), ("business_studies", "business studies, business administration", "business"),
    ("art_class", "art class, fine arts", "art"),
]:
    ent(sid, "subject", forms, name=name, topics=ED)

# ---- languages
for lid, forms, name in [
    ("english", "english", "English"), ("vietnamese", "vietnamese", "Vietnamese"), ("chinese", "chinese, mandarin", "Chinese"),
    ("japanese", "japanese", "Japanese"), ("korean", "korean", "Korean"), ("french", "french", "French"),
    ("spanish", "spanish", "Spanish"), ("german", "german", "German"), ("thai", "thai", "Thai"),
]:
    ent(lid, "language", forms, name=name, proper=True, topics=ED + ("personal_development", "travel"))

# ---- weather
WE = ("weather",)
for wid, forms, name, notes in [
    ("rain", "rain, rainy, raining, rained, rainy season", "rainy weather", ["A2-C2|Rainy days are perfect for staying in with a good book."]),
    ("snow", "snow, snowy, snowing", "snow", ["A2-C2|Snow is so beautiful."]),
    ("sunny", "sunny, sunshine, sunny weather, sunny day", "sunny weather", ["A1-C2|Sunny days make everyone happy."]),
    ("hot_weather", "hot weather, heat, heatwave, heat wave, hot day, hot days", "hot weather", []),
    ("cold_weather", "cold weather, freezing, cold day, cold days, chilly", "cold weather", []),
    ("wind", "wind, windy", "windy weather", []),
    ("storm", "storm, storms, typhoon, thunderstorm, hurricane", "storms", []),
    ("fog", "fog, foggy", "foggy weather", []),
]:
    ent(wid, "weather", forms, name=name, pl=(wid == "storm"), topics=WE, notes=notes)

# ---- transport
TR = ("travel", "daily_life")
for tid, forms, name in [
    ("car", "car, cars", "car"), ("bus", "bus, buses", "bus"), ("train", "train, trains", "train"),
    ("bike", "bike, bicycle", "bike"), ("motorbike", "motorbike, motorbikes, motorcycle, scooter", "motorbike"),
    ("subway", "subway, metro, underground", "subway"), ("taxi", "taxi, uber, cab", "taxi"),
    ("plane", "plane, airplane, flight, flights", "plane"), ("boat", "boat, ferry", "boat"),
]:
    ent(tid, "transport", forms, name=name, topics=TR)


def main():
    data = {"categories": CATEGORIES, "entities": ENTITIES}
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, ensure_ascii=False, indent=1)
        f.write("\n")
    print(f"wrote {len(CATEGORIES)} categories, {len(ENTITIES)} entities -> {os.path.normpath(OUT)}")
    sys.exit(subprocess.call([sys.executable, os.path.join(HERE, "check_entities.py")]))


if __name__ == "__main__":
    main()
