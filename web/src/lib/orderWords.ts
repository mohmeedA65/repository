/*
 * The words orderText.ts knows. app/src/main/java/com/example/data/OrderWords.kt holds the same
 * lists for Android, and order_text_cases.json tests both, so change them together.
 *
 * Every Arabic word is written folded: ا for أإآ, ه for ة, ي for ى and ئ, و for ؤ.
 */

export type MoneyKind = 'TOTAL' | 'DEPOSIT' | 'REMAINING';

export const words = (text: string) => new Set(text.split(' ').filter(Boolean));
const phrases = (text: string) => text.split('|').map((p) => p.trim()).filter(Boolean);

export const MONEY_LABELS: [MoneyKind, string[]][] = [
  [
    'DEPOSIT',
    phrases(
      'المبلغ المدفوع|المبلغ المقدم|مبلغ العربون|مبلغ الديبوزيت|تحت الحساب|العربون|عربون|المقدم|مقدم|الديبوزيت|ديبوزيت|الديبوزت|ديبوزت|الديبوسيت|ديبوسيت|' +
        'الديبوزيد|ديبوزيد|المدفوع|مدفوع|دفعت|دفعنا|دفعوا|دافعين|دافعه|دافع|دفع|حولت|حولنا|محول|سددت|سدد|استلمت|واصل|down payment|deposit|advance|paid'
    ),
  ],
  [
    'REMAINING',
    phrases('المبلغ المتبقي|المبلغ الباقي|المتبقي|متبقي|يتبقي|هيتبقي|الباقي|باقي|الفاضل|فاضل|remaining|balance|rest|left'),
  ],
  [
    'TOTAL',
    phrases(
      'المبلغ الاجمالي|المبلغ الكلي|السعر الاجمالي|السعر الكلي|اجمالي المبلغ|اجمالي السعر|الاجمالي|اجمالي|التوتال|توتال|السعر|سعر|المبلغ|مبلغ|' +
        'الاتفاق|اتفاق|متفقين|اتفقنا|الحساب|حساب|التكلفه|القيمه|التمن|total price|total|price|amount|cost'
    ),
  ],
];
/** Long enough that one wrong, missing or swapped letter still means the same word. */
export const MONEY_TYPOS: [MoneyKind, Set<string>][] = [
  ['DEPOSIT', words('العربون عربون الديبوزيت ديبوزيت المدفوع deposit')],
  ['REMAINING', words('المتبقي remaining')],
  ['TOTAL', words('الاجمالي اجمالي المبلغ')],
];
/** Words that may stand between an amount and its name without meaning anything else. */
export const MONEY_GAP = words('كان هو هي اللي منهم منها منه ب من بس حوالي كام يبقي ده دي و is was of');
/** A number after one of these is the price of an add-on or part of an address, never the price of the order. */
export const BEFORE_NOT_MONEY = words(
  'البوم الالبوم ريلز ريل الريلز درون الدرون برومو البرومو طباعه الطباعه كانفس تابلوه مواصلات المواصلات تصريح التصريح تذاكر التذاكر دخول الدخول ايجار ' +
    'خصم الخصم شارع عماره عمار مبني فيلا شقه الشقه الدور دور بلوك قطعه كيلو طريق رقم بوابه مجموعه مرحله حي ايصال الايصال اوردر الاوردر album reels drone'
);
/** "2 reels 4500": the reels are already counted, so what follows is the price. */
export const COUNTED = words('ريلز ريل البوم درون برومو كانفس تابلوه reels reel album drone');
/** Things counted in hundreds: the number before one is never money. */
export const AFTER_NOT_MONEY = words('صوره صور الصوره متر فرد افراد شخص اشخاص نسخه photos photo people');
export const PAYMENTS: [string, string[]][] = [
  ['INSTAPAY', phrases('انستاباي|انستا باي|انستباي|instapay|insta pay')],
  ['VODAFONE_CASH', phrases('فودافون كاش|فودافون|vodafone cash|vodafone')],
  ['BANK_TRANSFER', phrases('تحويل بنكي|حواله بنكيه|bank transfer')],
  ['CARD', phrases('فيزا|visa')],
];
export const CASH = words('كاش نقدي نقدا cash');

export const NUMBER_WORDS: Record<string, number> = {
  واحده: 1, واحد: 1, اتنين: 2, اثنين: 2, تلاته: 3, ثلاثه: 3, تلات: 3, تلت: 3, ثلاث: 3, اربعه: 4, اربع: 4, خمسه: 5, خمس: 5, سته: 6, ست: 6,
  سبعه: 7, سبع: 7, تمانيه: 8, تمنيه: 8, ثمانيه: 8, تمن: 8, تمان: 8, تسعه: 9, تسع: 9, عشره: 10, عشر: 10, حداشر: 11, احداشر: 11, اتناشر: 12,
  اطناشر: 12, تلتاشر: 13, اربعتاشر: 14, خمستاشر: 15, ستاشر: 16, سبعتاشر: 17, تمنتاشر: 18, تسعتاشر: 19, عشرين: 20,
};
/** Thousands written as one word. */
export const THOUSAND_WORDS: Record<string, number> = {
  الف: 1000, الفين: 2000, تلتلاف: 3000, تلاتلاف: 3000, اربعتلاف: 4000, ربعتلاف: 4000, خمستلاف: 5000, ستلاف: 6000, ستتلاف: 6000,
  سبعتلاف: 7000, تمنتلاف: 8000, تمانتلاف: 8000, تسعتلاف: 9000, عشرتلاف: 10000,
};
export const HUNDRED_WORDS: Record<string, number> = {
  ميتين: 200, مايتين: 200, تلتميه: 300, تلاتميه: 300, ثلاثمايه: 300, ربعميه: 400, اربعميه: 400, اربعمايه: 400, خمسميه: 500, خمسمايه: 500,
  ستميه: 600, ستمايه: 600, سبعميه: 700, سبعمايه: 700, تمنميه: 800, تمانميه: 800, ثمانمايه: 800, تسعميه: 900, تسعمايه: 900,
};

/** What to look for, and how it is written in the order. */
export const OCCASIONS: [string, string][] = [
  ['كتب كتاب', 'كتب كتاب'], ['كتب الكتاب', 'كتب كتاب'], ['عقد قران', 'كتب كتاب'], ['عقد القران', 'كتب كتاب'], ['عيد ميلاد', 'عيد ميلاد'],
  ['زفاف', 'زفاف'], ['خطوبه', 'خطوبة'], ['شبكه', 'شبكة'], ['تخرج', 'تخرج'], ['بورتريه', 'بورتريه'], ['سبوع', 'سبوع'],
  ['save the date', 'Save the date'], ['wedding', 'زفاف'], ['engagement', 'خطوبة'], ['graduation', 'تخرج'], ['birthday', 'عيد ميلاد'],
  ['فرح', 'زفاف'], ['حنه', 'حنة'],
];
/** Also girls' names, so they only count when they stand alone. */
export const NAME_OCCASIONS = words('فرح حنه');

/** A place starts at one of these. The article is left out of the lists and taken off the text. */
export const PLACE_TYPES = words(
  'قصر فندق قاعه قاعات شارع حي مدينه نادي كمبوند فيلا حديقه حدايق جنينه ستوديو كنيسه مسجد جامع دار ميدان كورنيش برج عماره محطه منتجع قريه مطعم ' +
    'كافيه قلعه متحف جزيره شاليه مزرعه بارك مول ممشي كوبري جامعه كليه اوتيل روف منطقه طريق اوبرا ' +
    'hotel palace street club hall villa compound garden gardens resort studio cafe restaurant park mall museum tower lepalais'
);
/** Names of areas: the words before one belong to it when they are not a person's name. */
export const AREAS = words(
  'تجمع زمالك معادي مهندسين دقي مقطم عباسيه هرم منيل مريوطيه الرحاب مدينتي زايد حلوان شبرا جيزه قاهره اسكندريه الشروق العبور الزيتون فيصل عجوزه ' +
    'امبابه منصوره طنطا زقازيق اسماعيليه بورسعيد السويس فيوم الساحل الجونه الغردقه zamalek maadi heliopolis zayed'
);
export const AREA_PAIRS = phrases('مدينه نصر|مصر الجديده|مصر القديمه|وسط البلد|جاردن سيتي|الشيخ زايد|عين شمس|حدايق القبه|حدايق الاهرام|nasr city|new cairo|garden city');
export const LANDMARKS = phrases(
  'بورتو نايل|بورتو سيشن|ديفرنت لوكيشن|ليفل لوكيشن|نايل كرستال|نايل كريستال|' +
    'قصر محمد علي باشا|قصر الامير محمد علي|قصر محمد علي|قصر البارون|قصر عابدين|قصر المنيل|قصر الامير طاز|قصر عايشه فهمي|قصر المنتزه|قلعه صلاح الدين|' +
    'قلعه قايتباي|القلعه|حديقه الازهر|الازهر بارك|حديقه الاسماك|حديقه الميريلاند|الميريلاند|حديقه متحف الطفل|متحف الطفل|حديقه مركز الطفل|الحديقه الدوليه|' +
    'حديقه الاورمان|حديقه الحريه|حديقه الحيوان|حديقه الاسره|فاميلي بارك|شارع المعز|الاهرامات|اهرامات الجيزه|المتحف المصري الكبير|المتحف المصري|المتحف الكبير|' +
    'كايرو فيستيفال سيتي|كايرو فيستيفال|القناطر الخيريه|مكتبه الاسكندريه|دار الاوبرا|برج القاهره|baron palace|baron empain palace|manial palace|al azhar park|azhar park|family park'
);
/** A name right after one of these is still the name of the place. */
export const PLACE_TITLES = words('الشيخ الامير الملك المشير الشهيد السيد السيده سيدي الدكتور الامام الحاج عبد ابو');
/** A place ends here, and so does a package. */
export const STOPS = words(
  'تاكيد قبل بعد لو عشان علشان لان وبعدين ثم عايز عايزه عايزين عاوز عاوزه عاوزين محتاج محتاجه محتاجين ممكن بليز ياريت وعايز وعايزه وعايزين يكون نكون هنكون هيكون ' +
    'انا احنا مش بدون من غير اللي before after because we want need'
);

export const SESSION_WORDS = words('سيشن السيشن فوتوسيشن تصوير البوم برومو session photosession promo');
/** These start a package too, unless a hall is called that. */
export const PACKAGE_START = words('باقه الباقه باكدج الباكدج فيديو جولد الجولد سيلفر السيلفر بلاتينيوم البلاتينيوم gold silver platinum package');
export const PACKAGE_MORE = words(
  'سيشن فوتوسيشن برومو ريلز ريل البوم الالبوم فيديو درون تصوير طباعه كانفس جولد الجولد سيلفر السيلفر بلاتينيوم البلاتينيوم فقط بس كامل كامله هاف داي فول نص نصف يوم اليوم ساعه ساعات ساعتين خارجي داخلي ' +
    'سينمائي سينماتيك session photosession promo reels reel album video drone only full half day hours hour cinematography cinematic gold silver platinum package outdoor indoor + &'
);
export const PLACE_LEAD = words('في ف هو هي هيكون هتكون');
export const PACKAGE_LEAD = words('هحجز هنحجز احجز عايز عايزه عاوز عاوزه حابه حابب باقه باكدج معاكم يوم');
export const PHONE_WORDS = words(
  'رقم الرقم رقمي موبايل الموبايل تليفون التليفون واتس الواتس واتساب الواتساب ت و او تاني اخر phone mobile whatsapp tel'
);
export const FILLERS = words('و او في ف ال الموافق الساعه الوقت وقت جنيه ج جم ده دي هو هي منهم منها منه ب بتاريخ + & at on in');
export const GREETINGS = words(
  'السلام سلام عليكم عليكو ورحمه رحمه الله وبركاته وعليكم صباح مساء الخير النور الفل اهلا هاي الو شكرا لو سمحت سمحتي سمحتم فضلك من تمام ' +
    'الف مبروك مبارك يا hi hello thanks thank you please good morning evening'
);
export const NOT_NAMES = words(
  'الف مبروك يا مبلغ المبلغ حساب الحساب سعر السعر عربون العربون ديبوزيت الديبوزيت السلام سلام عليكم صباح مساء الخير النور شكرا لو سمحت سمحتي سمحتم اهلا هاي الو عايز عايزه عايزين عاوز عاوزه عاوزين حابه حابب حابين ممكن انا احنا ' +
    'تمام ان شاء الله باقي الباقي مع من كام بكام التفاصيل البيانات بيانات تفاصيل دي ده معاك معاكي حضرتك حضرتكم محتاج محتاجه محتاجين نعمل اعمل نحجز احجز ' +
    'اتفقنا هنا بعد قبل عشان علشان مش كده بس كمان الاوردر اوردر الحجز حجز جديد عميل الفرح يوم اليوم الوقت كله كلها جنيه في hi hello thanks please the and with for we want need'
);

/** First names seen often, to tell a person from a place or a word. The studio's own clients are added to these. */
export const FIRST_NAMES = words(
  'محمد احمد محمود عمار مصطفي علي عمر عمرو خالد كريم يوسف ابراهيم اسماعيل حسن حسين سعيد سيد السيد عادل طارق هشام وليد ياسر سامح سمير سامي هاني عماد ايمن اشرف ' +
    'شريف تامر رامي مروان مازن زياد اياد ادهم ادم سيف اسلام عبد عبدالله عبدالرحمن عبدالعزيز عبدالحميد عبدالفتاح عبدالمنعم عبدالناصر عبدالوهاب الله الرحمن الرحيم ' +
    'العزيز الحميد الفتاح المنعم الناصر الوهاب الحي الخالق العظيم الحليم الوارث القادر اللطيف الرازق الدين ابو بلال بهاء علاء ضياء جمال كمال جلال نبيل نادر ناصر ' +
    'منصور ماجد مجدي محسن مدحت ممدوح مؤمن مومن مينا مايكل جورج بيتر مارك جون كيرلس فادي فارس فتحي فوزي فاروق فهد فرج قاسم لؤي لوي معاذ معتز هيثم وائل وايل ' +
    'يحيي يونس ياسين زكريا رمضان شعبان رجب جمعه صلاح صالح صبري صابر رضا رفعت رافت راضي ربيع رشاد رشيد حازم حاتم حسام حمدي حماده حمزه حنفي امير امين انس انور ' +
    'اسامه ايهاب ايوب باسم باسل بدر بسام توفيق ثروت جابر جاد جعفر خليل داود زين سلامه سلمان سليمان سليم شادي شاكر شهاب شوقي طه طلعت عاصم عاطف عامر عباس عثمان عرفه ' +
    'عزت عزيز عصام عطيه عطا عوض عيسي عيد غريب لطفي متولي مراد مسعد موسي نصر نعيم نور وحيد وجيه عربي قطب عبده بهجت ميدو ' +
    'ساره منه مني نورهان نوران نورا نوره هاجر هبه هدي هند هنا هاله هايدي ياسمين ياسمينا يارا يمني اسراء اسماء اميره امنيه امل اماني امال ايمان ايه الاء انجي اروي ' +
    'بسمه بسنت بسمله تقي تسنيم جني جنا جميله جيهان جهاد حبيبه حنان خديجه خلود داليا دعاء دنيا دينا رانيا رحمه رضوي رغده رقيه رنا رنيم روان روميساء ريم ريهام ريتا رشا ' +
    'زينب زهره سلمي سلوي سما سمر سميره سناء سهام سهيله سهي سوزان سوسن شاهنده شيرين شيماء شهد شروق شمس صفاء عائشه عايشه عبير عزه علا علياء غاده فاطمه فريده فرح لمياء ' +
    'هدير غدير فواد مهيتاب ماهيتاب ماهي زينه لارا جومانا جويريه ملاك رودينا لوجين جودي ريماس حلا تالا سجده نوال كوثر عفاف انتصار فتحيه كريمه سعاد ندي ندا صفوت بيشوي ابانوب بولا ' +
    'مارتينا كريستين كارولين فيرونيا ايرين ساندي ساندرا يوستينا جاسمين روفيده رفيده شهيره ابتسام احلام اشجان سحر سوميه سميه سندس صابرين عواطف نعمه نجلا نهله هاله وسام ' +
    'ليلي لينا لبني مارينا ماريا ماجده مروه مريم ملك منار مها مي ميار مياده ميرنا ميرال نادين نادين نانسي نجلاء نجوي نرمين نسمه نهي نهال نيره وفاء ولاء ' +
    'mohamed mohammed muhammad ahmed mahmoud mostafa mustafa ali omar amr khaled karim kareem youssef yousef ibrahim hassan hussein tarek hany sherif tamer ramy mina ' +
    'sara sarah mona menna nour nada nourhan hagar heba hend yasmin yasmine yara esraa asmaa amira aya dina rana reem salma shimaa shahd fatma farida farah mariam maryam mai nadine'
);
