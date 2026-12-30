package com.example.data

/**
 * The words [OrderTextReader] knows. web/src/lib/orderWords.ts holds the same lists for the iPhone
 * version, and order_text_cases.json tests both, so change them together.
 *
 * Every Arabic word is written folded: ا for أإآ, ه for ة, ي for ى and ئ, و for ؤ.
 */
internal object OrderWords {
    enum class MoneyKind { TOTAL, DEPOSIT, REMAINING }

    fun words(text: String): Set<String> = text.split(' ').filterTo(LinkedHashSet()) { it.isNotEmpty() }
    private fun phrases(text: String): List<String> = text.split('|').map { it.trim() }.filter { it.isNotEmpty() }

    val MONEY_LABELS = listOf(
        MoneyKind.DEPOSIT to phrases(
            "المبلغ المدفوع|المبلغ المقدم|مبلغ العربون|مبلغ الديبوزيت|تحت الحساب|العربون|عربون|المقدم|مقدم|الديبوزيت|ديبوزيت|الديبوزت|ديبوزت|الديبوسيت|ديبوسيت|" +
            "الديبوزيد|ديبوزيد|المدفوع|مدفوع|دفعت|دفعنا|دفعوا|دافعين|دافعه|دافع|دفع|حولت|حولنا|محول|سددت|سدد|استلمت|واصل|down payment|deposit|advance|paid"
        ),
        MoneyKind.REMAINING to phrases(
            "المبلغ المتبقي|المبلغ الباقي|المتبقي|متبقي|يتبقي|هيتبقي|الباقي|باقي|الفاضل|فاضل|remaining|balance|rest|left"
        ),
        MoneyKind.TOTAL to phrases(
            "المبلغ الاجمالي|المبلغ الكلي|السعر الاجمالي|السعر الكلي|اجمالي المبلغ|اجمالي السعر|الاجمالي|اجمالي|التوتال|توتال|السعر|سعر|المبلغ|مبلغ|" +
            "الاتفاق|اتفاق|متفقين|اتفقنا|الحساب|حساب|التكلفه|القيمه|التمن|total price|total|price|amount|cost"
        )
    )

    /** Long enough that one wrong, missing or swapped letter still means the same word. */
    val MONEY_TYPOS = listOf(
        MoneyKind.DEPOSIT to words("العربون عربون الديبوزيت ديبوزيت المدفوع deposit"),
        MoneyKind.REMAINING to words("المتبقي remaining"),
        MoneyKind.TOTAL to words("الاجمالي اجمالي المبلغ")
    )

    /** Words that may stand between an amount and its name without meaning anything else. */
    val MONEY_GAP = words("كان هو هي اللي منهم منها منه ب من بس حوالي كام يبقي ده دي و is was of")

    /** A number after one of these is the price of an add-on or part of an address, never the price of the order. */
    val BEFORE_NOT_MONEY = words(
        "البوم الالبوم ريلز ريل الريلز درون الدرون برومو البرومو طباعه الطباعه كانفس تابلوه مواصلات المواصلات تصريح التصريح تذاكر التذاكر دخول الدخول ايجار " +
        "خصم الخصم شارع عماره عمار مبني فيلا شقه الشقه الدور دور بلوك قطعه كيلو طريق رقم بوابه مجموعه مرحله حي ايصال الايصال اوردر الاوردر album reels drone"
    )

    /** "2 reels 4500": the reels are already counted, so what follows is the price. */
    val COUNTED = words("ريلز ريل البوم درون برومو كانفس تابلوه reels reel album drone")

    /** Things counted in hundreds: the number before one is never money. */
    val AFTER_NOT_MONEY = words("صوره صور الصوره متر فرد افراد شخص اشخاص نسخه photos photo people")

    val PAYMENTS = listOf(
        PaymentMethod.INSTAPAY to phrases("انستاباي|انستا باي|انستباي|instapay|insta pay"),
        PaymentMethod.VODAFONE_CASH to phrases("فودافون كاش|فودافون|vodafone cash|vodafone"),
        PaymentMethod.BANK_TRANSFER to phrases("تحويل بنكي|حواله بنكيه|bank transfer"),
        PaymentMethod.CARD to phrases("فيزا|visa")
    )

    val CASH = words("كاش نقدي نقدا cash")

    val NUMBER_WORDS = mapOf(
        "واحده" to 1, "واحد" to 1, "اتنين" to 2, "اثنين" to 2, "تلاته" to 3, "ثلاثه" to 3, "تلات" to 3, "تلت" to 3, "ثلاث" to 3, "اربعه" to 4, "اربع" to 4, "خمسه" to 5, "خمس" to 5, "سته" to 6, "ست" to 6,
        "سبعه" to 7, "سبع" to 7, "تمانيه" to 8, "تمنيه" to 8, "ثمانيه" to 8, "تمن" to 8, "تمان" to 8, "تسعه" to 9, "تسع" to 9, "عشره" to 10, "عشر" to 10, "حداشر" to 11, "احداشر" to 11, "اتناشر" to 12,
        "اطناشر" to 12, "تلتاشر" to 13, "اربعتاشر" to 14, "خمستاشر" to 15, "ستاشر" to 16, "سبعتاشر" to 17, "تمنتاشر" to 18, "تسعتاشر" to 19, "عشرين" to 20
    )

    /** Thousands written as one word. */
    val THOUSAND_WORDS = mapOf(
        "الف" to 1000, "الفين" to 2000, "تلتلاف" to 3000, "تلاتلاف" to 3000, "اربعتلاف" to 4000, "ربعتلاف" to 4000, "خمستلاف" to 5000,
        "ستلاف" to 6000, "ستتلاف" to 6000, "سبعتلاف" to 7000, "تمنتلاف" to 8000, "تمانتلاف" to 8000, "تسعتلاف" to 9000, "عشرتلاف" to 10000
    )

    val HUNDRED_WORDS = mapOf(
        "ميتين" to 200, "مايتين" to 200, "تلتميه" to 300, "تلاتميه" to 300, "ثلاثمايه" to 300, "ربعميه" to 400, "اربعميه" to 400, "اربعمايه" to 400, "خمسميه" to 500, "خمسمايه" to 500,
        "ستميه" to 600, "ستمايه" to 600, "سبعميه" to 700, "سبعمايه" to 700, "تمنميه" to 800, "تمانميه" to 800, "ثمانمايه" to 800, "تسعميه" to 900, "تسعمايه" to 900
    )

    /** What to look for, and how it is written in the order. */
    val OCCASIONS = listOf(
        "كتب كتاب" to "كتب كتاب", "كتب الكتاب" to "كتب كتاب", "عقد قران" to "كتب كتاب", "عقد القران" to "كتب كتاب", "عيد ميلاد" to "عيد ميلاد",
        "زفاف" to "زفاف", "خطوبه" to "خطوبة", "شبكه" to "شبكة", "تخرج" to "تخرج", "بورتريه" to "بورتريه", "سبوع" to "سبوع",
        "save the date" to "Save the date", "wedding" to "زفاف", "engagement" to "خطوبة", "graduation" to "تخرج", "birthday" to "عيد ميلاد",
        "فرح" to "زفاف", "حنه" to "حنة"
    )

    /** Also girls' names, so they only count when they stand alone. */
    val NAME_OCCASIONS = words("فرح حنه")

    /** A place starts at one of these. The article is left out of the lists and taken off the text. */
    val PLACE_TYPES = words(
        "قصر فندق قاعه قاعات شارع حي مدينه نادي كمبوند فيلا حديقه حدايق جنينه ستوديو كنيسه مسجد جامع دار ميدان كورنيش برج عماره محطه منتجع قريه مطعم " +
        "كافيه قلعه متحف جزيره شاليه مزرعه بارك مول ممشي كوبري جامعه كليه اوتيل روف منطقه طريق اوبرا " +
        "hotel palace street club hall villa compound garden gardens resort studio cafe restaurant park mall museum tower lepalais"
    )

    /** Names of areas: the words before one belong to it when they are not a person's name. */
    val AREAS = words(
        "تجمع زمالك معادي مهندسين دقي مقطم عباسيه هرم منيل مريوطيه الرحاب مدينتي زايد حلوان شبرا جيزه قاهره اسكندريه الشروق العبور الزيتون فيصل عجوزه " +
        "امبابه منصوره طنطا زقازيق اسماعيليه بورسعيد السويس فيوم الساحل الجونه الغردقه zamalek maadi heliopolis zayed"
    )

    val AREA_PAIRS = phrases("مدينه نصر|مصر الجديده|مصر القديمه|وسط البلد|جاردن سيتي|الشيخ زايد|عين شمس|حدايق القبه|حدايق الاهرام|nasr city|new cairo|garden city")

    val LANDMARKS = phrases(
        "بورتو نايل|بورتو سيشن|ديفرنت لوكيشن|ليفل لوكيشن|نايل كرستال|نايل كريستال|" +
        "قصر محمد علي باشا|قصر الامير محمد علي|قصر محمد علي|قصر البارون|قصر عابدين|قصر المنيل|قصر الامير طاز|قصر عايشه فهمي|قصر المنتزه|قلعه صلاح الدين|" +
        "قلعه قايتباي|القلعه|حديقه الازهر|الازهر بارك|حديقه الاسماك|حديقه الميريلاند|الميريلاند|حديقه متحف الطفل|متحف الطفل|حديقه مركز الطفل|الحديقه الدوليه|" +
        "حديقه الاورمان|حديقه الحريه|حديقه الحيوان|حديقه الاسره|فاميلي بارك|شارع المعز|الاهرامات|اهرامات الجيزه|المتحف المصري الكبير|المتحف المصري|المتحف الكبير|" +
        "كايرو فيستيفال سيتي|كايرو فيستيفال|القناطر الخيريه|مكتبه الاسكندريه|دار الاوبرا|برج القاهره|baron palace|baron empain palace|manial palace|al azhar park|azhar park|family park"
    )

    /** A name right after one of these is still the name of the place. */
    val PLACE_TITLES = words("الشيخ الامير الملك المشير الشهيد السيد السيده سيدي الدكتور الامام الحاج عبد ابو")

    /** A place ends here, and so does a package. */
    val STOPS = words(
        "تاكيد قبل بعد لو عشان علشان لان وبعدين ثم عايز عايزه عايزين عاوز عاوزه عاوزين محتاج محتاجه محتاجين ممكن بليز ياريت وعايز وعايزه وعايزين يكون نكون هنكون هيكون " +
        "انا احنا مش بدون من غير اللي before after because we want need"
    )

    val SESSION_WORDS = words("سيشن السيشن فوتوسيشن تصوير البوم برومو session photosession promo")

    /** These start a package too, unless a hall is called that. */
    val PACKAGE_START = words("باقه الباقه باكدج الباكدج فيديو جولد الجولد سيلفر السيلفر بلاتينيوم البلاتينيوم gold silver platinum package")

    val PACKAGE_MORE = words(
        "سيشن فوتوسيشن برومو ريلز ريل البوم الالبوم فيديو درون تصوير طباعه كانفس جولد الجولد سيلفر السيلفر بلاتينيوم البلاتينيوم فقط بس كامل كامله هاف داي فول نص نصف يوم اليوم ساعه ساعات ساعتين خارجي داخلي " +
        "سينمائي سينماتيك session photosession promo reels reel album video drone only full half day hours hour cinematography cinematic gold silver platinum package outdoor indoor + &"
    )

    val PLACE_LEAD = words("في ف هو هي هيكون هتكون")

    val PACKAGE_LEAD = words("هحجز هنحجز احجز عايز عايزه عاوز عاوزه حابه حابب باقه باكدج معاكم يوم")

    val PHONE_WORDS = words(
        "رقم الرقم رقمي موبايل الموبايل تليفون التليفون واتس الواتس واتساب الواتساب ت و او تاني اخر phone mobile whatsapp tel"
    )

    val FILLERS = words("و او في ف ال الموافق الساعه الوقت وقت جنيه ج جم ده دي هو هي منهم منها منه ب بتاريخ + & at on in")

    val GREETINGS = words(
        "السلام سلام عليكم عليكو ورحمه رحمه الله وبركاته وعليكم صباح مساء الخير النور الفل اهلا هاي الو شكرا لو سمحت سمحتي سمحتم فضلك من تمام " +
        "الف مبروك مبارك يا hi hello thanks thank you please good morning evening"
    )

    val NOT_NAMES = words(
        "الف مبروك يا مبلغ المبلغ حساب الحساب سعر السعر عربون العربون ديبوزيت الديبوزيت السلام سلام عليكم صباح مساء الخير النور شكرا لو سمحت سمحتي سمحتم اهلا هاي الو عايز عايزه عايزين عاوز عاوزه عاوزين حابه حابب حابين ممكن انا احنا " +
        "تمام ان شاء الله باقي الباقي مع من كام بكام التفاصيل البيانات بيانات تفاصيل دي ده معاك معاكي حضرتك حضرتكم محتاج محتاجه محتاجين نعمل اعمل نحجز احجز " +
        "اتفقنا هنا بعد قبل عشان علشان مش كده بس كمان الاوردر اوردر الحجز حجز جديد عميل الفرح يوم اليوم الوقت كله كلها جنيه في hi hello thanks please the and with for we want need"
    )

    /** First names seen often, to tell a person from a place or a word. The studio's own clients are added to these. */
    val FIRST_NAMES = words(
        "محمد احمد محمود عمار مصطفي علي عمر عمرو خالد كريم يوسف ابراهيم اسماعيل حسن حسين سعيد سيد السيد عادل طارق هشام وليد ياسر سامح سمير سامي هاني عماد ايمن اشرف " +
        "شريف تامر رامي مروان مازن زياد اياد ادهم ادم سيف اسلام عبد عبدالله عبدالرحمن عبدالعزيز عبدالحميد عبدالفتاح عبدالمنعم عبدالناصر عبدالوهاب الله الرحمن الرحيم " +
        "العزيز الحميد الفتاح المنعم الناصر الوهاب الحي الخالق العظيم الحليم الوارث القادر اللطيف الرازق الدين ابو بلال بهاء علاء ضياء جمال كمال جلال نبيل نادر ناصر " +
        "منصور ماجد مجدي محسن مدحت ممدوح مؤمن مومن مينا مايكل جورج بيتر مارك جون كيرلس فادي فارس فتحي فوزي فاروق فهد فرج قاسم لؤي لوي معاذ معتز هيثم وائل وايل " +
        "يحيي يونس ياسين زكريا رمضان شعبان رجب جمعه صلاح صالح صبري صابر رضا رفعت رافت راضي ربيع رشاد رشيد حازم حاتم حسام حمدي حماده حمزه حنفي امير امين انس انور " +
        "اسامه ايهاب ايوب باسم باسل بدر بسام توفيق ثروت جابر جاد جعفر خليل داود زين سلامه سلمان سليمان سليم شادي شاكر شهاب شوقي طه طلعت عاصم عاطف عامر عباس عثمان عرفه " +
        "عزت عزيز عصام عطيه عطا عوض عيسي عيد غريب لطفي متولي مراد مسعد موسي نصر نعيم نور وحيد وجيه عربي قطب عبده بهجت ميدو " +
        "ساره منه مني نورهان نوران نورا نوره هاجر هبه هدي هند هنا هاله هايدي ياسمين ياسمينا يارا يمني اسراء اسماء اميره امنيه امل اماني امال ايمان ايه الاء انجي اروي " +
        "بسمه بسنت بسمله تقي تسنيم جني جنا جميله جيهان جهاد حبيبه حنان خديجه خلود داليا دعاء دنيا دينا رانيا رحمه رضوي رغده رقيه رنا رنيم روان روميساء ريم ريهام ريتا رشا " +
        "زينب زهره سلمي سلوي سما سمر سميره سناء سهام سهيله سهي سوزان سوسن شاهنده شيرين شيماء شهد شروق شمس صفاء عائشه عايشه عبير عزه علا علياء غاده فاطمه فريده فرح لمياء " +
        "هدير غدير فواد مهيتاب ماهيتاب ماهي زينه لارا جومانا جويريه ملاك رودينا لوجين جودي ريماس حلا تالا سجده نوال كوثر عفاف انتصار فتحيه كريمه سعاد ندي ندا صفوت بيشوي ابانوب بولا " +
        "مارتينا كريستين كارولين فيرونيا ايرين ساندي ساندرا يوستينا جاسمين روفيده رفيده شهيره ابتسام احلام اشجان سحر سوميه سميه سندس صابرين عواطف نعمه نجلا نهله هاله وسام " +
        "ليلي لينا لبني مارينا ماريا ماجده مروه مريم ملك منار مها مي ميار مياده ميرنا ميرال نادين نادين نانسي نجلاء نجوي نرمين نسمه نهي نهال نيره وفاء ولاء " +
        "mohamed mohammed muhammad ahmed mahmoud mostafa mustafa ali omar amr khaled karim kareem youssef yousef ibrahim hassan hussein tarek hany sherif tamer ramy mina " +
        "sara sarah mona menna nour nada nourhan hagar heba hend yasmin yasmine yara esraa asmaa amira aya dina rana reem salma shimaa shahd fatma farida farah mariam maryam mai nadine"
    )
}
