package srh.desk

/**
 * Broader words: an answer that names the group a picture belongs to ("花" for a rose, "生果" for a mango, "動物" for a horse) is not
 * wrong, only not yet the word. It is met with "yes, it is a kind of flower: which flower?" and the next hint, not with the answer
 * (2026-12-23). Only groups whose members are plainly of that kind; the word itself is never listed for its own group ("車" is
 * accepted for a car, see srh.core.Alternates).
 */
object Broader {
    /** A broader word, its written form, and the ids it covers. */
    class Group(val spoken: String, val written: String, val ids: Set<String>)

    private fun g(spoken: String, written: String, ids: String) = Group(spoken, written, ids.split(' ').filter { it.isNotBlank() }.toSet())

    private val fruit = "apple orange banana grapes strawberry watermelon pear lemon pineapple peach mango cherry kiwi coconut durian lychee " +
        "dragonfruit pomelo papaya persimmon longan"
    private val veg = "carrot potato tomato corn mushroom onion cucumber pepper broccoli eggplant pumpkin cabbage sweetpotato peas bittermelon " +
        "wintermelon lotusroot choysum spinach lettuce beansprouts celery whiteradish"
    private val dimsum = "siumai hargow charsiubao chickenfeet springroll"

    val groups: List<Group> = listOf(
        g("花", "花", "rose lotus"),
        g("生果", "水果", fruit), g("水果", "水果", fruit),
        g("菜", "菜", veg), g("蔬菜", "蔬菜", veg),
        g("點心", "點心", dimsum),
        g("肉", "肉", "pork beef"),
        g("雀仔", "鳥", "crow parrot"), g("雀", "鳥", "crow parrot"), g("鳥", "鳥", "crow parrot"),
        g("魚", "魚", "goldfish"),
        g("蟲", "昆蟲", "butterfly bee ant cockroach mosquito"),
        g("鞋", "鞋", "slippers sandals boots"),
        g("衫", "衣服", "shirt tshirt jumper pyjamas"),
        g("褸", "外套", "raincoat"),
        g("茶", "茶", "milktea lemontea chrysanthemumtea"),
        g("酒", "酒", "beer wine"),
        g("杯", "杯", "glass mug"),
        g("車", "車", "bus taxi ambulance minibus lorry"),
        g("船", "船", "ferry"),
        g("錢", "錢", "banknote coin"), g("銀紙", "錢", "coin"),
        g("動物", "動物", "dog cat bird fish horse cow pig rabbit rat duck tiger elephant monkey frog snake turtle sheep lion panda bear deer giraffe dolphin"),
        g("生物", "動物", "dog cat horse cow pig rabbit tiger elephant monkey sheep lion panda bear deer giraffe"),
        g("嘢食", "食物", "rice noodles bread egg cake biscuit $fruit $dimsum"),
        g("飲品", "飲品", "water tea coffee juice beer wine soymilk cola milktea lemontea yuenyeung sodawater chrysanthemumtea"),
        g("嘢飲", "飲品", "water tea coffee juice beer wine soymilk cola milktea lemontea yuenyeung sodawater chrysanthemumtea"),
        g("交通工具", "交通工具", "car bus train bicycle taxi plane boat mtr ambulance minibus tram ferry motorbike lorry"),
        g("家私", "家具", "bed chair sofa table wardrobe stool bookshelf desk"),
        g("傢俬", "家具", "bed chair sofa table wardrobe stool bookshelf desk"),
    )

    /**
     * The broader word in [transcript] for picture [id], if he said one (and not the word itself, [word]). The longest match wins
     * ("水果" before "果"), and a broader word inside a longer other word does not count ("花" in "花生").
     */
    fun said(id: String, word: String, transcript: String): Group? {
        val t = transcript.filter { !it.isWhitespace() && it !in "。，、？！.,?!" }
        if (t.isEmpty() || t.contains(word)) return null
        return groups.filter { id in it.ids && (t.contains(it.spoken) || t.contains(it.written)) }
            .filter { gr -> !(gr.spoken == "花" && t.contains("花生")) && !(gr.spoken == "菜" && (t.contains("菜心") || t.contains("椰菜"))) }
            .maxByOrNull { it.spoken.length }
    }
}
