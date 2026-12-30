package com.warfarellen.netops.arena.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.DomainMastery
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.TopicHealth
import com.warfarellen.netops.arena.model.TopicMasteryState
import com.warfarellen.netops.arena.model.TopicNode
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w392dp-h850dp-xhdpi")
class CategoryScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun topic(id: String, cat: String, tier: Int, health: TopicHealth, attempts: Int = 0) = TopicMasteryState(
        topic = TopicNode(id = id, domain = NetworkDomain.ROUTING_L3, categoryId = cat, tier = tier, titleRu = id, shortLabel = id, descriptionRu = ""),
        totalQuestions = 5, attempts = attempts, correctCount = 0, masteredQuestions = 0, accuracyPercent = 0,
        health = health, isUnlocked = true
    )

    @Test
    fun ordersByTierAndFiltersCategory() {
        val all = listOf(
            topic("c", "A", 3, TopicHealth.UNEXPLORED), topic("a", "A", 1, TopicHealth.STRONG),
            topic("x", "B", 1, TopicHealth.UNEXPLORED), topic("b", "A", 2, TopicHealth.WEAK)
        )
        assertEquals(listOf("a", "b", "c"), orderedCategoryTopics(all, "A").map { it.topic.id })
    }

    @Test
    fun ownLessonsFollowTheirChainInsideATier() {
        fun own(id: String, vararg after: String) = topic(id, "A", 2, TopicHealth.UNEXPLORED).let {
            it.copy(topic = it.topic.copy(isCustom = true, prerequisites = after.toList()))
        }
        val all = listOf(own("added later"), own("b", "c"), own("c"), own("z", "b"))
        assertEquals(listOf("c", "b", "z", "added later"), orderedCategoryTopics(all, "A").map { it.topic.id })
    }

    @Test
    fun continuesWithFirstNotCompletedThenWithTheOneToReview() {
        fun done(id: String, tier: Int, health: TopicHealth) = topic(id, "A", tier, health).copy(isCompleted = true)
        val t = listOf(done("a", 1, TopicHealth.REVIEW_DUE), topic("b", "A", 2, TopicHealth.STRONG), topic("c", "A", 3, TopicHealth.UNEXPLORED))
        assertEquals("b", nextCategoryTopic(t)?.topic?.id)
        assertEquals("b", nextCategoryTopic(listOf(done("a", 1, TopicHealth.STRONG), done("b", 2, TopicHealth.WEAK)))?.topic?.id)
        assertEquals("a", nextCategoryTopic(listOf(done("a", 1, TopicHealth.STRONG)))?.topic?.id)
    }

    @Test
    fun aTopicWithSkippedChecksIsMarkedAndCanBeSkippedOrDeletedFromTheList() {
        val topics = listOf(
            topic("Архитектура ASIC", "A", 1, TopicHealth.STRONG, attempts = 9).copy(isCompleted = true),
            topic("Буферы и MMU", "A", 1, TopicHealth.UNEXPLORED).copy(isCompleted = true, isTestSkipped = true),
            topic("Очереди", "A", 1, TopicHealth.UNEXPLORED), topic("WRED и ECN", "A", 2, TopicHealth.UNEXPLORED)
        )
        val log = mutableListOf<String>()
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
                CategoryScreen(
                    DomainMastery(NetworkDomain.ROUTING_L3, totalQuestions = 25, masteredCount = 9, needsReviewCount = 1, accuracyPercent = 90),
                    topics, emptyList(), onBack = {}, onOpenTopic = { log += "open $it" }, onDrill = {},
                    skipXp = { 264 }, onSkipChecks = { log += "skip $it" }, onDeleteTopic = { log += "delete $it" }
                )
            }
        }
        rule.onNodeWithText("Пройдено тем: 2 из 4, без проверки: 1 (за половину)").assertExists()
        rule.onNodeWithTag("category_topic_1").assertTextContains("Пройдена без проверки • уроков: 0")
        screenshot("category-skipped")

        rule.onNodeWithTag("category_topic_menu_1").performClick()
        rule.onNodeWithTag("topic_skip_checks").assertDoesNotExist()
        rule.onNodeWithTag("topic_delete").performClick()
        assertEquals("nothing happens without a confirmation", emptyList<String>(), log)
        rule.onNodeWithTag("topic_delete_confirm").performClick()
        rule.onNodeWithTag("category_topic_menu_2").performClick()
        rule.onNodeWithTag("topic_skip_checks").performClick()
        rule.onNodeWithText("+264 XP вместо 528", substring = true).assertExists()
        rule.onNodeWithTag("topic_skip_confirm").performClick()
        assertEquals(listOf("delete Буферы и MMU", "skip Очереди"), log)
    }

    private fun screenshot(name: String) {
        val dir = System.getenv("NETOPS_SCREENSHOT_DIR") ?: return
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The reader of a step: a skip, then the mark on the skipped step. */
    @Test
    fun aStepOffersToSkipItsCheck() {
        val steps = listOf("Зачем нужен DR", "Выборы DR и BDR", "Итоговый контроль").mapIndexed { i, title ->
            com.warfarellen.netops.arena.ui.coach.CourseStep("a#$i", i, title, "Маршрутизаторы в одном сегменте выбирают DR.", "a", isUnlocked = i == 0, isFinal = i == 2)
        }
        var shown by androidx.compose.runtime.mutableStateOf(steps[0])
        var skips = 0
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
                CourseStepScreen(
                    "OSPF", com.warfarellen.netops.arena.ui.coach.TopicCourse("t", steps), shown, aiConfigured = false,
                    onBack = {}, onOpenStep = {}, onCheck = {}, skipXp = 66, onSkip = { skips++ }
                )
            }
        }
        rule.onNodeWithText("Пропуск проверки даёт половину баллов: +66 XP").assertExists()
        screenshot("step-skip")
        rule.onNodeWithTag("step_skip").performClick()
        assertEquals(1, skips)
        shown = steps[0].copy(isSkipped = true)
        rule.onNodeWithTag("step_skipped_note").assertExists()
        rule.onNodeWithTag("step_skip").assertDoesNotExist()
        rule.onNodeWithTag("step_recheck").assertExists()
        screenshot("step-skipped")
        shown = steps[2]
        rule.onNodeWithTag("step_skip").assertExists()
    }

    @Test
    fun aPassedTopicStaysPassedWithMistakesAndDueReviews() {
        fun done(id: String, tier: Int, health: TopicHealth, mistakes: Int = 0) =
            topic(id, "A", tier, health, attempts = 20).copy(isCompleted = true, openMistakes = mistakes)
        val topics = listOf(
            done("Архитектура ASIC", 1, TopicHealth.REVIEW_DUE, mistakes = 1), done("Буферы и MMU", 1, TopicHealth.REVIEW_DUE),
            done("Очереди", 1, TopicHealth.STRONG), topic("WRED и ECN", "A", 2, TopicHealth.WEAK, attempts = 9),
            topic("Инструменты", "A", 2, TopicHealth.UNEXPLORED).copy(isStarted = true), topic("Диагностика", "A", 3, TopicHealth.UNEXPLORED)
        )
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
                CategoryScreen(
                    DomainMastery(NetworkDomain.ROUTING_L3, totalQuestions = 25, masteredCount = 9, needsReviewCount = 1, accuracyPercent = 90),
                    topics, emptyList(), onBack = {}, onOpenTopic = {}, onDrill = {}
                )
            }
        }
        rule.onNodeWithText("Пройдено тем: 3 из 6").assertExists()
        listOf("Пройдена • ошибок: 1", "Пройдена • пора повторить", "Пройдена", "Слабая", "Начата", "Изучить").forEachIndexed { i, status ->
            rule.onNodeWithTag("category_topic_$i").assertTextContains("$status • уроков: 0")
        }
        rule.onNodeWithText("Продолжить: WRED и ECN").assertExists()
        System.getenv("NETOPS_SCREENSHOT_DIR")?.let { dir ->
            rule.waitForIdle()
            val view = rule.activity.window.decorView
            val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            rule.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
            File(dir).mkdirs()
            File(dir, "category.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
