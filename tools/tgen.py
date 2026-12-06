"""Regenerates the context-aware reaction and follow-up templates in templates.json.

Rebuilt categories: SHOW_INTEREST, EMPATHY, GENERIC_FOLLOWUP, THIRD_PERSON_FOLLOWUP, CHANGE_TOPIC,
plus topic-specific TOPIC_INTRO lines. Every other template is kept as it is.

Context tags (matched by the engine, see ConversationEngine.contextTags):
  ctx:cat:<category>  the entity the answer is about (category chain, e.g. ctx:cat:food)
  ctx:ent:<entity>    that exact entity
  ctx:yes / ctx:no    answer to a yes/no question
  ctx:opinion         "I think...", "in my opinion..."
  ctx:achievement     "I finished / passed / won..."
  ctx:likes           "I like / love / enjoy..."
  ctx:past / ctx:present / ctx:future
  ctx:adj_pos / ctx:adj_neg   an evaluative adjective to echo: slot {adj}
  ctx:third           the answer is about someone else: slots {who}, {whom}, {whose}
  ctx:act             the entity is an activity with a verb: slots {do}, {do_ing}
A template with ctx tags is used only when one of them matches; "!ctx:x" excludes it in that context.
Moods: positive / neutral / negative. "neutral" reactions are also used (rarely) for positive answers
but never for negative ones, which keeps "Yum!" away from "I hate durian".

Usage: python tools/tgen.py
"""
import json
import pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
PATH = ROOT / "app/src/main/assets/content/templates.json"

REBUILT = {"SHOW_INTEREST", "EMPATHY", "GENERIC_FOLLOWUP", "THIRD_PERSON_FOLLOWUP", "CHANGE_TOPIC"}

P, N, NEG, ANY = "positive", "neutral", "negative", None


def c(*cats):
    return [f"ctx:cat:{x}" for x in cats]


def e(*ents):
    return [f"ctx:ent:{x}" for x in ents]


# (level, mood, tags, text)
SHOW_INTEREST = [
    # --- generic positive
    ("A1-A2", P, [], "That's nice!"), ("A1-A2", P, [], "Great!"), ("A1-A2", P, [], "Oh, nice!"),
    ("A1-A2", P, [], "Wonderful!"), ("A1-A2", P, [], "Cool!"), ("A1-A2", P, [], "That's great!"),
    ("A2-C2", P, [], "That sounds great!"), ("A2-C2", P, [], "How nice!"), ("A2-C2", P, [], "That's lovely to hear."),
    ("A2-C2", P, [], "Awesome!"), ("A2-C2", P, [], "I'm happy to hear that."), ("A2-C2", P, [], "Oh, I love that!"),
    ("B1-C2", P, [], "That's really cool."), ("B1-C2", P, [], "That's wonderful to hear."),
    ("B1-C2", P, [], "Oh, that's brilliant!"), ("B1-C2", P, [], "That's fantastic."),
    # --- generic neutral
    ("A1-A2", N, [], "OK!"), ("A1-A2", N, [], "I see."), ("A1-A2", N, [], "OK, I understand."),
    ("A1-A2", N, [], "Got it."), ("A1-A2", N, ["!ctx:short"], "Thanks for telling me."), ("A1-A2", N, [], "Oh, OK."),
    ("A2-C2", N, ["!ctx:short"], "Interesting!"), ("A2-C2", N, ["!ctx:short"], "Thanks for sharing that."), ("A2-C2", N, [], "Oh, I see."),
    ("A2-C2", N, [], "Ah, OK."),
    ("B1-C2", N, ["!ctx:short"], "That's interesting."), ("B1-C2", N, ["!ctx:short"], "That's good to know."),
    ("B1-C2", N, [], "Right, I understand."), ("B1-C2", N, ["!ctx:short"], "Oh, interesting."),
    ("B1-C2", N, ["!ctx:short"], "Thanks for telling me about that."),
    # --- generic mildly negative
    ("A1-A2", NEG, [], "Oh, I see."), ("A1-A2", NEG, [], "Oh, OK."), ("A2-C2", NEG, [], "Hmm, I see."),
    ("A2-C2", NEG, [], "Oh, I understand."), ("B1-C2", NEG, [], "I can understand that."),
    ("B1-C2", NEG, [], "That's understandable."),
    # --- opinions
    ("A2-B1", ANY, ["ctx:opinion"], "OK, that makes sense."), ("A2-C2", ANY, ["ctx:opinion"], "I understand."),
    ("B1-C2", ANY, ["ctx:opinion"], "Fair enough."), ("B1-C2", ANY, ["ctx:opinion"], "That makes sense."),
    ("B1-C2", ANY, ["ctx:opinion"], "I see what you mean."), ("B1-C2", ANY, ["ctx:opinion"], "That's a fair point."),
    ("B1-C2", ANY, ["ctx:opinion"], "Good point."), ("C1-C2", ANY, ["ctx:opinion"], "That's a really thoughtful answer."),
    # --- "no" to a yes/no question
    ("A1-A2", N, ["ctx:no"], "No? That's OK!"), ("A1-C2", N, ["ctx:no"], "Ah, OK. That's fine."),
    ("A2-C2", N, ["ctx:no"], "Oh, I see. No problem."), ("B1-C2", N, ["ctx:no"], "Oh, fair enough."),
    ("B1-C2", N, ["ctx:no"], "Ah, I see. That's totally fine."),
    # --- echo the learner's own adjective
    ("A1-C2", ANY, ["ctx:adj_pos"], "It sounds {adj}!"), ("A2-C2", ANY, ["ctx:adj_pos"], "Oh, how {adj}!"),
    ("A2-C2", ANY, ["ctx:adj_pos"], "Wow, {adj}! I'm so glad."), ("B1-C2", ANY, ["ctx:adj_pos"], "{adj}? That's wonderful to hear."),
    ("A1-C2", ANY, ["ctx:adj_neg"], "Oh no, that sounds {adj}."), ("A2-C2", ANY, ["ctx:adj_neg"], "Oh dear, how {adj}."),
    ("B1-C2", ANY, ["ctx:adj_neg"], "Hmm, that sounds really {adj}."),
    # --- achievements
    ("A1-C2", ANY, ["ctx:achievement"], "Congratulations!"), ("A1-C2", ANY, ["ctx:achievement"], "Well done!"),
    ("A2-C2", ANY, ["ctx:achievement"], "Good for you!"), ("A2-C2", ANY, ["ctx:achievement"], "That's a great achievement!"),
    ("B1-C2", ANY, ["ctx:achievement"], "You must be really proud!"), ("B1-C2", ANY, ["ctx:achievement"], "That's a big deal. Well done!"),
    # --- likes
    ("A1-A2", P, ["ctx:likes", "!ctx:third"], "Me too!"), ("A2-C2", P, ["ctx:likes", "!ctx:third"], "I can see why you like that."),
    ("B1-C2", P, ["ctx:likes", "!ctx:third"], "It's great to have something you love."),
    # --- food and drink
    ("A1-C2", N, c("food"), "{X}? Yum!"), ("A1-C2", N, c("food"), "Oh, I love {x}!"),
    ("A2-C2", N, c("food"), "{X}? That sounds delicious!"), ("A2-C2", N, c("food"), "Mmm, {x}! Good choice."),
    ("B1-C2", N, c("food"), "Ooh, {x}! Now I'm hungry."), ("B1-C2", N, c("food"), "{X} {is} one of my favorites."),
    ("A1-C2", N, c("drink"), "{X}? Good choice!"), ("A2-C2", N, c("drink"), "Mmm, {x}! I love {it}."),
    # --- activities
    ("A1-C2", N, c("activity"), "{X}? That sounds like fun!"), ("A2-C2", N, c("activity"), "Oh, {x}! That's a great way to spend your free time."),
    ("B1-C2", N, c("activity"), "{X}? What a great way to relax."),
    ("A1-C2", N, c("sport"), "{X}? That's great exercise!"), ("A2-C2", N, c("sport"), "Oh, {x}! That's a fun sport."),
    ("A2-C2", N, c("sport"), "{X} is a great way to stay fit."), ("B1-C2", N, c("sport"), "Nice! {X} is so exciting."),
    ("A1-C2", N, c("hobby"), "Oh, {x}! What a nice hobby."), ("A2-C2", N, c("hobby"), "{X}? I love that!"),
    ("B1-C2", N, c("hobby"), "{X}? That's such a creative hobby."),
    ("A1-C2", N, c("game"), "{X}? Fun!"), ("A2-C2", N, c("game"), "Oh, I've heard {x} {is} really fun."),
    ("A2-C2", N, c("instrument"), "Wow, {x}! That's a beautiful instrument."),
    ("B1-C2", N, c("instrument"), "{X}? I've always wanted to learn {it}."),
    ("A1-C2", N, c("media"), "Oh, {x}! I like {them} too."), ("A2-C2", N, c("media"), "{X}? Nice!"),
    ("A1-C2", N, c("genre"), "{X}? I love that kind of music!"), ("A2-C2", N, c("genre"), "Oh, {x}! Great choice."),
    ("A1-C2", N, c("music"), "Oh, nice! Music makes everything better."),
    ("A1-C2", N, c("art"), "{X}? How creative!"), ("A2-C2", N, c("art"), "Oh, {x}! That's so creative."),
    # --- places
    ("A1-C2", N, c("destination"), "{X}? What a great place!"), ("A2-C2", N, c("destination"), "Oh, {x}! I've heard it's beautiful."),
    ("B1-C2", N, c("destination"), "Oh, {x}! I'd love to go there one day."),
    ("A2-C2", N, c("nature"), "Oh, {x}! I love being close to nature."),
    ("A2-C2", N, c("landmark"), "Wow, {x}! That's a famous place."),
    # --- things
    ("A1-C2", N, c("clothing"), "Oh, nice! Good choice."), ("A2-C2", N, c("gadget"), "Oh, {x}! {It} {is} really useful."),
    # --- people and work
    ("A1-C2", N, c("job"), "{a_x}? That's a great job!"), ("A2-C2", N, c("job"), "{a_x}? That sounds like an interesting job."),
    ("B1-C2", N, c("job"), "{a_x}? That's an important job."),
    ("A1-C2", N, c("pet"), "Aww, how cute!"), ("A2-C2", N, c("pet"), "Aww, {a_x}! How lovely!"),
    ("B1-C2", N, c("pet"), "Pets make life so much better."),
    ("A2-C2", N, c("subject"), "{X}? That's an interesting subject."),
    ("A1-C2", N, c("language"), "{X}? That's a beautiful language!"), ("B1-C2", N, c("language"), "Oh, {x}! Languages open so many doors."),
    # --- events
    ("A1-C2", N, c("occasion"), "Oh, {a_x}! That sounds like fun."), ("B1-C2", N, c("occasion"), "Oh, {a_x}! How exciting."),
    ("A1-C2", N, c("holiday"), "Oh, {x}! That's a lovely holiday."), ("B1-C2", N, c("holiday"), "{X} is such a special time."),
    ("A1-C2", N, c("journey"), "Oh, {a_x}! How exciting."), ("A2-C2", N, c("journey"), "Oh, {a_x}! I love traveling."),
]

EMPATHY = [
    # --- generic
    ("A1-A2", NEG, [], "Oh no! I'm sorry."), ("A1-A2", NEG, [], "Oh, that's not good."),
    ("A1-A2", NEG, [], "I'm sorry to hear that."), ("B1-C2", NEG, [], "Oh no, that sounds tough."),
    ("B1-C2", NEG, [], "I'm really sorry to hear that."), ("B1-C2", NEG, [], "That must be hard."),
    ("B1-C2", NEG, [], "That sounds frustrating."), ("B1-C2", NEG, [], "Ugh, that's never fun."),
    # --- problems and illnesses (any mood except positive)
    ("A1-C2", ANY, c("problem"), "Oh, that's not easy."), ("B1-C2", ANY, c("problem"), "That sounds tough."),
    ("A1-C2", ANY, c("illness") + ["!ctx:third"], "Oh no! I hope you feel better soon."),
    ("A2-C2", ANY, c("illness") + ["!ctx:third"], "Oh no, that's no fun. Get well soon!"),
    ("B1-C2", ANY, c("illness") + ["!ctx:third"], "I'm sorry you're not feeling well."),
    ("A1-C2", ANY, ["ctx:third"], "Oh no, I'm sorry to hear about {whom}."),
    ("A2-C2", ANY, ["ctx:third"], "Oh, I hope {who} feels better soon."),
    ("A1-C2", ANY, e("tired") + ["!ctx:third"], "Oh, you must need some rest."),
    ("B1-C2", ANY, e("tired") + ["!ctx:third"], "Being tired makes everything harder."),
    ("A2-C2", ANY, e("busy", "overtime"), "That sounds like a lot."), ("B1-C2", ANY, e("busy", "overtime"), "Being so busy can be really tiring."),
    ("A2-C2", ANY, e("stress"), "Stress is never fun."), ("B1-C2", ANY, e("stress"), "That sounds really stressful."),
    ("A2-C2", ANY, e("bored"), "Oh, being bored is no fun."),
    ("A2-C2", ANY, e("lonely") + ["!ctx:third"], "I'm sorry you feel lonely. I'm always happy to chat!"),
    ("A2-C2", ANY, e("nervous"), "It's normal to feel nervous sometimes."),
    ("A2-C2", ANY, e("homework", "deadline"), "That sounds like a lot of work."),
    ("A2-C2", ANY, e("traffic"), "Ugh, traffic is the worst!"),
    ("A2-C2", ANY, e("no_motivation"), "We all feel like that sometimes."),
    ("B1-C2", ANY, e("money_problems"), "Money worries can be really hard."),
    ("B1-C2", ANY, e("argument"), "Arguments are never easy."),
    ("B1-C2", ANY, e("jet_lag"), "Jet lag can be really tough."),
    ("A2-C2", ANY, e("insomnia"), "Not sleeping well is really hard."),
    ("A1-C2", ANY, e("sick") + ["!ctx:third"], "Oh no! I hope you feel better soon."),
]

GENERIC_FOLLOWUP = [
    ("A2-B1", ANY, [], "Can you tell me more about that?"), ("A2-B1", ANY, [], "What else can you tell me?"),
    ("B1-C2", ANY, [], "Can you tell me a bit more about that?"),
    # past
    ("A2-C2", ANY, ["ctx:past"], "How was it?"), ("A2-B1", ANY, ["ctx:past"], "Did you enjoy it?"),
    ("B1-C2", ANY, ["ctx:past"], "How did it go?"), ("B1-C2", ANY, ["ctx:past"], "What was the best part?"),
    ("B1-C2", ANY, ["ctx:past"], "How did you feel about it?"), ("B2-C2", ANY, ["ctx:past"], "What happened next?"),
    ("C1-C2", ANY, ["ctx:past"], "Looking back, would you do anything differently?"),
    # future
    ("A2-C2", ANY, ["ctx:future"], "Are you excited about it?"), ("A2-B1", ANY, ["ctx:future"], "When are you going to do that?"),
    ("B1-C2", ANY, ["ctx:future"], "What are you most looking forward to?"),
    ("B2-C2", ANY, ["ctx:future"], "How are you preparing for it?"),
    # likes / present
    ("A2-B1", ANY, ["ctx:likes"], "Why do you like it?"), ("A2-C2", ANY, ["ctx:likes"], "What do you like most about it?"),
    ("B1-C2", ANY, ["ctx:likes"], "How did you get interested in that?"),
    # opinions
    ("C1-C2", ANY, ["ctx:opinion"], "What would you say is the main reason for that?"),
    ("C1-C2", ANY, ["ctx:opinion"], "How has your view on that changed over time?"),
]

THIRD_PERSON_FOLLOWUP = [
    ("A1-C2", ANY, [], "What is {who} like?"), ("A2-C2", ANY, [], "Do you get along well with {whom}?"),
    ("A1-B1", ANY, [], "Do you see {whom} often?"), ("B1-C2", ANY, [], "What do you like most about {whom}?"),
    ("A2-C2", ANY, c("job"), "Does {who} like being {a_x}?"), ("A2-C2", ANY, c("job"), "Would you like to be {a_x} too?"),
    ("B1-C2", ANY, c("job"), "How long has {who} been {a_x}?"), ("A2-C2", ANY, c("job"), "Does {who} work long hours?"),
    ("A1-C2", ANY, ["ctx:act"], "Do you {do} too?"), ("A2-C2", ANY, ["ctx:act"], "How often does {who} {do}?"),
    ("A2-C2", ANY, ["ctx:act"], "Do you ever {do} with {whom}?"), ("B1-C2", ANY, ["ctx:act"], "How did {who} get into {do_ing}?"),
    ("A1-C2", ANY, c("food"), "Do you like {x} too?"), ("A2-C2", ANY, c("food"), "Does {who} cook {x} at home?"),
    ("A2-C2", ANY, c("destination"), "Have you been to {x} too?"),
    ("A2-C2", ANY, c("pet"), "Do you play with {whose} {x}?"),
    ("A1-C2", ANY, c("illness"), "Is {who} feeling better now?"),
    ("A1-C2", ANY, c("language"), "Can you speak {x} too?"),
    ("A2-C2", ANY, c("subject"), "Is {who} good at {x}?"),
    ("A2-C2", ANY, c("item", "gadget"), "Do you have {a_x} too?"),
]

CHANGE_TOPIC = [
    ("A1-A2", ANY, [], "OK! Now let's talk about {topic}."), ("A1-A2", ANY, [], "Let's talk about {topic} now."),
    ("B1-C2", ANY, [], "Let's switch to {topic} now."), ("B1-C2", ANY, [], "Let's move on to {topic}."),
    ("B1-C2", ANY, [], "Let's change gears and talk about {topic}."), ("B1-C2", ANY, [], "Sure, let's talk about {topic} instead."),
    ("A1-A2", ANY, ["free"], "OK, let's talk about something else."), ("A1-A2", ANY, ["free"], "Let's talk about something different now."),
    ("B1-C2", ANY, ["free"], "Sure, let's change the subject."), ("B1-C2", ANY, ["free"], "Let's switch to something else."),
    ("B1-C2", ANY, ["free"], "How about something completely different?"),
]

# Topic-specific openers, used (with double weight) when the conversation turns to that topic.
TOPIC_INTROS = {
    "daily_life": ["Let's talk about your daily life.", "I'm curious about your everyday routine."],
    "family": ["Let's talk about family.", "I'd love to hear about your family."],
    "friends": ["Let's talk about friends.", "Good friends make life better. Let's talk about friendship."],
    "hobbies": ["Let's talk about hobbies and free time.", "I love hearing about people's hobbies!"],
    "travel": ["Let's talk about travel!", "I love talking about travel. Let's go!"],
    "restaurants": ["Let's talk about food and restaurants. Yum!", "I love talking about food! Let's talk about restaurants."],
    "shopping": ["Let's talk about shopping.", "Shopping is a fun topic. Let's talk about it."],
    "sports": ["Let's talk about sports!", "Are you ready to talk about sports? Here we go."],
    "weather": ["Let's talk about the weather.", "The weather is a classic topic. Let's talk about it."],
    "work": ["Let's talk about work.", "I'd love to hear about your work."],
    "education": ["Let's talk about school and learning.", "Learning never stops! Let's talk about education."],
    "health": ["Let's talk about health.", "Health is so important. Let's talk about it."],
    "technology": ["Let's talk about technology.", "Technology changes so fast! Let's talk about it."],
    "entertainment": ["Let's talk about movies, music and fun.", "Time for something fun: let's talk about entertainment."],
    "money": ["Let's talk about money.", "Money is an interesting topic. Let's talk about it."],
    "relationships": ["Let's talk about relationships.", "Relationships are a big part of life. Let's talk about them."],
    "business": ["Let's talk about business.", "Let's put on our business hats and talk about business."],
    "job_interviews": ["Let's practice for job interviews.", "Let's do some job interview practice. Don't worry, I'm friendly!"],
    "personal_development": ["Let's talk about personal growth.", "Let's talk about goals and personal development."],
}


# =====================================================================================
# Extra rows (2026-12-06 round: "add more templates and examples")
# =====================================================================================
SHOW_INTEREST += [
    # generic positive / neutral
    ("A1-A2", P, [], "Very good!"), ("A1-A2", P, [], "Nice one!"), ("A2-C2", P, [], "That sounds really nice."),
    ("A2-C2", P, [], "Oh, how lovely!"), ("B1-C2", P, [], "That really made me smile."), ("B1-C2", P, [], "What a great thing to hear."),
    ("C1-C2", P, [], "That sounds absolutely delightful."),
    ("A1-A2", N, [], "OK, thank you!"), ("A2-C2", N, ["!ctx:short"], "Oh, that's interesting."),
    ("B1-C2", N, ["!ctx:short"], "I didn't know that about you."), ("B1-C2", N, ["!ctx:short"], "Thanks, that helps me get to know you."),
    ("C1-C2", N, ["!ctx:short"], "That's a really interesting detail."),
    ("A2-C2", NEG, [], "Ah, I understand."), ("B1-C2", NEG, [], "Yes, I can see why."), ("C1-C2", NEG, [], "That's completely understandable."),
    # yes answers
    ("A1-A2", P, ["ctx:yes"], "Yes? Great!"), ("A2-C2", P, ["ctx:yes"], "Oh, nice!"), ("B1-C2", P, ["ctx:yes"], "Oh, great! I hoped you'd say that."),
    ("A1-A2", N, ["ctx:no"], "OK, no problem."), ("B1-C2", N, ["ctx:no"], "That's fine. Not everyone does."),
    # tense
    ("A2-C2", P, ["ctx:past"], "That sounds like a great time."), ("B1-C2", P, ["ctx:past"], "What a nice memory!"),
    ("A2-C2", P, ["ctx:future"], "That sounds exciting!"), ("B1-C2", P, ["ctx:future"], "Something to look forward to!"),
    ("B1-C2", N, ["ctx:future"], "That's a good plan."),
    # adjectives, achievements, likes, opinions
    ("B1-C2", ANY, ["ctx:adj_pos"], "{adj}! That's the best kind of day."), ("C1-C2", ANY, ["ctx:adj_neg"], "{adj}? That doesn't sound fun at all."),
    ("A1-A2", ANY, ["ctx:achievement"], "Great job!"), ("B1-C2", ANY, ["ctx:achievement"], "All that hard work paid off!"),
    ("C1-C2", ANY, ["ctx:achievement"], "That's a real accomplishment. Congratulations!"),
    ("A1-A2", P, ["ctx:likes", "!ctx:third"], "I like that too!"), ("B1-C2", P, ["ctx:likes", "!ctx:third"], "I can tell you really enjoy it."),
    ("A2-B1", ANY, ["ctx:opinion"], "OK, I see."), ("C1-C2", ANY, ["ctx:opinion"], "That's a very balanced way to look at it."),
    # people talked about
    ("A1-C2", N, ["ctx:third"], "Oh, that's nice!"), ("A2-C2", N, ["ctx:third"], "That's nice to hear about {whom}."),
    ("B1-C2", N, ["ctx:third"], "I'd love to hear more about {whom}."),
    # categories
    ("A2-C2", N, c("dish"), "{X}? I'd love to try {them}!"), ("B1-C2", N, c("dish"), "{X} {is} so tasty."),
    ("A1-C2", N, c("drink"), "{X}! Nice."), ("B1-C2", N, c("drink"), "Nothing beats a good {x}."),
    ("A2-C2", N, c("team_sport"), "{X}? It's fun to play with a team!"), ("B1-C2", N, c("team_sport"), "{X} is great for making friends."),
    ("A2-C2", N, c("platform"), "{X}? So many people use {them}!"), ("B1-C2", N, c("platform"), "Oh, {x}! It's easy to spend hours on {them}."),
    ("A1-C2", N, c("country"), "{X}? How interesting!"), ("A2-C2", N, c("country"), "Oh, {x}! I'd love to visit one day."),
    ("A2-C2", N, c("city"), "{X}? I've heard it's a great city."), ("B1-C2", N, c("city"), "Oh, {x}! That's a city with lots to see."),
    ("A1-C2", N, c("venue"), "Oh, {x}! Nice."), ("A2-C2", N, c("venue"), "The {x}? That sounds nice."),
    ("A2-C2", N, c("weather"), "Oh, I see. The weather changes everything!"),
    ("A2-C2", N, c("transport"), "Oh, by {x}. That's handy."), ("B1-C2", N, c("transport"), "OK, so you go by {x}."),
    ("A2-C2", N, c("task"), "Oh, {a_x}! That's a big thing."), ("B1-C2", N, c("task"), "{a_x} can be a lot of work."),
    ("A1-C2", N, c("item"), "Oh, that sounds nice."), ("A2-C2", N, c("subject"), "Oh, {x}! I like that subject."),
    ("A2-C2", N, c("person"), "Oh, that's nice."), ("A2-C2", N, c("nature"), "{X}? That sounds so peaceful."),
    ("A2-C2", N, c("art"), "I love seeing people make art."), ("A2-C2", N, c("media"), "Oh, I've heard about {x}!"),
    ("A1-C2", N, c("occasion"), "Fun!"), ("A2-C2", N, c("journey"), "Oh, how fun! Trips are the best."),
]

EMPATHY += [
    ("A1-A2", NEG, [], "Oh dear."), ("A2-C2", NEG, [], "Oh, that's a shame."), ("A2-C2", NEG, [], "That's too bad."),
    ("B1-C2", NEG, [], "That doesn't sound easy at all."), ("B1-C2", NEG, [], "I'm sorry you're going through that."),
    ("C1-C2", NEG, [], "That sounds really draining."), ("C1-C2", NEG, [], "That must have been a real challenge."),
    ("A2-C2", ANY, c("problem"), "I hope things get easier soon."), ("C1-C2", ANY, c("problem"), "That's a lot to deal with."),
    ("A2-C2", ANY, c("illness") + ["!ctx:third"], "Please take care of yourself."),
    ("B1-C2", ANY, c("illness") + ["!ctx:third"], "Make sure you get plenty of rest."),
    ("B1-C2", ANY, ["ctx:third"], "That must be worrying for you."),
    ("A2-C2", ANY, e("headache", "toothache", "stomachache", "backache") + ["!ctx:third"], "Ouch! That sounds painful."),
    ("A2-C2", ANY, e("cold", "flu", "cough", "sore_throat", "fever") + ["!ctx:third"], "Oh no! Drink lots of warm water."),
    ("A2-C2", ANY, e("insomnia", "tired"), "Sleep is so important."),
    ("B1-C2", ANY, e("exam", "homework", "deadline"), "Hang in there! It will be over soon."),
    ("A2-C2", ANY, e("nervous", "job_interview", "presentation"), "I'm sure you'll do well."),
    ("A2-C2", ANY, e("rain", "storm", "cold_weather"), "Oh, that kind of weather can be annoying."),
    ("B1-C2", ANY, e("lonely") + ["!ctx:third"], "Feeling lonely is hard. I'm glad you're here."),
    ("B1-C2", ANY, e("argument"), "I hope you can sort it out."),
    ("B1-C2", ANY, e("stress", "busy", "overtime"), "Remember to take short breaks."),
]

GENERIC_FOLLOWUP += [
    ("A2-B1", ANY, [], "Why is that?"), ("A2-C2", ANY, ["!ctx:short"], "Is that a big part of your life?"),
    ("B1-C2", ANY, [], "What do you mean exactly?"), ("B2-C2", ANY, [], "How does that make you feel?"),
    ("A2-C2", ANY, ["ctx:past"], "Who were you with?"), ("A2-B1", ANY, ["ctx:past"], "When was that?"),
    ("B1-C2", ANY, ["ctx:past"], "Would you do it again?"), ("B2-C2", ANY, ["ctx:past"], "What did you learn from it?"),
    ("A2-C2", ANY, ["ctx:future"], "Who are you going with?"), ("B1-C2", ANY, ["ctx:future"], "Is there anything you're worried about?"),
    ("A2-B1", ANY, ["ctx:likes"], "How often do you do it?"), ("B2-C2", ANY, ["ctx:likes"], "Would you recommend it to a friend?"),
    ("A2-B1", ANY, ["ctx:yes"], "How often?"), ("B1-C2", ANY, ["ctx:yes"], "What do you like about it?"),
    ("A2-B1", ANY, ["ctx:no"], "Why not?"), ("B1-C2", ANY, ["ctx:no"], "Would you like to try it one day?"),
    ("B1-C2", ANY, ["ctx:achievement"], "How did you celebrate?"), ("B2-C2", ANY, ["ctx:achievement"], "What was the hardest part?"),
    ("A2-C2", ANY, ["ctx:adj_pos"], "What made it so good?"), ("A2-C2", ANY, ["ctx:adj_neg"], "What went wrong?"),
    ("B1-C2", ANY, ["ctx:opinion"], "Do most people you know agree with you?"),
    ("A2-C2", ANY, c("food") + ["!ctx:third"], "Can you cook {x} yourself?"), ("A2-C2", ANY, c("food") + ["!ctx:third"], "Where do you usually eat {x}?"),
    ("A2-C2", ANY, c("destination") + ["!ctx:third"], "What's {x} like?"), ("B1-C2", ANY, c("destination") + ["!ctx:third"], "Is {x} a good place to visit?"),
    ("A2-C2", ANY, c("sport") + ["!ctx:third"], "Do you play or just watch?"), ("A2-C2", ANY, c("activity") + ["!ctx:third"], "Who do you usually do that with?"),
    ("A2-C2", ANY, c("media"), "What do you usually watch?"), ("A2-C2", ANY, c("pet") + ["!ctx:third"], "What's your pet's name?"),
    ("A2-C2", ANY, c("job") + ["!ctx:third"], "What do you do every day at work?"), ("A2-C2", ANY, c("subject") + ["!ctx:third"], "Is {x} difficult for you?"),
    ("A2-C2", ANY, c("language") + ["!ctx:third"], "How long have you studied {x}?"), ("A2-C2", ANY, c("occasion"), "Who was there?"),
    ("A2-C2", ANY, c("transport") + ["!ctx:third"], "How long does it take?"), ("A2-C2", ANY, c("illness") + ["!ctx:third"], "Have you seen a doctor?"),
]

THIRD_PERSON_FOLLOWUP += [
    ("A1-B1", ANY, [], "How old is {who}?"), ("A2-C2", ANY, [], "Where does {who} live?"),
    ("A2-C2", ANY, [], "What do you usually do together?"), ("B1-C2", ANY, [], "Are you similar to {whom}?"),
    ("B2-C2", ANY, [], "What's the best thing you've done together?"),
    ("A2-C2", ANY, c("job"), "Where does {who} work?"), ("B1-C2", ANY, c("job"), "Is it a stressful job?"),
    ("A2-C2", ANY, ["ctx:act"], "Is {who} good at {do_ing}?"), ("B1-C2", ANY, ["ctx:act"], "Has {who} taught you how to {do}?"),
    ("A2-C2", ANY, c("destination"), "Did {who} enjoy it there?"), ("A2-C2", ANY, c("sport"), "Does {who} play on a team?"),
    ("A2-C2", ANY, c("illness"), "Did {who} see a doctor?"), ("A2-C2", ANY, c("media"), "Do you watch {x} with {whom}?"),
    ("A2-C2", ANY, c("subject"), "Does {who} help you with {x}?"), ("A2-C2", ANY, c("pet"), "Who takes care of the {x_sg}?"),
]

CHANGE_TOPIC += [
    ("A1-A2", ANY, [], "Now, let's try {topic}!"), ("A2-C2", ANY, [], "OK, time for a new topic: {topic}."),
    ("B1-C2", ANY, [], "Let's talk about {topic} for a bit."), ("C1-C2", ANY, [], "Let's turn our attention to {topic}."),
    ("A1-A2", ANY, ["free"], "OK, a new topic!"), ("B1-C2", ANY, ["free"], "Let's talk about something new."),
    ("C1-C2", ANY, ["free"], "Let's take the conversation somewhere new."),
]

EXTRA_TOPIC_INTROS = {
    "daily_life": ["Everyday life is full of small stories. Let's talk about yours.", "Let's talk about what a normal day looks like for you."],
    "family": ["Family is so important. Let's talk about yours.", "Let's chat about the people at home."],
    "friends": ["Let's talk about the people you spend time with.", "Friends are like family we choose. Let's talk about them!"],
    "hobbies": ["What do you do for fun? Let's talk about hobbies.", "Let's talk about the things you love doing."],
    "travel": ["Pack your bags! Let's talk about travel.", "Let's talk about places you've been and places you want to go."],
    "restaurants": ["Let's talk about eating out.", "Are you hungry? Let's talk about restaurants and food."],
    "shopping": ["Let's talk about what you buy and where you buy it.", "Do you love shopping or hate it? Let's find out."],
    "sports": ["Let's get moving and talk about sports.", "Let's talk about sports and staying active."],
    "weather": ["Sun, rain or snow? Let's talk about the weather.", "Let's talk about the weather and the seasons."],
    "work": ["Let's talk about your job and your working day.", "Let's chat about work life."],
    "education": ["Let's talk about studying and school days.", "Let's talk about how you learn."],
    "health": ["Let's talk about staying healthy.", "Let's talk about sleep, food and feeling good."],
    "technology": ["Let's talk about phones, apps and gadgets.", "Let's talk about how technology fits into your life."],
    "entertainment": ["Let's talk about movies, shows and music.", "What do you do to relax and have fun? Let's talk about it."],
    "money": ["Let's talk about saving and spending.", "Let's have a chat about money and budgets."],
    "relationships": ["Let's talk about the important people in your life.", "Let's talk about love, friendship and family."],
    "business": ["Let's talk about companies and the business world.", "Let's practice some business English."],
    "job_interviews": ["Let's imagine you're in a job interview.", "Ready for some interview questions? Let's practice!"],
    "personal_development": ["Let's talk about your goals and dreams.", "Let's talk about how you want to grow."],
}

# Hand-written categories: extra rows are appended to the kept templates with ids <prefix>_x_<n>.
EXTRA = {
    "GREETING": [
        ("A1-C2", ANY, [], "Hi! I'm ready when you are."), ("A1-A2", ANY, [], "Hello! How nice to see you."),
        ("A2-C2", ANY, [], "Hi there! I'm happy you're here."), ("B1-C2", ANY, [], "Hey! Let's have a nice chat in English."),
        ("C1-C2", ANY, [], "Hello! I've been looking forward to our chat."),
        ("A1-C2", ANY, ["time:morning"], "Good morning! I hope you slept well."),
        ("A1-C2", ANY, ["time:afternoon"], "Hi! Good afternoon to you."),
        ("A1-C2", ANY, ["time:evening"], "Good evening! I hope you had a good day."),
        ("A1-C2", ANY, ["reply"], "Hi! Nice to hear from you."), ("A1-C2", ANY, ["reply"], "Hello again!"),
    ],
    "GREETING_RETURN": [
        ("A1-C2", ANY, [], "Hi, {name}! Let's do some more English."), ("A1-A2", ANY, [], "Hello, {name}! I'm happy to see you."),
        ("B1-C2", ANY, [], "{name}! Good to have you back."), ("B1-C2", ANY, [], "Welcome back, {name}! Let's pick up where we left off."),
        ("C1-C2", ANY, [], "Lovely to see you again, {name}."),
        ("A1-C2", ANY, ["time:afternoon"], "Good afternoon, {name}!"),
        ("A2-C2", ANY, ["time:morning"], "Morning, {name}! Let's start the day with some English."),
        ("A2-C2", ANY, ["time:evening"], "Hi, {name}! It's nice to chat this evening."),
    ],
    "INTRODUCTION": [
        ("A1-A2", ANY, [], "I'm Lola. I can help you speak English."),
        ("A2-C2", ANY, [], "I'm Lola. We can talk about your life, and I'll help with your English."),
        ("B1-C2", ANY, [], "I'm Lola. Think of me as a friend you can practice English with, any time."),
    ],
    "ASK_NAME": [
        ("A2-C2", ANY, [], "Can you tell me your name?"), ("B1-C2", ANY, [], "What name would you like me to use?"),
        ("B1-C2", ANY, [], "May I ask your name?"),
    ],
    "NAME_ACK": [
        ("A1-A2", ANY, [], "Hello, {name}!"), ("A2-C2", ANY, [], "{name}! I like that name."),
        ("B1-C2", ANY, [], "Lovely to meet you, {name}."), ("C1-C2", ANY, [], "{name}, it's a real pleasure to meet you."),
    ],
    "TOPIC_DISCOVERY": [
        ("A1-A2", ANY, [], "What do you want to talk about?"), ("A2-C2", ANY, [], "Is there a topic you like?"),
        ("B1-C2", ANY, [], "What would you enjoy talking about?"), ("C1-C2", ANY, [], "Is there anything in particular you'd like to discuss?"),
    ],
    "CONTINUE": [
        ("A1-A2", ANY, [], "OK, another question for you."), ("A2-C2", ANY, [], "Let's try something new."),
        ("B1-C2", ANY, [], "I've got another question for you."), ("C1-C2", ANY, [], "Let's explore something else."),
        ("A1-C2", ANY, ["keep_going"], "Great! Here we go."), ("A2-C2", ANY, ["keep_going"], "Wonderful, let's do some more."),
        ("B1-C2", ANY, ["keep_going"], "I'm glad you want to continue!"),
    ],
    "OPINION_QUESTION": [
        ("A2-B1", ANY, [], "Is {subject} good or bad, do you think?"), ("A2-C2", ANY, [], "What do you think of {subject}?"),
        ("B1-C2", ANY, [], "What's your view on {subject}?"), ("C1-C2", ANY, [], "How would you sum up your feelings about {subject}?"),
    ],
    "COMPARISON_QUESTION": [
        ("A1-B1", ANY, [], "What do you like more, {a} or {b}?"),
        ("B1-C2", ANY, [], "Which is better for you, {a} or {b}?"), ("B2-C2", ANY, [], "Between {a} and {b}, which would you go for?"),
    ],
    "GIVE_OPINION": [
        ("A2-C2", ANY, [], "Hmm, let me think. {opinion}"),
        ("B1-C2", ANY, [], "Personally? {opinion}"), ("C1-C2", ANY, [], "Here's my view. {opinion}"),
    ],
    "ENCOURAGE": [
        ("A1-A2", ANY, [], "Great!"), ("A1-A2", ANY, [], "Good answer!"), ("A1-A2", ANY, [], "Very good!"),
        ("A2-C2", ANY, [], "OK, nice!"), ("A2-C2", ANY, [], "Got it, thanks!"), ("B1-C2", ANY, [], "Short and clear!"),
    ],
    "SURPRISE": [
        ("A1-C2", P, [], "Wow, really? That's great!"), ("A2-C2", P, [], "Amazing!"),
        ("B1-C2", P, [], "Wow, that's not something you hear every day!"), ("A2-C2", P, [], "Wow, {x}! Cool!"),
        ("B1-C2", P, [], "{X}! Now that's exciting."), ("A1-C2", N, [], "Oh, really! Interesting."),
        ("B1-C2", N, [], "Wow, I didn't expect that."),
    ],
    "AGREE": [
        ("B1-C2", ANY, [], "Yes, I feel the same way."), ("B1-C2", ANY, [], "I think you're right."),
        ("B1-C2", ANY, [], "Same here!"), ("B2-C2", ANY, [], "That's what I think too."),
        ("C1-C2", ANY, [], "You've hit the nail on the head."), ("C1-C2", ANY, [], "I'd say exactly the same thing."),
    ],
    "DISAGREE": [
        ("B1-C2", ANY, [], "Interesting! I think a little differently, but that's OK."),
        ("B2-C2", ANY, [], "I see your point, but I'm not totally sure."),
        ("C1-C2", ANY, [], "That's an interesting view, though I'd probably argue the other side."),
        ("C1-C2", ANY, [], "I can see why you'd say that, even if I don't fully agree."),
    ],
    "SUGGESTION": [
        ("A1-A2", ANY, [], "Try to {tip}."), ("A2-C2", ANY, [], "Maybe try to {tip}."),
        ("B1-C2", ANY, [], "A good idea might be to {tip}."), ("B2-C2", ANY, [], "Some people find it helps to {tip}."),
        ("C1-C2", ANY, [], "You might find it useful to {tip}."),
    ],
    "SHARE_EXPERIENCE": [
        ("A1-A2", ANY, [], "{Do_ing} is fun!"), ("A2-C2", ANY, [], "I think {do_ing} is a great way to relax."),
        ("B1-C2", ANY, [], "{Do_ing} sounds like a great way to spend a weekend."),
        ("B1-C2", ANY, [], "I'd love to try {do_ing} with you one day."), ("C1-C2", ANY, [], "There's something really satisfying about {do_ing}."),
    ],
    "EXPLAIN_REASON": [
        ("A1-C2", ANY, ["reason"], "Because {why}."), ("B1-C2", ANY, ["reason"], "The main reason is that {why}."),
        ("A1-C2", ANY, ["curious"], "I like to know more about you!"), ("B1-C2", ANY, ["curious"], "Talking about your life is great English practice!"),
    ],
    "WRAP_UP_OFFER": [
        ("A1-A2", ANY, [], "Good work! More questions?"), ("A1-C2", ANY, [], "You're doing well, {name}! Shall we continue?"),
        ("B1-C2", ANY, [], "We've covered a lot. Do you have time for a few more questions?"),
        ("C1-C2", ANY, [], "That was a great conversation. Shall we carry on?"),
    ],
    "END": [
        ("A1-A2", ANY, [], "Bye! See you soon."), ("A1-A2", ANY, [], "Good job! Have a nice day."),
        ("B1-C2", ANY, [], "Thanks for chatting with me. Have a great day!"), ("B1-C2", ANY, [], "You did really well today. See you next time!"),
        ("C1-C2", ANY, [], "It's been a pleasure chatting. Until next time!"),
        ("A1-C2", ANY, [], "See you next time, {name}! Keep practicing."), ("B1-C2", ANY, [], "Take care, {name}! It was lovely talking to you."),
    ],
    "DONT_KNOW_REASSURE": [
        ("A1-A2", ANY, [], "It's OK!"), ("A1-A2", ANY, [], "That's fine!"), ("A2-C2", ANY, [], "No problem. It's a hard question."),
        ("B1-C2", ANY, [], "That's OK. Not every question has an easy answer."), ("C1-C2", ANY, [], "Fair enough, it's not something everyone thinks about."),
    ],
    "ANSWER_BACK": [
        ("A1-C2", ANY, ["answer"], "For me? {answer}"), ("A1-C2", ANY, ["answer"], "Let me think. {answer}"),
        ("B1-C2", ANY, ["answer"], "Nice of you to ask! {answer}"),
        ("A1-C2", ANY, ["generic"], "I'm an app, so I don't do much, but I love our chats!"),
        ("B1-C2", ANY, ["generic"], "Ha! My life is just talking to you. Your answer is more interesting."),
    ],
    "CLARIFY_REPHRASE": [
        ("A1-A2", ANY, [], "OK! I'll ask again."), ("A1-A2", ANY, [], "Sorry! Let me ask again."),
        ("A2-C2", ANY, [], "Sure, here's an easier way to say it."), ("B1-C2", ANY, [], "No problem, I'll say it more simply."),
    ],
    "RETURN_TO_QUESTION": [
        ("A1-C2", ANY, [], "OK, back to my question."), ("B1-C2", ANY, [], "Now, going back to what I asked."),
        ("B1-C2", ANY, [], "But I'm still curious about my question."),
    ],
    "MEANING": [
        ("A1-C2", ANY, ["known"], "Here you go: \"{word}\" means {definition}. Example: \"{example}\""),
        ("A1-C2", ANY, ["known"], "Sure! \"{word}\" means {definition}. You can say: \"{example}\""),
        ("A1-C2", ANY, ["unknown"], "Hmm, \"{word}\" is not in my dictionary. Sorry!"),
    ],
    "THANKS_REPLY": [
        ("A1-A2", ANY, [], "You're welcome! Happy to help."), ("A2-C2", ANY, [], "No problem at all!"),
        ("B1-C2", ANY, [], "Happy to help!"), ("C1-C2", ANY, [], "Don't mention it!"),
    ],
    "USER_QUESTION_REPLY": [
        ("A1-C2", ANY, ["name"], "I'm Lola! I'm here to help you practice English."),
        ("A1-C2", ANY, ["how_are_you"], "I'm great, thank you! Talking to you makes me happy."),
        ("A1-C2", ANY, ["how_are_you"], "Very good, thanks!"),
        ("A1-C2", ANY, ["identity"], "I'm a tutor app on your phone. I'm not a person, but I love to chat!"),
        ("A1-C2", ANY, ["from"], "I don't live anywhere special. I'm right here on your phone!"),
        ("A1-C2", ANY, ["age"], "I'm quite new! But I know a lot of English words."),
        ("A1-C2", ANY, ["entity"], "Yes! {X} {is} really nice."), ("A1-C2", ANY, ["entity"], "I think {x} {is} lovely!"),
        ("A1-C2", ANY, ["generic"], "Nice question! But I want to hear about you."),
    ],
    "MEMORY_REFERENCE": [
        ("A1-C2", ANY, ["interest"], "You told me that you like {mem}."), ("B1-C2", ANY, ["interest"], "I haven't forgotten that you love {mem}."),
        ("A1-C2", ANY, ["experience"], "You told me about {mem} last time."), ("B1-C2", ANY, ["experience"], "I still remember you telling me about {mem}."),
        ("A1-C2", ANY, ["plan"], "Last time, you had plans with {mem}."),
    ],
    "VOCAB_INTRO": [
        ("A1-A2", ANY, [], "Let's learn a word: \"{word}\". It means {definition}."),
        ("A2-C2", ANY, [], "Here's a word for you: \"{word}\". It means {definition}. For example: \"{example}\""),
        ("B1-C2", ANY, [], "This word could be useful: \"{word}\" means {definition}."),
    ],
    "REVIEW_TIP": [
        ("A1-C2", ANY, [], "A quick tip: {tip}"), ("A2-C2", ANY, [], "Remember this: {tip}"),
        ("B1-C2", ANY, [], "Here's something useful to remember. {tip}"),
    ],
    "WHY_FOLLOWUP": [
        ("A2-B1", ANY, [], "Why do you say that?"), ("A2-B1", ANY, [], "Can you tell me why?"),
        ("B1-C2", ANY, [], "What's the reason?"), ("B2-C2", ANY, [], "Why do you see it that way?"),
        ("C1-C2", ANY, [], "What experiences shaped that opinion?"),
    ],
    "SHORT_ANSWER_NUDGE": [
        ("A1-A2", ANY, [], "Can you say more?"), ("A2-C2", ANY, [], "Can you add a little more?"),
        ("A2-C2", ANY, [], "Can you answer with a full sentence?"), ("B1-C2", ANY, [], "Can you tell me some more details?"),
        ("C1-C2", ANY, [], "Could you expand on that a little?"),
    ],
}

def entries(cat, rows, prefix):
    out = []
    for i, (lv, mood, tags, text) in enumerate(rows, 1):
        t = {"id": f"{prefix}_{i}", "cat": cat, "t": text, "lv": "*" if lv == "A1-C2" else lv}
        if mood:
            t["mood"] = mood
        if tags:
            t["tags"] = list(tags)
        out.append(t)
    return out


def main():
    data = json.loads(PATH.read_text(encoding="utf-8"))
    kept = [t for t in data["templates"] if t["cat"] not in REBUILT and not t["id"].startswith("topic_intro_t_") and "_x_" not in t["id"]]
    topics = {json.loads(p.read_text(encoding="utf-8"))["topic"] for p in (ROOT / "app/src/main/assets/content/questions").glob("*.json")}
    new = []
    new += entries("SHOW_INTEREST", SHOW_INTEREST, "show_interest")
    new += entries("EMPATHY", EMPATHY, "empathy")
    new += entries("GENERIC_FOLLOWUP", GENERIC_FOLLOWUP, "generic_followup")
    new += entries("THIRD_PERSON_FOLLOWUP", THIRD_PERSON_FOLLOWUP, "third_person")
    new += entries("CHANGE_TOPIC", CHANGE_TOPIC, "change_topic")
    for cat, rows in EXTRA.items():
        new += entries(cat, rows, f"{cat.lower()}_x")
    for topic, lines in TOPIC_INTROS.items():
        assert topic in topics, f"unknown topic {topic}"
        lines = lines + EXTRA_TOPIC_INTROS.get(topic, [])
        for i, text in enumerate(lines, 1):
            new.append({"id": f"topic_intro_t_{topic}_{i}", "cat": "TOPIC_INTRO", "t": text,
                        "lv": "*" if i == 1 else "A2-C2", "topics": [topic]})
    # Keep category order stable: insert rebuilt categories where they used to be.
    order = []
    for t in data["templates"]:
        if t["cat"] not in order:
            order.append(t["cat"])
    for t in new:
        if t["cat"] not in order:
            order.append(t["cat"])
    by_cat = {}
    for t in kept + new:
        by_cat.setdefault(t["cat"], []).append(t)
    result = [t for cat in order for t in by_cat.get(cat, [])]
    ids = [t["id"] for t in result]
    assert len(ids) == len(set(ids)), "duplicate template ids"
    data["templates"] = result
    PATH.write_text(json.dumps(data, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    counts = {}
    for t in result:
        counts[t["cat"]] = counts.get(t["cat"], 0) + 1
    print(f"{len(result)} templates; rebuilt:", {k: counts[k] for k in sorted(REBUILT)})


if __name__ == "__main__":
    main()
