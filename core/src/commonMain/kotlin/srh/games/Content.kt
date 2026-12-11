package srh.games

import srh.core.Lang

// Content for the games. PROVISIONAL: the Cantonese is the author's draft and needs a native-speaker check (same status as TextBank).
// Pictures are emoji for now; the content pack (photos, audio) can replace them through the Android Pic() path later.

/**
 * Bilingual text. [yue] is always spoken Cantonese; [of] gives what to show, which follows the carer's written style (Written.style),
 * so audio should use [said]. [person]: 佢 in this text means he or she, not it (stories, scripts, everyday questions).
 */
class T(val yue: String, val en: String, val person: Boolean = false) {
    fun of(l: Lang) = if (l == Lang.YUE) srh.core.Written.show(yue, person) else en
    fun said(l: Lang) = if (l == Lang.YUE) yue else en
}

/** One picture or chip with its two labels. [glyph] is an emoji or short text such as "$5". */
class Cell(val glyph: String, val en: String = "", val yue: String = "", val key: String = "") {
    fun label(l: Lang) = if (l == Lang.YUE) srh.core.Written.show(yue) else en
    override fun equals(other: Any?) = other is Cell && other.glyph == glyph && other.en == en && other.yue == yue
    override fun hashCode() = glyph.hashCode() * 31 + en.hashCode()
}

object Content {
    /** key|emoji|english|cantonese. Keys are unique. */
    private const val WORDS = """
apple|🍎|apple|蘋果
banana|🍌|banana|香蕉
orange|🍊|orange|橙
grapes|🍇|grapes|提子
strawberry|🍓|strawberry|士多啤梨
watermelon|🍉|watermelon|西瓜
dog|🐶|dog|狗
cat|🐱|cat|貓
fish|🐟|fish|魚
bird|🐦|bird|鳥
horse|🐴|horse|馬
pig|🐷|pig|豬
cow|🐄|cow|牛
rabbit|🐰|rabbit|兔
shirt|👕|shirt|衫
trousers|👖|trousers|褲
shoe|👟|shoe|鞋
sock|🧦|sock|襪
hat|🧢|hat|帽
coat|🧥|coat|外套
fork|🍴|fork|叉
spoon|🥄|spoon|匙羹
knife|🔪|knife|刀
plate|🍽️|plate|碟
cup|☕|cup|杯
bowl|🥣|bowl|碗
bus|🚌|bus|巴士
car|🚗|car|車
bicycle|🚲|bicycle|單車
train|🚆|train|火車
plane|✈️|plane|飛機
boat|🚢|boat|船
bed|🛏️|bed|床
door|🚪|door|門
sofa|🛋️|sofa|梳化
lamp|💡|lamp|燈
bath|🛁|bath|浴缸
toilet|🚽|toilet|廁所
hammer|🔨|hammer|鎚
scissors|✂️|scissors|剪刀
key|🔑|key|鎖匙
wrench|🔧|spanner|扳手
broom|🧹|broom|掃帚
phone|📞|phone|電話
eye|👁️|eye|眼
ear|👂|ear|耳
nose|👃|nose|鼻
mouth|👄|mouth|口
hand|✋|hand|手
foot|🦶|foot|腳
umbrella|☂️|umbrella|遮
rain|🌧️|rain|落雨
sun|☀️|sun|太陽
sea|🌊|sea|海
tree|🌳|tree|樹
bone|🦴|bone|骨
carrot|🥕|carrot|紅蘿蔔
moon|🌙|moon|月亮
star|⭐|star|星
fire|🔥|fire|火
firetruck|🚒|fire engine|消防車
ambulance|🚑|ambulance|救護車
hospital|🏥|hospital|醫院
school|🏫|school|學校
syringe|💉|injection|針
bee|🐝|bee|蜜蜂
flower|🌸|flower|花
glasses|👓|glasses|眼鏡
headphones|🎧|headphones|耳筒
soap|🧼|soap|番梘
dustbin|🗑️|bin|垃圾桶
leaf|🍃|leaf|葉
egg|🥚|egg|蛋
chicken|🐔|chicken|雞
house|🏠|house|屋企
road|🛣️|road|馬路
station|🚉|station|車站
paper|📄|paper|紙
book|📖|book|書
a_drink|🥤|drinking|飲嘢
a_eat|🍚|eating|食嘢
a_sleep|😴|sleeping|瞓覺
a_walk|🚶|walking|行路
a_read|📚|reading|睇書
a_wash|🙌|washing hands|洗手
a_run|🏃|running|跑步
a_write|✍️|writing|寫字
a_buy|🛒|shopping|買嘢
a_call|💬|talking|傾偈
a_cook|🍳|cooking|煮嘢
a_sing|🎤|singing|唱歌
a_ride|🎫|riding|搭車
p_kitchen|🍳|kitchen|廚房
p_bedroom|🛌|bedroom|睡房
p_bathroom|🚿|bathroom|浴室
p_house|🏠|at home|屋企
p_road|🛣️|on the road|馬路
p_school|🏫|at school|學校
p_hospital|🏥|hospital|醫院
p_sea|🌊|in the sea|海入面
p_tree|🌳|in a tree|樹上
"""
    val words: Map<String, Cell> = WORDS.lines().filter { it.isNotBlank() }.map { it.split("|") }.associate { it[0] to Cell(it[1], it[2], it[3], it[0]) }
    fun w(key: String): Cell = words[key] ?: error("no word $key")

    /** Where a game key differs from the id of the same thing in the content pack (content/img). Keys with no pack picture keep their emoji. */
    private val packAlias = mapOf(
        "shoe" to "shoes", "sock" to "socks", "bath" to "bathtub", "road" to "street", "a_drink" to "drink_v", "a_eat" to "eat", "a_sleep" to "sleep",
        "a_walk" to "walk", "a_read" to "read_v", "a_wash" to "wash", "a_run" to "run", "a_write" to "write_v", "a_call" to "talk", "a_cook" to "cook_v",
        "a_sing" to "sing", "p_kitchen" to "kitchen_room", "p_bedroom" to "bedroom", "p_bathroom" to "bathroom", "p_house" to "house",
        "p_school" to "school", "p_hospital" to "hospital", "p_sea" to "sea", "p_tree" to "tree", "p_road" to "street",
    )
    fun pictureId(key: String): String = packAlias[key] ?: key

    /** Category: name, members. Used by odd-one-out, category choice, scanning and pairs. */
    class Category(val key: String, val name: T, val members: List<String>)
    val categories = listOf(
        Category("fruit", T("水果", "a fruit"), listOf("apple", "banana", "orange", "grapes", "strawberry", "watermelon")),
        Category("animal", T("動物", "an animal"), listOf("dog", "cat", "fish", "bird", "horse", "pig", "cow", "rabbit")),
        Category("clothes", T("衫褲鞋襪", "a piece of clothing"), listOf("shirt", "trousers", "shoe", "sock", "hat", "coat")),
        Category("kitchen", T("廚房用品", "something to eat with"), listOf("fork", "spoon", "knife", "plate", "cup", "bowl")),
        Category("vehicle", T("交通工具", "a vehicle"), listOf("bus", "car", "bicycle", "train", "plane", "boat")),
        Category("house", T("屋企嘢", "something in the home"), listOf("bed", "door", "sofa", "lamp", "bath", "toilet")),
        Category("tool", T("工具", "a tool"), listOf("hammer", "scissors", "key", "wrench", "broom", "phone")),
        Category("body", T("身體部位", "a part of the body"), listOf("eye", "ear", "nose", "mouth", "hand", "foot")),
    )
    fun categoryOf(key: String) = categories.firstOrNull { key in it.members }

    /** Semantic links (Pyramids-and-Palm-Trees style): cue, right answer, a near (same area, wrong) answer, and the kind of link. */
    class Link(val cue: String, val answer: String, val near: String, val kind: String)
    val links = listOf(
        Link("key", "door", "bed", "function"), Link("umbrella", "rain", "bed", "function"), Link("shoe", "sock", "spoon", "goes with"),
        Link("fork", "knife", "key", "goes with"), Link("fish", "sea", "tree", "where"), Link("bird", "tree", "bus", "where"),
        Link("dog", "bone", "carrot", "goes with"), Link("carrot", "rabbit", "cat", "goes with"), Link("bed", "a_sleep", "a_run", "function"),
        Link("car", "road", "sea", "where"), Link("train", "station", "hospital", "where"), Link("scissors", "paper", "apple", "function"),
        Link("moon", "star", "rain", "goes with"), Link("fire", "firetruck", "bicycle", "goes with"), Link("syringe", "hospital", "school", "where"),
        Link("bee", "flower", "car", "goes with"), Link("eye", "glasses", "hat", "goes with"), Link("ear", "headphones", "shoe", "goes with"),
        Link("soap", "bath", "bed", "function"), Link("spoon", "bowl", "key", "function"), Link("broom", "dustbin", "lamp", "goes with"),
        Link("tree", "leaf", "bus", "part of"), Link("chicken", "egg", "bone", "goes with"), Link("house", "door", "car", "part of"),
        Link("cup", "a_drink", "a_run", "function"), Link("book", "a_read", "a_sleep", "function"), Link("phone", "a_call", "a_cook", "function"),
    )

    /** Word web: an item and three links around it: what it is for, where it is, what goes with it. */
    class Web(val item: String, val use: String, val where: String, val goes: String)
    val webs = listOf(
        Web("cup", "a_drink", "p_kitchen", "plate"), Web("bed", "a_sleep", "p_bedroom", "lamp"), Web("fork", "a_eat", "p_kitchen", "knife"),
        Web("bus", "a_ride", "p_road", "station"), Web("book", "a_read", "p_school", "glasses"), Web("soap", "a_wash", "p_bathroom", "bath"),
        Web("phone", "a_call", "p_house", "ear"),
    )

    /** Verbs shown as pictures. */
    val actions = listOf("a_drink", "a_eat", "a_sleep", "a_walk", "a_read", "a_wash", "a_run", "a_write", "a_buy", "a_call", "a_cook", "a_sing")

    /** Yes/no facts: level 3 and 4. glyph|english|cantonese|1 yes or 0 no */
    class Fact(val glyph: String, val q: T, val yes: Boolean, val level: Int, val kwEn: String, val kwYue: String)
    val facts: List<Fact> = """
✂️|Do you cut paper with scissors?|用剪刀剪紙，係咪？|1|3|scissors|剪刀
🧢|Do you wear a hat on your feet?|帽係戴喺腳度，係咪？|0|3|hat|帽
🥄|Do you eat soup with a spoon?|用匙羹飲湯，係咪？|1|3|spoon|匙羹
🔑|Do you open a door with a key?|用鎖匙開門，係咪？|1|3|key|鎖匙
☂️|Do you use an umbrella when it is sunny and dry?|天晴嘅時候要用遮擋雨，係咪？|0|3|umbrella|遮
🛏️|Do you sleep in a bed?|喺床上面瞓覺，係咪？|1|3|bed|床
📞|Do you talk to someone on the phone?|用電話同人傾偈，係咪？|1|3|phone|電話
🍽️|Do you wash a plate in a bin?|喺垃圾桶入面洗碟，係咪？|0|3|bin|垃圾桶
🐟|Can a fish fly across the sky?|魚可以喺天空飛，係咪？|0|4|fish|魚
🚌|Is a bus bigger than a bicycle?|巴士大過單車，係咪？|1|4|bus|巴士
🌙|Can you see the sun at midnight?|半夜可以見到太陽，係咪？|0|4|sun|太陽
❄️|Is ice colder than tea that has just boiled?|冰凍過啱煲滾嘅茶，係咪？|1|4|ice|冰
🏥|Do doctors work in a hospital?|醫生喺醫院工作，係咪？|1|4|doctors|醫生
🍎|Is an apple a vegetable?|蘋果係蔬菜，係咪？|0|4|apple|蘋果
👁️|Do you see with your eyes?|用眼睇嘢，係咪？|1|4|eyes|眼
🔥|Is a fire cold?|火係凍嘅，係咪？|0|4|fire|火
""".lines().filter { it.isNotBlank() }.map { l -> l.split("|").let { Fact(it[0], T(it[2], it[1]), it[3] == "1", it[4].toInt(), it[5], it[6]) } }

    /** Everyday routines to put in order. */
    class Routine(val key: String, val title: T, val hero: String, val steps: List<Cell>)
    private fun s(g: String, en: String, yue: String) = Cell(g, en, yue)
    val routines = listOf(
        Routine("tea", T("煲茶", "Make tea"), "☕", listOf(s("🚰", "fill the kettle", "裝水落水煲"), s("🔥", "boil it", "煲滾"), s("🍵", "pour onto the tea", "沖茶"), s("🥛", "add milk", "加牛奶"))),
        Routine("teeth", T("刷牙", "Brush teeth"), "🦷", listOf(s("🧴", "put paste on", "擠牙膏"), s("🦷", "brush", "刷牙"), s("💧", "rinse", "漱口"))),
        Routine("dress", T("著衫", "Get dressed"), "👕", listOf(s("👕", "shirt", "著衫"), s("👖", "trousers", "著褲"), s("🧦", "socks", "著襪"), s("👟", "shoes", "著鞋"))),
        Routine("bus", T("搭巴士", "Take the bus"), "🚌", listOf(s("🚏", "wait at the stop", "喺巴士站等"), s("🚌", "the bus comes", "巴士到"), s("💳", "pay", "拍卡"), s("💺", "sit down", "坐低"), s("🔔", "press the bell", "㩒鐘"))),
        Routine("hands", T("洗手", "Wash hands"), "🧼", listOf(s("💧", "wet hands", "濕手"), s("🧼", "soap", "洗番梘"), s("🙌", "rub", "擦手"), s("🚿", "rinse", "沖水"), s("🧻", "dry", "抹乾"))),
        Routine("toast", T("烘麵包", "Make toast"), "🍞", listOf(s("🍞", "take bread", "拎麵包"), s("🔥", "toast it", "烘"), s("🍽️", "put on a plate", "放上碟"))),
        Routine("call", T("打電話", "Make a phone call"), "📞", listOf(s("📞", "pick up the phone", "拎起電話"), s("🔢", "dial", "撥號碼"), s("🗣️", "talk", "講嘢"), s("📴", "hang up", "收線"))),
    )

    /** Sentences to build from word tiles. level|hero|english tiles|cantonese tiles (tiles separated by a space). */
    class Sentence(val level: Int, val hero: String, val en: List<String>, val yue: List<String>)
    val sentences: List<Sentence> = """
1|🙋🥤|I drink water|我 飲 水
1|🙋🍚|I eat rice|我 食 飯
1|🙋📖|I read a book|我 睇 書
1|🙋☕|I want tea|我 要 茶
1|🐱😴|The cat sleeps|隻貓 瞓覺
2|🙋🏥|I go to hospital|我 去 醫院
2|🙋🚌|I take the bus|我 搭 巴士
2|👨🍳|He is cooking dinner|佢 煮 晚飯
2|🙋📞|I am calling my son|我 打電話 畀 個仔
2|👧🍎|She eats an apple|佢 食 蘋果
3|🙋🏠|I am at home today|我 今日 喺 屋企
3|🙋🥤|Please give me some water|唔該 畀 啲 水 我
3|🙋🛒|I went shopping this morning|我 今朝 去咗 買嘢
3|👨👓|He cannot find his glasses|佢 搵唔到 副 眼鏡
4|🙋🦶|My left foot hurts a little today|我 隻 左腳 今日 有啲 痛
4|🙋🍵|I would like a cup of tea with milk please|唔該 我 想 要 一杯 奶茶
4|🙋🚌|The bus to the hospital comes at three|去 醫院 嘅 巴士 三點 到
""".lines().filter { it.isNotBlank() }.map { l -> l.split("|").let { Sentence(it[0].toInt(), it[1], it[2].split(" "), it[3].split(" ")) } }

    /** Role-play turns: situation, what the other person says, the fitting reply, a reply that is on topic but does not fit. */
    class Exchange(val hero: String, val they: T, val ok: T, val near: T)
    val exchanges: List<Exchange> = """
🥟|What tea would you like?|你想飲咩茶？|Pu-erh, please|普洱，唔該|I like dumplings|我鍾意食點心
🥟|How many people?|你哋幾位？|Three of us|三位|It is on the table|喺張檯上面
🥟|Would you like prawn dumplings?|要唔要蝦餃？|Yes, please|要，唔該|I went there yesterday|我尋日去過
📞|Hello, how are you?|喂，你好嗎？|I am well, and you?|我好好，你呢？|The phone is on the table|電話喺檯上面
🛒|That is ten dollars|一共十蚊|Here you are|俾你|I want to go home|我想返屋企
🚌|Where are you going?|你去邊度？|To the hospital|去醫院|I came by bus|我搭巴士嚟
🏥|Where does it hurt?|邊度痛？|My foot hurts|我隻腳痛|I feel hungry|我好肚餓
👋|Good morning!|早晨！|Good morning!|早晨！|Goodbye|再見
🍚|Have you eaten?|你食咗飯未？|Yes, I have|食咗喇|I like rice|我鍾意食飯
🤝|Do you need help?|要唔要幫手？|Thank you|唔該晒|I am a teacher|我係老師
""".lines().filter { it.isNotBlank() }.map { l -> l.split("|").let { Exchange(it[0], T(it[2], it[1]), T(it[4], it[3]), T(it[6], it[5])) } }
}
