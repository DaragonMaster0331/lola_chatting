"""Authoring script for app/src/main/assets/content/intents.json (not shipped).

Run:  python tools/igen.py     (writes intents.json, then validates it with tools/check_intents.py)

Two kinds of intents (see IntentDef in ContentModels.kt):
  act.*  Dialog-act examples for the semantic fallback. NluPipeline only consults them when the
         regex rules said STATEMENT, the message has <= 12 words and no question mark, so the
         examples are paraphrases the rules miss. act.statement is a negative class: ordinary
         answers, so a real statement's nearest neighbour is usually a statement.
  ans.*  Meanings of answers to bank questions, scoped to a topic (null = any topic). A match
         adds the key "int:<id>" for question routing, and the mapped entity (if any) is added
         to the analysis when the learner did not name an entity of that category.
"""
import json
import os
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "app", "src", "main", "assets", "content", "intents.json")
INTENTS = []


def act(name, *examples):
    INTENTS.append({"id": f"act.{name}", "kind": "act", "examples": list(examples)})


def ans(id, topic, examples, entity=None):
    d = {"id": f"ans.{id}", "kind": "answer", "examples": examples}
    if topic:
        d["topic"] = topic
    if entity:
        d["entity"] = entity
    INTENTS.append(d)


# =====================================================================================
# Dialog acts (word limits for semantic matches: greeting 4, affirm/deny 5, thanks 6,
# ask_why 6, farewell 8, ask_back 8, dont_know 10, clarify 12)
# =====================================================================================
act("greeting",
    "Nice to meet you", "Good to see you", "Hi there", "Hello again", "Hey Lola", "Morning",
    "Long time no see", "Greetings", "Hello, teacher", "Hi, how are things", "Evening")
act("farewell",
    "I'm going to sleep now", "That's enough for today", "I have class now", "I need to leave now",
    "Catch you later", "Have a nice day", "See you next time", "Talk later", "Time for me to go",
    "I'm done for today", "Let's finish here", "Take care", "Good night, Lola", "I'll come back tomorrow")
act("affirm",
    "That's right", "I guess so", "For sure", "You bet", "I think so", "That's true", "Yes, I do",
    "Yeah, a lot", "Of course I do", "Totally agree", "Very much", "Uh-huh", "Mm-hmm", "Pretty much")
act("deny",
    "I don't think so", "I'm afraid not", "Nothing really", "Not anymore", "Not today", "Hardly ever",
    "Not so much", "No, I don't", "Nope, never", "Not at the moment", "Not yet")
act("thanks",
    "I appreciate it", "That's very kind of you", "Thanks a lot", "Thank you so much", "Cheers",
    "That's helpful", "Great, thanks", "Much appreciated", "Thanks for helping me")
act("ask_back",
    "Your turn", "Now you", "Same question to you", "Tell me about you", "What about yourself",
    "And how about Lola", "I want to know about you", "Your answer first", "Now tell me yours")
act("clarify",
    "I'm lost", "I don't follow", "Can you say it in a simpler way", "Sorry, I didn't hear you",
    "That's too fast for me", "Please use easier words", "Can you give me an example",
    "Can you ask me again", "Could you say that more slowly", "One more time please",
    "Can you put it another way", "Your question is not clear to me")
act("dont_know",
    "I've never thought about it", "Good question, I'm not sure", "I have no clue", "Let me think",
    "I really can't decide", "No idea at all", "Hmm, maybe, I don't know", "It's hard to answer",
    "I haven't decided yet", "Nothing comes to mind", "I can't think of anything")
act("ask_meaning",
    "What is the meaning of commute", "What does hobby mean", "The meaning of the word schedule",
    "What does that word mean", "Define souvenir", "What is the meaning of that word")
act("change_topic",
    "This topic is boring", "I'm tired of this topic", "Let's do a different one", "Can we move on",
    "I don't want to talk about this", "Something different please", "Another question please",
    "I'd prefer a new subject", "Let's skip this", "Next one please")
act("ask_why",
    "But why", "Why so", "What's the reason", "Why do you ask", "Why is that so", "For what reason")
act("user_question",
    "Tell me about yourself", "Tell me about your hobbies", "I want to know your favorite food",
    "Tell me something interesting", "I wonder what you like to do", "Tell me about your weekend",
    "I'd like to know where you live", "Tell me a fun fact", "I'm curious about your job")
act("statement",
    "I like playing football with my friends", "I usually wake up at seven", "My brother is a doctor",
    "I went to the beach last weekend", "I work at a bank", "I live in Hanoi with my family",
    "My favorite food is pizza", "I watch movies in the evening",
    "It was really fun", "I think it's very interesting", "I have two cats", "I'm learning English for my job",
    "The weather is nice today", "I usually take the bus to work", "We had dinner at a restaurant",
    "My job is quite stressful", "I want to travel to Japan", "Sometimes I read books before bed",
    "I prefer tea to coffee", "My hometown is small but beautiful", "I play the guitar a little",
    "Usually on Sunday I clean my house", "Because it helps me relax", "Rice and fish",
    "In the morning", "With my best friend", "About two hours", "Last summer", "My mother")

# =====================================================================================
# Answer meanings
# =====================================================================================
# ---- small talk (any topic)
ans("feeling_good", None, ["I'm doing great", "I feel really good today", "I'm very happy today", "Everything is going well",
                            "I'm in a good mood", "Pretty good, thank you"])
ans("feeling_tired", None, ["I'm so tired today", "I didn't sleep much last night", "I feel exhausted",
                             "I'm a bit sleepy", "I had a long day"], entity="tired")
ans("feeling_busy", None, ["I'm really busy these days", "I have so much to do", "I've been working a lot",
                            "I don't have much free time"], entity="busy")
ans("feeling_sick", None, ["I'm not feeling well", "I feel a bit sick", "I think I'm getting ill", "I have a terrible headache"],
    entity="sick")
ans("feeling_stressed", None, ["I'm stressed out", "I have a lot of pressure at work", "I feel worried about everything",
                                "Work is overwhelming me"], entity="stress")
ans("feeling_bored", None, ["I'm bored", "There's nothing to do", "Today is so boring", "I don't know what to do with myself"],
    entity="bored")

# ---- daily life
DL = "daily_life"
ans("wake_early", DL, ["I get up really early", "I wake up at five", "Around six in the morning", "Before the sun comes up",
                       "I'm an early bird", "Very early, usually at half past five"])
ans("wake_late", DL, ["I sleep until noon", "I wake up late", "Around ten o'clock", "I'm not a morning person",
                      "I usually get up after nine", "As late as possible"])
ans("commute_walk", DL, ["I walk to work", "I go on foot", "My school is close so I walk", "It's a short walk"], entity="walking")
ans("commute_bus", DL, ["I take the bus", "By bus", "I go to school by bus", "I catch the bus every morning"], entity="bus")
ans("commute_motorbike", DL, ["I ride my motorbike", "By motorbike", "I go by scooter", "I drive my motorbike to work"],
    entity="motorbike")
ans("commute_car", DL, ["I drive", "By car", "I drive to work every day", "My father drives me"], entity="car")
ans("commute_bike", DL, ["I ride my bike", "By bicycle", "I cycle to school", "I go by bike"], entity="bike")
ans("commute_train", DL, ["I take the train", "By subway", "I take the metro", "I go by train"], entity="train")
ans("work_from_home", None, ["I work from home", "I don't need to commute", "I work online", "I study online at home",
                             "My office is my living room"])
ans("evening_tv", DL, ["I watch TV", "I usually watch TV after dinner", "I relax in front of the TV", "I watch my favorite shows"],
    entity="tv")
ans("evening_cook", DL, ["I cook dinner", "I make dinner for my family", "I usually cook in the evening"], entity="cooking")
ans("evening_relax", DL, ["I just relax", "I rest at home", "Nothing special, I relax", "I take it easy",
                          "I chill on the sofa"])
ans("evening_study", None, ["I study", "I do my homework", "I review my lessons", "I practice English in the evening"])
ans("stay_home", None, ["I stay at home", "I usually stay in", "I don't go out much", "I like staying home",
                        "I'm a homebody", "I sleep a lot on weekends"])
ans("hang_out_friends", None, ["I hang out with my friends", "I meet my friends", "I go out with friends",
                               "I spend time with my friends", "My friends and I go for coffee"], entity="friends")
ans("family_time", None, ["I spend time with my family", "I visit my parents", "I have dinner with my family",
                          "I play with my kids", "I stay with my family"], entity="parents")
ans("go_shopping", None, ["I go shopping", "I go to the mall", "I buy some things I need", "I like to go shopping"],
    entity="shopping")
ans("do_housework", None, ["I clean my house", "I do the housework", "I do the laundry", "I tidy my room",
                           "I do chores"])

# ---- work
W = "work"
ans("unemployed", None, ["I don't have a job right now", "I'm looking for a job", "I'm unemployed", "I lost my job",
                         "I'm between jobs"])
ans("retired", None, ["I'm retired", "I don't work anymore", "I stopped working last year", "I'm a pensioner"])
ans("is_student", None, ["I'm a student", "I'm still at school", "I study at university", "I'm in high school",
                         "I'm a college student"], entity="student")
ans("office_job", W, ["I work in an office", "I have an office job", "I do paperwork all day", "I sit at a desk all day"],
    entity="office_worker")
ans("own_business", None, ["I have my own business", "I run a small shop", "I'm self-employed", "I own a company"],
    entity="businessman")
ans("work_it", None, ["I work in IT", "I write code", "I'm in software development", "I build websites and apps"],
    entity="software_engineer")
ans("work_teaching", None, ["I teach children", "I teach at a school", "I'm in education", "I give lessons"], entity="teacher")
ans("work_healthcare", None, ["I work in a hospital", "I take care of patients", "I work in healthcare", "I work at a clinic"])
ans("like_job", W, ["I love my job", "My job is really interesting", "I enjoy my work a lot", "I'm happy with my job",
                    "My colleagues are great"])
ans("dislike_job", W, ["I don't like my job", "My job is boring", "I want to change my job", "My boss is terrible",
                       "I'm not happy at work"])
ans("long_hours", W, ["I work very long hours", "I often work late", "I work on weekends too", "I have too much work"],
    entity="overtime")

# ---- family & people
F = "family"
ans("only_child", F, ["I'm an only child", "I don't have any brothers or sisters", "It's just me", "No siblings"])
ans("big_family", F, ["I have a big family", "There are seven of us", "I have lots of cousins", "My family is huge"])
ans("small_family", F, ["My family is small", "There are three of us", "Just my parents and me", "Only four people"])
ans("live_alone", None, ["I live alone", "I live by myself", "I have my own apartment", "I live on my own"])
ans("live_with_parents", None, ["I live with my parents", "I still live with my family", "My parents and I live together"],
    entity="parents")
ans("married", None, ["I'm married", "I have a wife", "I have a husband", "I got married last year"])
ans("single", "relationships", ["I'm single", "I don't have a partner", "I'm not in a relationship", "I'm not dating anyone"])
ans("have_kids", F, ["I have two kids", "I have a son and a daughter", "I'm a mother", "I'm a father", "I have a baby"],
    entity="children")
ans("few_close_friends", "friends", ["I have a few close friends", "Only two or three good friends", "I prefer a small group",
                                     "Quality is more important than quantity"])
ans("many_friends", "friends", ["I have lots of friends", "I know many people", "I'm very social", "I make friends easily"])

# ---- hobbies & free time
H = "hobbies"
ans("play_games", None, ["I play games on my phone", "I play video games", "I'm a gamer", "I play games online with friends"],
    entity="gaming")
ans("read_books", None, ["I read books", "I like reading novels", "I read before bed", "I'm a bookworm"], entity="reading")
ans("listen_music", None, ["I listen to music", "I put on my headphones and listen to songs", "Music, mostly",
                           "I listen to my favorite playlist"], entity="music")
ans("watch_movies", None, ["I watch movies", "I watch films at home", "I go to the cinema", "I watch Netflix"], entity="movies")
ans("use_social_media", None, ["I scroll on my phone", "I check social media", "I spend too much time on Facebook",
                               "I watch short videos on TikTok"], entity="social_media")
ans("sleep_a_lot", None, ["I sleep", "I take a nap", "I catch up on sleep", "I just sleep all day"])
ans("no_free_time", None, ["I don't have free time", "I'm always working", "I have no time for hobbies", "Free time? What's that?"])
ans("creative_hobby", H, ["I like making things", "I do arts and crafts", "I make things with my hands", "I like DIY projects"])
ans("outdoor_activities", H, ["I like being outside", "I go out into nature", "I love outdoor activities",
                              "I spend time outdoors"], entity="hiking")

# ---- health & sports
ans("exercise_regularly", None, ["I go to the gym three times a week", "I work out every day", "I exercise regularly",
                                 "I try to stay active", "I do sport every morning"], entity="working_out")
ans("no_exercise", None, ["I don't exercise", "I'm too lazy to exercise", "I never do sport", "I don't have time to work out",
                          "I'm not very active"])
ans("eat_healthy", "health", ["I eat healthy food", "I eat a lot of vegetables", "I try to avoid junk food",
                              "I eat a balanced diet"], entity="vegetables")
ans("sleep_badly", None, ["I can't sleep well", "I wake up a lot at night", "I have trouble sleeping", "I sleep badly"],
    entity="insomnia")
ans("watch_not_play", "sports", ["I just watch sports", "I like watching sports on TV", "I'm a fan but I don't play",
                                 "I only watch matches"])
ans("play_team_sport", "sports", ["I play on a team", "I'm on the school team", "We play every weekend in a club",
                                  "I play with a team"])

# ---- food & restaurants
R = "restaurants"
ans("eat_out_often", R, ["I eat out a lot", "I go to restaurants often", "I rarely cook", "I usually buy food outside"])
ans("cook_at_home", R, ["I cook at home", "I prefer homemade food", "I make my own meals", "I usually cook for myself"],
    entity="cooking")
ans("like_spicy", R, ["I love spicy food", "The spicier the better", "I put chili on everything", "I like hot food"],
    entity="spicy_food")
ans("vegetarian", None, ["I'm vegetarian", "I don't eat meat", "I'm vegan", "I eat only plants"], entity="vegetables")
ans("sweet_tooth", None, ["I love sweet things", "I have a sweet tooth", "I eat a lot of desserts", "I can't stop eating candy"],
    entity="sweets")

# ---- travel
T = "travel"
ans("never_traveled", T, ["I've never traveled abroad", "I haven't been anywhere", "I don't travel much",
                          "I've never left my country"])
ans("love_travel", T, ["I love traveling", "I travel whenever I can", "Traveling is my passion", "I want to see the world"],
    entity="traveling")
ans("beach_holiday", T, ["I went to the beach", "We stayed by the sea", "I love beach holidays", "Swimming in the sea"],
    entity="beach")
ans("mountain_holiday", T, ["I went to the mountains", "We went hiking in the mountains", "I like cool places in the hills"],
    entity="mountains")
ans("traveled_abroad", T, ["I went abroad", "I traveled to another country", "I took a trip overseas", "I flew to another country"],
    entity="trip")
ans("visit_hometown", T, ["I went back to my hometown", "I visited my grandparents in the countryside", "I went home to see my family"],
    entity="countryside")

# ---- weather & seasons
WE = "weather"
ans("like_summer", WE, ["I love summer", "Summer is my favorite season", "I like hot sunny days", "Summer, definitely"],
    entity="sunny")
ans("like_winter", WE, ["I like winter", "Winter is the best", "I love cold weather", "Winter, because it's cool"],
    entity="cold_weather")
ans("like_spring", WE, ["I like spring", "Spring is my favorite", "I love the flowers in spring", "Spring, because it's warm"])
ans("like_autumn", WE, ["I like autumn", "Fall is my favorite season", "I love autumn leaves", "Autumn, it's not too hot"])
ans("hate_rain", WE, ["I hate the rain", "Rainy days make me sad", "I don't like it when it rains"], entity="rain")

# ---- education & English
E = "education"
ans("like_school", E, ["I like school", "I enjoy studying", "My classes are interesting", "I love learning new things"])
ans("dislike_school", E, ["I don't like school", "Studying is boring", "I have too much homework", "School is stressful"],
    entity="homework")
ans("exam_stress", None, ["My job makes me nervous", "I have exams next week", "I have a big test soon",
                          "I'm preparing for IELTS"], entity="exam")
ans("english_for_work", None, ["I need English for my job", "My company uses English", "I want a better job with English",
                               "English is important for my career"], entity="english")
ans("english_for_travel", None, ["I want to travel and speak English", "English helps me when I travel",
                                 "I want to talk with people from other countries"], entity="english")
ans("english_for_study", None, ["I want to study abroad", "I need English for university", "I want to get a scholarship"],
    entity="english")

# ---- personal development & goals
PD = "personal_development"
ans("goal_english", PD, ["I want to improve my English", "My goal is to speak English fluently", "I want to pass my English exam"],
    entity="english")
ans("goal_fitness", PD, ["I want to get fit", "I want to lose weight", "I want to be healthier", "I want to exercise more"],
    entity="working_out")
ans("goal_save", PD, ["I want to save money", "I want to buy a house", "I want to spend less"])
ans("goal_new_job", PD, ["I want to find a better job", "I want a promotion", "I want to change my career"])
ans("goal_read_more", PD, ["I want to read more books", "I want to read one book a month", "I want to read every day"], entity="reading")

# ---- money & shopping
M = "money"
ans("save_money", M, ["I try to save money", "I put money aside every month", "I'm careful with money", "I don't spend much"])
ans("spend_money", M, ["I spend too much money", "I can't save money", "I love buying things", "My money disappears quickly"])
ans("pay_cash", M, ["I usually pay in cash", "Cash, always", "I prefer cash"])
ans("pay_card", M, ["I pay by card", "I use my phone to pay", "I use mobile banking", "Card, it's easier"])
ans("online_shopping", "shopping", ["I buy everything online", "I shop online", "I order things on my phone",
                                    "Online shopping is easier"])
ans("dislike_shopping", "shopping", ["I hate shopping", "Shopping is boring", "I only buy what I need", "I don't like crowded shops"])

# ---- technology
TE = "technology"
ans("phone_addicted", TE, ["I use my phone all day", "I'm addicted to my phone", "I can't live without my phone",
                           "I check my phone all the time"], entity="phone")
ans("tech_lover", TE, ["I love new technology", "I always buy the latest gadgets", "I'm interested in AI",
                       "I like learning about computers"])
ans("tech_basic", TE, ["I'm not good with technology", "I only use my phone for calls", "Technology is confusing for me"])

# ---- entertainment
EN = "entertainment"
ans("cinema_fan", EN, ["I go to the cinema every week", "I love the big screen", "I watch every new movie"], entity="cinema_venue")
ans("series_binge", EN, ["I watch series all night", "I binge-watch shows", "I just finished a great series"], entity="tv_shows")

# ---- job interviews & business
JI = "job_interviews"
ans("interview_nervous", JI, ["I get very nervous in interviews", "Interviews scare me", "I'm afraid of saying something wrong"],
    entity="nervous")
ans("interview_prepared", JI, ["I prepare a lot", "I research the company first", "I practice my answers"])
ans("strength_teamwork", JI, ["I'm a good team player", "I work well with others", "I'm good at teamwork"])
ans("strength_hardworking", JI, ["I'm hard-working", "I never give up", "I'm very responsible", "I always finish my work on time"])
ans("business_meetings", "business", ["I have a lot of meetings", "I talk to clients every day", "I give presentations"],
    entity="meeting")


# =====================================================================================
# Routing: bank question id -> {answer intent: next question ids}. Written into the question
# files' "n" maps as "int:<intent id>" keys (idempotent; other keys are left untouched).
# =====================================================================================
ROUTES = {
    "work.job": {"unemployed": ["work.dream_job"], "is_student": ["work.dream_job"], "work_from_home": ["work.remote_like"],
                 "like_job": ["work.job_best"], "dislike_job": ["work.job_hard"], "long_hours": ["work.busy_time"],
                 "own_business": ["work.job_best"]},
    "work.job_like": {"like_job": ["work.job_best"], "dislike_job": ["work.job_hard"], "long_hours": ["work.busy_time"]},
    "daily_life.wake_up": {"wake_early": ["daily_life.morning_best"], "wake_late": ["daily_life.night_owl"]},
    "daily_life.commute": {k: ["daily_life.commute_do"] for k in
                           ["commute_walk", "commute_bus", "commute_motorbike", "commute_car", "commute_bike", "commute_train"]},
    "daily_life.evening": {"evening_relax": ["daily_life.evening_relax"], "evening_cook": ["daily_life.cook_what"],
                           "evening_tv": ["daily_life.evening_relax"]},
    "daily_life.weekend": {"stay_home": ["daily_life.weekend_best"], "hang_out_friends": ["daily_life.weekend_best"],
                           "family_time": ["daily_life.weekend_best"], "do_housework": ["daily_life.chore_hate"]},
    "family.siblings": {"only_child": ["family.only_child"]},
    "family.big_small": {"only_child": ["family.only_child"], "big_family": ["family.close_to"], "small_family": ["family.close_to"]},
    "health.exercise": {"exercise_regularly": ["health.exercise_what"], "no_exercise": ["health.exercise_why_not"]},
    "health.sleep_hours": {"sleep_badly": ["health.stress"]},
    "hobbies.free_time": {"play_games": ["hobbies.games_type"], "creative_hobby": ["hobbies.creative_what"],
                          "outdoor_activities": ["hobbies.hobby_often"]},
    "travel.enjoy": {"never_traveled": ["travel.why_not"], "love_travel": ["travel.where_go"]},
    "travel.last_trip": {"beach_holiday": ["travel.trip_with"], "mountain_holiday": ["travel.trip_with"],
                         "traveled_abroad": ["travel.trip_with"], "visit_hometown": ["travel.trip_with"]},
    "sports.play_sport": {"watch_not_play": ["sports.watch_sport"], "play_team_sport": ["sports.sport_which"]},
    "restaurants.eat_out": {"eat_out_often": ["restaurants.fav_restaurant"], "cook_at_home": ["restaurants.home_food"]},
    "money.save_spend": {"save_money": ["money.save_for"], "spend_money": ["money.spend_on"]},
    "education.student": {"is_student": ["education.what_study"]},
    "personal_development.goal_year": {k: ["personal_development.goal_how"] for k in
                                       ["goal_english", "goal_fitness", "goal_save", "goal_new_job", "goal_read_more"]},
}


def apply_routes():
    qdir = os.path.join(os.path.dirname(OUT), "questions")
    by_topic = {}
    for qid, routes in ROUTES.items():
        by_topic.setdefault(qid.split(".")[0], {})[qid] = routes
    added = 0
    for topic, qroutes in by_topic.items():
        path = os.path.join(qdir, topic + ".json")
        data = json.load(open(path, encoding="utf-8"))
        ids = {q["id"] for q in data["questions"]}
        for q in data["questions"]:
            if q["id"] not in qroutes:
                continue
            n = {k: v for k, v in q.get("n", {}).items() if not k.startswith("int:")}
            for intent, targets in qroutes[q["id"]].items():
                for t in targets:
                    if t.split(".")[0] == topic and t not in ids:
                        raise SystemExit(f"route target {t} does not exist")
                n["int:ans." + intent] = targets
                added += 1
            q["n"] = n
        missing = set(qroutes) - ids
        if missing:
            raise SystemExit(f"routed questions do not exist: {missing}")
        with open(path, "w", encoding="utf-8", newline="\n") as f:
            json.dump(data, f, ensure_ascii=False, indent=1)
    print(f"routing keys written: {added}")


# =====================================================================================
# Extra examples (2026-12-06 round: "add more templates and examples")
# =====================================================================================
EXTRA_EXAMPLES = {
    "act.greeting": ["Hey there", "Greetings, Lola", "Hello, my friend", "Hi, teacher"],
    "act.farewell": ["I have to go now", "See you later, Lola", "Bye for now", "I'll talk to you tomorrow",
                     "I must go to work now", "It's late, I need to sleep", "Goodbye and thank you", "Let's stop now"],
    "act.affirm": ["Yes, very much", "Absolutely, yes", "That's correct", "You're right", "Yes, sometimes",
                   "Sure thing", "Yeah, I think so"],
    "act.deny": ["Not really, no", "No, never", "Not very often", "No, not at all", "Rarely", "I don't really"],
    "act.thanks": ["Thank you, Lola", "Thanks for the tip", "That's very helpful, thanks", "Thanks for explaining",
                   "Thank you very much"],
    "act.ask_back": ["What's your answer", "And yourself", "What do you like", "Tell me yours", "How about Lola",
                     "Do you like it too"],
    "act.clarify": ["I didn't understand the question", "What do you mean by that", "Can you speak more simply",
                    "Sorry, can you say it again", "I don't understand this word", "Too difficult for me",
                    "Can you explain that again"],
    "act.dont_know": ["I'm not sure what to say", "I have never thought about that",
                      "I don't really know", "Honestly, I have no idea", "I can't remember", "Let me think about it"],
    "act.ask_meaning": ["What does delicious mean", "What's the meaning of hometown",
                        "What does that mean"],
    "act.change_topic": ["Can we talk about music", "I want a different topic", "Let's talk about travel instead",
                         "Can we change the subject", "I don't like this topic", "Let's talk about food"],
    "act.ask_why": ["Why do you think so", "Why not", "How come", "Why are you asking"],
    "act.user_question": ["Do you like music", "What's your favorite food", "Where are you from", "Do you have a family",
                          "What do you do for fun", "Have you ever traveled"],
    "act.statement": ["My sister lives in Da Nang", "I studied economics at university",
                      "I go jogging every morning", "We usually eat rice for dinner", "I don't like rainy days",
                      "My favorite season is autumn", "I bought a new phone last week", "I'm a nurse at a hospital",
                      "Every weekend", "Pho with beef", "Because it's cheap", "My best friend Lan", "Two years ago"],
    "ans.feeling_good": ["Not bad at all", "I'm great, thanks", "Very well, thank you", "I feel fantastic today"],
    "ans.feeling_tired": ["I'm really sleepy today", "I worked late last night", "I need more sleep"],
    "ans.feeling_busy": ["I'm very busy with work", "My schedule is full", "I have a lot of work this week"],
    "ans.feeling_sick": ["I have a cold", "I'm a little ill today", "I don't feel very well"],
    "ans.feeling_stressed": ["I worry about everything", "Work is very stressful right now", "I feel a lot of pressure"],
    "ans.feeling_bored": ["Nothing interesting is happening", "I'm a bit bored today", "My day is boring"],
    "ans.wake_early": ["I get up at six", "Very early, around five thirty", "I'm an early bird"],
    "ans.wake_late": ["I sleep until nine", "I wake up late on weekends", "I'm not a morning person"],
    "ans.commute_walk": ["I go on foot", "I walk to school", "My office is close, so I walk"],
    "ans.commute_bus": ["I go by bus", "I take the bus every day", "The bus, usually"],
    "ans.commute_motorbike": ["I ride my motorbike", "By scooter", "I go to work by motorbike"],
    "ans.commute_car": ["I drive to work", "By car", "My husband drives me"],
    "ans.commute_bike": ["I cycle to work", "By bicycle", "I ride my bike"],
    "ans.commute_train": ["I take the train", "By metro", "I use the subway"],
    "ans.work_from_home": ["I work at home", "I work remotely", "My office is my living room"],
    "ans.evening_tv": ["I watch TV shows", "Usually I watch TV with my family", "I relax in front of the TV"],
    "ans.evening_cook": ["I cook dinner", "I make dinner for my family", "I spend the evening cooking"],
    "ans.evening_study": ["I study English in the evening", "I do my homework", "I review my lessons"],
    "ans.stay_home": ["I stayed home all weekend", "I didn't go anywhere", "I just relaxed at home"],
    "ans.hang_out_friends": ["I met my friends", "I went out with friends", "I hung out with my classmates"],
    "ans.family_time": ["I visited my parents", "I spent time with my kids", "We had a family dinner"],
    "ans.go_shopping": ["I went shopping", "I went to the mall", "I bought some new clothes"],
    "ans.do_housework": ["I cleaned the house", "I did the laundry", "I did a lot of housework"],
    "ans.is_student": ["I'm a student", "I study at university", "I'm still in high school"],
    "ans.like_job": ["I really enjoy my work", "My job is interesting", "I love what I do"],
    "ans.dislike_job": ["My job is boring", "I don't enjoy my work", "I want to change my job"],
    "ans.only_child": ["I don't have any brothers or sisters", "I'm the only child", "No siblings"],
    "ans.big_family": ["My family is very big", "I have lots of cousins", "There are eight people in my family"],
    "ans.small_family": ["There are only three of us", "My family is small", "Just me and my parents"],
    "ans.live_alone": ["I live on my own", "I have my own apartment", "Just me"],
    "ans.live_with_parents": ["I still live with my parents", "I live with my mom and dad", "With my family"],
    "ans.married": ["I have a wife", "I have a husband", "Yes, I'm married"],
    "ans.single": ["I don't have a partner", "I'm not married", "No boyfriend right now"],
    "ans.have_kids": ["I have a son", "I have two daughters", "Yes, I have children"],
    "ans.play_games": ["I play video games", "I like mobile games", "I play games online with friends"],
    "ans.read_books": ["I like reading novels", "I read a lot", "I enjoy books"],
    "ans.listen_music": ["I listen to music", "I love music", "I listen to K-pop"],
    "ans.watch_movies": ["I watch films", "I love going to the cinema", "I watch movies at home"],
    "ans.no_free_time": ["I'm too busy for hobbies", "I don't have time for fun", "I work all the time"],
    "ans.exercise_regularly": ["I go to the gym", "I run every morning", "I do yoga three times a week"],
    "ans.no_exercise": ["I don't exercise much", "I'm too lazy to work out", "I never go to the gym"],
    "ans.eat_out_often": ["I often eat at restaurants", "I eat out a lot", "I usually buy food outside"],
    "ans.cook_at_home": ["I usually cook at home", "I prefer home cooking", "I make my own meals"],
    "ans.like_spicy": ["I love spicy food", "The spicier, the better", "I eat a lot of chili"],
    "ans.never_traveled": ["I've never been abroad", "I haven't traveled much", "I've never left my country"],
    "ans.love_travel": ["I really love traveling", "Travel is my passion", "I travel whenever I can"],
    "ans.beach_holiday": ["I like going to the beach", "The sea, of course", "I love swimming in the ocean"],
    "ans.traveled_abroad": ["I've been to Thailand", "I went to Japan last year", "I've visited a few countries"],
    "ans.like_summer": ["Summer is my favorite", "I love hot weather", "I like sunny days"],
    "ans.like_winter": ["Winter is the best", "I like cold weather", "I love the winter"],
    "ans.like_school": ["I enjoyed school", "School was fun", "I liked my teachers"],
    "ans.dislike_school": ["I didn't like school", "School was boring", "I hated exams"],
    "ans.english_for_work": ["I need English for my job", "For my career", "My company uses English"],
    "ans.save_money": ["I try to save money", "I save some money every month", "I'm careful with money"],
    "ans.spend_money": ["I spend a lot", "I love buying things", "I can't save money"],
    "ans.online_shopping": ["I shop online", "I buy things on Shopee", "I order everything online"],
    "ans.phone_addicted": ["I use my phone all day", "I can't live without my phone", "I'm always on my phone"],
}

def main():
    by_id = {i["id"]: i for i in INTENTS}
    for iid, extra in EXTRA_EXAMPLES.items():
        assert iid in by_id, f"unknown intent {iid}"
        by_id[iid]["examples"] += [x for x in extra if x not in by_id[iid]["examples"]]
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        json.dump({"intents": INTENTS}, f, ensure_ascii=False, indent=1)
        f.write("\n")
    apply_routes()
    acts = sum(1 for i in INTENTS if i["kind"] == "act")
    print(f"wrote {acts} act intents, {len(INTENTS) - acts} answer intents, "
          f"{sum(len(i['examples']) for i in INTENTS)} examples -> {os.path.normpath(OUT)}")
    sys.exit(subprocess.call([sys.executable, os.path.join(HERE, "check_intents.py")]))


if __name__ == "__main__":
    main()
