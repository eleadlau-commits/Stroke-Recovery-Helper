package com.srh.helper

import srh.core.Lang

/**
 * Carer-side text in Cantonese (draft, needs a native check). Only the carer shell goes through this: tabs, titles, section headers, settings and dashboard rows.
 * Anything not in the table stays in English. Switch with Settings > Carer language.
 */
object CarerText {
    @Volatile var lang: Lang = Lang.EN
    private val yue = mapOf(
        "Home" to "主頁", "Library" to "字庫", "Progress" to "進度", "Settings" to "設定", "Dashboard" to "總覽", "Word library" to "字庫",
        "Add a word" to "加字", "Edit word" to "改字", "Check-in" to "測試", "Games" to "遊戲", "Backup and restore" to "備份同還原", "Credits and licences" to "鳴謝同授權", "How to use" to "使用方法", "Profile" to "個人資料",
        "Patient view" to "病人畫面",
        "Next steps" to "下一步", "Words to revisit" to "要再練嘅字", "Account" to "帳戶", "Practice" to "練習", "Accessibility (patient side)" to "輔助功能（病人畫面）", "Device" to "裝置", "Data" to "資料", "Support" to "支援",
        "Run a check-in" to "做一次測試", "20 words, no hints: the honest measure of progress" to "20 個字，冇提示，最真實嘅進度", "Add a word, name or photo" to "加字、名或相", "Family names and favourites make practice personal" to "加家人名同鍾意嘅嘢，練習更貼身",
        "See progress and analytics" to "睇進度同分析", "Hand over to the patient" to "交畀病人", "Opens the patient's home" to "打開病人主頁",
        "Patient profile" to "病人資料", "Name, photo, handedness, carer" to "名、相、慣用手、照顧者", "Main language" to "主要語言", "Cantonese" to "廣東話", "English" to "英文",
        "Carer present in Say it" to "「講嘢」有照顧者喺度", "On: you tap Right / Close / Not yet. Off: the patient rates themselves" to "開：你㩒 啱／接近／未得。關：病人自己評",
        "Session length" to "每次練習時間", "Switch games on or off, see game levels" to "開關遊戲、睇級數",
        "Text size" to "字體大細", "Button and tile size" to "按鈕大細", "High contrast" to "高對比", "Black on white, darker buttons" to "白底黑字，較深色按鈕",
        "Start-here bar (neglect support)" to "起點條（忽略一邊）", "No-speech mode in Say it" to "「講嘢」無聲模式", "Yes / No questions about each picture instead of naming it" to "用「係／唔係」問題代替講出名稱",
        "Ignore repeat taps" to "忽略連㩒", "For tremor or spasticity: a second tap within this time is ignored" to "手震或痙攣：喺呢段時間內嘅第二下會被忽略",
        "Audio only" to "只聽聲音", "Most pictures at once in Match" to "配對最多同時幾張圖",
        "Lock to Patient mode" to "鎖定喺病人模式", "Opens straight to the patient's home. Hold the lock to get back here" to "直接打開病人主頁。長㩒鎖頭返嚟呢度",
        "Backup and restore" to "備份同還原", "Words, photos, voices, settings and log in one file" to "字、相、聲、設定同紀錄收埋一個檔案", "Share practice log" to "分享練習紀錄", "Send the log file by email or chat" to "用電郵或訊息傳送",
        "Speech recognition" to "語音辨識", "Carer language" to "照顧者介面語言", "Days this week" to "今個星期練習日數", "Days in total" to "總共日數", "Words to revisit" to "要再練嘅字", "Last check-in" to "上次測試",
    )
    fun tr(s: String): String = if (lang == Lang.YUE) yue[s] ?: s else s
}
