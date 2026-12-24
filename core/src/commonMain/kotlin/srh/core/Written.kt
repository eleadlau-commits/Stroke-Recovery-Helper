package srh.core

/**
 * How Cantonese text is written on screen, and what the voice reads.
 * CANTONESE = written Cantonese as spoken (我哋唔係睇電視). STANDARD = Standard Written Chinese, 書面語, Traditional characters as in Hong Kong (我們不是看電視).
 * BOTH = Standard Written Chinese, with the spoken Cantonese wording shown underneath where the two differ.
 *
 * What is SAID (the practice target, its voice and its Jyutping) is set by [Written.speechTarget]; see [SpeechTarget].
 */
enum class WrittenStyle { CANTONESE, STANDARD, BOTH }

/**
 * What the voice says where the written (書面語) form and the spoken word differ: carer setting "Voice under written Chinese"
 * (Settings > Practice, `Store.speechTarget`). Only matters under [WrittenStyle.STANDARD] and [WrittenStyle.BOTH]; under 口語 the voice
 * always says the spoken word. Owner's decision (E, 2026-12-11): a carer setting, default [SHOWN]. (The referee had recommended [SPLIT].)
 * - [SHOWN] "Written form", the default (PR 55): the written form is said as written everywhere (站 zaam6, 吃 hek3). Under 書面語 it is shown
 *   alone with its own Jyutping; under Both the spoken line stays under it.
 * - [SPLIT] "Split by task": naming, repeating, the talk board, games and cues say the spoken word (食 sik6, 企 kei5), shown under the written
 *   label; reading tasks (Read aloud, the reading route, stories, copying a word: the `reading` parameters) read the written form.
 * - [ALWAYS_SPOKEN] "Spoken form": the voice always says the spoken word, reading tasks included; the written text is only a label.
 */
enum class SpeechTarget { SHOWN, SPLIT, ALWAYS_SPOKEN }

/**
 * Where a setting the screens read is kept. The core keeps a plain value; the app swaps in a holder backed by Compose state, so a screen
 * that read the setting redraws as soon as the carer changes it.
 */
open class Setting<T>(initial: T) { open var value: T = initial }

/**
 * A word as shown: [text] and its [jyutping]; when the spoken word differs and is shown too, the [spoken] line and its Jyutping;
 * [voice] is what the voice reads and [voiceJyutping] its Jyutping (the practice target).
 */
class ShownForm(val text: String, val jyutping: String?, val spoken: String?, val spokenJyutping: String?, val voice: String) {
    val voiceJyutping: String? get() = if (voice == text) jyutping else if (voice == spoken) spokenJyutping else null
}

/**
 * Jyutping of Standard Written Chinese (書面語) forms, read in Cantonese: 站 zaam6, 看書 hon3 syu1, 不是 bat1 si6. Generated into
 * content/pack/written_jyutping.tsv (text TAB jyutping) by tools/written_forms.py (ToJyutping, then content/src/jp_fixes.tsv and
 * content/src/written_jp_fixes.tsv). The app loads it with the word bank; tests check it covers every written word and phrase.
 */
object WrittenJyutping {
    @kotlin.concurrent.Volatile private var table: Map<String, String> = emptyMap()
    val size get() = table.size
    fun load(tsv: String) { table = parse(tsv) }
    fun parse(tsv: String): Map<String, String> = tsv.lineSequence().map { it.trimEnd('\r') }.filter { it.isNotBlank() && !it.startsWith("#") }
        .mapNotNull { l -> l.split('\t').takeIf { it.size >= 2 && it[1].isNotBlank() }?.let { it[0] to it[1].trim() } }.toMap()
    fun of(text: String): String? = table[text]
}

/**
 * Turns written Cantonese into Standard Written Chinese (書面語) by rule, then by whole-string corrections.
 * DRAFT: the rules and corrections are Claude's, not a native teacher's. A wrong line is fixed by adding it to [FIX] (whole string, exact).
 * The text the app holds stays the spoken Cantonese; only what is shown changes, so audio and speech checks never see the converted text.
 */
object Written {
    @kotlin.concurrent.Volatile var style: WrittenStyle = WrittenStyle.CANTONESE

    /** Where [speechTarget] is kept; the app sets an observable holder (Compose state) at start. */
    @kotlin.concurrent.Volatile var speechTargetSetting: Setting<SpeechTarget> = Setting(SpeechTarget.SHOWN)

    /** What the voice says under written Chinese: the carer setting "Voice under written Chinese" (default [SpeechTarget.SHOWN]). */
    var speechTarget: SpeechTarget
        get() = speechTargetSetting.value
        set(v) { speechTargetSetting.value = v }

    /**
     * True when the voice reads the written (書面語) form: under 書面語 or Both, everywhere with [SpeechTarget.SHOWN], only in a reading task
     * (Read aloud, the reading route, stories, copying a written word) with [SpeechTarget.SPLIT], never with [SpeechTarget.ALWAYS_SPOKEN].
     */
    fun readsWritten(reading: Boolean = false): Boolean = style != WrittenStyle.CANTONESE && when (speechTarget) {
        SpeechTarget.SHOWN -> true
        SpeechTarget.SPLIT -> reading
        SpeechTarget.ALWAYS_SPOKEN -> false
    }

    /**
     * Which bundled placeholder clip a word plays: "yue" (content/audio/<id>.yue.m4a, the spoken word) or "yue-swc" (<id>.yue-swc.m4a, the
     * written form), the latter only when the written form [differs] and is read as written ([readsWritten]).
     */
    fun clipTag(differs: Boolean, reading: Boolean = false): String = if (differs && readsWritten(reading)) "yue-swc" else "yue"

    /** True when a word label carries the spoken word under the written one: Both always; 書面語 whenever the voice says the spoken word. */
    fun showsSpokenLine(reading: Boolean = false): Boolean = style == WrittenStyle.BOTH || (style == WrittenStyle.STANDARD && !readsWritten(reading))

    /** Text to show for a piece of Cantonese, in the current style. [person]: 佢 means he or she (stories, scripts) rather than it (questions about a picture). */
    fun show(yue: String, person: Boolean = false): String = if (style == WrittenStyle.CANTONESE) yue else swc(yue, person)

    /** The spoken Cantonese under the written line in BOTH, or null when there is nothing different to show. */
    fun spokenLine(yue: String, person: Boolean = false): String? = if (style != WrittenStyle.BOTH) null else yue.takeIf { swc(it, person) != it }

    /** The spoken Cantonese behind a converted string, so audio that only receives the shown text still speaks Cantonese. */
    fun spokenOf(shown: String): String = back[shown] ?: if (' ' in shown) shown.split(' ').joinToString(" ") { back[it] ?: it } else shown

    /**
     * What the Cantonese voice reads for [text] (spoken Cantonese, or a string already converted for the screen). The spoken Cantonese,
     * except where [readsWritten] (see [SpeechTarget]): then the written form, what is on screen (站 zaam6). A piece that is already
     * a converted string is kept, so 他 in a story stays 他.
     */
    fun voiceOf(text: String, person: Boolean = false, reading: Boolean = false): String =
        if (!readsWritten(reading)) spokenOf(text)
        else if (text in back) text
        else text.split(' ').joinToString(" ") { if (it in back) it else swc(it, person) }

    /** The written (書面語) form of a spoken word, or null when it is written the same. Independent of the style setting. */
    fun writtenFormOf(yue: String): String? = swc(yue).takeIf { it != yue && it.isNotBlank() }

    /**
     * What a word looks like on screen in the current style, and what is said. [writtenJp] gives the Jyutping of a written form
     * ([WrittenJyutping], else a per-character guess). [written]: the item's own written form, when the content sets one (phrases.tsv).
     * [reading]: a reading task (see [readsWritten]).
     * - 口語, or a word written the same: the spoken word, its Jyutping, its voice.
     * - Read as written ([readsWritten]): the written form, its own Jyutping, read aloud as written (站 zaam6); under Both the spoken line
     *   and its Jyutping stay under it, under 書面語 the written form is shown alone.
     * - Otherwise (書面語 or Both): the written form with its Jyutping, the spoken word and its Jyutping under it; the voice says the spoken word.
     */
    fun form(yue: String, jp: String?, written: String? = null, writtenJp: (String) -> String? = { WrittenJyutping.of(it) }, reading: Boolean = false): ShownForm {
        val w = written?.takeIf { it.isNotBlank() && it != yue } ?: writtenFormOf(yue)
        return when {
            style == WrittenStyle.CANTONESE || w == null -> ShownForm(yue, jp, null, null, yue)
            readsWritten(reading) -> if (style == WrittenStyle.BOTH) ShownForm(w, writtenJp(w), yue, jp, w) else ShownForm(w, writtenJp(w), null, null, w)
            else -> ShownForm(w, writtenJp(w), yue, jp, yue)
        }
    }

    private val cache = HashMap<String, String>()
    private val back = HashMap<String, String>()

    /** Standard Written Chinese for [yue]. Cached; safe to call often. */
    /**
     * The written pronoun for a word (2026-12-24, the lead: "分清楚男仔他、女仔她、死物它、動物牠"): 他 for a man or boy, 她 for a woman or
     * girl, 牠 for an animal, 它 for a thing.
     */
    fun pronounFor(category: String, id: String): Char = when {
        category == "animal" -> '牠'
        category == "people" -> if (id in FEMALE) '她' else '他'
        else -> '它'
    }
    private val FEMALE = setOf("mother", "grandmother", "sister", "wife", "granddaughter", "girl", "old_woman", "aunt", "daughter", "nun")

    /** As [swc], with 佢 written as [who] (他 她 它 牠): use when the sentence is about a known person, animal or thing. */
    fun swc(yue: String, who: Char): String = if ("佢" !in yue) swc(yue) else swc(yue, person = true).replace('他', who)

    fun swc(yue: String, person: Boolean = false): String {
        // Nothing to convert without Chinese characters, except the Cantonese "BB" for a baby. (A character standing alone as a letter in a
        // word game is not a word: those cells are marked verbatim, srh.games.Cell, so 仔 as a choice for 薯＿ never becomes 兒子.)
        if (yue.isEmpty() || (yue.none { it.code in 0x4E00..0x9FFF } && "BB" !in yue)) return yue
        val key = if (person) "\u0001$yue" else yue
        cache[key]?.let { return it }
        val out = FIX[yue] ?: convert(yue, person)
        if (cache.size > 20000) { cache.clear(); back.clear() }
        cache[key] = out
        if (out != yue) back[out] = yue
        return out
    }

    private fun convert(s: String, person: Boolean): String {
        // one left-to-right pass, longest phrase first at each position, so an entry that maps to itself protects a word
        val sb = StringBuilder(); var i = 0
        while (i < s.length) {
            var hit = false
            for (n in minOf(MAXLEN, s.length - i) downTo 1) {
                val to = PHRASES[s.substring(i, i + n)] ?: continue
                sb.append(to); i += n; hit = true; break
            }
            if (!hit) { sb.append(s[i]); i++ }
        }
        var t = sb.toString()
        for ((re, to) in RULES) t = re.replace(t, to)
        t = t.replace("佢", if (person) "他" else "它")
        return t
    }

    private val PHRASES: Map<String, String> = PHRASE_TABLE.trim().lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        .associate { it.split("|").let { p -> p[0] to p.getOrElse(1) { "" } } }
    private val MAXLEN = PHRASES.keys.maxOf { it.length }

    /** Context rules, applied in order after the phrases: Java regex | replacement ($1 for groups). */
    private val RULES: List<Pair<Regex, String>> = RULE_TABLE.trim().lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        .map { val i = it.lastIndexOf(" =>"); Regex(it.substring(0, i)) to it.substring(i + 3).trim() }

    /** Whole strings the rules get wrong: spoken Cantonese | Standard Written Chinese. */
    private val FIX: Map<String, String> = FIX_TABLE.trim().lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        .associate { it.split("|").let { p -> p[0] to p[1] } }
}

// Phrases: matched longest first in one pass. Colloquial on the left, written on the right. An entry mapping to itself protects a word from shorter rules.
private const val PHRASE_TABLE = """
# words and fixed phrases
# item cues (content/src/cues.tsv): colloquial words with a plain written form
親戚|親戚
搽|塗
黐|黏
好嘈|很吵
好痕|很癢
痕痕|癢癢
喉嚨痕|喉嚨癢
跌親|跌傷
滑親|滑倒
激親|惹怒
好傷心|很傷心
好開心|很開心
好光|很亮
好稠|很稠
杰身|濃稠
好核突|很難看
好眼瞓|很睏
好需要|很需要
著好|穿好
個轆|個輪子
# bank words still colloquial after the rules (found by the written-style audit)
打乞嗤|打噴嚏
好嬲|很生氣
嬲|生氣
掟|扔
攬|抱
# already written words that hold a colloquial character: kept as they are (返回 must not become 回回)
返回|返回
往返|往返
返還|返還
返航|返航
返老還童|返老還童
# the Cantonese BB for a baby
BB仔|嬰兒
BB車|嬰兒車
BB床|嬰兒床
BB|嬰兒
我哋|我們
你哋|你們
佢哋|他們
人哋|別人
屋企人|家人
返屋企|回家
喺屋企|在家
屋企|家
唔好意思|不好意思
唔該晒|多謝
唔該，|麻煩你，
，唔該|，謝謝
唔該幫|請幫
唔該|謝謝
唔記得|忘記
講唔到|說不出
唔見咗|不見了
好唔好|好不好
女人|女人
女仔|女孩
男仔|男孩
係數|係數
入嚟|進來
冇事|沒事
冇力|沒有力氣
冇嘢|沒事
冇乜|沒什麼
凍檸茶|凍檸茶
凍飲|凍飲
嚟緊|就來
睇住|看著
唔該 |請 
好返|好轉
好叻|很棒
叻|棒
靚|漂亮
好嘢|太好了
日頭|白天
光猛|光亮
帶遮|帶雨傘
用遮|用雨傘
張檯|桌
檯|桌
檯面|桌面
落完雨|下完雨
唔知|不知道
# 我知道 is already written: 我知 → 我知道 must not make it 我知道道
我知道|我知道
我知|我知道
唔明|不明白
估計|估計
借借|借過
咩咩|咩咩
好唔舒服|很不舒服
好唔開心|很不開心
得唔好|得不好
耳仔|耳朵
雀仔|小鳥
車仔|手推車
好肚餓|很餓
肚餓|肚子餓
幾好|還好
下晝|下午
傾咗|聊了
傾吓|聊聊
得閒|有空
屋企嘢|家居用品
拎|拿
褸|外套
想點|想怎樣
煲水|燒水
阿女|女兒
阿媽|媽媽
阿爸|爸爸
成日|經常
一啖|一口
有啲人|有些人
煮嘢食|煮東西吃
雪嘢食|冷藏食物
叉嘢食|叉食物
講晒|說完
搵晒|找齊
早晨|早安
揀|選
洗面|洗臉
匙羹|湯匙
畀邊個|給誰
俾邊個|給誰
最啱一齊|最適合一起
啱放|適合放
講台|講台
講演|講演
講吓|說說
講電話|講電話
停低|停下
生果|水果
仔同新抱|兒子和媳婦
新抱|媳婦
兔仔|小兔
貓仔|小貓
熊仔|小熊
鴨仔|小鴨
杯仔|小杯
格仔|格子
腸仔|香腸
鎚仔|小錘
骰仔|骰子
靚仔|帥哥
姪仔|姪兒
仔女|子女
細路女|小女孩
手巾仔|手帕
煲仔飯|煲仔飯
艇仔粥|艇仔粥
雞蛋仔|雞蛋仔
仲夏|仲夏
仲裁|仲裁
凍結|凍結
凍膠|凍膠
解凍|解凍
雪凍|雪凍
凍親|著涼
凍奶茶|凍奶茶
冷衫|毛衣
襤褸|襤褸
廣東話|廣東話
你嚟估|你來猜
估吓|猜猜
估下|猜猜
唔使驚|不用怕
好驚|很怕
我驚|我怕
除衫|脫衣服
返祖|返祖
靚女|美女
雨褸|雨衣
大褸|大衣
得唔得閒|有沒有空
每日|每天
得唔得|可以嗎
鍾唔鍾意|喜不喜歡
咗喇|了
做乜嘢|做什麼
做咩嘢|做什麼
係乜嘢|是什麼
定係|還是
邊日|哪天
影相|拍照
好多相|很多照片
鎖匙|鑰匙
枱面|桌面
枱|桌
張枱|桌子
咭|卡
入面|裏面
出面|外面
跌咗喺度|掉在這裏
跌咗|掉了
唔使驚|不用怕
牛仔|牛仔
公仔|公仔
唔使|不用
唔好|不要
唔得|不行
唔識|不會
係咪|是不是
係唔係|是不是
係咩|是嗎
都係|也是
淨係|只是
就係|就是
關係|關係
係|是
冇問題|沒問題
冇見|沒見
冇聽|沒聽
冇去|沒去
冇食|沒吃
冇飲|沒喝
冇做|沒做
冇睇|沒看
冇講|沒說
冇|沒有
食咗飯未|吃了飯沒有
未呀？|沒有？
乜嘢|什麼
咩嘢|什麼
做咩|做什麼
做乜|做什麼
係乜|是什麼
乜|什麼
咩|什麼
啲咩|點什麼
有啲|有點
少少|一點
多少少|一點點
啱啱|剛剛
啱唔啱|對不對
啱|對
嘢食|食物
嘢飲|飲品
食物|食物
零食|零食
飲食|飲食
飲品|飲品
飲料|飲料
講嘢|說話
做嘢|做事
嘢|東西
點解|為什麼
點樣|怎樣
點算|怎麼辦
點呀|怎樣
噉樣|這樣
咁樣|這樣
咁多|這麼多
咁|這麼
噉|這樣
邊度|哪裏
呢度|這裏
嗰日|那天
嗰度|那裏
喺度|在這裏
呢排|最近
呢陣|這時
嗰陣時|的時候
嗰陣|的時候
一陣間|一會兒
等一陣|等一會兒
一陣|一會兒
嗰|那
而家|現在
依家|現在
尋日|昨天
琴日|昨天
今日|今天
聽日|明天
今朝|今天早上
朝早|早上
晏晝|中午
夜晚|晚上
宜家|現在
幾多錢|多少錢
幾錢|多少錢
幾多|多少
幾耐|多久
幾時|什麼時候
好耐|很久
一齊|一起
鍾意|喜歡
頭先|剛才
睇醫生|看醫生
睇吓|看看
睇下|看看
試吓|試試
試下|試試
行吓|走走
行下|走走
行路|走路
行街|逛街
行花市|逛花市
出街|出門
落雨|下雨
落街|下樓
埋單|結帳
傾偈|聊天
煲滾水|燒開水
執筷子|拿筷子
執屋|收拾房子
企起身|站起來
起身|起床
瞓低|躺下
瞓覺|睡覺
眼瞓|睏
攰|累
仲有|還有
仲未|還沒有
仲|還
先可以|才可以
個仔|兒子
阿仔|兒子
個女|女兒
孫仔|孫子
後生仔|年輕人
細路|小孩
雪櫃|冰箱
雪糕|冰淇淋
士多啤梨|草莓
提子|葡萄
薯仔|馬鈴薯
粟米|玉米
車厘子|櫻桃
著衫|穿衣服
着衫|穿衣服
新衫|新衣服
衫褲|衣服
買餸|買菜
餸|菜
用嚟|用來
講出嚟|說出來
返嚟|回來
返工|上班
返|回
嚟|來
嘅|的
咗|了
喺|在
畀錢|付錢
俾人偷|被人偷
俾人睇|被人看
畀|給
俾|給
攞|拿
搵|找
揾|找
瞓|睡
諗|想
企業|企業
企鵝|企鵝
企|站
揸車|開車
揸＿＿|駕駛＿＿
揸〔〕|駕駛〔〕
揸的士|駕駛的士
揸巴士|駕駛巴士
揸|拿
搞亂晒啲嘢|弄亂了東西
佢個名|佢的名字
份禮物佢|一份禮物給佢
識游水|會游泳
識學人講嘢|會學人說話
識＿＿|會＿＿
佢個名嗎|佢的名字嗎
嗌|叫
嘈|吵
㩒|按
撳|按
凍|冷
睇|看
講|說
演講|演講
講座|講座
銀行|銀行
行人|行人
唔|不
"""

// Context rules (Java regex). Applied after the phrases.
private const val RULE_TABLE = """
# 我個頭 → 我的頭, 我部手機 → 我的手機
(我|你|他|它)[個隻部架條對本間張](?=[一-鿿]) => $1的
# 邊個 as who
邊個(?=[打照做捉話說講看睇來嚟會]|[？?]|$) => 誰
# 喺櫈度 → 在櫈上
(在[一-鿿]{1,3}?)度(?=[，。？！\s]|$) => $1上
煲(?=[粥了咗飯開]) => 煮
([一二三四五六七八九十兩半幾])個鐘(?!頭) => $1個小時
([推拿揸拎抱牽拖])住 => $1著
# 這/那/哪 for 呢 and 邊 before a measure word; 呢 elsewhere is the question particle and stays
呢(?=[個度些啲條隻間本次種一類件位樣排邊張對份杯碗架幅句袋盒包碟瓶支枝套段頁格首]) => 這
(?<![左右旁身兩一這那海天])邊(?=[個位間一日樣隻條本種類度張幅句啲些三兩四五幾]) => 哪
# 好 + adjective → 很
(?<![你最])好(?=[痛甜靜凍熱多大細開耐差悶遠近冷暖口肚高矮快慢忙辛重輕靚舒難易乾濕濃淡鹹酸苦香臭累餓飽好新心清靜接漂喜驚怕脆硬軟黏利幼厚爽滑貼皺辣聰吸油入貴平黑老粗綿])(?![吃食味聽睇看玩用]) => 很
# 好 before the gap of a sentence to finish (item cues: 大象好＿＿) → 很
好(?=＿＿) => 很
# reduplicated adjective + 哋: 甜甜哋 → 甜甜的
([一-鿿])\1哋 => $1$1的
# 食 → 吃, 飲 → 喝 (not in compounds)
(?<![糧零素飲肉主美即厭煮熟暴節餵])食(?![物品堂譜材糧指糊]) => 吃
(?<![餐冷熱凍啜])飲(?![食品料]) => 喝
# A同B → A和B, except in 不同, 同一, 相同 and the like
(?<![不相一共認贊如陪協合會等])同(?![一學事意時樣類伴志位素僚功化性情步盟義謀輩胞鄉齡等音期]) => 和
# 識 → 會 (can), not in 認識, 知識, 識字
# 啲 at the end of a phrase → 一點, otherwise 些
啲(?=[，。？！、」）\s]|$) => 一點
(?<=[早遲快慢多少大細好遠近短長高低平貴靜輕重])啲 => 一點
啲 => 些
# 七日 → 七天
([一二三四五六七八九十兩幾])日 => $1天
# 仔 alone is a son
# 話 (say)
# 影 (take a photo)
# 驚 → 怕
# wear
[着著](?=[了衫褲鞋襪新外帽衣什在]) => 穿
(?<![襯恤])衫 => 衣服
# V緊 → 正在V
# 行 (walk)
(?<![銀旅步流進執同平自發運履航飛修言品德罪銀一])行(?=[得了路過去開走不一多]) => 走
什麼東西 => 什麼
(?<=[我你他它佢們生太人家都仔女兒])話(?![題筒劇語]) => 說
(?<![電陰身背倒合錄顯幻攝眼])影(?=[了咗相張低]) => 拍
識(?=[唔不講說寫做煮用讀]) => 會
([做看睇食吃飲喝講說煮寫行走玩等打瞓睡洗食])緊 => 正在$1
傾(?=[了咗吓下計偈]) => 聊
([零一二三四五六七八九十百千萬兩幾0-9])蚊 => $1元
# sentence-final particles
喇(?=[。！？，]|$) => 了
[啦吖](?=[。！？，]|$) => 吧
[呀㗎喎囉咯啫嘛吓](?=[。！？，」]|$) =>
# a final 的 that was 嘅 after a lone adjective is fine; tidy spaces left by removed particles
\s+(?=[。！？，]) =>
"""

// Whole-string corrections: spoken Cantonese | Standard Written Chinese.
private const val FIX_TABLE = """
電梯|升降機
好呀|好的
植物嚟嘅|是植物
驚|怕
仔|兒子
冰凍過啱煲滾嘅茶，係咪？|冰比剛燒開的茶冷，是不是？
跌親，隻腳好＿＿|跌傷了，腳很＿＿
好幼好短，木造，兩頭尖|又細又短，木造，兩頭尖
# talk board phrases (唔該 alone is "thank you" in sentences; the board's "please" sets its own written form in content/phrases.tsv)
唔該等等|請等一等
唔該講慢啲|請說慢一點
對唔住|對不起
播放緊|播放中
多謝你照顧我，我知道你好辛苦|多謝你照顧我，我知道你很辛苦
今朝我準備出街，但係搵唔到鎖匙。我搵咗枱面，又搵咗袋。都冇㗎。我好心急。個仔話唔使驚，一齊慢慢搵。最後我哋喺梳化下面見到鎖匙。原來佢跌咗喺度。我哋都笑咗。以後我會將鎖匙放喺門口個盒入面。|今天早上我準備出門，但是找不到鑰匙。我找了桌面，又找了袋子，都沒有。我很心急。兒子說不用怕，一起慢慢找。最後我們在沙發下面找到鑰匙。原來它掉在那裏。我們都笑了。以後我會把鑰匙放在門口的盒子裏面。
"""
