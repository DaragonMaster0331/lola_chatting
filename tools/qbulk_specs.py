"""Subtopics for tools/qbulk.py: one scenario (~20 questions) each.

Line format:  id | Title | np | flags | keywords | vp | vped
  np     noun phrase used in questions ("airports", "camping"); for activities, the gerund
  flags  see tools/qbulk.py (act is implied when vp is given)
  vp     activities only: base verb phrase ("go camping"); vped: past ("went camping")
"""


def parse(block):
    out = []
    for line in block.strip().splitlines():
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        p = [x.strip() for x in line.split("|")]
        spec = {"id": p[0], "title": p[1], "np": p[2], "flags": p[3].split(), "kw": p[4].split()}
        if len(p) > 5 and p[5]:
            spec["vp"], spec["vped"] = p[5], p[6]
            spec["flags"].append("act")
        out.append(spec)
    return out


SPECS = {
    "daily_life": parse("""
        cooking_home | Cooking at home | cooking at home | fun skill chore | cook cooking kitchen | cook at home | cooked at home
        waking_early | Waking up early | waking up early | chore | wake early morning alarm | wake up early | woke up early
        laundry | Doing the laundry | doing the laundry | chore | laundry washing clothes | do the laundry | did the laundry
        cleaning | Cleaning the house | cleaning the house | chore | clean cleaning house | clean the house | cleaned the house
        groceries | Grocery shopping | grocery shopping | chore | grocery groceries supermarket | go grocery shopping | went grocery shopping
        napping | Taking naps | taking naps | fun daily | nap sleep afternoon | take a nap | took a nap
        breakfast_making | Making breakfast | making breakfast | chore skill | breakfast morning eggs | make breakfast | made breakfast
        staying_up | Staying up late | staying up late | fun daily | late night bed | stay up late | stayed up late
        coffee | Drinking coffee | drinking coffee | fun daily | coffee cafe caffeine | drink coffee | drank coffee
        dishes | Washing the dishes | washing the dishes | chore | dishes washing kitchen | wash the dishes | washed the dishes
        ironing | Ironing clothes | ironing clothes | chore skill | iron ironing shirt | iron your clothes | ironed your clothes
        errands | Running errands | running errands | chore | errands post bank | run errands | ran errands
        evening_relax | Relaxing in the evening | relaxing in the evening | fun daily | evening relax rest | relax in the evening | had a relaxing evening
        phone_bed | Phones in bed | checking your phone in bed | chore | phone bed night | check your phone in bed | checked your phone in bed
        walking | Walking around town | walking around town | fun place daily | walk walking town | walk around town | walked around town
        alarm_clocks | Alarm clocks | alarm clocks | pl use buy | alarm clock morning | |
        weekends | Weekends | weekends | pl | weekend saturday sunday | |
        mornings | Mornings | mornings | pl | morning early | |
        free_time | Free time | free time | abs | free time relax | |
        public_transport | Public transport | public transport | use | bus train metro transport | |
        convenience_stores | Convenience stores | convenience stores | pl place | store shop convenience | |
        noisy_neighbors | Noisy neighbors | noisy neighbors | pl neg | neighbor noise noisy | |
        traffic | Traffic jams | traffic jams | pl neg | traffic jam car | |
        routines | Daily routines | daily routines | pl | routine daily habit | |
        chores | Household chores | household chores | pl | chores housework | |
        lunch_breaks | Lunch breaks | lunch breaks | pl | lunch break | |
        home_life | Living alone | living alone |  | alone live apartment | live alone | lived alone
    """),
    "family": parse("""
        family_dinners | Family dinners | family dinners | pl | dinner family table | |
        visiting_grandparents | Visiting grandparents | visiting your grandparents | fun soc | grandparents grandma grandpa | visit your grandparents | visited your grandparents
        family_trips | Family trips | going on family trips | fun soc place | trip family holiday | go on family trips | went on family trips
        cooking_family | Cooking with family | cooking with your family | fun skill | cook family kitchen | cook with your family | cooked with your family
        family_photos | Family photos | family photos | pl | photo picture album | |
        family_traditions | Family traditions | family traditions | pl | tradition custom | |
        sibling_fights | Fights with siblings | arguments between siblings | pl neg | sibling brother sister argue | |
        family_games | Family game nights | playing games with your family | fun | game board family | play games with your family | played games with your family
        calling_parents | Calling your parents | calling your parents |  | call parents phone | call your parents | called your parents
        babysitting | Babysitting | babysitting | chore skill | babysit child baby | babysit | babysat
        family_holidays | Family holidays | family celebrations | pl | celebration holiday party | |
        big_families | Big families | big families | pl | big family | |
        family_pets | Family pets | family pets | pl buy | pet dog cat | |
        housework_sharing | Sharing housework | sharing housework | chore | housework share chores | share housework | shared housework
        family_recipes | Family recipes | family recipes | pl | recipe cooking grandma | |
        parenting | Parenting | parenting styles | pl idea | parent parenting raise | |
        family_reunions | Family reunions | family reunions | pl | reunion relatives | |
        moving_out | Moving out | moving out of your parents' home |  | move leave home | move out of your parents' home | moved out of your parents' home
        family_birthdays | Birthday parties | birthday parties | pl | birthday party cake | |
        screen_time_kids | Kids and screens | screen time for children | idea | screen kids children | |
        family_names | Family names | family names | pl | name surname | |
        relatives | Distant relatives | distant relatives | pl | relative cousin aunt uncle | |
        family_advice | Advice from parents | advice from parents |  | advice parents | |
        family_chores_kids | Chores for children | chores for children | pl idea | chores kids children | |
        family_weekends | Family weekends | spending weekends with your family | fun daily | weekend family | spend weekends with your family | spent weekends with your family
        generation_gap | The generation gap | the generation gap | neg idea | generation gap old young | |
        family_stories | Family stories | telling family stories | fun | story stories family | tell family stories | told family stories
    """),
    "friends": parse("""
        making_friends | Making friends | making new friends | skill | friend new meet | make new friends | made new friends
        hanging_out | Hanging out | hanging out with friends | fun daily | hang out friends | hang out with friends | hung out with friends
        best_friends | Best friends | best friends | pl | best friend | |
        group_chats | Group chats | group chats | pl use | group chat message | |
        friend_birthdays | Friends' birthdays | buying presents for friends | chore | present gift birthday | buy presents for friends | bought presents for friends
        online_friends | Online friends | online friends | pl idea | online internet friend | |
        old_friends | Old friends | keeping in touch with old friends |  | old friends touch | keep in touch with old friends | kept in touch with old friends
        sleepovers | Sleepovers | sleepovers | pl | sleepover night | |
        friend_trips | Trips with friends | traveling with friends | fun place | trip travel friends | travel with friends | traveled with friends
        lending_money | Lending money to friends | lending money to friends | neg idea | lend money borrow | |
        friend_advice | Advice from friends | asking friends for advice |  | advice help friend | ask friends for advice | asked friends for advice
        surprise_parties | Surprise parties | big surprise parties | pl | surprise party | |
        friend_arguments | Arguments with friends | arguments with friends | pl neg | argue fight friend | |
        friend_games | Gaming with friends | playing video games with friends | fun daily | games video gaming | play video games with friends | played video games with friends
        friends_movies | Movie nights | watching movies with friends | fun daily | movie film night | watch movies with friends | watched movies with friends
        childhood_friends | Childhood friends | childhood friends | pl | childhood school friend | |
        friend_secrets | Keeping secrets | keeping secrets | skill | secret secrets trust | keep secrets | kept secrets
        friend_cooking | Dinner parties | having friends over for dinner | fun | dinner party guests | have friends over for dinner | had friends over for dinner
        friendship_apps | Friendship apps | friendship apps | pl use | app meet friends | |
        friends_work | Friends at work | friends at work | pl | work colleague friend | |
        loneliness | Loneliness | loneliness | neg idea | lonely alone | |
        friend_compliments | Giving compliments | giving compliments | skill | compliment nice kind | give compliments | gave compliments
        friend_jokes | Inside jokes | inside jokes | pl | joke funny laugh | |
        friend_sports | Sports with friends | playing sports with friends | fun gear | sport team play | play sports with friends | played sports with friends
        friend_photos | Photos with friends | taking photos with friends | fun daily | photo selfie picture | take photos with friends | took photos with friends
        friend_favors | Doing favors | doing favors for friends | chore | favor help | do favors for friends | did favors for friends
        friend_letters | Writing to friends | writing letters to friends |  | letter write card | write letters to friends | wrote letters to friends
    """),
    "work": parse("""
        remote_work | Working from home | working from home | chore | home remote office | work from home | worked from home
        meetings | Meetings | meetings | pl neg | meeting boss team | |
        overtime | Working overtime | working overtime | chore | overtime hours late | work overtime | worked overtime
        commuting | Commuting | commuting to work | chore | commute travel work | commute to work | commuted to work
        coworkers | Coworkers | coworkers | pl | coworker colleague team | |
        office_lunch | Lunch at work | eating lunch at your desk | chore | lunch desk office | eat lunch at your desk | ate lunch at your desk
        emails | Work emails | answering emails | chore skill | email inbox reply | answer emails | answered emails
        deadlines | Deadlines | deadlines | pl neg | deadline project late | |
        promotions | Promotions | getting a promotion |  | promotion raise career | get a promotion | got a promotion
        dress_code | Dress codes | dress codes | pl idea | dress code clothes suit | |
        part_time | Part-time jobs | part-time jobs | pl | part-time job | |
        work_life | Work-life balance | work-life balance | idea | balance life work | |
        bosses | Bosses | bosses | pl | boss manager | |
        offices | Offices | open-plan offices | pl place | office open-plan desk | |
        teamwork | Teamwork | working in a team | skill | team teamwork | work in a team | worked in a team
        presentations | Giving presentations | giving presentations | skill | presentation speech slides | give presentations | gave presentations
        work_stress | Work stress | stress at work | neg | stress pressure work | |
        dream_jobs | Dream jobs | dream jobs | pl | dream job career | |
        four_day_week | The four-day week | a four-day work week | idea | four-day week weekend | |
        work_breaks | Coffee breaks | taking breaks at work | fun | break coffee rest | take breaks at work | took breaks at work
        job_changes | Changing jobs | changing jobs |  | change job new | change jobs | changed jobs
        work_training | Training courses | going on training courses | | training course learn | go on training courses | went on training courses
        night_shifts | Night shifts | night shifts | pl neg | night shift | |
        side_jobs | Side jobs | side jobs | pl idea | side job extra money | |
        work_uniforms | Uniforms | work uniforms | pl buy | uniform clothes | |
        retirement | Retirement | retirement | idea | retire retirement old | |
        office_parties | Office parties | office parties | pl | party office celebration | |
    """),
    "business": parse("""
        startups | Startups | startups | pl idea | startup company founder | |
        own_business | Running a business | running your own business | skill chore | business owner boss | run your own business | ran your own business
        advertising | Advertising | advertising | idea | advert ads advertising | |
        online_shops | Online shops | online shops | pl use | online shop store | |
        customer_service | Customer service | customer service |  | customer service help | |
        negotiating | Negotiating | negotiating | skill | negotiate deal price | negotiate | negotiated
        brands | Brands | famous brands | pl buy | brand logo | |
        networking | Networking | networking events | pl | network event contacts | |
        business_travel | Business travel | traveling for business | chore place | business trip travel | travel for business | traveled for business
        small_shops | Small shops | small local shops | pl place | shop local small | |
        franchises | Franchises | franchises | pl idea | franchise chain | |
        social_media_marketing | Social media marketing | social media marketing | idea | social media marketing | |
        business_ideas | Business ideas | coming up with business ideas | skill fun | idea business new | come up with business ideas | came up with business ideas
        investors | Investors | investors | pl | investor money invest | |
        competition | Competition | competition between companies | idea | competition rival market | |
        business_meetings | Business lunches | business lunches | pl | lunch business meeting | |
        reviews | Online reviews | online reviews | pl use | review rating stars | |
        family_business | Family businesses | family businesses | pl | family business | |
        business_english | Business English | business English | skill | english business emails | |
        product_design | Product design | designing products | skill fun | design product | design products | designed products
        sales | Sales jobs | selling things | skill | sell sales customer | sell things | sold things
        market_stalls | Market stalls | market stalls | pl place buy | market stall | |
        big_companies | Big companies | big companies | pl idea | company corporation | |
        loyalty_cards | Loyalty cards | loyalty cards | pl use | loyalty card points | |
        fair_trade | Fair trade | fair trade products | pl buy idea | fair trade | |
        business_failure | Failure in business | business failure | neg idea | fail failure | |
        pitching | Pitching ideas | pitching an idea | skill | pitch idea present | pitch an idea | pitched an idea
    """),
    "shopping": parse("""
        online_shopping | Online shopping | shopping online | fun | online shopping order | shop online | shopped online
        malls | Shopping malls | malls | pl place | mall shopping center | |
        sales | Sales | sales and discounts | pl | sale discount cheap | |
        second_hand | Second-hand shopping | second-hand clothes | pl buy | second-hand used vintage | |
        window_shopping | Window shopping | window shopping | fun | window shopping look | go window shopping | went window shopping
        bargaining | Bargaining | bargaining | skill | bargain haggle price | bargain | bargained
        shoes | Shoes | shoes | pl buy | shoes sneakers boots | |
        gifts | Buying gifts | buying gifts | chore | gift present buy | buy gifts | bought gifts
        markets | Markets | outdoor markets | pl place | market outdoor stall | |
        returns | Returning things | returning things to shops | chore | return refund | return things to shops | returned things to shops
        brands_clothes | Designer clothes | designer clothes | pl buy | designer brand fashion | |
        supermarkets | Supermarkets | supermarkets | pl place | supermarket groceries | |
        impulse | Impulse buying | impulse buying | neg | impulse buy spend | |
        receipts | Receipts | receipts | pl | receipt paper | |
        bookshops | Bookshops | bookshops | pl place | bookshop books | |
        souvenirs | Souvenirs | souvenirs | pl buy | souvenir gift travel | |
        black_friday | Black Friday | Black Friday |  | black friday sale | |
        shopping_bags | Plastic bags | plastic bags | pl neg | plastic bag | |
        cosmetics | Cosmetics | cosmetics | pl buy | makeup cosmetics skincare | |
        shopping_lists | Shopping lists | making shopping lists | chore | list shopping | make shopping lists | made shopping lists
        delivery | Home delivery | home delivery | use | delivery parcel package | |
        queues | Queues | long queues | pl neg | queue line wait | |
        gadgets_shopping | Gadget shops | electronics stores | pl place | electronics store gadget | |
        fashion_trends | Fashion trends | fashion trends | pl | fashion trend style | |
        trying_clothes | Trying on clothes | trying on clothes | chore | try fitting room clothes | try on clothes | tried on clothes
        cash | Paying cash | paying in cash |  | cash pay money | pay in cash | paid in cash
        luxury | Luxury goods | luxury goods | pl buy idea | luxury expensive | |
    """),
    "restaurants": parse("""
        street_food | Street food | street food | buy | street food stall | |
        fast_food | Fast food | fast food | buy | fast food burger | |
        eating_out | Eating out | eating out | fun soc daily | restaurant eat dinner | eat out | ate out
        tipping | Tipping | tipping | idea | tip tipping waiter | |
        cafes | Cafes | cafes | pl place | cafe coffee shop | |
        trying_new_food | Trying new food | trying new food | fun daily | new food try | try new food | tried new food
        spicy_food | Spicy food | spicy food |  | spicy hot chili | |
        food_delivery | Food delivery | ordering food delivery | fun daily | delivery order app | order food delivery | ordered food delivery
        buffets | Buffets | buffets | pl place | buffet all-you-can-eat | |
        desserts | Desserts | desserts | pl | dessert cake sweet | |
        vegetarian | Vegetarian food | vegetarian food |  | vegetarian vegan meat | |
        booking | Booking tables | booking a table | chore | book reservation table | book a table | booked a table
        menus | Soft drinks | soft drinks | pl buy | drink soda juice | |
        food_photos | Food photos | taking photos of food | fun daily | photo food instagram | take photos of food | took photos of food
        sushi | Sushi | sushi | buy | sushi japanese fish | |
        breakfast_places | Brunch | going out for brunch | fun soc daily | brunch breakfast weekend | go out for brunch | went out for brunch
        food_markets | Food markets | food markets | pl place | food market | |
        complaints | Complaining in restaurants | complaining in a restaurant | skill | complain waiter problem | complain in a restaurant | complained in a restaurant
        portion_sizes | Portion sizes | big portions | pl | portion size big | |
        pizza | Pizza | pizza | buy | pizza italian | |
        cooking_shows | Food reviews | food reviews | pl | review food critic | |
        waiting_staff | Waiters | being a waiter | skill chore | waiter waitress serve | work as a waiter | worked as a waiter
        noodles | Noodles | noodles | pl buy | noodles ramen pasta | |
        local_dishes | Local dishes | local dishes | pl | local dish traditional | |
        bills | Splitting the bill | splitting the bill |  | bill split pay | split the bill | split the bill
        food_waste | Food waste | food waste | neg idea | waste leftover | |
        fine_dining | Fancy restaurants | fancy restaurants | pl place | fancy restaurant expensive | |
    """),
    "travel": parse("""
        airports | Airports | airports | pl place | airport flight plane | |
        camping | Camping | camping | fun soc gear place | camping tent outdoors | go camping | went camping
        packing | Packing | packing a suitcase | chore skill | pack suitcase luggage | pack a suitcase | packed a suitcase
        hotels | Hotels | hotels | pl place | hotel room stay | |
        road_trips | Road trips | going on road trips | fun soc place | road trip car drive | go on road trips | went on road trips
        backpacking | Backpacking | backpacking | fun gear place | backpack hostel | go backpacking | went backpacking
        beaches | Beaches | beaches | pl place | beach sea sand | |
        sightseeing | Sightseeing | sightseeing | fun place | sightseeing tourist | go sightseeing | went sightseeing
        trains | Train travel | traveling by train | fun | train railway | travel by train | traveled by train
        cruises | Cruises | cruises | pl | cruise ship | |
        jet_lag | Jet lag | jet lag | neg | jet lag tired | |
        souvenir_hunting | Travel souvenirs | travel souvenirs | pl buy | souvenir gift | |
        solo_travel | Solo travel | traveling alone | fun place | alone solo travel | travel alone | traveled alone
        museums | Museums | museums | pl place | museum art history | |
        hostels | Hostels | hostels | pl place | hostel dorm | |
        travel_photos | Travel photos | taking travel photos | fun | photo camera travel | take travel photos | took travel photos
        guidebooks | Guidebooks | guidebooks | pl use buy | guidebook guide | |
        local_food_travel | Food abroad | trying local food abroad | fun daily | food abroad local | try local food abroad | tried local food abroad
        tourist_traps | Tourist traps | tourist traps | pl neg | tourist trap expensive | |
        languages_abroad | Languages abroad | speaking another language abroad | skill | language speak abroad | speak another language abroad | spoke another language abroad
        mountains | Mountains | mountains | pl place | mountain hiking | |
        visas | Visas | visa applications | pl neg | visa passport embassy | |
        theme_parks | Theme parks | theme parks | pl place | theme park rides | |
        travel_planning | Planning trips | planning a trip | skill chore | plan trip | plan a trip | planned a trip
        islands | Islands | islands | pl place | island sea | |
        long_flights | Long flights | long flights | pl neg | flight plane long | |
        mass_tourism | Mass tourism | mass tourism | neg idea | tourism tourists crowd | |
    """),
    "technology": parse("""
        smartphones | Smartphones | smartphones | pl use buy | smartphone phone mobile | |
        social_media | Social media | social media | use idea | social media instagram | |
        video_calls | Video calls | video calls | pl use | video call zoom | |
        ai | Artificial intelligence | artificial intelligence | idea use | ai artificial intelligence | |
        online_games | Online games | playing online games | fun soc | game online gaming | play online games | played online games
        laptops | Laptops | laptops | pl use buy | laptop computer | |
        apps | Apps | apps | pl use | app application | |
        smart_homes | Smart homes | smart home devices | pl use buy | smart home device | |
        coding | Coding | coding | skill fun | code programming | code | coded
        streaming | Streaming | streaming services | pl use buy | streaming netflix | |
        passwords | Passwords | passwords | pl neg | password security | |
        online_privacy | Online privacy | online privacy | idea | privacy data | |
        e_books | E-books | e-books | pl use buy | ebook reader kindle | |
        selfies | Selfies | taking selfies | fun daily | selfie photo | take selfies | took selfies
        robots | Robots | robots | pl idea | robot machine | |
        electric_cars | Electric cars | electric cars | pl buy idea | electric car battery | |
        headphones | Headphones | headphones | pl use buy | headphones earbuds | |
        online_learning | Online courses | online courses | pl use | online course learn | |
        tech_support | Tech problems | computer problems | pl neg | problem bug crash | |
        podcasts | Podcasts | podcasts | pl use | podcast listen | |
        drones | Drones | drones | pl buy | drone fly | |
        texting | Texting | texting |  | text message chat | text your friends | texted your friends
        screen_time | Screen time | screen time | neg idea | screen time phone | |
        online_banking | Online banking | online banking | use | bank online banking | |
        gadgets | New gadgets | new gadgets | pl buy | gadget device | |
        virtual_reality | Virtual reality | virtual reality | use | vr virtual reality headset | |
        fixing_tech | Fixing computers | fixing computers | skill | fix repair computer | fix computers | fixed computers
    """),
    "education": parse("""
        homework | Homework | homework | neg | homework assignment | |
        exams | Exams | exams | pl neg | exam test | |
        school_uniforms | School uniforms | school uniforms | pl idea | uniform school | |
        studying | Studying | studying for exams | chore skill | study exam revise | study for exams | studied for exams
        teachers | Teachers | teachers | pl | teacher class | |
        university | University | university life |  | university college campus | |
        online_classes | Online classes | online classes | pl use | online class zoom | |
        learning_languages | Learning languages | learning languages | skill fun | language learn | learn languages | learned languages
        libraries | Libraries | libraries | pl place | library books | |
        group_projects | Group projects | group projects | pl neg | group project team | |
        school_trips | School trips | school trips | pl | trip school excursion | |
        math | Math | math |  | math numbers | |
        reading_books | Reading for school | reading books for school | chore | read book school | read books for school | read books for school
        note_taking | Taking notes | taking notes | skill chore | notes notebook | take notes | took notes
        tuition | Tuition fees | tuition fees | pl neg idea | fees university cost | |
        school_lunches | School lunches | school lunches | pl | lunch school canteen | |
        study_abroad | Studying abroad | studying abroad | fun place skill | abroad exchange student | study abroad | studied abroad
        grades | Grades | grades | pl neg | grade score mark | |
        history_lessons | History lessons | history lessons | pl | history lesson | |
        science | Science | science |  | science experiment lab | |
        lifelong_learning | Learning as an adult | learning new things as an adult | skill | adult learning | learn new things as an adult | learned new things as an adult
        textbooks | Textbooks | textbooks | pl buy use | textbook book | |
        school_rules | School rules | school rules | pl idea | rule school | |
        public_speaking | Public speaking | speaking in front of the class | skill | speak class presentation | speak in front of the class | spoke in front of the class
        art_class | Art class | art classes | pl | art drawing class | |
        homeschooling | Homeschooling | homeschooling | idea | homeschool home | |
        cheating | Cheating | cheating in exams | neg idea | cheat exam | |
    """),
    "health": parse("""
        sleep | Sleep | sleep |  | sleep bed tired | |
        exercise | Exercise | exercising | fun skill daily | exercise workout | exercise | exercised
        healthy_eating | Healthy eating | eating healthy food | chore | healthy food diet | eat healthy food | ate healthy food
        stress | Stress | stress | neg | stress worry | |
        doctors | Doctors | going to the doctor | chore | doctor clinic | go to the doctor | went to the doctor
        drinking_water | Drinking water | drinking enough water | chore | water drink | drink enough water | drank enough water
        yoga | Yoga | yoga | fun skill | yoga stretch | |
        colds | Colds | colds and flu | pl neg | cold flu sick | |
        gyms | Gyms | gyms | pl place | gym fitness | |
        vitamins | Vitamins | vitamins | pl buy | vitamin pill | |
        meditation | Meditation | meditating | skill | meditate meditation calm | meditate | meditated
        junk_food | Junk food | junk food | neg | junk food chips | |
        dentists | Dentists | going to the dentist | chore | dentist teeth | go to the dentist | went to the dentist
        walking_health | Walking | going for walks | fun daily | walk walking | go for walks | went for walks
        allergies | Allergies | allergies | pl neg | allergy allergic | |
        mental_health | Mental health | mental health | idea abs | mental health mind | |
        sugar | Sugar | sugar | neg | sugar sweet | |
        running | Running | running | fun skill gear place | run running jog | go running | went running
        hospitals | Hospitals | hospitals | pl place | hospital nurse | |
        diets | Diets | diets | pl idea | diet weight | |
        fitness_apps | Fitness apps | fitness apps | pl use | fitness app tracker | |
        smoking | Smoking | smoking | neg idea | smoke cigarette | |
        home_remedies | Home remedies | home remedies | pl | remedy tea honey | |
        posture | Posture | sitting all day | neg | sitting posture back | |
        health_checks | Check-ups | health check-ups | pl | check-up doctor | |
        cycling_health | Cycling | cycling | fun gear place | bike cycling | go cycling | went cycling
        healthy_habits | Healthy habits | healthy habits | pl | habit healthy | |
    """),
    "entertainment": parse("""
        movies_cinema | Cinemas | going to the cinema | fun soc place | cinema movie film | go to the cinema | went to the cinema
        tv_series | TV series | TV series | use | series show episode | |
        concerts | Concerts | concerts | pl place | concert live music | |
        video_games | Video games | video games | pl buy | video game console | |
        reality_tv | Reality TV | reality TV | idea | reality tv show | |
        music_streaming | Music | listening to music | fun daily | music song listen | listen to music | listened to music
        theater | Theater | going to the theater | fun place | theater play | go to the theater | went to the theater
        comedy | Comedy | comedy shows | pl | comedy comedian funny | |
        karaoke | Karaoke | singing karaoke | fun soc | karaoke sing | sing karaoke | sang karaoke
        festivals | Festivals | music festivals | pl place | festival music outdoor | |
        board_games | Board games | board games | pl buy | board game | |
        cartoons | Cartoons | cartoons | pl | cartoon animation | |
        documentaries | Documentaries | documentaries | pl | documentary | |
        horror_movies | Horror movies | horror movies | pl | horror scary | |
        celebrities | Celebrities | celebrities | pl idea | celebrity famous star | |
        binge_watching | Binge-watching | binge-watching | fun | binge watch series | binge-watch a series | binge-watched a series
        museums_art | Art galleries | art galleries | pl place | gallery art | |
        magazines | Magazines | magazines | pl buy | magazine read | |
        dancing | Dancing | dancing | fun soc skill | dance dancing | go dancing | went dancing
        game_shows | Game shows | game shows | pl | game show quiz | |
        streaming_platforms | Live streams | watching live streams | fun | stream streamer live | watch live streams | watched live streams
        circus | Circuses | circuses | pl place | circus show | |
        comics | Comics | comics | pl buy | comic manga | |
        movie_soundtracks | Soundtracks | movie soundtracks | pl | soundtrack music film | |
        talent_shows | Talent shows | talent shows | pl | talent show singing | |
        audiobooks | Audiobooks | audiobooks | pl use | audiobook listen | |
        escape_rooms | Escape rooms | puzzle rooms | pl place | escape room puzzle | |
    """),
    "hobbies": parse("""
        reading | Reading | reading | fun skill daily | read book novel | read for fun | read for fun
        painting | Painting | painting | fun skill gear | paint painting art | paint | painted
        gardening | Gardening | gardening | fun skill chore gear | garden plants flowers | do some gardening | did some gardening
        photography | Photography | photography | fun skill gear | photo camera picture | |
        knitting | Knitting | knitting | fun skill gear | knit wool | knit | knitted
        fishing | Fishing | fishing | fun gear place | fish fishing lake | go fishing | went fishing
        collecting | Collecting things | collecting things | fun | collect collection | collect things | collected things
        baking | Baking | baking | fun skill | bake cake bread | bake | baked
        playing_guitar | Playing the guitar | playing the guitar | fun skill gear | guitar music play | play the guitar | played the guitar
        chess | Chess | playing chess | fun skill soc | chess game | play chess | played chess
        hiking | Hiking | hiking | fun soc gear place | hike hiking mountain | go hiking | went hiking
        writing | Writing | writing stories | fun skill | write story writing | write stories | wrote stories
        puzzles | Puzzles | doing puzzles | fun | puzzle jigsaw crossword | do puzzles | did puzzles
        singing | Singing | singing | fun skill | sing song choir | sing | sang
        drawing | Drawing | drawing | fun skill | draw drawing sketch | draw | drew
        sewing | Sewing | sewing | skill gear | sew sewing clothes | sew | sewed
        bird_watching | Bird watching | bird watching | fun place | bird birds watch | go bird watching | went bird watching
        model_building | Building models | building models | fun skill gear | model build kit | build models | built models
        journaling | Keeping a journal | keeping a journal | fun | journal diary write | keep a journal | kept a journal
        crafts | Handmade crafts | making handmade crafts | fun skill | craft handmade | make handmade crafts | made handmade crafts
        houseplants | Houseplants | houseplants | pl buy | plant houseplant | |
        pottery | Pottery | pottery | fun skill gear | pottery clay | |
        volunteering | Volunteering | volunteering |  | volunteer charity help | volunteer | volunteered
        learning_instruments | Musical instruments | learning an instrument | skill gear | instrument piano violin | learn an instrument | learned an instrument
        stargazing | Stargazing | looking at the stars | fun place | stars sky night | look at the stars | looked at the stars
        origami | Origami | origami | fun skill | origami paper fold | |
        podcasting | Making videos | making videos | fun skill gear | video youtube film | make videos | made videos
    """),
    "sports": parse("""
        football | Football | playing football | fun soc skill gear | football soccer ball | play football | played football
        swimming | Swimming | swimming | fun skill place | swim pool | go swimming | went swimming
        tennis | Tennis | playing tennis | fun soc skill gear | tennis racket | play tennis | played tennis
        basketball | Basketball | playing basketball | fun soc skill gear | basketball hoop | play basketball | played basketball
        watching_sports | Watching sports | watching sports on TV | fun soc daily | watch sports tv match | watch sports on TV | watched sports on TV
        olympics | The Olympics | the Olympics |  | olympics games medal | |
        martial_arts | Martial arts | martial arts | fun skill gear | karate judo kung fu | |
        cycling | Cycling | riding a bike | fun skill gear place | bike bicycle ride | ride a bike | rode a bike
        skiing | Skiing | skiing | fun skill gear place | ski snow | go skiing | went skiing
        stadiums | Stadiums | stadiums | pl place | stadium match crowd | |
        sports_fans | Sports fans | sports fans | pl | fan supporter team | |
        team_sports | Team sports | team sports | pl | team sport | |
        surfing | Surfing | surfing | fun skill gear place | surf wave beach | go surfing | went surfing
        sports_injuries | Sports injuries | sports injuries | pl neg | injury hurt | |
        athletes | Professional athletes | professional athletes | pl idea | athlete player professional | |
        marathons | Marathons | running a marathon | skill | marathon run race | run a marathon | ran a marathon
        sportswear | Sportswear | sportswear | buy | sportswear trainers clothes | |
        extreme_sports | Extreme sports | extreme sports | pl idea | extreme sport dangerous | |
        golf | Golf | playing golf | fun skill gear | golf club | play golf | played golf
        table_tennis | Table tennis | playing table tennis | fun soc skill | ping pong table tennis | play table tennis | played table tennis
        climbing | Climbing | rock climbing | fun skill gear place | climb climbing wall | go rock climbing | went rock climbing
        esports | Esports | esports | idea | esports gaming competition | |
        school_sports | School sports | school sports days | pl | sports day school | |
        sports_betting | Sports betting | sports betting | neg idea | bet betting | |
        volleyball | Volleyball | playing volleyball | fun soc skill | volleyball beach | play volleyball | played volleyball
        boxing | Boxing | boxing | skill gear | boxing boxer | |
        sports_coaches | Coaches | sports coaches | pl | coach trainer | |
    """),
    "weather": parse("""
        rainy_days | Rainy days | rainy days | pl | rain rainy umbrella | |
        hot_weather | Hot weather | hot weather |  | hot heat summer | |
        snow | Snow | snow |  | snow snowy winter | |
        storms | Storms | storms | pl neg | storm thunder lightning | |
        weather_forecasts | Weather forecasts | weather forecasts | pl use | forecast weather report | |
        seasons | Seasons | the seasons | pl | season spring autumn | |
        umbrellas | Umbrellas | umbrellas | pl use buy | umbrella rain | |
        heatwaves | Heatwaves | heatwaves | pl neg | heatwave heat | |
        climate_change | Climate change | climate change | neg idea | climate change warming | |
        sunny_days | Sunny days | sunny days | pl | sun sunny | |
        cold_weather | Cold weather | cold weather |  | cold winter freezing | |
        air_conditioning | Air conditioning | air conditioning | use buy | air conditioning ac fan | |
        fog | Fog | fog | neg | fog foggy | |
        wind | Windy days | windy days | pl | wind windy | |
        sunscreen | Sunscreen | sunscreen | buy use | sunscreen sun cream | |
        floods | Floods | floods | pl neg | flood water | |
        rainbows | Rainbows | rainbows | pl | rainbow | |
        weather_moods | Weather and mood | gloomy weather | neg | gloomy grey mood | |
        winter_clothes | Winter clothes | winter clothes | pl buy | coat scarf gloves | |
        spring | Spring | spring |  | spring flowers | |
        autumn_leaves | Autumn | autumn |  | autumn fall leaves | |
        weather_talk | Talking about weather | talking about the weather |  | weather chat small talk | talk about the weather | talked about the weather
        beach_weather | Sunbathing | sunbathing | fun place | sunbathe beach sun | sunbathe | sunbathed
        snowmen | Snowmen | building a snowman | fun soc | snowman build | build a snowman | built a snowman
        weather_apps | Weather apps | weather apps | pl use | weather app | |
        pollution | Air pollution | air pollution | neg idea | pollution smog air | |
        thunder | Thunderstorms at night | thunderstorms at night | pl neg | thunder night | |
    """),
    "relationships": parse("""
        dating_apps | Dating apps | dating apps | pl use idea | dating app | |
        first_dates | First dates | first dates | pl | date first | |
        weddings | Weddings | weddings | pl | wedding marriage | |
        long_distance | Long-distance relationships | long-distance relationships | pl neg idea | long-distance far | |
        valentines | Valentine's Day | Valentine's Day |  | valentine love | |
        romantic_movies | Romantic movies | romantic movies | pl | romantic movie love | |
        anniversaries | Anniversaries | anniversaries | pl | anniversary | |
        love_letters | Love letters | writing love letters |  | letter love write | write love letters | wrote love letters
        breakups | Breakups | breakups | pl neg | breakup break up | |
        jealousy | Jealousy | jealousy | neg | jealous jealousy | |
        compromise | Compromise | making compromises | skill | compromise agree | make compromises | made compromises
        neighbors | Neighbors | neighbors | pl | neighbor | |
        arguments | Arguments | arguments | pl neg | argue argument | |
        trust | Trust | trust | idea abs | trust honest | |
        living_together | Living together | living with a partner | chore | live together partner | live with a partner | lived with a partner
        roommates | Roommates | roommates | pl | roommate flatmate | |
        apologizing | Apologizing | apologizing | skill | apologize sorry | apologize | apologized
        gifts_love | Romantic gifts | romantic gifts | pl buy | gift present romantic | |
        love_songs | Love songs | love songs | pl | love song | |
        arranged_marriage | Arranged marriage | the tradition of arranged marriage | idea | arranged marriage | |
        listening | Being a good listener | listening to other people | skill | listen listener | listen to other people | listened to other people
        social_events | Parties | going to parties | fun soc | party parties | go to parties | went to parties
        honesty | Honesty | honesty | idea abs | honest truth lie | |
        celebrity_couples | Celebrity couples | celebrity couples | pl | celebrity couple | |
        meeting_parents | Meeting the parents | meeting a partner's parents |  | parents meet partner | meet a partner's parents | met a partner's parents
        respect | Respect | respect | idea abs | respect polite | |
        saying_no | Saying no | saying no to people | skill | say no refuse | say no to people | said no to people
    """),
    "personal_development": parse("""
        goals | Goals | setting goals | skill | goal target plan | set goals | set goals
        habits | Habits | habits | pl | habit routine | |
        confidence | Confidence | confidence | abs | confident confidence | |
        procrastination | Procrastination | procrastination | neg | procrastinate delay | |
        self_help_books | Self-help books | self-help books | pl buy | self-help book | |
        time_management | Time management | managing your time | skill | time manage schedule | manage your time | managed your time
        new_skills | New skills | learning new skills | skill fun daily | skill learn | learn new skills | learned new skills
        mistakes | Mistakes | making mistakes |  | mistake error fail | make mistakes | made mistakes
        motivation | Motivation | motivation | abs | motivation motivated | |
        mentors | Mentors | mentors | pl | mentor teacher guide | |
        comfort_zone | Comfort zones | leaving your comfort zone | skill | comfort zone challenge | leave your comfort zone | left your comfort zone
        early_rising | Early mornings | getting up early | chore | early morning wake | get up early | got up early
        gratitude | Gratitude | writing a gratitude list | fun | grateful thanks | write a gratitude list | wrote a gratitude list
        failure | Failure | failure | neg | fail failure | |
        public_speaking_pd | Speaking in public | speaking in public | skill | speech public speaking | speak in public | spoke in public
        reading_growth | Reading to learn | reading nonfiction books | skill | nonfiction read learn | read nonfiction books | read nonfiction books
        new_year | New Year's resolutions | New Year's resolutions | pl | resolution new year | |
        digital_detox | Digital detox | taking a break from your phone | skill | phone detox break | take a break from your phone | took a break from your phone
        decisions | Decisions | making big decisions | skill | decision decide choose | make big decisions | made big decisions
        role_models | Role models | role models | pl | role model hero | |
        patience | Patience | patience | abs | patient patience | |
        feedback | Feedback | getting feedback | skill | feedback criticism | get feedback | got feedback
        planners | Planners | planners | pl use | planner list to-do | |
        saving_time | Saving time | saving time | skill abs | time save fast | |
        creativity | Creativity | creativity | skill abs | creative creativity ideas | |
        positive_thinking | Positive thinking | positive thinking | idea | positive think | |
        life_coaches | Life coaches | life coaches | pl idea | coach life | |
    """),
    "job_interviews": parse("""
        interview_nerves | Interview nerves | interview nerves | pl neg | nervous interview | |
        cvs | CVs | writing a CV | skill chore | cv resume | write a CV | wrote a CV
        interview_clothes | Interview clothes | interview clothes | pl buy | clothes suit interview | |
        strengths | Strengths | talking about your strengths | skill | strength strong | talk about your strengths | talked about your strengths
        weaknesses | Weaknesses | talking about your weaknesses | skill | weakness weak | talk about your weaknesses | talked about your weaknesses
        salary_talk | Salary | negotiating a salary | skill | salary pay money | negotiate a salary | negotiated a salary
        online_interviews | Online interviews | online interviews | pl use | video interview online | |
        cover_letters | Cover letters | job application letters | pl chore | cover letter | |
        job_ads | Job ads | job ads | pl | job ad advert | |
        first_impressions | First impressions | first impressions | pl | impression first | |
        interview_questions | Hard questions | difficult interview questions | pl neg | question difficult | |
        research_company | Company research | researching a company | skill chore | research company | research a company | researched a company
        references | References | references from old employers | pl | reference employer | |
        group_interviews | Group interviews | group interviews | pl neg | group interview | |
        job_fairs | Job fairs | job fairs | pl place | job fair career | |
        rejection | Rejection | job rejection | neg | rejection reject | |
        body_language | Body language | body language | skill | body language eye contact | |
        thank_you_notes | Thank-you emails | sending thank-you emails | chore | thank email follow up | send thank-you emails | sent thank-you emails
        career_goals | Career goals | career goals | pl | career goal future | |
        internships | Internships | internships | pl | internship intern | |
        practice_interviews | Practice interviews | practicing for interviews | skill chore | practice interview | practice for interviews | practiced for interviews
        linkedin | LinkedIn | professional networking sites | pl use | linkedin profile network | |
        job_search | Job hunting | looking for a job | chore | job search hunt | look for a job | looked for a job
        teamwork_examples | Teamwork stories | teamwork examples | pl | teamwork example | |
        job_offers | Job offers | job offers | pl | offer job accept | |
        recruiters | Recruiters | recruiters | pl | recruiter agency | |
        trial_days | Trial days | trial days at work | pl | trial day | |
    """),
    "money": parse("""
        saving | Saving money | saving money | skill chore | save saving money | save money | saved money
        budgets | Budgets | making a budget | skill chore | budget plan money | make a budget | made a budget
        credit_cards | Credit cards | credit cards | pl use | credit card | |
        pocket_money | Pocket money | pocket money for children | idea | pocket money allowance | |
        cash_cards | Cash or card | cash | use | cash coins notes | |
        banks | Banks | banks | pl place | bank account | |
        investing | Investing | investing | skill | invest stocks shares | invest money | invested money
        debt | Debt | debt | neg | debt loan owe | |
        lottery | The lottery | the lottery | idea | lottery win ticket | |
        bargains | Bargains | finding bargains | skill fun | bargain cheap deal | find bargains | found bargains
        rent | Rent | rent | neg | rent apartment landlord | |
        salaries | Salaries | salaries | pl idea | salary pay | |
        tips_money | Tips | leaving tips |  | tip waiter | leave tips | left tips
        piggy_banks | Piggy banks | piggy banks | pl | piggy bank coins | |
        subscriptions | Subscriptions | monthly subscriptions | pl neg buy | subscription monthly | |
        crypto | Cryptocurrency | cryptocurrency | idea | crypto bitcoin | |
        borrowing | Borrowing money | borrowing money | neg | borrow lend money | |
        expensive_hobbies | Expensive hobbies | expensive hobbies | pl | hobby expensive | |
        prices | Rising prices | rising prices | pl neg | price inflation expensive | |
        banking_apps | Banking apps | banking apps | pl use | bank app | |
        charity | Giving to charity | giving to charity |  | charity donate | give to charity | gave to charity
        money_talk | Talking about money | talking about money |  | money talk | talk about money | talked about money
        coins | Coin collections | old coins | pl | coin collect | |
        taxes | Taxes | taxes | pl neg idea | tax taxes | |
        allowances | Spending money | spending money on yourself | fun daily | spend treat yourself | spend money on yourself | spent money on yourself
        financial_advice | Financial advice | financial advice | abs | advice money finance | |
        wealth | Being rich | being rich | idea | rich wealthy money | |
    """),
    "smalltalk": parse("""
        weekend_plans | Weekend plans | planning your weekend | | weekend plans | plan your weekend | planned your weekend
        favorite_colors | Colors | bright colors | pl | color colour bright | |
        morning_drinks | Morning drinks | tea | buy | tea drink morning | |
        nicknames | Nicknames | nicknames | pl | nickname name | |
        birthdays | Birthdays | birthdays | pl | birthday age | |
        hometowns | Hometowns | hometowns | pl | hometown city town | |
        animals | Animals | animals | pl | animal pet zoo | |
        holidays_public | Public holidays | public holidays | pl | holiday public day off | |
        jokes | Jokes | telling jokes | fun | joke funny | tell jokes | told jokes
        ice_cream | Ice cream | ice cream | buy | ice cream dessert | |
        chocolate | Chocolate | chocolate | buy | chocolate sweet | |
        parks | Parks | city parks | pl place | park green | |
        zoos | Zoos | zoos | pl place | zoo animals | |
        sunsets | Sunsets | watching the sunset | fun place daily | sunset evening sky | watch the sunset | watched the sunset
        people_watching | People-watching | people-watching | fun place | people watch cafe | |
        lucky_numbers | Lucky numbers | lucky numbers | pl | lucky number | |
        flowers | Flowers | flowers | pl buy | flower garden | |
        city_life | City life | city life |  | city busy | |
        countryside | The countryside | the countryside | place | countryside village farm | |
        breakfast_food | Breakfast | breakfast |  | breakfast morning | |
        superstitions | Superstitions | superstitions | pl | superstition luck | |
        street_art | Street art | street art |  | graffiti street art | |
        good_news | Good news | sharing good news |  | news good | share good news | shared good news
        compliments | Compliments | compliments | pl | compliment nice | |
        small_pleasures | Small pleasures | small pleasures | pl | pleasure simple happy | |
        sleep_talk | Dreams | night dreams | pl abs | dream sleep night | |
        famous_people | Famous people | famous people | pl | famous star | |
    """),
}
