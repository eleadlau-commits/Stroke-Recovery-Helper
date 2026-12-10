package srh.core

/**
 * Small bilingual seed lexicon for tests and demos. NOT reviewed by a Cantonese-speaking SLT: never ship as a clinical content pack.
 * Jyutping and relations must be checked by the clinical partner before real use.
 */
object Seed {
    private fun yue(id: String, c: String, vararg forms: Form, loan: Boolean = false, visual: List<String> = emptyList()) =
        Lexeme("$id.yue", c, Lang.YUE, forms.toList(), loan, visual)
    private fun en(id: String, c: String, vararg text: String, ph: List<String>) =
        Lexeme("$id.en", c, Lang.EN, text.mapIndexed { i, t -> Form(t, FormKind.TEXT, phonemes = if (i == 0) ph else null) })
    private fun sp(t: String, jp: String) = Form(t, FormKind.SPOKEN, jp)
    private fun wr(t: String, jp: String) = Form(t, FormKind.WRITTEN_SWC, jp)
    private fun feat(k: FeatureKind, yue: List<String>, en: List<String>) = Feature(k, mapOf(Lang.YUE to yue, Lang.EN to en))

    fun lexicon(): Lexicon {
        val c = listOf(
            Concept("apple", "food"), Concept("orange", "food"), Concept("banana", "food"), Concept("rice", "food"),
            Concept("chocolate", "food"), Concept("vegetable", "food"),
            Concept("car", "vehicle"), Concept("train", "vehicle"), Concept("bus", "vehicle"), Concept("bicycle", "vehicle"), Concept("taxi", "vehicle"),
            Concept("dog", "animal"), Concept("bat", "animal"), Concept("goose", "animal"), Concept("pig", "animal"), Concept("noodles", "food"),
            Concept("sad", "adjective"), Concept("bad", "adjective"), Concept("all", "function"), Concept("strength", "abstract"), Concept("person", "human"),
            Concept("enter", "action"), Concept("sun", "nature"), Concept("eye", "body"), Concept("horse", "animal"), Concept("cow", "animal"), Concept("cat", "animal"), Concept("rat", "animal"), Concept("fish", "animal"),
            Concept("knife", "cutlery"), Concept("fork", "cutlery"), Concept("spoon", "cutlery"),
            Concept("kettle", "kitchen", listOf(
                feat(FeatureKind.USE, listOf("煮水", "滾水", "燒水"), listOf("boil", "heat water")),
                feat(FeatureKind.LOCATION, listOf("廚房"), listOf("kitchen")))),
            Concept("pot", "kitchen"), Concept("cup", "kitchen"), Concept("fridge", "kitchen"),
            Concept("water", "drink"), Concept("tea", "drink"),
            Concept("cap", "clothing"), Concept("nine", "number"),
        ).let { list -> list.map { if (it.id == "cat") Concept("cat", "animal", listOf(
            feat(FeatureKind.ASSOCIATION, listOf("喵", "鬍鬚"), listOf("meow", "whiskers")),
            feat(FeatureKind.CATEGORY, listOf("寵物"), listOf("pet")))) else it } }
        val l = listOf(
            yue("apple", "apple", sp("蘋果", "ping4 gwo2")), en("apple", "apple", "apple", ph = listOf("AE", "P", "AH", "L")),
            yue("orange", "orange", sp("橙", "caang2")), en("orange", "orange", "orange", ph = listOf("AO", "R", "AH", "N", "JH")),
            yue("banana", "banana", sp("香蕉", "hoeng1 ziu1")), en("banana", "banana", "banana", ph = listOf("B", "AH", "N", "AE", "N", "AH")),
            yue("rice", "rice", sp("飯", "faan6")), en("rice", "rice", "rice", ph = listOf("R", "AY", "S")),
            yue("chocolate", "chocolate", sp("朱古力", "zyu1 gu1 lik1"), loan = true), en("chocolate", "chocolate", "chocolate", ph = listOf("CH", "AO", "K", "L", "AH", "T")),
            yue("vegetable", "vegetable", sp("菜", "coi3"), visual = listOf("tea")), en("vegetable", "vegetable", "vegetable", ph = listOf("V", "EH", "JH", "T", "AH", "B", "AH", "L")),
            yue("car", "car", sp("汽車", "hei3 ce1")), en("car", "car", "car", ph = listOf("K", "AA", "R")),
            yue("train", "train", sp("火車", "fo2 ce1")), en("train", "train", "train", ph = listOf("T", "R", "EY", "N")),
            yue("bus", "bus", sp("巴士", "baa1 si2"), loan = true), en("bus", "bus", "bus", ph = listOf("B", "AH", "S")),
            yue("bicycle", "bicycle", sp("單車", "daan1 ce1")), en("bicycle", "bicycle", "bicycle", "bike", ph = listOf("B", "AY", "S", "IH", "K", "AH", "L")),
            yue("taxi", "taxi", sp("的士", "dik1 si2"), loan = true), en("taxi", "taxi", "taxi", ph = listOf("T", "AE", "K", "S", "IY")),
            yue("dog", "dog", sp("狗", "gau2")), en("dog", "dog", "dog", ph = listOf("D", "AO", "G")),
            yue("horse", "horse", sp("馬", "maa5")), en("horse", "horse", "horse", ph = listOf("HH", "AO", "R", "S")),
            yue("cow", "cow", sp("牛", "ngau4")), en("cow", "cow", "cow", ph = listOf("K", "AW")),
            yue("bat", "bat", sp("蝙蝠", "pin1 fuk1")), en("bat", "bat", "bat", ph = listOf("B", "AE", "T")),
            yue("goose", "goose", sp("鵝", "ngo4")), en("goose", "goose", "goose", ph = listOf("G", "UW", "S")),
            yue("pig", "pig", sp("豬", "zyu1")), en("pig", "pig", "pig", ph = listOf("P", "IH", "G")),
            yue("noodles", "noodles", sp("粉", "fan2")), en("noodles", "noodles", "noodles", ph = listOf("N", "UW", "D", "AH", "L", "Z")),
            yue("sad", "sad", sp("悲", "bui1")), en("sad", "sad", "sad", ph = listOf("S", "AE", "D")),
            yue("bad", "bad", sp("差", "caa1")), en("bad", "bad", "bad", ph = listOf("B", "AE", "D")),
            yue("all", "all", sp("都", "dou1")), en("all", "all", "all", ph = listOf("AO", "L")),
            yue("strength", "strength", sp("力", "lik6")), en("strength", "strength", "strength", ph = listOf("S", "T", "R", "EH", "NG", "TH")),
            yue("person", "person", sp("人", "jan4"), visual = listOf("enter")), en("person", "person", "person", ph = listOf("P", "ER", "S", "AH", "N")),
            yue("enter", "enter", sp("入", "jap6"), visual = listOf("person")), en("enter", "enter", "enter", ph = listOf("EH", "N", "T", "ER")),
            yue("sun", "sun", sp("日", "jat6"), visual = listOf("eye")), en("sun", "sun", "sun", ph = listOf("S", "AH", "N")),
            yue("eye", "eye", sp("目", "muk6"), visual = listOf("sun")), en("eye", "eye", "eye", ph = listOf("AY")),
            yue("cat", "cat", sp("貓", "maau1")), en("cat", "cat", "cat", ph = listOf("K", "AE", "T")),
            yue("rat", "rat", sp("老鼠", "lou5 syu2")), en("rat", "rat", "rat", ph = listOf("R", "AE", "T")),
            yue("fish", "fish", sp("魚", "jyu4")), en("fish", "fish", "fish", ph = listOf("F", "IH", "SH")),
            yue("knife", "knife", sp("刀", "dou1"), visual = listOf("strength")), en("knife", "knife", "knife", ph = listOf("N", "AY", "F")),
            yue("fork", "fork", sp("叉", "caa1")), en("fork", "fork", "fork", ph = listOf("F", "AO", "R", "K")),
            yue("spoon", "spoon", sp("匙羹", "ci4 gang1")), en("spoon", "spoon", "spoon", ph = listOf("S", "P", "UW", "N")),
            yue("kettle", "kettle", sp("水煲", "seoi2 bou1")), en("kettle", "kettle", "kettle", ph = listOf("K", "EH", "T", "AH", "L")),
            yue("pot", "pot", sp("煲", "bou1")), en("pot", "pot", "pot", ph = listOf("P", "AA", "T")),
            yue("cup", "cup", sp("杯", "bui1")), en("cup", "cup", "cup", ph = listOf("K", "AH", "P")),
            yue("fridge", "fridge", sp("雪櫃", "syut3 gwai6"), wr("冰箱", "bing1 soeng1")),
            Lexeme("fridge.en", "fridge", Lang.EN, listOf(Form("fridge", FormKind.TEXT, phonemes = listOf("F", "R", "IH", "JH")), Form("refrigerator", FormKind.TEXT))),
            yue("water", "water", sp("水", "seoi2")), en("water", "water", "water", ph = listOf("W", "AO", "T", "ER")),
            yue("tea", "tea", sp("茶", "caa4"), visual = listOf("vegetable")), en("tea", "tea", "tea", ph = listOf("T", "IY")),
            yue("cap", "cap", sp("帽", "mou2")), en("cap", "cap", "cap", ph = listOf("K", "AE", "P")),
            yue("nine", "nine", sp("九", "gau2")), en("nine", "nine", "nine", ph = listOf("N", "AY", "N")),
        )
        val r = listOf(
            Relation("kettle", "tea", RelKind.ASSOCIATE), Relation("tea", "cup", RelKind.ASSOCIATE),
            Relation("bicycle", "car", RelKind.COORDINATE), Relation("taxi", "car", RelKind.SUBORDINATE),
        )
        // Test fixture word list; a real build needs a full licensed dictionary for both languages.
        val real = setOf("tiger", "lion", "table", "chair", "window", "bird", "mouse", "老虎", "獅子", "鳥").map(::norm).toSet()
        return Lexicon(c, l, r, realWords = real)
    }
}
