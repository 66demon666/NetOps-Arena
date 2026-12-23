package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.engine.career.CareerEngine
import com.warfarellen.netops.arena.engine.career.EventBank
import com.warfarellen.netops.arena.engine.career.Talk
import com.warfarellen.netops.arena.model.DialogCodec
import com.warfarellen.netops.arena.model.DialogGuard
import com.warfarellen.netops.arena.model.DialogMark
import com.warfarellen.netops.arena.model.DialogPlan
import com.warfarellen.netops.arena.model.DialogRole
import com.warfarellen.netops.arena.model.DialogRun
import com.warfarellen.netops.arena.model.DialogTopic
import com.warfarellen.netops.arena.model.ExamAnswer
import com.warfarellen.netops.arena.model.NotedPoint
import com.warfarellen.netops.arena.model.PointMark
import com.warfarellen.netops.arena.model.Repeats
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class DialogAiTest {
    private val config = AiConfig(apiKey = "k")
    private val prompts = mutableListOf<Pair<String, String>>()
    private val asks = listOf("Why did the printer wake up by itself?", "Who keeps the list of addresses here?", "Does my neighbour hear the whole noise?")
    private val novice = DialogRequest(DialogRole.NOVICE, "Junior", "ARP")

    private fun cases(answer: String = "A") = JSONObject().put("novice", "Аня").put("opening", "Привет, у нас ARP.").put(
        "problems", JSONArray((1..3).map { n ->
            JSONObject().put("ask", asks[n - 1]).put("question", "ARP situation number $n, what happens?").put("options", JSONArray(listOf("right $n", "b $n", "c $n", "d $n")))
                .put("answer", answer).put("idea", "secret idea $n").put("why", "because $n")
        })
    ).toString()

    private val interview = DialogPlan(
        DialogRole.INTERVIEWER, "Олег", "Инженер", "Сеть", "Здравствуйте.",
        listOf("Как вы делите офис?", "Почему упал сервер?", "Куда смотрит мониторинг?", "Чем плох туннель?", "Когда звонить клиенту?").mapIndexed { i, q -> DialogTopic("Topic ${i + 1}", q, listOf("a", "b")) }
    )

    /** A review: the given entries, and an empty one for every other topic. */
    private fun review(vararg entries: String, topics: Int = 5): String =
        """{"topics":[${(1..topics).joinToString(",") { n -> entries.firstOrNull { "\"number\":$n," in it } ?: """{"number":$n,"score":0}""" }}],"summary":"s","advice":["1","2","3","4"]}"""

    private fun answers(vararg choices: String) =
        JSONObject().put("answers", JSONArray(choices.mapIndexed { i, c -> JSONObject().put("number", i + 1).put("choice", c).put("thinking", "t") })).toString()

    /** Answers like an expert: finds "right N" wherever the app has put it. */
    private fun expert(prompt: String): String = answers(*Regex("([A-D])\\) right").findAll(prompt).map { it.groupValues[1] }.toList().toTypedArray())

    private fun ai(replies: (Int, String) -> String): DialogAi {
        var n = 0
        return DialogAi(Random(1)) { _, system, prompt, _ -> prompts += system to prompt; Result.success(replies(n++, prompt)) }
    }

    private fun ai(vararg replies: String) = ai { n, _ -> replies[n] }
    private suspend fun noviceRun() = DialogRun.start(ai { n, p -> if (n == 0) cases() else expert(p) }.prepare(config, novice).getOrThrow()).also { prompts.clear() }
    private fun deep(activity: AiActivity) = config.copy(depth = AiDepthPrefs().with(activity, AiDepth.DEEP))

    @Test
    fun `options are shuffled and the key follows`() = runTest {
        val plan = ai { n, p -> if (n == 0) cases() else expert(p) }.prepare(config, novice).getOrThrow()
        plan.topics.forEachIndexed { i, t -> assertEquals("right ${i + 1}", t.problem!!.options[t.problem!!.answer]) }
        assertTrue(plan.topics.any { it.problem!!.answer != 0 })
        assertEquals(asks, plan.topics.map { it.question })
        assertFalse("secret idea" in prompts[1].second)
    }

    @Test
    fun `without a topic the model invents a case unlike the known ones`() = runTest {
        val raw = JSONObject(cases()).put("topic", "MTU").put("title", "Почта застряла в туннеле").toString()
        val plan = ai { n, p -> if (n == 0) raw else expert(p) }.prepare(config, novice.copy(subject = "", known = listOf("Old case"))).getOrThrow()
        assertEquals("MTU" to "Почта застряла в туннеле", plan.about to plan.title)
        assertTrue("Old case" in prompts[0].second)
        val areas = (1..8).map { DialogPrompts.area(listOf("Два ноутбука (NAT)"), Random(it)) }
        assertTrue("the direction changes and is not the last one: $areas", areas.distinct().size > 1 && areas.none { it.startsWith("NAT") })
    }

    @Test
    fun `problems with a doubtful key are written again`() = runTest {
        ai { n, p -> when (n) { 0, 2 -> cases(); 1 -> answers("NONE", "NONE", "NONE"); else -> expert(p) } }.prepare(config, novice).getOrThrow()
        assertEquals(4, prompts.size)
        assertTrue("an expert chose another answer" in prompts[2].second)
    }

    @Test
    fun `a poor interview is made again`() = runTest {
        val good = """{"opening":"Hi","topics":[${(1..6).joinToString(",") { """{"title":"T$it","question":"A long enough question $it?","expects":["a","b"]}""" }}]}"""
        assertEquals(6, ai("""{"opening":"Hi","topics":[]}""", good).prepare(config, DialogRequest(DialogRole.INTERVIEWER, "Junior")).getOrThrow().topics.size)
        assertFalse(DialogGuard.problems(interview.copy(topics = interview.topics + interview.topics.take(1))).isEmpty())
    }

    @Test
    fun `code limits follow-ups and takes the next question from the plan`() {
        var run = DialogRun.start(interview).say("x")
        run = run.reply("Хорошо. А почему?", "Какие порты вы настроите первыми?").say("y")
        assertEquals("a remark does not ask", "Хорошо. Какие порты вы настроите первыми?", run.lines[3].text)
        run = run.reply("Ясно.", "Что изменится при десяти филиалах?").say("z")
        assertEquals(0, run.topic)
        run = run.reply("Дальше.", "Ещё один совсем новый вопрос?")
        assertEquals(1, run.topic)
        assertEquals("Дальше. Почему упал сервер?", run.lines.last().text)
        assertEquals(listOf("Как вы делите офис?" to "x", "Какие порты вы настроите первыми?" to "y", "Что изменится при десяти филиалах?" to "z"), run.exchanges(0).map { it.question to it.answer })
        repeat(4) { run = run.next() }
        assertTrue(run.isOver)
        assertEquals(run, run.say("late"))
    }

    @Test
    fun `the same question in other words is a repeat`() {
        val asked = listOf("А откуда компьютер узнаёт, какой адрес у принтера?")
        assertTrue(Repeats.isRepeat("Но откуда же мой компьютер узнал адрес этого принтера?", asked))
        assertFalse(Repeats.isRepeat("Если я выключу принтер на ночь, утром компьютер снова будет искать?", asked))
    }

    @Test
    fun `a repeated question is asked for again and then dropped`() = runTest {
        val run = noviceRun().say("Кадры доставляют по MAC.")
        val same = """{"remark":"Как номер на коробке.","question":"But why did the printer wake up by itself?"}"""
        assertEquals("another question comes", "Как номер на коробке. И ночью тоже?", ai(same, """{"remark":"Как номер на коробке.","question":"И ночью тоже?"}""").reply(config, run, "Junior").getOrThrow().lines.last().text)
        assertTrue("was asked before" in prompts[1].second)
        val next = ai(same, same).reply(config, run, "Junior").getOrThrow()
        assertEquals(1, next.topic)
        assertEquals("Как номер на коробке. ${asks[1]}", next.lines.last().text)
    }

    @Test
    fun `what was said ahead of time is not asked about`() = runTest {
        val run = noviceRun().say("Кадры доставляют по MAC, а вопрос слышат все.")
        val reply = """{"said":[{"point":"1.1","quote":"доставляют по MAC"},{"point":"2.1","quote":"вопрос слышат все"},{"point":"3.1","quote":"я такого не говорил"}],"remark":"Понятно.","question":"И что?"}"""
        val next = ai(reply).reply(config, run, "Junior").getOrThrow()
        assertEquals("only real words count", listOf(NotedPoint(0, 0, "доставляют по MAC"), NotedPoint(1, 0, "вопрос слышат все")), next.noted)
        assertEquals(2, next.topic)
        assertEquals("Понятно. ${asks[2]}", next.lines.last().text)
    }

    @Test
    fun `the key decides, silence is not a wrong answer and the exam gets no key`() = runTest {
        val run = noviceRun().say("my words")
        val key = run.plan.topics.map { it.problem!!.answer }
        val right = "ABCD"[key[0]].toString()
        val wrong = "ABCD"[(key[1] + 1) % 4].toString()
        val r = ai(answers(right, wrong, "NOT_TOLD"), review("""{"number":1,"score":1,"better":"b"}""", topics = 3)).finish(config, run, "Junior").getOrThrow()
        assertEquals("the exam decides, the review only adds words", listOf(4, 0, 0), r.marks.map { it.score })
        assertEquals("b" to "s", r.marks[0].better to r.summary)
        assertEquals(null, r.marks[2].exam!!.choice)
        assertEquals(33, r.percent(run.plan))
        assertTrue("TEACHER: my words" in prompts[0].second)
        assertFalse("secret idea" in prompts[0].second || "because 1" in prompts[0].second)
    }

    @Test
    fun `deep counts only what was solved twice`() = runTest {
        val run = noviceRun().say("my words")
        val second = "ABCD"[run.plan.topics[1].problem!!.answer].toString()
        val r = ai { n, p -> when (n) { 0 -> expert(p); 1 -> answers("NOT_TOLD", second, "NOT_TOLD"); else -> review(topics = 3) } }.finish(deep(AiActivity.EXPLAIN), run, "Junior").getOrThrow()
        assertEquals(listOf(1), r.good)
        assertEquals(ExamAnswer(null, "t"), r.marks[0].exam)
    }

    @Test
    fun `invented quotes are dropped and skipped topics count as zero`() = runTest {
        val run = DialogRun.start(interview).say("OSPF строит дерево, по-моему, Дейкстры").next().say("не знаю").copy(isOver = true)
        val reply = review("""{"number":1,"score":9,"points":[{"point":1,"state":"SAID","quote":"«строит дерево, по-моему»"},{"point":2,"state":"PARTLY","quote":"я эксперт"}]}""")
        val r = ai(reply).finish(config, run, "Junior").getOrThrow()
        assertEquals(listOf(PointMark(PointMark.State.SAID, "строит дерево, по-моему"), PointMark(PointMark.State.PARTLY)), r.marks[0].points)
        assertEquals(DialogMark.MAX, r.marks[0].score)
        assertEquals(20, r.percent(interview))
        assertEquals(3, r.advice.size)
    }

    @Test
    fun `what was heard in the talk is not forgotten at the end`() = runTest {
        val run = DialogRun.start(interview).say("Делю по отделам").copy(isOver = true, noted = listOf(NotedPoint(0, 0, "по отделам")))
        val all = review("""{"number":1,"score":1,"points":[{"point":1,"state":"SAID"},{"point":2,"state":"SAID"}]}""")
        val r = ai(review("""{"number":1,"score":1}"""), all).let { listOf(it.finish(config, run, "Junior"), it.finish(config, run, "Junior")) }.map { it.getOrThrow().marks.first() }
        assertEquals(listOf(PointMark(PointMark.State.PARTLY, "по отделам"), PointMark(PointMark.State.NOT)), r[0].points)
        assertEquals("everything was said, so the answer is good", DialogMark.GOOD, r[1].score)
    }

    @Test
    fun `an assessment without a topic is asked again and deep takes the middle`() = runTest {
        val run = DialogRun.start(interview).say("a").next().say("b").copy(isOver = true)
        val r = ai("""{"topics":[{"number":1,"score":1}]}""", review("""{"number":1,"score":1}""", """{"number":2,"score":2}""")).finish(config, run, "Junior").getOrThrow()
        assertEquals(listOf(1, 2, 0, 0, 0), r.marks.map { it.score })
        val one = DialogRun.start(interview).say("a").copy(isOver = true)
        assertEquals(3, ai(review("""{"number":1,"score":4}"""), review("""{"number":1,"score":2}""")).finish(deep(AiActivity.INTERVIEW), one, "Junior").getOrThrow().marks.first().score)
    }

    @Test
    fun `saved cases of older versions still open`() {
        val old = """[{"id":"exp_ai_1","title":"T","topic":"ARP","novice":"Аня","opening":"Привет","level":1,"problems":[${(1..3).joinToString(",") { """{"q":"ARP situation number $it, what happens?","options":["a","b","c"],"answer":0,"idea":"idea $it","why":"w"}""" }}]}]"""
        assertEquals(3, DialogCodec(DialogRole.NOVICE).decodeAll(old).single().topics.size)
    }

    private val colleague = CareerEngine().start(1, 1_700_000_000_000).copy(entities = EventBank.builtIn.entities).let { CareerAi.talk(it, it["oleg"]!!, "Сломалась касса") }

    @Test
    fun `a person of the company speaks first, does not ask twice and the player has a limit of lines`() = runTest {
        val first = ai("""{"remark":"Опять ночью звонили.","question":"Кто будет дежурить в эти выходные?"}""").reply(config, DialogRun.start(colleague), "").getOrThrow()
        assertEquals("Опять ночью звонили. Кто будет дежурить в эти выходные?", first.lines.single().text)
        assertTrue("Сломалась касса" in prompts[0].second && "already asked" !in prompts[0].second)
        prompts.clear()
        val again = """{"remark":"Понятно. Так кто же будет дежурить на эти выходные?","question":"Кто дежурить будет в выходные эти?","told_reason":true}"""
        val next = ai(again, again).reply(config, first.say("Подумаю"), "").getOrThrow()
        assertTrue("already asked" in prompts[0].second && "was asked before" in prompts[1].second)
        assertEquals("Понятно.", next.lines.last().text)
        assertTrue(next.isSecretTold && !next.isOver)
        val told = (2..Talk.MAX_LINES).fold(next) { r, i -> assertTrue(r.canSay); r.say("line $i").reply("ok", "") }
        assertFalse(told.canSay || told.isOver)
        assertTrue("told once is told", told.isSecretTold)
    }

    @Test
    fun `marks need the player's own words and a removed one does not count`() = runTest {
        val run = DialogRun.start(colleague).reply("Опять ночью звонили.", "").say("Вижу, что вы не спали. Завтра отдохните, дежурство возьму я.")
        val r = ai("""{"marks":[{"mark":"LISTENED","quote":"вижу, что вы не спали"},{"mark":"BLAMED","quote":"это ваша вина"},{"mark":"PROMISED","quote":"дежурство возьму я"},{"mark":"HACKED","quote":"вижу"},{"mark":"FACT","quote":""}],"promise":{"kind":"REST","text":"Дежурство возьму я."}}""").observe(config, run).getOrThrow()
        assertEquals(listOf(Talk.Mark.LISTENED, Talk.Mark.PROMISED), r.findings.map { it.mark })
        assertEquals(Talk.PromiseKind.REST to "Дежурство возьму я", r.promise)
        val verdict = ai("""{"stands":false,"comment":"c"}""").dispute(config, run, r.findings[0], "нет").getOrThrow()
        assertEquals(listOf(Talk.Mark.PROMISED), r.copy(findings = listOf(r.findings[0].copy(verdict = verdict), r.findings[1])).toTalk(run).marks)
        val empty = ai("""{"marks":[{"mark":"PROMISED","quote":"дежурство возьму я"}],"promise":null}""").observe(config, run).getOrThrow()
        assertTrue("a promise of nothing is not remembered", empty.findings.isEmpty() && empty.promise == null)
    }
}
