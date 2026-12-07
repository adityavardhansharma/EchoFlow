package com.echoflow.data

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** v34 adds the durable flag table. Existing chats survive, and a written mark stays written. */
@RunWith(RobolectricTestRunner::class)
class AppFlagMigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun v33(): SupportSQLiteOpenHelper = FrameworkSQLiteOpenHelperFactory().create(
        SupportSQLiteOpenHelper.Configuration.builder(context).name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(33) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE chat_threads (id TEXT NOT NULL, title TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(id))")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, old: Int, new: Int) = Unit
            }).build()
    )

    @Test fun `chats survive and a dismissed intro stays dismissed`() {
        v33().use {
            val db = it.writableDatabase
            db.execSQL("INSERT INTO chat_threads (id, title, createdAt, updatedAt) VALUES ('c1', 'Kept', 1, 2)")
            AppDatabase.MIGRATION_33_34.migrate(db)
            db.execSQL("INSERT INTO app_flags (key, value) VALUES ('${SettingsRepository.KEY_INTELLIGENT_UI_INTRO}', 1)")
            db.query("SELECT title FROM chat_threads WHERE id = 'c1'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Kept", c.getString(0))
            }
            db.query("SELECT value FROM app_flags WHERE key = '${SettingsRepository.KEY_INTELLIGENT_UI_INTRO}'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1, c.getInt(0))
            }
        }
    }
}
