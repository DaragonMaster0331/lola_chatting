"""Generates the bulk question bank: one scenario per subtopic, ~20 linked questions each.

  python tools/qbulk.py            # rewrite the generated part of questions/*.json
  python tools/check_content.py    # then validate

Hand-written questions and scenarios are kept as they are. Generated ones have ids
"<topic>.x.<subtopic>[.<frame>]" and are removed and rebuilt on every run, so edit the frames
below or the subtopics in tools/qbulk_specs.py, not the JSON.

A subtopic gives a noun phrase (np, plural or not) and, for activities, a verb phrase
(vp "go camping", vped "went camping"; np is then the gerund "camping"). Flags say which
frames make sense for it:
  act    has a verb phrase (activities)       pl     np is plural ("airports")
  neg    a problem ("traffic jams")           fun    enjoyed for its own sake
  skill  something you learn and improve      soc    usually done with other people
  chore  something you have to do             gear   needs equipment or costs money
  place  a place you go (or done somewhere)   use    something you use
  buy    something you buy                    idea   an issue people debate
A frame lists required flags; "!x" means the subtopic must not have flag x.

Each scenario links its questions with "n" routing (yes / no / any), so every generated question
is reachable from the scenario's entry questions (ContentBundle.reachable).
"""
import json
import pathlib
import random
import re
import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from qbulk_specs import SPECS  # noqa: E402

ROOT = pathlib.Path(__file__).resolve().parent.parent
QDIR = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "app/src/main/assets/content/questions"
PER_SCENARIO = 20
TYPES = {"yn": "yes_no", "open": "open", "ch": "choice"}


class F:
    def __init__(self, key, role, lv, typ, req, texts, sugg, opts=None, tense="present"):
        self.key, self.role, self.lv, self.typ = key, role, lv, typ
        self.req = req.split()
        self.texts = [t.strip() for t in texts.split("|")]
        self.sugg = [s.strip() for s in sugg.split("|")]
        self.opts = opts.split("|") if opts else None
        self.tense = tense


# Roles: E entry (broad, easy), Y after "yes" / interest, N after "no", O general, D deeper (B2+).
FRAMES = [
    # ------------------------------------------------------------------ activities (need act)
    F("a01", "E", "A1-B1", "yn", "act fun", "Do you like {np}? | Do you enjoy {np}?", "Yes, I love it! | It's OK. | No, not really."),
    F("a02", "E", "A1-B2", "yn", "act fun !daily", "Have you ever tried {np}? | Have you tried {np} before?", "Yes, once. | Yes, many times. | No, never.", tense="past"),
    F("a03", "E", "A1-B1", "yn", "act", "Do you often {vp}? | Do you {vp} a lot?", "Yes, every week. | Sometimes. | No, almost never."),
    F("a04", "E", "A1-B1", "open", "act", "How often do you {vp}? | How many times a month do you {vp}?", "Every day. | Once a week. | Almost never."),
    F("a05", "E", "A2-C2", "yn", "act skill", "Are you good at {np}? | Would you say you're good at {np}?", "Yes, pretty good. | I'm OK. | No, I'm terrible!"),
    F("a06", "E", "A2-B2", "yn", "act chore", "Is {np} part of your normal week? | Is {np} something you do every week?", "Yes, it is. | Sometimes. | No, it isn't."),
    F("a07", "E", "A2-C2", "open", "act", "What do you think about {np}? | How do you feel about {np}?", "I love it. | It's boring. | It's OK."),
    F("a08", "Y", "A1-B1", "open", "act", "When did you last {vp}? | When was the last time you {vped}?", "Yesterday. | Last weekend. | A few months ago.", tense="past"),
    F("a09", "Y", "A2-B2", "open", "act fun", "What do you remember about the first time you {vped}? | Can you tell me about the first time you {vped}?", "I was a child. | It was a disaster! | I don't remember.", tense="past"),
    F("a10", "Y", "A1-B1", "open", "act soc", "Who do you usually {vp} with? | Who do you like to {vp} with?", "With my friends. | With my family. | Alone."),
    F("a11", "Y", "A2-B2", "open", "act place", "Where do you usually {vp}? | Where's your favorite place to {vp}?", "Not far from home. | Somewhere quiet. | It changes."),
    F("a12", "Y", "A2-C2", "open", "act fun", "What do you enjoy most about {np}? | What's the best part of {np} for you?", "It's relaxing. | I meet new people. | I learn a lot."),
    F("a13", "Y", "A2-B2", "open", "act skill fun", "When did you start {np}? | How long ago did you start {np}?", "When I was a kid. | A few years ago. | Last year.", tense="past"),
    F("a14", "Y", "B1-C2", "open", "act skill", "Who taught you to {vp}? | How did you learn to {vp}?", "My father. | I taught myself. | I took a class.", tense="past"),
    F("a15", "O", "B1-C2", "open", "act skill", "What's the hardest part of {np}? | What do you find difficult about {np}?", "Finding the time. | Staying motivated. | Nothing, really."),
    F("a16", "Y", "A2-C2", "open", "act fun", "How do you feel after {np}? | How does {np} make you feel?", "Relaxed. | Tired but happy. | Proud of myself."),
    F("a17", "D", "B1-C2", "open", "act skill", "If a friend wanted to start {np}, what would you tell them? | What advice would you give someone who wants to start {np}?", "Start slowly. | Don't give up. | Find a good teacher."),
    F("a18", "Y", "B1-C2", "open", "act fun soc", "Can you remember a funny moment while {np}? | What's the funniest thing that has happened to you while {np}?", "I fell over! | My friend got lost. | Nothing funny, sorry.", tense="past"),
    F("a19", "O", "A2-B2", "open", "act fun/skill", "How much time do you spend {np} each week? | How many hours a week do you spend {np}?", "About two hours. | Not much. | Too much!"),
    F("a20", "D", "B1-C2", "yn", "act fun !daily", "Has {np} changed you in any way? | Do you think {np} has changed you?", "Yes, I'm calmer now. | A little. | Not really."),
    F("a21", "Y", "A2-C2", "yn", "act fun", "Would you like to {vp} more often? | Do you wish you could {vp} more?", "Yes, definitely. | Maybe. | No, it's enough.", tense="future"),
    F("a22", "O", "B1-C2", "open", "act gear", "What do you need to {vp}? | What things do you need if you want to {vp}?", "Not much. | Good shoes. | Quite a lot of things!"),
    F("a23", "O", "B1-C2", "yn", "act fun", "Do you ever {vp} when you're stressed? | Does {np} help you when you're stressed?", "Yes, it helps. | Sometimes. | No, not really."),
    F("a24", "N", "A2-C2", "open", "act", "Why don't you {vp} very often? | What stops you from {np} more often?", "I don't have time. | It's too expensive. | I'm not interested."),
    F("a25", "N", "A2-C2", "yn", "act fun !daily", "Would you like to try {np} one day? | Would you ever try {np}?", "Maybe. | Yes, I'd love to. | No, thanks.", tense="future"),
    F("a26", "N", "B1-C2", "open", "act fun/chore", "What would make {np} more interesting for you? | What could make you enjoy {np} more?", "Good company. | More free time. | Nothing!"),
    F("a27", "N", "A2-B2", "open", "act fun !place", "What do you do instead of {np}? | What do you like to do instead of {np}?", "I read. | I watch TV. | I relax at home."),
    F("a28", "N", "B1-C2", "yn", "act fun", "Do you know anyone who loves {np}? | Is there someone in your life who loves {np}?", "Yes, my brother. | My best friend. | No, not really."),
    F("a29", "O", "A1-B1", "yn", "act !chore", "Is {np} popular in your country? | Do many people {vp} where you live?", "Yes, very popular. | A little. | Not really."),
    F("a30", "O", "A1-B2", "ch", "act soc", "Do you prefer to {vp} alone or with friends? | Would you rather {vp} alone or with friends?", "Alone. | With friends. | It depends.", opts="alone|with friends"),
    F("a31", "O", "A2-C2", "ch", "act !chore", "Do you {vp} in the morning or in the evening? | Is it better to {vp} in the morning or in the evening?", "In the morning. | In the evening. | Whenever I can.", opts="in the morning|in the evening"),
    F("a32", "O", "A2-C2", "open", "act skill", "What makes someone good at {np}? | What do you need to be good at {np}?", "Patience. | Lots of practice. | Natural talent."),
    F("a33", "O", "B1-C2", "yn", "act gear", "Is {np} expensive? | Does {np} cost a lot of money?", "Yes, quite expensive. | Not really. | It can be."),
    F("a34", "O", "A2-C2", "open", "act", "How has {np} changed in the last twenty years? | Is {np} different now from when your parents were young?", "It's more popular now. | Technology changed it. | It's about the same."),
    F("a35", "O", "A2-C2", "open", "act skill", "What's a good age to start {np}? | How old should children be when they start {np}?", "Around six. | Any age! | When they're teenagers."),
    F("a36", "O", "A1-B1", "ch", "act skill", "Is {np} easy or difficult? | Do you think {np} is easy or difficult?", "Easy. | Difficult. | A bit of both.", opts="easy|difficult"),
    F("a37", "D", "B1-C2", "open", "act skill", "What mistakes do people make when {np}? | What's a common mistake people make when {np}?", "They rush. | They give up too fast. | I'm not sure."),
    F("a38", "D", "B1-C2", "yn", "act fun", "Do you think you'll still {vp} in ten years? | Will you still {vp} ten years from now, do you think?", "Yes, definitely. | I hope so. | Probably not.", tense="future"),
    F("a39", "D", "B2-C2", "open", "act fun", "Some people say {np} is a waste of time. What would you say to them? | How would you defend {np} to someone who thinks it's a waste of time?", "It's good for the mind. | Try it first! | They might be right."),
    F("a40", "D", "B2-C2", "open", "act skill", "What has {np} taught you about yourself? | What have you learned about yourself through {np}?", "I'm more patient than I thought. | I like a challenge. | Not much!"),
    F("a41", "D", "B2-C2", "yn", "act skill !place", "Should schools teach children to {vp}? | Should children learn to {vp} at school?", "Yes, definitely. | Maybe as an option. | No, there's no need."),
    F("a42", "D", "B1-C2", "open", "act", "How would you explain {np} to someone who has never done it? | How would you describe {np} to a complete beginner?", "It's simple, really. | It's hard to explain! | You just have to try it."),
    F("a43", "D", "B2-C2", "ch", "act", "Has technology made {np} better or worse? | Is {np} better or worse because of modern technology?", "Better. | Worse. | A bit of both.", opts="better|worse"),
    F("a44", "O", "B1-C2", "yn", "act fun", "If you had a whole free day, would you spend it {np}? | Would you spend a whole free day {np}?", "Yes, all day! | Maybe part of it. | No way.", tense="future"),
    F("a45", "O", "A2-B2", "open", "act gear", "What do you wear when you {vp}? | What clothes do you wear to {vp}?", "Comfortable clothes. | Sports clothes. | Anything!"),
    F("a46", "Y", "A2-B2", "yn", "act !chore", "Did you {vp} when you were a child? | Did you {vp} much as a kid?", "Yes, all the time. | Sometimes. | No, never.", tense="past"),
    F("a47", "Y", "A2-B2", "open", "act", "What happened the last time you {vped}? | How did it go the last time you {vped}?", "It was great. | Nothing special. | I had a small problem.", tense="past"),
    F("a48", "O", "B1-C2", "yn", "act chore", "Do you ever {vp} even when you don't feel like it? | Do you {vp} even on days when you don't want to?", "Yes, often. | Sometimes. | Never!"),
    F("a49", "Y", "B1-C2", "open", "act skill", "What's your secret for {np} well? | Do you have any tricks for {np}?", "Practice a lot. | Stay calm. | I don't have one."),
    F("a50", "A", "A1-A2", "yn", "act skill", "Can you {vp}? | Do you know how to {vp}?", "Yes, I can. | A little. | No, I can't."),
    F("a51", "O", "A1-A2", "yn", "act !chore", "Do your friends {vp}? | Do any of your friends {vp}?", "Yes, some of them. | My best friend does. | No, they don't."),
    F("a52", "Y", "A1-B1", "open", "act", "What day do you usually {vp}? | Which day of the week do you usually {vp}?", "On Saturdays. | On Mondays. | Any day."),
    F("a53", "O", "B1-C2", "open", "act gear", "How expensive is it to {vp} where you live? | How much does it cost to {vp} where you live?", "It's free! | Not too much. | It's quite expensive."),
    F("a54", "N", "A2-C2", "yn", "act fun/chore/skill", "Is there anything you don't like about {np}? | Is there a part of {np} you don't enjoy?", "Yes, it's tiring. | Not really. | Sometimes it's boring."),
    F("a55", "D", "B2-C2", "ch", "act !chore", "Do you think {np} will become more popular or less popular?", "More popular. | Less popular. | About the same.", opts="more popular|less popular", tense="future"),
    F("a56", "Y", "A2-C2", "open", "act skill fun", "Who's the best person you know at {np}? | Do you know someone who's really good at {np}?", "My uncle. | My teacher. | I don't know anyone."),
    F("a57", "D", "B1-C2", "open", "act place", "If you could {vp} anywhere in the world, where would it be? | What would be your dream place to {vp}?", "In Japan. | By the sea. | In the mountains.", tense="future"),
    F("a58", "O", "A2-B2", "ch", "act", "Do you {vp} more or less than before? | Compared to a few years ago, do you {vp} more or less?", "More. | Less. | About the same.", opts="more|less"),
    F("a59", "O", "B1-C2", "open", "act", "What do you think about while you're {np}? | Where does your mind go when you're {np}?", "Nothing at all! | My work. | My plans for the day."),
    F("a60", "N", "B1-C2", "open", "act chore", "What would make {np} easier? | What would make {np} less of a chore?", "A good routine. | Some help. | Good music."),
    F("a62", "D", "B2-C2", "open", "act chore", "Why do so many people put off {np}? | Why is {np} so easy to put off?", "It's boring. | We're busy. | There's always tomorrow!"),
    F("a63", "Y", "A2-B2", "open", "act chore skill", "Who taught you how to {vp}? | Who showed you how to {vp}?", "My mother. | I learned by myself. | A friend.", tense="past"),
    F("a64", "O", "A2-C2", "yn", "act chore", "Do you share {np} with anyone? | Does anyone help you with {np}?", "Yes, my partner. | Sometimes. | No, I do it alone."),
    F("a65", "D", "B1-C2", "yn", "act soc", "Is {np} a good way to make friends? | Is {np} a good way to meet new people?", "Yes, definitely. | Sometimes. | Not really."),
    # ------------------------------------------------------------------ things, places, ideas (no act)
    F("t01", "E", "A1-B1", "yn", "!act !neg !idea", "Do you like {np}? | Are you a fan of {np}?", "Yes, a lot! | {TheyRe} OK. | No, not really."),
    F("t02", "E", "A1-B2", "open", "!act !neg", "What do you think about {np}? | How do you feel about {np}?", "I like {them}. | {TheyRe} OK. | I don't care about {them}."),
    F("t03", "E", "A2-B2", "yn", "!act !neg", "{Be} {np} important to you? | {Do} {np} matter much to you?", "Yes, very. | A little. | Not really."),
    F("t04", "E", "A1-B1", "yn", "!act pl place", "Are there many {np} near your home? | Are there a lot of {np} where you live?", "Yes, lots. | A few. | No, not really."),
    F("t05", "E", "A2-C2", "open", "!act", "What comes to mind when you think of {np}? | What's the first thing you think of when you hear about {np}?", "My childhood. | Money. | Fun times."),
    F("t06", "E", "A1-B1", "yn", "!act use", "Do you use {np} every day? | Do you use {np} a lot?", "Yes, every day. | Sometimes. | No, never."),
    F("t07", "E", "A1-B2", "open", "!act pl place", "How often do you go to {np}? | How many times a year do you go to {np}?", "Every week. | A few times a year. | Hardly ever."),
    F("t08", "Y", "A1-B1", "open", "!act !neg !idea", "What's your favorite thing about {np}? | What do you like most about {np}?", "{TheyRe} fun. | {TheyRe} useful. | {TheyRe} relaxing."),
    F("t09", "Y", "A2-B2", "open", "!act !neg !place", "How did you get interested in {np}? | When did you first become interested in {np}?", "As a child. | A few years ago. | Through a friend.", tense="past"),
    F("t10", "Y", "A1-B1", "open", "!act use", "How often do you use {np}? | How many times a week do you use {np}?", "Every day. | Once a week. | Rarely."),
    F("t11", "Y", "A2-C2", "open", "!act buy", "How much do you usually spend on {np}? | How much money do you spend on {np} each month?", "Not much. | Quite a lot. | Too much!"),
    F("t12", "Y", "A2-B2", "open", "!act buy", "Where do you usually buy {np}? | Where's the best place to buy {np}?", "Online. | At the mall. | At a small local shop."),
    F("t13", "Y", "A2-C2", "open", "!act", "Who do you usually talk to about {np}? | Who do you like talking to about {np}?", "My friends. | My family. | No one, really."),
    F("t14", "O", "B1-C2", "open", "!act !neg", "What makes {np} so popular, do you think? | Why do you think so many people care about {np}?", "{TheyRe} convenient. | {TheyRe} fun. | Social media!"),
    F("t15", "N", "A2-C2", "open", "!act !neg", "What don't you like about {np}? | What puts you off {np}?", "{TheyRe} boring. | {TheyRe} too expensive. | I just don't care."),
    F("t16", "N", "A2-B2", "yn", "!act !neg", "Has anyone ever tried to get you interested in {np}? | Has a friend ever tried to change your mind about {np}?", "Yes, my friend. | Not really. | Many times!", tense="past"),
    F("t17", "N", "B1-C2", "open", "!act !neg", "What would change your mind about {np}? | Could anything make you like {np} more?", "A good experience. | Nothing! | A friend's advice."),
    F("t18", "O", "A1-B1", "yn", "!act buy", "{Be} {np} expensive in your country? | {Do} {np} cost a lot where you live?", "Yes, very. | Not really. | It depends."),
    F("t19", "O", "A2-B2", "yn", "!act !neg", "{Be} {np} popular with young people? | {Do} young people care about {np}?", "Yes, very. | Some of them. | Not really."),
    F("t20", "O", "A2-B2", "ch", "!act !neg", "{Be} {np} better now or in the past? | Do you think {np} {be} better now or in the past?", "Now. | In the past. | About the same.", opts="now|in the past"),
    F("t21", "O", "B1-C2", "open", "!act", "How {have} {np} changed since you were a child? | What's changed about {np} in the last ten years?", "A lot. | Not much. | {TheyRe} very different now."),
    F("t22", "D", "B1-C2", "open", "!act", "How do you think {np} will change in the future?", "Very different. | About the same. | It's hard to say.", tense="future"),
    F("t23", "O", "A2-C2", "open", "!act !neg", "What's good and bad about {np}? | What are the pros and cons of {np}?", "There are more pros. | More cons, I think. | It's a mix."),
    F("t24", "D", "B2-C2", "ch", "!act !neg", "{Do} {np} make life better or worse? | Overall, {do} {np} make our lives better or worse?", "Better. | Worse. | Both, really.", opts="better|worse"),
    F("t25", "D", "B1-C2", "open", "!act place", "What would you tell a visitor about {np} in your country? | How would you describe {np} in your country to a tourist?", "{TheyRe} great. | {TheyRe} very busy. | Go early!"),
    F("t26", "O", "A2-C2", "yn", "!act use", "Could you live without {np}? | Would your life be very different without {np}?", "Yes, easily. | Maybe. | No way!"),
    F("t27", "D", "B2-C2", "open", "!act idea", "Should the government do more about {np}? | What role should governments play when it comes to {np}?", "Yes, definitely. | It's not their job. | A little more."),
    F("t28", "D", "B2-C2", "open", "!act idea", "Why do people disagree so much about {np}? | What makes {np} such a hot topic?", "Money. | Different values. | Social media."),
    F("t29", "O", "B1-C2", "open", "!act", "How do older people feel about {np}? | What do older people in your family think about {np}?", "They love {them}. | They don't understand {them}. | The same as me."),
    F("t30", "Y", "A2-B2", "open", "!act use", "Who uses {np} the most in your family? | Who in your family uses {np} the most?", "My sister. | My dad. | Me!"),
    F("t31", "D", "B1-C2", "open", "!act !neg", "What's one thing you'd change about {np}? | If you could improve {np}, what would you do?", "Make {them} cheaper. | Make {them} easier. | Nothing."),
    F("t32", "D", "B2-C2", "yn", "!act use", "Are we too dependent on {np}? | Do people depend too much on {np} these days?", "Yes, definitely. | Maybe a little. | No, I don't think so."),
    F("t33", "D", "B1-C2", "open", "!act", "What's the best advice you've heard about {np}? | What advice would you give a young person about {np}?", "Take your time. | Ask an expert. | I can't think of any."),
    F("t34", "E", "A1-B2", "yn", "!act neg", "{Be} {np} a problem where you live? | Do you have to deal with {np} often?", "Yes, all the time. | Sometimes. | Not really."),
    F("t35", "Y", "A2-C2", "open", "!act neg", "How do you deal with {np}? | What do you do about {np}?", "I try to stay calm. | I avoid {them}. | I just accept {them}."),
    F("t36", "O", "B1-C2", "open", "!act neg", "What causes {np}, in your opinion? | Why do you think {np} {happen}?", "Bad planning. | Too many people. | I'm not sure."),
    F("t37", "D", "B2-C2", "open", "!act neg", "What could be done to reduce {np}? | What would help to reduce {np}?", "Better planning. | Education. | I'm not sure."),
    F("t38", "Y", "A2-B2", "open", "!act neg", "When was the last time you had to deal with {np}? | When did you last have a problem with {np}?", "Yesterday. | Last week. | I can't remember.", tense="past"),
    F("t39", "O", "B1-C2", "ch", "!act neg", "{Have} {np} gotten better or worse recently? | Lately, {have} {np} gotten better or worse?", "Better. | Worse. | About the same.", opts="better|worse"),
    F("t40", "N", "A2-C2", "yn", "!act neg", "{Do} {np} make you stressed? | Do you get stressed about {np}?", "Yes, very. | A little. | No, not at all."),
    F("t41", "D", "B1-C2", "open", "!act neg", "What advice would you give someone who is struggling with {np}? | How would you help a friend who is struggling with {np}?", "Talk to someone. | Take it step by step. | Be patient."),
    F("t42", "O", "A2-B2", "open", "!act pl place", "What's the best {np_sg} you've been to? | Which of the {np} you've visited did you like best?", "One in my city. | One I visited on holiday. | I can't choose."),
    F("t43", "Y", "A2-C2", "open", "!act place", "What do you usually do when you go to {np}? | What's the first thing you do at {np}?", "I look around. | I meet friends. | I relax."),
    F("t44", "O", "A1-B1", "ch", "!act pl place", "Do you prefer big {np} or small ones? | Are big {np} better than small ones, or the other way round?", "Big ones. | Small ones. | It depends.", opts="big|small"),
    F("t45", "O", "A2-C2", "ch", "!act buy", "Do you buy {np} online or in shops? | Is it better to buy {np} online or in shops?", "Online. | In shops. | Both.", opts="online|in shops"),
    F("t46", "D", "B1-C2", "open", "!act buy", "How do you decide which {np} to buy? | What do you look at before you buy {np}?", "The price. | Reviews online. | The brand."),
    F("t47", "Y", "A2-B2", "open", "!act buy", "When was the last time you bought {np}? | When did you last buy {np}?", "Last week. | A month ago. | I can't remember.", tense="past"),
    F("t48", "O", "A2-C2", "open", "!act use", "What do you mostly use {np} for? | What's the main thing you use {np} for?", "For work. | For fun. | To talk to people."),
    F("t49", "D", "B2-C2", "open", "!act idea", "How does {np} affect young people? | What effect do you think {np} has on young people?", "A big effect. | Not much. | It depends on the person."),
    F("t50", "O", "B1-C2", "yn", "!act idea", "Do people in your country talk about {np} a lot? | Is {np} discussed much in your country?", "Yes, all the time. | Sometimes. | Not really."),
    F("t51", "E", "A2-C2", "open", "!act idea", "What's your opinion on {np}? | Where do you stand on {np}?", "I'm for it. | I'm against it. | I'm not sure yet."),
    F("t52", "D", "C1-C2", "open", "!act idea", "How has your view of {np} changed over the years? | Have you always thought the same way about {np}?", "It's changed a lot. | Not much. | I've become more open."),
    F("t53", "O", "A2-B2", "yn", "!act !neg !idea !use !buy", "Did you like {np} when you were a child? | Did you like {np} as a kid?", "Yes, a lot. | Not really. | I don't remember.", tense="past"),
    F("t54", "Y", "B1-C2", "open", "!act !neg", "What's a good memory you have connected to {np}? | Can you share a happy memory connected to {np}?", "Yes, from my childhood. | A fun day with friends. | Nothing special.", tense="past"),
    # ------------------------------------------------------------------ any subtopic
    F("g01", "O", "A2-C2", "open", "!chore", "What do you think will happen with {np} in the future? | What's the future of {np}, do you think?", "Big changes. | Not much will change. | Who knows?", tense="future"),
    F("g02", "D", "B2-C2", "open", "!act", "What would the world be like without {np}? | Imagine a world without {np}. What would be different?", "Very different. | A bit boring. | Better, maybe!"),
    F("g03", "O", "B1-C2", "yn", "!chore", "{Be} {np} different in your country compared to other countries? | {Be} {np} in your country very different from other places?", "Yes, very different. | A little. | It's the same everywhere."),
    F("g04", "O", "A2-C2", "open", "!act", "What's one interesting fact you know about {np}? | Do you know any interesting facts about {np}?", "Not really. | Yes, one! | Let me think..."),
    F("g05", "D", "B2-C2", "open", "!chore", "What do most people misunderstand about {np}? | What's a common myth about {np}?", "Lots of things. | That it's simple. | I'm not sure."),
    F("g06", "O", "A2-B2", "open", "!chore", "Who in your life knows the most about {np}? | Who would you ask for help with {np}?", "My best friend. | My parents. | The internet!"),
    F("g07", "D", "B2-C2", "open", "", "If you wrote a short article about {np}, what would it say? | If you had to give a talk about {np}, what would you focus on?", "The good side. | The problems. | My own story."),
    F("g08", "O", "B1-C2", "ch", "!neg", "{Be} {np} more important for young people or for older people? | Who cares more about {np}, young people or older people?", "Young people. | Older people. | Everyone.", opts="young people|older people"),
    F("g09", "D", "C1-C2", "open", "", "Which three words best describe {np} for you? | How would you sum up {np} in three words?", "Fun, useful, expensive. | Hard but important. | Let me think..."),
    F("g10", "O", "B1-C2", "open", "", "{Have} {np} become more or less important in your life? | How has the role of {np} in your life changed?", "More important. | Less important. | About the same."),
]


def singular(np):
    """Singular of a plural noun phrase's last word ("art galleries" -> "art gallery")."""
    head, _, last = np.rpartition(" ")
    if last.endswith("ies"): last = last[:-3] + "y"
    elif last.endswith(("ches", "shes", "sses", "xes", "uses")): last = last[:-2]
    elif last.endswith("s") and not last.endswith("ss"): last = last[:-1]
    return (head + " " + last).strip()


# Abstract qualities ("confidence"): no "Do you like ...?" / "popular" / "interested in" frames.
ABS_EXCLUDE = {"t01", "t08", "t09", "t14", "t15", "t16", "t17", "t19", "t20", "t23", "t27", "t31", "t53", "t54"}


def slots_for(spec):
    np, pl = spec["np"], "pl" in spec["flags"]
    s = {
        "np": np, "Np": np[0].upper() + np[1:],
        "be": "are" if pl else "is", "Be": "Are" if pl else "Is",
        "do": "do" if pl else "does", "Do": "Do" if pl else "Does",
        "have": "have" if pl else "has", "Have": "Have" if pl else "Has",
        "them": "them" if pl else "it", "theywere": "they were" if pl else "it was",
        "TheyRe": "They're" if pl else "It's", "happen": "happen" if pl else "happens",
        "np_sg": singular(np),
    }
    if "act" in spec["flags"]:
        s["vp"], s["vped"] = spec["vp"], spec["vped"]
    return s


def render(text, slots):
    out = re.sub(r"\{(\w+)\}", lambda m: slots[m.group(1)], text)
    if "{" in out or "}" in out:
        raise ValueError(f"unfilled slot in {text!r}")
    return out


def applies(frame, spec):
    flags = set(spec["flags"]) | ({"act"} if spec.get("vp") else set())
    for r in frame.req:
        if "/" in r:
            if not flags & set(r.split("/")): return False
        elif r.startswith("!"):
            if r[1:] in flags: return False
        elif r not in flags:
            return False
    if "abs" in flags and frame.key in ABS_EXCLUDE: return False
    return True


ROLE_PLAN = [("E", 3), ("Y", 5), ("N", 3), ("O", 5), ("D", 3), ("A", 1)]


def build_topic(topic, specs, usage, rng):
    scenarios, questions = [], []
    for spec in specs:
        sid = f"{topic}.x.{spec['id']}"
        cands = [f for f in FRAMES if applies(f, spec)]
        by_role = {}
        for f in cands:
            by_role.setdefault(f.role, []).append(f)
        chosen = []
        for role, k in ROLE_PLAN:
            pool = sorted(by_role.get(role, []), key=lambda f: (usage.get(f.key, 0), rng.random()))
            for f in pool[:k]:
                chosen.append(f)
        rest = sorted((f for f in cands if f not in chosen), key=lambda f: (usage.get(f.key, 0), rng.random()))
        chosen += rest[: max(0, PER_SCENARIO - len(chosen))]
        chosen = chosen[:PER_SCENARIO]
        for f in chosen:
            usage[f.key] = usage.get(f.key, 0) + 1
        slots = slots_for(spec)
        ids = [f"{sid}.{f.key}" for f in chosen]
        role_ids = {}
        for f, qid in zip(chosen, ids):
            role_ids.setdefault(f.role, []).append(qid)
        for i, (f, qid) in enumerate(zip(chosen, ids)):
            q = {"id": qid, "lv": f.lv, "type": TYPES[f.typ], "t": [render(t, slots) for t in f.texts],
                 "s": [render(s, slots) for s in f.sugg]}
            chain = [x for x in ids[i + 1:i + 3]]
            n = {}
            if f.typ == "yn" and f.role == "E":  # interest / experience: branch on the answer
                yes = [x for x in role_ids.get("Y", []) if x != qid][:2]
                no = [x for x in role_ids.get("N", []) if x != qid][:2]
                if yes: n["yes"] = yes
                if no: n["no"] = no
            extra = [x for x in role_ids.get("O", []) + role_ids.get("D", []) if x != qid and x not in chain]
            if extra:
                chain.append(extra[(i * 7) % len(extra)])
            if chain: n["any"] = chain
            if topic == "smalltalk":
                # smalltalk is a one-step warm-up: entries fan out to the others, which end the chain
                n = {}
                if f.role == "E":
                    entry_ids = [x for g, x in zip(chosen, ids) if g.role == "E"]
                    k = entry_ids.index(qid)
                    n["any"] = [x for j, x in enumerate(y for g, y in zip(chosen, ids) if g.role != "E") if j % len(entry_ids) == k]
            if n: q["n"] = n
            q["kw"] = spec["kw"]
            if f.opts: q["opts"] = [render(o, slots) for o in f.opts]
            if f.tense != "present": q["tense"] = f.tense
            questions.append(q)
        entries = [qid for f, qid in zip(chosen, ids) if f.role == "E"] or ids[:2]
        scenarios.append({"id": sid, "title": spec["title"], "lv": "A1-C2", "entry": entries, "w": 1.0})
    return scenarios, questions


def main():
    usage, rng = {}, random.Random(20261208)
    total_q = total_s = 0
    for topic, specs in SPECS.items():
        path = QDIR / f"{topic}.json"
        data = json.loads(path.read_text(encoding="utf-8"))
        prefix = f"{topic}.x."
        data["scenarios"] = [s for s in data["scenarios"] if not s["id"].startswith(prefix)]
        data["questions"] = [q for q in data["questions"] if not q["id"].startswith(prefix)]
        sc, qs = build_topic(topic, specs, usage, rng)
        data["scenarios"] += sc
        data["questions"] += qs
        with open(path, "w", encoding="utf-8", newline="\n") as f:
            json.dump(data, f, ensure_ascii=False, indent=1)
            f.write("\n")
        total_q += len(qs); total_s += len(sc)
        print(f"{topic}: +{len(sc)} scenarios, +{len(qs)} questions")
    print(f"generated {total_s} scenarios, {total_q} questions; frame use min/max "
          f"{min(usage.values())}/{max(usage.values())} over {len(usage)} frames")


if __name__ == "__main__":
    main()
