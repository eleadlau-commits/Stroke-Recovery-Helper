package com.srh.helper

import androidx.compose.runtime.Composable
import srh.core.Lang

/** What a module needs from the shell: storage, audio, bank, engines, mic permission. */
/** [together]: started from the Together group (carer sitting with the patient): attempts are logged with carerPresent = true. */
class Env(val ctx: Ctx, val requestMic: ((Boolean) -> Unit) -> Unit, val together: Boolean = false)

/**
 * One self-contained activity (game or exercise). To add one: implement this, add it to [Modules.all]; the home screen,
 * navigation and logging pick it up. A module logs through the engines in core (append-only JSON lines) and must not
 * touch other modules. `together` modules are carer-led and carry carer coaching on screen; they log as carer-rated.
 */
interface ActivityModule {
    val id: String
    val icon: String
    /** Key in TextBank for the tile label (Cantonese and English). */
    val titleKey: String
    /** Shown on the patient home as a tile. */
    val onHome: Boolean get() = true
    @Composable fun Run(env: Env, lang: Lang, onExit: () -> Unit)
}

private class Simple(override val id: String, override val icon: String, override val titleKey: String, override val onHome: Boolean = true, val body: @Composable (Env, Lang, () -> Unit) -> Unit) : ActivityModule {
    @Composable override fun Run(env: Env, lang: Lang, onExit: () -> Unit) = body(env, lang, onExit)
}

object Modules {
    /** Order here is the order of tiles on the patient home screen. */
    val all: List<ActivityModule> = listOf(
        Simple("match", "🖼️", "m.match") { e, l, x -> MatchScreen(e.ctx, l, x, together = e.together) },
        Simple("say", "🗣️", "m.say") { e, l, x -> if (e.ctx.store.noSpeech) YesNoScreen(e.ctx, l, x) else SayScreen(e.ctx, l, x, together = e.together, requestMic = e.requestMic) },
        Simple("repeat", "🔁", "m.repeat") { e, l, x -> RepeatScreen(e.ctx, l, false, x, e.requestMic, together = e.together) },
        Simple("read", "📖", "m.read") { e, l, x -> ReadScreen(e.ctx, l, e.together, x, e.requestMic) },
        Simple("readtogether", "📖", "m.read", onHome = false) { e, l, x -> ReadScreen(e.ctx, l, true, x, e.requestMic) },
        Simple("build", "🔤", "m.build") { e, l, x -> BuildScreen(e.ctx, l, x, together = e.together) },
        Simple("phrases", "💬", "m.phrases") { e, l, x -> RepeatScreen(e.ctx, l, true, x, e.requestMic, together = e.together) },
        Simple("together", "🤝", "m.together") { e, l, x -> SayScreen(e.ctx, l, x, together = true, requestMic = e.requestMic) },
        Simple("chat", "📷", "m.chat") { e, l, x -> ChatScreen(e.ctx, l, x) },
        Simple("talk", "🗨️", "m.talk", onHome = false) { e, l, x -> TalkScreen(e.ctx, l, x) },
        Simple("describe", "🖼️", "m.describe", onHome = false) { e, l, x -> DescribeScreen(e.ctx, l, x) },
        Simple("board", "📣", "m.board") { e, l, x -> BoardScreen(e.ctx, l, x) },
        Simple("pace", "🤝", "m.pace", onHome = false) { e, l, x -> PaceScreen(e.ctx, l, x) },
        Simple("gamestoday", "🎮", "m.games", onHome = false) { e, l, x -> GamesToday(e.ctx, l, x) },
        Simple("games", "🎮", "m.games") { e, l, x -> GamesHome(e.ctx, l, x) },
    )
    /** Groups on the patient home. Games and the talk board have their own cards. */
    private val groups = mapOf("words" to listOf("match", "say", "repeat", "phrases", "read", "build"), "people" to listOf("together", "chat", "talk", "describe"), "together" to listOf("together", "pace", "chat", "talk", "describe", "match", "readtogether", "board"))
    /** Online activities and the online feature each needs; they only appear when switched on, keyed and connected, so an offline phone never sees a dead tile. */
    private val onlineNeeds = mapOf("talk" to srh.online.Feature.CONVERSATION, "describe" to srh.online.Feature.DESCRIBE)
    fun group(name: String, focus: String = "words", c: Ctx? = null): List<ActivityModule> {
        // Placement focus reorders the Words page: "stories" leads with reading, phrases and building; "board" with the simplest picture and naming tasks.
        val ids = (groups[name] ?: emptyList()).let { g -> if (name != "words") g else when (focus) {
            "stories" -> listOf("read", "phrases", "build", "say", "repeat", "match").filter { it in g }
            "board" -> listOf("match", "say", "repeat", "phrases", "build", "read").filter { it in g }
            else -> g } }
        return ids.filter { id -> onlineNeeds[id]?.let { f -> c != null && c.online.ready(f) } ?: true }.map { byId(it) }
    }
    /** Today: a short mixed plan, run one after another. */
    val today = listOf("match", "say", "gamestoday", "repeat")
    fun byId(id: String) = all.first { it.id == id }
}
