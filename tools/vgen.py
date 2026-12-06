"""Authoring script for app/src/main/assets/content/vocabulary.json (not shipped).

Run:  python tools/vgen.py     (writes vocabulary.json, then validates it with tools/check_vocab.py)

One line per word:  LEVEL | word | pos | definition | example [| synonym, synonym]
- definition: lowercase fragment without final punctuation; templates say '"{word}" means {definition}.'
- example: a complete sentence that uses the word (any inflection).
- word: base form (lookup is lemma-based); unique across all topics.
Topic "general" is used for free conversation.
"""
import json
import os
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "app", "src", "main", "assets", "content", "vocabulary.json")

DATA = {
"general": """
A1|happy|adjective|feeling good and pleased|I am happy to see you.|glad
A1|tired|adjective|needing rest or sleep|I am tired after work.|sleepy
A1|favorite|adjective|liked more than all the others|Blue is my favorite color.
A1|often|adverb|many times|I often drink tea in the morning.|frequently
A2|usually|adverb|in most cases or most of the time|I usually get up at seven.|normally
A2|enjoy|verb|to like doing something very much|I enjoy talking with friends.
A2|interesting|adjective|making you want to know more|This book is very interesting.
A2|plan|noun|something you have decided to do in the future|What are your plans for the weekend?
B1|actually|adverb|in fact, used to add something true or surprising|I actually prefer tea to coffee.|in fact
B1|experience|noun|something that happens to you and affects you|Traveling alone was a great experience.
B1|opinion|noun|what you think or believe about something|In my opinion, the movie was too long.|view
B1|recommend|verb|to suggest that something is good|Can you recommend a good restaurant?|suggest
B2|nevertheless|adverb|in spite of what has just been said|It was raining; nevertheless, we went out.|however
B2|appreciate|verb|to be grateful for something|I really appreciate your help.
B2|point of view|phrase|a particular way of thinking about something|From my point of view, it's a good idea.|perspective
B2|look forward to|phrasal verb|to feel happy about something that is going to happen|I'm looking forward to the holidays.
C1|nuance|noun|a very small difference in meaning or feeling|Learners often miss the nuances of a language.|subtlety
C1|by and large|idiom|in general, when everything is considered|By and large, people here are very friendly.|on the whole
C1|tentative|adjective|not certain or not fully decided|We made a tentative plan to meet on Friday.
C1|reluctant|adjective|not willing to do something|He was reluctant to talk about his past.|unwilling
C2|ubiquitous|adjective|seeming to be everywhere|Smartphones have become ubiquitous.|omnipresent
C2|serendipity|noun|finding something good by chance|Meeting my best friend was pure serendipity.
C2|quintessential|adjective|being the most typical example of something|Pho is the quintessential Vietnamese dish.
C2|ephemeral|adjective|lasting for a very short time|Fame on social media is often ephemeral.|fleeting
""",
"daily_life": """
A1|breakfast|noun|the first meal of the day|I have bread and eggs for breakfast.
A1|wake up|phrasal verb|to stop sleeping|I wake up at six every day.
A1|shower|noun|washing your body while standing under water|I take a shower every morning.
A1|bedtime|noun|the time when you usually go to bed|My bedtime is eleven o'clock.
A2|routine|noun|the usual things you do every day in the same order|My morning routine is very simple.|habit
A2|commute|verb|to travel to and from work or school regularly|I commute to work by bus.
A2|chore|noun|a small job you do regularly at home|Washing the dishes is my least favorite chore.|housework
A2|get dressed|phrase|to put on your clothes|I get dressed after breakfast.
B1|oversleep|verb|to sleep longer than you planned|If I oversleep, I miss the bus.
B1|rush hour|noun|the busy time when people travel to and from work|The traffic is terrible during rush hour.
B1|tidy up|phrasal verb|to make a place clean and neat|I tidy up my room on Sundays.
B1|errand|noun|a short trip to do or buy something|I have some errands to run this afternoon.
B2|night owl|idiom|a person who likes to stay up late|I'm a night owl, so I work best at night.
B2|hectic|adjective|very busy and full of activity|I had a hectic day at work.|frantic
B2|unwind|verb|to relax after work or stress|I unwind by listening to music.|relax
B2|run late|phrase|to be behind schedule|Sorry, I'm running late this morning.
C1|monotonous|adjective|boring because it never changes|My old job was very monotonous.|repetitive
C1|juggle|verb|to manage several activities at the same time|She juggles work, study and family.
C1|work-life balance|noun|a healthy division of time between work and personal life|A good work-life balance is important.
C1|wind down|phrasal verb|to relax gradually at the end of the day|I read a book to wind down before bed.
C2|humdrum|adjective|boring and ordinary|He wanted to escape his humdrum life.|mundane
C2|circadian rhythm|noun|the natural daily cycle of your body|Night shifts can disrupt your circadian rhythm.
C2|quotidian|adjective|ordinary and happening every day|The novel describes quotidian life in a small town.
C2|habitual|adjective|done often, as a habit|His habitual lateness annoyed his boss.
""",
"family": """
A1|parent|noun|a mother or a father|My parents live in the countryside.
A1|brother|noun|a boy or man who has the same parents as you|My brother is two years older than me.
A1|sister|noun|a girl or woman who has the same parents as you|My sister is a nurse.
A1|grandmother|noun|the mother of your mother or father|My grandmother makes great soup.|grandma
A2|cousin|noun|the child of your aunt or uncle|My cousin lives in Da Nang.
A2|only child|noun|a person with no brothers or sisters|I'm an only child.
A2|get along|phrasal verb|to have a friendly relationship|I get along well with my sister.
A2|grow up|phrasal verb|to change from a child to an adult|I grew up in a small town.
B1|sibling|noun|a brother or sister|Do you have any siblings?
B1|relative|noun|a member of your family|We visit our relatives during Tet.
B1|raise|verb|to take care of a child until they are an adult|My grandparents raised me.|bring up
B1|take after|phrasal verb|to look or behave like an older family member|I take after my father.|resemble
B2|upbringing|noun|the way a child is cared for and taught|She had a strict upbringing.
B2|extended family|noun|a family including aunts, uncles, grandparents and cousins|My extended family meets every year.
B2|household|noun|all the people who live together in one home|There are five people in my household.
B2|look up to|phrasal verb|to admire and respect someone|I've always looked up to my mother.|admire
C1|generation gap|noun|differences in ideas between young and older people|There is a big generation gap in my family.
C1|sibling rivalry|noun|competition between brothers and sisters|There was some sibling rivalry when we were kids.
C1|close-knit|adjective|having strong relationships and supporting each other|We are a close-knit family.
C1|dote on|phrasal verb|to love someone very much and show it|My grandparents dote on their grandchildren.
C2|kinship|noun|a family relationship or close connection|Kinship is very important in our culture.
C2|filial|adjective|relating to the duty of a son or daughter|Filial respect is a traditional value.
C2|lineage|noun|the line of people from whom you are descended|She can trace her lineage back 300 years.|ancestry
C2|matriarch|noun|a woman who leads a family|My grandmother is the matriarch of our family.
""",
"friends": """
A1|friend|noun|a person you know well and like|She is my best friend.
A1|together|adverb|with each other|We often study together.
A1|meet|verb|to see and talk with someone|I meet my friends on Saturday.
A1|party|noun|a social event with food, music and friends|We had a party for her birthday.
A2|hang out|phrasal verb|to spend time with friends in a relaxed way|We hang out at the cafe after class.
A2|classmate|noun|a person in the same class as you|My classmates are very friendly.
A2|invite|verb|to ask someone to come to an event|She invited me to her party.
A2|trust|verb|to believe that someone is honest and good|I trust my best friend completely.
B1|make friends|phrase|to start a friendship with someone|It's easy to make friends at university.
B1|keep in touch|phrase|to continue to talk or write to someone|We keep in touch online.|stay in contact
B1|loyal|adjective|always supporting your friends|A good friend is loyal.|faithful
B1|catch up|phrasal verb|to talk about what has happened since you last met|Let's meet for coffee and catch up.
B2|acquaintance|noun|a person you know a little but not well|He's an acquaintance, not a close friend.
B2|fall out|phrasal verb|to stop being friends after an argument|We fell out over something silly.
B2|have a lot in common|phrase|to share many interests or opinions|My best friend and I have a lot in common.
B2|reliable|adjective|someone you can depend on|She is a very reliable friend.|dependable
C1|drift apart|phrasal verb|to slowly become less close|We drifted apart after high school.
C1|confide in|phrasal verb|to tell someone your secrets|I confide in my sister about everything.
C1|camaraderie|noun|friendship and trust among a group|There was great camaraderie in our team.
C1|companionship|noun|the good feeling of being with friends|Older people often need companionship.
C2|kindred spirit|idiom|a person with the same feelings and ideas as you|We were kindred spirits from the first day.
C2|fair-weather friend|idiom|a friend who disappears when you have problems|He turned out to be a fair-weather friend.
C2|rapport|noun|a friendly relationship with good understanding|She quickly built a rapport with her new colleagues.
C2|platonic|adjective|friendly but not romantic|Their relationship is purely platonic.
""",
"work": """
A1|job|noun|the work you do to earn money|I like my job very much.
A1|office|noun|a room or building where people work|My office is near the river.
A1|boss|noun|the person who is in charge of you at work|My boss is very kind.|manager
A1|busy|adjective|having a lot of things to do|I am very busy this week.
A2|colleague|noun|a person you work with|My colleagues are friendly.|coworker
A2|salary|noun|the money you get for your job every month|He wants a higher salary.|pay
A2|meeting|noun|a time when people come together to discuss something|We have a meeting every Monday.
A2|deadline|noun|the time by which a job must be finished|The deadline is on Friday.
B1|promotion|noun|a move to a higher position at work|She got a promotion last year.
B1|overtime|noun|time you work after your normal hours|I worked overtime yesterday.
B1|responsible for|phrase|having the job of looking after something|I'm responsible for the company's website.|in charge of
B1|remote work|noun|working from home or another place outside the office|Remote work is popular now.
B2|workload|noun|the amount of work a person has to do|My workload is too heavy this month.
B2|burnout|noun|being extremely tired because of too much work|Long hours can lead to burnout.|exhaustion
B2|career path|noun|the series of jobs in a person's working life|I'm thinking about my career path.
B2|delegate|verb|to give part of your work to someone else|A good manager knows how to delegate.
C1|job satisfaction|noun|how happy a person is with their job|Job satisfaction is more important than money.
C1|meticulous|adjective|very careful about small details|She is meticulous in her work.|thorough
C1|incentive|noun|something that encourages people to work harder|The company offers bonuses as an incentive.
C1|climb the career ladder|idiom|to move up to better positions over time|He climbed the career ladder quickly.
C2|sinecure|noun|a job that pays well but needs little work|His position was almost a sinecure.
C2|glass ceiling|idiom|an invisible barrier that stops some people from getting top jobs|She broke through the glass ceiling.
C2|indispensable|adjective|too important to be without|She has become indispensable to the team.|essential
C2|entrepreneurial|adjective|good at starting and running businesses|He has an entrepreneurial spirit.
""",
"business": """
A1|company|noun|a business that sells things or services|She works for a big company.|firm
A1|customer|noun|a person who buys things from a shop or business|The customer is always right.|client
A1|sell|verb|to give something to someone for money|They sell coffee and cakes.
A1|price|noun|the amount of money something costs|The price is too high.|cost
A2|product|noun|something that is made to be sold|This is our newest product.
A2|profit|noun|money you make after paying all costs|The company made a big profit this year.
A2|market|noun|the people who might buy something|There is a big market for electric cars.
A2|advertise|verb|to tell people about a product to make them buy it|They advertise on social media.
B1|competitor|noun|a company that sells the same things as another|Our main competitor is cheaper.|rival
B1|negotiate|verb|to discuss something to reach an agreement|We negotiated a better price.
B1|brand|noun|the name of a product made by a company|Which brand of phone do you use?
B1|launch|verb|to start selling a new product|They launched a new app last month.
B2|revenue|noun|the money a business receives from sales|Revenue increased by ten percent.|income
B2|startup|noun|a new small company|He works at a tech startup.
B2|target audience|noun|the group of people a product is made for|Our target audience is young people.
B2|break even|phrasal verb|to earn as much money as you spend|The shop broke even in its first year.
C1|stakeholder|noun|a person with an interest in a business|We must listen to all our stakeholders.
C1|merger|noun|when two companies join together|The merger created the biggest bank in the country.
C1|leverage|verb|to use something to get the best result|We can leverage our experience in Asia.
C1|cutting-edge|adjective|very modern and advanced|They use cutting-edge technology.|state-of-the-art
C2|conglomerate|noun|a large company made of many different businesses|The conglomerate owns hotels and airlines.
C2|due diligence|noun|careful research before a business decision|We did our due diligence before investing.
C2|paradigm shift|noun|a complete change in the usual way of doing something|AI is causing a paradigm shift in business.
C2|lucrative|adjective|producing a lot of money|It's a very lucrative business.|profitable
""",
"shopping": """
A1|buy|verb|to get something by paying money|I want to buy a new bag.|purchase
A1|cheap|adjective|not costing much money|These shoes are very cheap.|inexpensive
A1|expensive|adjective|costing a lot of money|This phone is too expensive.|pricey
A1|shop|noun|a place where you can buy things|There is a small shop near my house.|store
A2|sale|noun|a time when things are sold at lower prices|I bought this jacket in a sale.
A2|try on|phrasal verb|to put on clothes to see if they fit|Can I try on this shirt?
A2|receipt|noun|a paper that shows what you bought|Keep the receipt in case you need it.
A2|size|noun|how big or small clothes or shoes are|What size do you wear?
B1|bargain|noun|something bought for less than its usual price|This dress was a real bargain.|good deal
B1|refund|noun|money given back when you return something|I asked for a refund.
B1|window-shopping|noun|looking at things in shops without buying|We went window-shopping at the mall.
B1|afford|verb|to have enough money to buy something|I can't afford a new car.
B2|impulse buy|noun|something you buy suddenly without planning|These sunglasses were an impulse buy.
B2|haggle|verb|to argue about the price of something|You can haggle at the night market.|bargain
B2|second-hand|adjective|owned by someone else before|I bought a second-hand bike.|used
B2|splurge|verb|to spend a lot of money on something you enjoy|I splurged on a nice watch.
C1|consumerism|noun|the idea that buying more things is good|Consumerism is growing in big cities.
C1|rip-off|noun|something that costs much more than it should|That restaurant was a total rip-off.
C1|shop around|phrasal verb|to compare prices in different shops|It's worth shopping around for a laptop.
C1|retail therapy|idiom|shopping to make yourself feel better|After a hard week, I needed some retail therapy.
C2|frugal|adjective|careful not to spend much money|My grandparents are very frugal.|thrifty
C2|extravagant|adjective|spending too much money|Buying a second car seemed extravagant.
C2|conspicuous consumption|noun|buying expensive things to show your wealth|Luxury cars are a form of conspicuous consumption.
C2|discerning|adjective|able to judge quality well|Discerning shoppers read the reviews first.
""",
"restaurants": """
A1|menu|noun|a list of the food you can order|Can I see the menu, please?
A1|order|verb|to ask for food or drink in a restaurant|I'd like to order a coffee.
A1|delicious|adjective|tasting very good|This soup is delicious!|tasty
A1|waiter|noun|a person who brings food in a restaurant|The waiter was very polite.|server
A2|bill|noun|a paper showing how much you must pay for a meal|Can we have the bill, please?|check
A2|dessert|noun|sweet food eaten at the end of a meal|We had ice cream for dessert.
A2|spicy|adjective|having a hot, strong taste|I love spicy food.|hot
A2|book a table|phrase|to reserve a place at a restaurant|I booked a table for two.|reserve
B1|recipe|noun|instructions for cooking a dish|Can you give me the recipe for this cake?
B1|takeaway|noun|food you buy at a restaurant and eat somewhere else|Let's get a takeaway tonight.|takeout
B1|portion|noun|the amount of food for one person|The portions here are huge.|serving
B1|vegetarian|adjective|without meat or fish|Do you have any vegetarian dishes?
B2|cuisine|noun|a style of cooking from a country or region|I love Thai cuisine.
B2|mouth-watering|adjective|looking or smelling so good that you want to eat it|There was a mouth-watering smell from the kitchen.
B2|bland|adjective|without much flavor|The soup was a bit bland.|tasteless
B2|tip|noun|extra money you give to a waiter|In some countries you leave a tip.
C1|savory|adjective|salty or spicy rather than sweet|I prefer savory snacks to sweet ones.
C1|culinary|adjective|relating to cooking|She has amazing culinary skills.
C1|eat out|phrasal verb|to have a meal in a restaurant|We eat out once a week.|dine out
C1|signature dish|noun|the most famous dish of a chef or restaurant|Pho is the signature dish here.
C2|gastronomy|noun|the art and science of good food|Lyon is famous for its gastronomy.
C2|palate|noun|a person's ability to taste and judge food|He has a very refined palate.
C2|epicurean|adjective|enjoying fine food and drink|They took an epicurean tour of Italy.
C2|delectable|adjective|extremely pleasant to taste|The chef served a delectable chocolate cake.|scrumptious
""",
"travel": """
A1|trip|noun|a journey to a place and back again|We took a trip to the beach.|journey
A1|hotel|noun|a building where you pay to stay the night|Our hotel was near the sea.
A1|ticket|noun|a paper that lets you travel or enter a place|I bought a train ticket.
A1|passport|noun|an official document you need to travel abroad|Don't forget your passport!
A2|abroad|adverb|in or to another country|I want to study abroad.|overseas
A2|luggage|noun|the bags you take when you travel|My luggage is very heavy.|baggage
A2|sightseeing|noun|visiting famous places as a tourist|We went sightseeing in Hue.
A2|souvenir|noun|something you buy to remember a place|I bought a souvenir for my mother.
B1|itinerary|noun|a plan of a journey and the places you will visit|Our itinerary includes three cities.|schedule
B1|jet lag|noun|feeling tired after a long flight to a different time zone|I had terrible jet lag after flying to London.
B1|accommodation|noun|a place to stay|We found cheap accommodation near the station.|lodging
B1|backpacking|noun|traveling cheaply with your things in a backpack|He went backpacking around Southeast Asia.
B2|off the beaten track|idiom|far from the places most tourists visit|We found a village off the beaten track.
B2|wanderlust|noun|a strong wish to travel|My wanderlust started when I was a child.
B2|breathtaking|adjective|extremely beautiful or surprising|The view from the mountain was breathtaking.|stunning
B2|layover|noun|a short stop between two flights|We had a three-hour layover in Singapore.|stopover
C1|immerse yourself|phrase|to become completely involved in something|I immersed myself in the local culture.
C1|picturesque|adjective|pretty, like a painting|Hoi An is a picturesque old town.|charming
C1|tourist trap|noun|a place that is crowded and overpriced for tourists|That street is a bit of a tourist trap.
C1|culture shock|noun|feeling confused in a new country with a different culture|I experienced culture shock in my first month.
C2|globetrotter|noun|a person who travels to many countries|She is a real globetrotter.
C2|sojourn|noun|a short stay in a place|After a brief sojourn in Paris, we went to Rome.|stay
C2|peripatetic|adjective|traveling from place to place|He lived a peripatetic life as a journalist.
C2|unspoiled|adjective|still natural and not changed by tourism|We found an unspoiled beach in the south.|pristine
""",
"technology": """
A1|phone|noun|a device you use to call people|My phone is on the table.
A1|computer|noun|an electronic machine for working and storing information|I use my computer every day.
A1|internet|noun|the global network that connects computers|I read the news on the internet.
A1|app|noun|a program on a phone or tablet|This app helps me learn English.|application
A2|download|verb|to copy a file from the internet to your device|I downloaded a new game.
A2|password|noun|a secret word that lets you use an account|Don't share your password.
A2|charge|verb|to put electricity into a battery|I need to charge my phone.
A2|website|noun|a place on the internet with information|I found it on their website.
B1|update|verb|to make software newer|You should update your phone regularly.
B1|device|noun|a machine or tool made for a special purpose|How many devices do you have at home?|gadget
B1|online|adjective|connected to or available on the internet|I take an online English class.
B1|screen time|noun|the time you spend looking at a screen|I try to reduce my screen time.
B2|artificial intelligence|noun|computer systems that can do tasks that need human intelligence|Artificial intelligence is changing many jobs.|AI
B2|user-friendly|adjective|easy to use|This app is very user-friendly.|intuitive
B2|privacy|noun|the right to keep your personal information secret|Social media can be a risk to your privacy.
B2|back up|phrasal verb|to make a copy of your files in case they are lost|Always back up your photos.
C1|cybersecurity|noun|protecting computers and data from attacks|Cybersecurity is a growing industry.
C1|obsolete|adjective|no longer used because something newer exists|CDs are almost obsolete now.|outdated
C1|algorithm|noun|a set of rules a computer follows to solve a problem|The app uses an algorithm to suggest videos.
C1|tech-savvy|adjective|good at using modern technology|My younger brother is very tech-savvy.
C2|disruptive|adjective|changing an industry completely|Smartphones were a disruptive technology.
C2|ubiquitous computing|noun|computers built into everyday objects everywhere|Smart homes are an example of ubiquitous computing.
C2|digital divide|noun|the gap between people who have technology and those who don't|The digital divide affects rural areas.
C2|proliferation|noun|a rapid increase in number|There has been a proliferation of apps.
""",
"education": """
A1|school|noun|a place where children learn|My school is near my house.
A1|teacher|noun|a person whose job is to teach|My English teacher is very patient.
A1|homework|noun|school work you do at home|I do my homework in the evening.
A1|study|verb|to spend time learning about something|I study English every day.|learn
A2|subject|noun|something you study at school, like math or history|My favorite subject is history.
A2|exam|noun|a formal test of what you know|I have an exam next week.|test
A2|university|noun|a place where people study after high school|My sister goes to university.|college
A2|pass|verb|to succeed in an exam|I hope I pass my exam.
B1|degree|noun|a qualification from a university|She has a degree in economics.
B1|revise|verb|to study again before an exam|I need to revise for my test.|review
B1|scholarship|noun|money given to a student to pay for their studies|He got a scholarship to study in Australia.
B1|fail|verb|to not pass an exam|I failed my driving test the first time.
B2|curriculum|noun|all the subjects taught in a school|The curriculum includes two foreign languages.
B2|tuition|noun|money paid for teaching, or the teaching itself|University tuition is expensive in some countries.
B2|cram|verb|to study a lot just before an exam|I crammed all night for the test.
B2|drop out|phrasal verb|to leave school before finishing|He dropped out of college to start a business.
C1|lifelong learning|noun|continuing to learn throughout your life|Lifelong learning keeps your mind active.
C1|rote learning|noun|learning by repeating rather than understanding|Rote learning is common in many schools.
C1|academic|adjective|relating to education and study|She has excellent academic results.
C1|plagiarism|noun|copying someone else's work and saying it is yours|Plagiarism is taken very seriously at university.
C2|pedagogy|noun|the methods and theory of teaching|Modern pedagogy focuses on the student.
C2|erudite|adjective|having a lot of knowledge from studying|He is an erudite professor.|scholarly
C2|autodidact|noun|a person who teaches themselves|She learned three languages as an autodidact.
C2|pedantic|adjective|caring too much about small details and rules|He is pedantic about grammar.
""",
"health": """
A1|sick|adjective|not well; ill|I'm sick today.|ill
A1|doctor|noun|a person who treats sick people|You should see a doctor.
A1|headache|noun|a pain in your head|I have a headache.
A1|healthy|adjective|good for your body; not sick|I try to eat healthy food.
A2|exercise|noun|physical activity to stay fit|Exercise is good for your health.|workout
A2|medicine|noun|something you take to get better when you are ill|Take this medicine twice a day.
A2|fever|noun|a high body temperature when you are ill|She has a fever.|temperature
A2|rest|verb|to relax or sleep so you feel better|You should rest at home today.
B1|diet|noun|the food that you usually eat|A balanced diet is important.
B1|symptom|noun|a sign that you have an illness|Coughing is a symptom of a cold.
B1|recover|verb|to get better after an illness|He recovered quickly from the flu.|get better
B1|get in shape|phrase|to become fit and healthy|I want to get in shape this year.
B2|well-being|noun|feeling healthy and happy|Sleep is important for your well-being.
B2|sedentary|adjective|sitting a lot and not moving much|Office workers often have a sedentary lifestyle.|inactive
B2|nutritious|adjective|containing things your body needs|Vegetables are very nutritious.|nourishing
B2|under the weather|idiom|feeling a little ill|I'm feeling a bit under the weather today.
C1|chronic|adjective|lasting a long time, often about illness|She suffers from chronic back pain.
C1|mental health|noun|the health of your mind and emotions|Talking to friends is good for your mental health.
C1|immune system|noun|the system in your body that fights illness|Sleep helps your immune system.
C1|burn the candle at both ends|idiom|to work too hard and sleep too little|You're burning the candle at both ends.
C2|holistic|adjective|treating the whole person, not just the illness|She prefers a holistic approach to health.
C2|debilitating|adjective|making someone very weak|The illness was debilitating.
C2|sedentary behavior|noun|long periods of sitting with little movement|Sedentary behavior increases health risks.
C2|convalesce|verb|to rest and recover after an illness|He went to the countryside to convalesce.
""",
"entertainment": """
A1|movie|noun|a story shown on a screen|Let's watch a movie tonight.|film
A1|music|noun|sounds made by singing or playing instruments|I listen to music every day.
A1|song|noun|a short piece of music with words|This is my favorite song.
A1|funny|adjective|making you laugh|The movie was very funny.
A2|actor|noun|a person who performs in movies or plays|Who is your favorite actor?
A2|concert|noun|a performance of music|I went to a concert last night.
A2|series|noun|a TV show with many episodes|I'm watching a Korean series.|show
A2|scary|adjective|making you feel afraid|I don't like scary movies.|frightening
B1|episode|noun|one part of a TV series|I watched three episodes last night.
B1|plot|noun|the story of a movie or book|The plot was very exciting.|storyline
B1|stream|verb|to watch or listen to something online without downloading it|I stream music on my phone.
B1|recommendation|noun|a suggestion of something good|Thanks for the movie recommendation!
B2|binge-watch|verb|to watch many episodes one after another|I binge-watched the whole series this weekend.
B2|spoiler|noun|information that tells you what happens before you see it|No spoilers, please!
B2|soundtrack|noun|the music in a movie|The soundtrack was beautiful.
B2|gripping|adjective|so exciting that you can't stop watching|It was a gripping thriller.|thrilling
C1|critically acclaimed|adjective|praised by critics|It's a critically acclaimed film.
C1|cliffhanger|noun|an exciting ending that makes you want to see more|The episode ended on a cliffhanger.
C1|predictable|adjective|easy to guess what will happen|The ending was too predictable.
C1|box office|noun|the money a film earns from ticket sales|The movie was a huge box office success.
C2|escapism|noun|activities that help you forget real life|Fantasy movies are a form of escapism.
C2|cinematography|noun|the art of filming a movie|The cinematography was stunning.
C2|highbrow|adjective|intellectual and serious|He prefers highbrow films.
C2|blockbuster|noun|a very successful and popular movie|Summer is the season for blockbusters.
""",
"hobbies": """
A1|hobby|noun|something you enjoy doing in your free time|My hobby is painting.
A1|free time|noun|time when you are not working or studying|What do you do in your free time?|spare time
A1|draw|verb|to make a picture with a pencil or pen|I like to draw animals.
A1|game|noun|an activity you play for fun|We played a board game.
A2|collect|verb|to keep things of the same type as a hobby|I collect stamps.
A2|relaxing|adjective|helping you feel calm|Gardening is very relaxing.|calming
A2|photography|noun|taking photos as a hobby or job|I'm interested in photography.
A2|take up|phrasal verb|to start doing a new hobby|I took up yoga last year.
B1|be into|phrase|to be very interested in something|I'm really into board games.|be keen on
B1|passion|noun|a very strong interest in something|Music is my passion.
B1|creative|adjective|good at making new things or ideas|She is very creative.|imaginative
B1|beginner|noun|a person who has just started doing something|I'm a beginner at chess.|novice
B2|pastime|noun|an activity you do for pleasure|Fishing is a popular pastime.
B2|keen|adjective|very interested and eager|He's a keen photographer.|enthusiastic
B2|get the hang of|idiom|to learn how to do something|I'm getting the hang of the guitar.
B2|addictive|adjective|so enjoyable that you want to do it all the time|This game is really addictive.
C1|amateur|noun|a person who does something for fun, not as a job|He's an amateur painter.
C1|recharge|verb|to rest so that you have energy again|A weekend of hiking helps me recharge.
C1|do-it-yourself|noun|making or repairing things yourself|He enjoys do-it-yourself projects.|DIY
C1|fanatic|noun|a person who is extremely interested in something|She's a crossword fanatic.|enthusiast
C2|connoisseur|noun|an expert in a subject such as art or food|He is a wine connoisseur.
C2|dabble|verb|to do something a little, not seriously|I dabble in painting.
C2|avid|adjective|very eager and enthusiastic|She is an avid reader.
C2|aficionado|noun|a person who knows a lot about an activity and loves it|He's a jazz aficionado.
""",
"sports": """
A1|team|noun|a group of people who play together|Our team won the match.
A1|win|verb|to be the best in a game|Did your team win?
A1|ball|noun|a round object used in games|Kick the ball!
A1|swim|verb|to move through water using your arms and legs|I swim every weekend.
A2|match|noun|a sports game between two teams or players|We watched the football match.|game
A2|score|verb|to get a point or goal|He scored two goals.
A2|lose|verb|to not win a game|We lost the match 2-1.
A2|coach|noun|a person who trains a team or player|Our coach is very strict.|trainer
B1|tournament|noun|a competition with many teams or players|The tournament lasts two weeks.|championship
B1|fan|noun|a person who loves a sport or team|I'm a big football fan.|supporter
B1|tie|noun|a game that ends with equal scores|The match ended in a tie.|draw
B1|work out|phrasal verb|to exercise to make your body stronger|I work out at the gym.
B2|stamina|noun|the energy to do something for a long time|Running builds stamina.|endurance
B2|opponent|noun|the person or team you play against|Our opponent was very strong.|rival
B2|warm up|phrasal verb|to do light exercise before playing a sport|Always warm up before you run.
B2|referee|noun|a person who makes sure players follow the rules|The referee gave him a yellow card.
C1|sportsmanship|noun|fair and polite behavior in sport|They showed great sportsmanship.
C1|underdog|noun|a team or player that is expected to lose|Everyone supports the underdog.
C1|grueling|adjective|very tiring and difficult|The marathon was grueling.|exhausting
C1|personal best|noun|your best ever result|She ran a personal best this year.
C2|indomitable|adjective|impossible to defeat or discourage|She has an indomitable spirit.
C2|level playing field|idiom|a situation that is fair for everyone|New rules created a level playing field.
C2|prowess|noun|great skill at doing something|His athletic prowess is amazing.
C2|nail-biting|adjective|very exciting because the result is uncertain|It was a nail-biting final.
""",
"weather": """
A1|sunny|adjective|with a lot of sun|It's sunny today.
A1|rain|verb|when water falls from the sky|It often rains in summer.
A1|hot|adjective|very warm|It's very hot today.
A1|cold|adjective|having a low temperature|It's cold in the morning.
A2|cloudy|adjective|with many clouds in the sky|It's cloudy and grey today.
A2|windy|adjective|with a lot of wind|It's too windy to go to the beach.
A2|season|noun|one of the four parts of the year|My favorite season is autumn.
A2|forecast|noun|a statement about what the weather will be like|The forecast says it will rain tomorrow.
B1|humid|adjective|warm and wet, so you feel sticky|Summers here are very humid.|muggy
B1|temperature|noun|how hot or cold something is|The temperature dropped at night.
B1|storm|noun|very bad weather with strong wind and rain|A big storm hit the coast.
B1|freezing|adjective|extremely cold|It's freezing outside!|icy
B2|drizzle|noun|very light rain|There was a light drizzle in the morning.
B2|heatwave|noun|a period of unusually hot weather|Europe had a heatwave last summer.
B2|chilly|adjective|cold enough to be unpleasant|It's a bit chilly this evening.
B2|pouring|adjective|raining very heavily|It's pouring outside.
C1|scorching|adjective|extremely hot|It was a scorching afternoon.|sweltering
C1|climate change|noun|long-term changes in the Earth's weather|Climate change affects everyone.
C1|monsoon|noun|the season of heavy rain in South and Southeast Asia|The monsoon starts in May.
C1|overcast|adjective|covered with clouds|The sky was overcast all day.
C2|inclement|adjective|cold, wet and unpleasant (about weather)|The match was cancelled due to inclement weather.
C2|torrential|adjective|falling in large amounts (about rain)|Torrential rain caused flooding.
C2|balmy|adjective|pleasantly warm|We enjoyed a balmy summer evening.
C2|sweltering|adjective|so hot that you feel uncomfortable|It was a sweltering day in the city.
""",
"relationships": """
A1|love|verb|to like someone very much|I love my family.
A1|kind|adjective|friendly and helpful|She is very kind to everyone.|nice
A1|married|adjective|having a husband or wife|My brother is married.
A1|boyfriend|noun|a man or boy you are in a romantic relationship with|Her boyfriend is a teacher.
A2|date|noun|a romantic meeting|They went on a date last night.
A2|argue|verb|to disagree with angry words|My parents rarely argue.|quarrel
A2|wedding|noun|a ceremony where two people get married|Their wedding was beautiful.
A2|honest|adjective|always telling the truth|An honest partner is important.|truthful
B1|relationship|noun|the way two people feel and behave toward each other|They have a good relationship.
B1|break up|phrasal verb|to end a romantic relationship|They broke up last year.|split up
B1|apologize|verb|to say you are sorry|You should apologize to her.
B1|support|verb|to help and encourage someone|My partner always supports me.
B2|compromise|noun|an agreement where both people accept less than they wanted|A good relationship needs compromise.
B2|fall in love|phrase|to begin to love someone|They fell in love in Paris.
B2|commitment|noun|a promise to stay loyal|Marriage is a big commitment.
B2|get on someone's nerves|idiom|to annoy someone|His jokes get on my nerves.
C1|compatible|adjective|able to have a good relationship because you are similar|We're very compatible.
C1|empathy|noun|the ability to understand other people's feelings|Empathy is key in any relationship.
C1|on the same page|idiom|agreeing about something|We need to be on the same page about money.
C1|resentment|noun|a feeling of anger about something unfair|Small problems can cause resentment.
C2|reciprocity|noun|giving and taking equally in a relationship|Friendship depends on reciprocity.
C2|estranged|adjective|no longer in contact with a family member or partner|He is estranged from his father.
C2|amicable|adjective|friendly and without arguments|They had an amicable divorce.|cordial
C2|codependent|adjective|relying too much on another person emotionally|They have a codependent relationship.
""",
"personal_development": """
A1|goal|noun|something you want to do in the future|My goal is to speak English well.|aim
A1|learn|verb|to get knowledge or a new skill|I want to learn to swim.
A1|practice|verb|to do something many times to get better|I practice English every day.
A1|try|verb|to make an effort to do something|Try again!
A2|improve|verb|to make something better|I want to improve my English.
A2|habit|noun|something you do regularly|Reading is a good habit.
A2|confident|adjective|sure about your own abilities|I feel more confident now.
A2|skill|noun|the ability to do something well|Communication is an important skill.
B1|motivation|noun|the desire to do something|I need some motivation to study.
B1|challenge|noun|something difficult that tests your ability|Learning a language is a challenge.
B1|achieve|verb|to succeed in doing something|She achieved her goal.|accomplish
B1|give up|phrasal verb|to stop trying|Don't give up!|quit
B2|self-discipline|noun|the ability to make yourself do things|Running every day takes self-discipline.
B2|comfort zone|noun|a situation where you feel safe and relaxed|Try to step out of your comfort zone.
B2|procrastinate|verb|to delay doing something you should do|I always procrastinate before exams.|put off
B2|setback|noun|a problem that stops your progress|Don't let one setback stop you.
C1|resilience|noun|the ability to recover quickly from difficulties|Resilience helps you deal with stress.
C1|growth mindset|noun|the belief that you can develop your abilities|A growth mindset helps you learn.
C1|self-aware|adjective|knowing your own feelings and character|She is very self-aware.
C1|hit the ground running|idiom|to start something quickly and successfully|He hit the ground running in his new job.
C2|introspection|noun|examining your own thoughts and feelings|Journaling encourages introspection.|self-reflection
C2|tenacity|noun|the quality of not giving up|Her tenacity helped her succeed.|perseverance
C2|self-actualization|noun|reaching your full potential|Self-actualization is the top of Maslow's pyramid.
C2|equanimity|noun|staying calm in difficult situations|She accepted the news with equanimity.|composure
""",
"job_interviews": """
A1|interview|noun|a meeting where someone asks you questions for a job|I have a job interview tomorrow.
A1|nervous|adjective|worried and a little afraid|I'm nervous about the interview.|anxious
A1|question|noun|something you ask to get information|They asked me many questions.
A1|answer|verb|to say something when someone asks a question|Answer the question clearly.|reply
A2|apply|verb|to ask formally for a job|I applied for a job at a bank.
A2|work experience|noun|knowledge you get from doing a job|Do you have any work experience in sales?
A2|strength|noun|a good quality or ability|My biggest strength is teamwork.
A2|weakness|noun|something you are not good at|What is your biggest weakness?
B1|CV|noun|a document that lists your education and work experience|Send your CV by email.|resume
B1|candidate|noun|a person who applies for a job|There were ten candidates for the job.|applicant
B1|qualification|noun|an exam or course you have passed|What qualifications do you have?
B1|hire|verb|to give someone a job|They hired me last week.|employ
B2|cover letter|noun|a letter you send with your CV|Write a short cover letter.
B2|reference|noun|a statement about your abilities from a former employer|My old boss gave me a reference.
B2|shortlist|verb|to choose a small number of candidates from a larger group|I was shortlisted for the position.
B2|follow up|phrasal verb|to contact someone again after a meeting|Follow up with an email after the interview.
C1|transferable skills|noun|skills you can use in many different jobs|Communication is a transferable skill.
C1|track record|noun|your past achievements|She has a strong track record in marketing.
C1|proactive|adjective|acting before problems happen|Employers want proactive people.
C1|sell yourself|phrase|to show people your best qualities|You need to sell yourself in an interview.
C2|articulate|adjective|able to express ideas clearly|He was very articulate in the interview.|eloquent
C2|caliber|noun|the quality or level of ability|We need candidates of the highest caliber.
C2|poise|noun|calm and confident behavior|She answered the questions with poise.|composure
C2|remuneration|noun|payment for work|The remuneration package includes a bonus.
""",
"money": """
A1|money|noun|what you use to buy things|I don't have much money.
A1|pay|verb|to give money for something|I pay for lunch every day.
A1|cost|verb|to have a price|How much does it cost?
A1|cash|noun|money in coins and notes|Do you pay in cash or by card?
A2|save|verb|to keep money to use later|I save money every month.
A2|spend|verb|to use money to buy things|I spend too much on clothes.
A2|bank|noun|a place that keeps money safe for people|I went to the bank yesterday.
A2|borrow|verb|to take something and give it back later|Can I borrow some money?
B1|budget|noun|a plan for how to spend your money|I'm on a tight budget this month.
B1|debt|noun|money that you owe|He paid off all his debts.
B1|lend|verb|to give money that will be paid back|Could you lend me 100,000 dong?
B1|savings|noun|money you have saved|I used my savings to buy a laptop.
B2|invest|verb|to put money into something to make a profit|She invests in property.
B2|interest rate|noun|the percentage a bank charges or pays|Interest rates are high now.
B2|make ends meet|idiom|to have just enough money to live|It's hard to make ends meet in a big city.
B2|financial|adjective|relating to money|She gave me some financial advice.
C1|cost of living|noun|how much money you need for basic things|The cost of living is rising.
C1|inflation|noun|the rate at which prices increase|Inflation was over five percent last year.
C1|nest egg|idiom|money saved for the future|They have a small nest egg for retirement.
C1|tighten your belt|idiom|to spend less money|We need to tighten our belts this year.
C2|frugality|noun|being careful with money|Frugality helped them buy a house.|thrift
C2|insolvent|adjective|unable to pay debts|The company became insolvent.|bankrupt
C2|windfall|noun|money you get unexpectedly|They received a windfall from a relative.
C2|affluent|adjective|having a lot of money|They live in an affluent area.|wealthy
""",
}


def main():
    words = []
    for topic, block in DATA.items():
        for line in block.strip().splitlines():
            parts = [p.strip() for p in line.split("|")]
            if len(parts) not in (5, 6):
                raise SystemExit(f"bad line in {topic}: {line}")
            lv, w, pos, d, ex = parts[:5]
            item = {"w": w, "pos": pos, "d": d, "ex": ex, "lv": lv, "topic": topic}
            if len(parts) == 6 and parts[5]:
                item["syn"] = [s.strip() for s in parts[5].split(",")]
            words.append(item)
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        json.dump({"words": words}, f, ensure_ascii=False, indent=1)
        f.write("\n")
    print(f"wrote {len(words)} words -> {os.path.normpath(OUT)}")
    sys.exit(subprocess.call([sys.executable, os.path.join(HERE, "check_vocab.py")]))


if __name__ == "__main__":
    main()
