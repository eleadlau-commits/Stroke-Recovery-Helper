package srh.core

/**
 * User-facing strings. PROVISIONAL: the Cantonese is the author's draft and must be checked by a native speaker
 * and the clinical partner before real use. Messages never say "wrong"; they are chosen by key, never generated.
 */
object TextBank {
    private val ui = mapOf(
        "title" to ("語言練習" to "Word practice"),
        "start" to ("開始" to "Start"),
        "prompt.name" to ("呢個係乜嘢？" to "What is this?"),
        "prompt.copy" to ("同我一齊講" to "Say it with me"),
        "praise" to ("好叻！" to "Well done!"),
        "encourage" to ("好接近喇" to "Nearly there"),
        "together" to ("一齊睇吓" to "Let's look together"),
        "rest" to ("休息吓" to "Time for a rest"),
        "done" to ("完成" to "Finished"),
        "next" to ("下一個" to "Next"),
        "hint" to ("提示" to "Hint"),
        "stop" to ("停止" to "Stop"),
        "tired" to ("攰喇" to "I'm tired"),
        "showme" to ("睇答案" to "Show me"),
        "self.got" to ("我講到" to "I got it"),
        "self.near" to ("差少少" to "Nearly"),
        "self.not" to ("講唔到" to "Not yet"),
        "self.said" to ("我講咗" to "I said it"),
        "skip" to ("跳過" to "Skip"),
        "m.match" to ("配對" to "Match"),
        "m.say" to ("講出嚟" to "Say it"),
        "m.repeat" to ("跟我讀" to "Repeat"),
        "m.read" to ("朗讀" to "Read aloud"),
        "say.go" to ("講出嚟" to "Say it"),
        "read.go" to ("讀出嚟" to "Read it"),
        "read.done" to ("讀完" to "Finished"),
        "read.again" to ("再讀一次" to "Try again"),
        "say.again" to ("再講一次" to "Try again"),
        "heard.like" to ("聽落似「{}」。聽多次，再試吓" to "That sounded like \"{}\". Listen and try again"),
        "say.done" to ("講完" to "Finished"),
        "say.checking" to ("聽緊…" to "Checking…"),
        "listen.again" to ("再聽一次" to "Listen again"),
        "try.again" to ("再試一次" to "Try again"),
        "say.now" to ("跟住講" to "Say it now"),
        "hear.me" to ("聽我講" to "Hear myself"),
        "playing" to ("播放緊" to "Playing"),
        "answer" to ("回答" to "Answer"),
        "rec.stop" to ("講完" to "Finished"),
        "mic.off" to ("咪高峰未開：請照顧者幫手" to "Microphone is off: ask your carer"),
        "novoice" to ("冇聲" to "No voice"),
        "hold.open" to ("照顧者：請按住個鎖嚟打開設定" to "Carer: press and hold the lock to open settings"),
        "ask.another" to ("再問" to "Ask another"),
        "chat.lot" to ("講咗好多" to "A lot"),
        "chat.few" to ("幾個字" to "A few words"),
        "chat.none" to ("未講" to "Not yet"),
        "board.mine.empty" to ("你加嘅字會喺度出現" to "Words you add appear here"),
        "chat.empty" to ("未有相：請照顧者加相" to "No photos yet: ask your carer to add some"),
        "read.how" to ("讀得點樣？" to "How did that go?"),
        "m.build" to ("砌字" to "Build"),
        "m.phrases" to ("日常用語" to "Phrases"),
        "m.games" to ("遊戲" to "Games"),
        "who" to ("而家邊個用？" to "Who is using it?"),
        "who.patient" to ("我自己" to "Me"),
        "who.together" to ("一齊用" to "Together"),
        "who.carer" to ("照顧者" to "Carer"),
        "m.today" to ("今日練習" to "Today"),
        "g.words" to ("字詞" to "Words"),
        "g.games" to ("遊戲" to "Games"),
        "g.people" to ("親友" to "People"),
        "g.carer" to ("照顧者" to "Carer"),
        "m.together" to ("一齊練" to "Together"),
        "m.pace" to ("輪流估" to "Get it across"),
        "m.chat" to ("睇相傾偈" to "Photo chat"),
        "m.talk" to ("傾偈練習" to "Conversation"),
        "m.describe" to ("講圖" to "Describe"),
        "m.board" to ("我想講" to "Say something"),
        "listen" to ("聽" to "Listen"),
        "record" to ("錄音" to "Record"),
        "myvoice" to ("我把聲" to "My voice"),
        "back" to ("返回" to "Back"),
        "noted" to ("收到" to "Thank you"),
        "match.tap" to ("㩒「%s」嘅圖" to "Tap the picture for “%s”"),
        "match.tap.listen" to ("㩒你聽到嘅圖" to "Tap the picture you hear"),
        "undo" to ("退一步" to "Undo"),
        "find" to ("邊個係？" to "Which one?"),
        "carer.right" to ("啱" to "Right"),
        "carer.close" to ("接近" to "Close"),
        "carer.notyet" to ("未得" to "Not yet"),
        "carer.noanswer" to ("冇答" to "No answer"),
        "carer.undo" to ("改返" to "Undo"),
        "cue.carrier.food" to ("我想食 ＿＿" to "I want to eat ＿＿"),
        "cue.carrier.other" to ("呢個係 ＿＿" to "This is a ＿＿"),
    )
    private val categories = mapOf(
        "food" to ("食物" to "food"), "vehicle" to ("交通工具" to "vehicle"), "animal" to ("動物" to "animal"),
        "cutlery" to ("餐具" to "cutlery"), "kitchen" to ("廚房用品" to "kitchen item"), "drink" to ("飲品" to "drink"),
        "clothing" to ("衣服" to "clothing"), "number" to ("數字" to "number"),
        // every category in the word bank, so the "what group" hint never shows an English key in Cantonese
        "household" to ("屋企用品" to "household item"), "action" to ("動作" to "action"), "adjective" to ("形容詞" to "describing word"),
        "body" to ("身體部位" to "body part"), "clothes" to ("衫褲鞋襪" to "clothes"), "feeling" to ("感覺" to "feeling"), "health" to ("健康" to "health"),
        "hobby" to ("興趣" to "hobby"), "money" to ("錢" to "money"), "nature" to ("大自然" to "nature"), "people" to ("人物" to "person"),
        "place" to ("地方" to "place"), "social" to ("同人打交道" to "being with people"), "time" to ("時間" to "time"), "transport" to ("交通工具" to "transport"),
        "family" to ("屋企人" to "family"), "phrase" to ("日常用語" to "phrase"),
    )
    private val emojis = mapOf(
        "apple" to "🍎", "orange" to "🍊", "banana" to "🍌", "rice" to "🍚", "chocolate" to "🍫", "vegetable" to "🥬",
        "car" to "🚗", "train" to "🚆", "bus" to "🚌", "bicycle" to "🚲", "taxi" to "🚕",
        "dog" to "🐕", "cat" to "🐈", "horse" to "🐎", "cow" to "🐄", "pig" to "🐖", "fish" to "🐟", "goose" to "🪿", "rat" to "🐀",
        "knife" to "🔪", "fork" to "🍴", "spoon" to "🥄", "kettle" to "🫖", "pot" to "🍲", "cup" to "☕", "fridge" to "🧊",
        "water" to "💧", "tea" to "🍵", "cap" to "🧢",
    )

    /** Carer-facing plain-English label for a class. Never shown to the patient. */
    fun plain(c: ErrorClass): String = when (c) {
        ErrorClass.CORRECT -> "Correct"
        ErrorClass.TRANSLATION_EQUIVALENT -> "Right word, other language"
        ErrorClass.ACCEPTED_VARIANT -> "Correct, relaxed pronunciation"
        ErrorClass.TONE_ERROR -> "Right sounds, wrong tone"
        ErrorClass.PHONOLOGICAL -> "Sound-alike word"
        ErrorClass.SEMANTIC -> "Related meaning"
        ErrorClass.MIXED -> "Related in meaning and sound"
        ErrorClass.SHARED_MORPHEME -> "Shares a word part"
        ErrorClass.PARTIAL_WORD -> "Part of the word"
        ErrorClass.HOMOPHONE_CHARACTER -> "Same-sound character"
        ErrorClass.VISUAL -> "Look-alike character"
        ErrorClass.ORTHOGRAPHIC -> "Near spelling or character"
        ErrorClass.CIRCUMLOCUTION -> "Described it"
        ErrorClass.PERSEVERATION -> "Repeated an earlier answer"
        ErrorClass.NEOLOGISM -> "Made-up word"
        ErrorClass.UNRELATED -> "Unrelated word"
        ErrorClass.UNRESOLVED -> "Not sure (carer decides)"
        ErrorClass.NO_RESPONSE -> "No answer"
    }

    fun ui(key: String, lang: Lang): String = ui[key]?.let { if (lang == Lang.YUE) it.first else it.second } ?: key
    /** Every key of the patient strings (for tests). */
    fun uiKeys(): Set<String> = ui.keys
    fun category(category: String, lang: Lang): String = categories[category]?.let { if (lang == Lang.YUE) it.first else it.second } ?: category
    /** Placeholder picture for the prototype; real photos (including personal ones) replace this. */
    /** Pictures registered by the item bank (and carer-added items) at start-up. */
    val extraPictures = HashMap<String, String>()
    fun picture(conceptId: String): String = extraPictures[conceptId] ?: emojis[conceptId] ?: "❓"
}
