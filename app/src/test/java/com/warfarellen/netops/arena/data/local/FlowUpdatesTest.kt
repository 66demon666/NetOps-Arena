package com.warfarellen.netops.arena.data.local

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Room before 2.8.1 gave an observer its first result while the triggers that report writes were still
 * being created by another one. A write in that gap never reached the screen. Here the gap is made wide.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FlowUpdatesTest {
    private val isSyncing = CountDownLatch(1)

    @Test
    fun `a write right after the first result reaches the observer`() = runBlocking(Dispatchers.Default) {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, NetOpsDatabase::class.java).openHelperFactory(SlowTriggers()).build()
        val dao = db.netOpsDao()
        dao.getProfileOnce()

        val first = launch { dao.observeAllQuestionProgress().collect {} }
        assertTrue("Room creates its triggers", isSyncing.await(10, TimeUnit.SECONDS))
        var isWritten = false
        val rows = withTimeoutOrNull(5_000) {
            dao.observeAllQuestionProgress().first { rows ->
                if (!isWritten) {
                    isWritten = true
                    dao.upsertQuestionProgress(QuestionProgressEntity(questionId = "q", domainName = "d"))
                }
                rows.isNotEmpty()
            }
        }
        assertEquals("the observer sees the write", listOf("q"), rows?.map { it.questionId })
        first.cancelAndJoin()
        db.close()
    }

    /** Holds the transaction in which Room creates its triggers for a moment before it begins. */
    private inner class SlowTriggers : SupportSQLiteOpenHelper.Factory {
        override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
            val helper = FrameworkSQLiteOpenHelperFactory().create(configuration)
            return object : SupportSQLiteOpenHelper by helper {
                override val writableDatabase get() = slow(helper.writableDatabase)
                override val readableDatabase get() = slow(helper.readableDatabase)
            }
        }

        private fun slow(db: SupportSQLiteDatabase) = object : SupportSQLiteDatabase by db {
            override fun beginTransactionNonExclusive() {
                hold()
                db.beginTransactionNonExclusive()
            }

            override fun beginTransaction() {
                hold()
                db.beginTransaction()
            }
        }

        private fun hold() {
            if (isSyncing.count > 0 && Throwable().stackTrace.any { "syncTriggers" in it.className + it.methodName }) {
                isSyncing.countDown()
                Thread.sleep(500)
            }
        }
    }
}
