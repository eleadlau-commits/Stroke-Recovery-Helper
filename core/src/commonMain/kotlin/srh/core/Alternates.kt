package srh.core

/**
 * Other everyday Cantonese words for the same picture, accepted as right in naming (2026-12-22: he said 磅 for the scales and was
 * marked wrong). Each is text and Jyutping. One is added to a word only when no other item in the bank is written or said that way.
 */
object Alternates {
    val yue: Map<String, List<Pair<String, String>>> = mapOf(
        "scales" to listOf("磅" to "bong6"),
        "headphones" to listOf("耳機" to "ji5 gei1"),
        "teacher" to listOf("先生" to "sin1 saang1", "老師傅" to "lou5 si1 fu2"),
        "hungry" to listOf("餓" to "ngo6", "好肚餓" to "hou2 tou5 ngo6"),
        "thirsty" to listOf("好口渴" to "hou2 hau2 hot3"),
        "tv" to listOf("電視機" to "din6 si6 gei1"),
        "car" to listOf("車" to "ce1", "私家車" to "si1 gaa1 ce1"),
        "fridge" to listOf("冰箱" to "bing1 soeng1"),
        "key" to listOf("鑰匙" to "joek6 si4"),
        "umbrella" to listOf("雨遮" to "jyu5 ze1", "雨傘" to "jyu5 saan3"),
        "spoon" to listOf("湯匙" to "tong1 ci4", "羹" to "gang1"),
        "tomato" to listOf("番茄" to "faan1 ke2"),
        "soap" to listOf("梘" to "gaan2"),
        "watch" to listOf("錶" to "biu1"),
        "policeman" to listOf("差人" to "caai1 jan4", "警員" to "ging2 jyun4"),
        "mother" to listOf("阿媽" to "aa3 maa1", "媽咪" to "maa1 mi4"),
        "father" to listOf("阿爸" to "aa3 baa4", "爹哋" to "de1 di4"),
        "grandmother" to listOf("嫲嫲" to "maa4 maa4", "阿嫲" to "aa3 maa4"),
        "grandfather" to listOf("爺爺" to "je4 je2", "阿爺" to "aa3 je4"),
        "cat" to listOf("貓仔" to "maau1 zai2"),
        "dog" to listOf("狗仔" to "gau2 zai2"),
        "bird" to listOf("雀" to "zoek3"),
        "bicycle" to listOf("腳踏車" to "goek3 daap6 ce1"),
        "mtr" to listOf("港鐵" to "gong2 tit3"),
        "aircon" to listOf("冷氣" to "laang5 hei3"),
        "sofa" to listOf("沙發" to "saa1 faat3"),
        "toilet" to listOf("洗手間" to "sai2 sau2 gaan1"),
        "nappy" to listOf("尿布" to "niu6 bou3"),
        "lift" to listOf("𨋢" to "lip1"),
        "rubbishbin" to listOf("垃圾筒" to "laap6 saap3 tung2"),
        "shop" to listOf("舖" to "pou3", "商店" to "soeng1 dim3"),
        "chair" to listOf("櫈" to "dang3"),
        "glasses" to listOf("眼鏡" to "ngaan5 geng2"),
    )
}
