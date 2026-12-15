package com.l0gic0l.larder

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.l0gic0l.larder.data.LarderDatabase
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Phones (and backups) with the first database version open in this one with their data intact. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    /** The version 1 tables exactly as Room recorded them when that version shipped. */
    private fun version1Sql(): List<String> {
        val f = listOf(File("schemas"), File("app/schemas")).first { it.exists() }
            .resolve("com.l0gic0l.larder.data.LarderDatabase/1.json")
        val db = Json.parseToJsonElement(f.readText()).jsonObject["database"]!!.jsonObject
        val tables = db["entities"]!!.jsonArray.flatMap { e ->
            val o = e.jsonObject
            val table = o["tableName"]!!.jsonPrimitive.content
            (listOf(o["createSql"]!!) + o["indices"]?.jsonArray.orEmpty().map { it.jsonObject["createSql"]!! })
                .map { it.jsonPrimitive.content.replace("\${TABLE_NAME}", table) }
        }
        return tables + db["setupQueries"]!!.jsonArray.map { it.jsonPrimitive.content }
    }

    @Test fun aVersion1DatabaseOpensWithItsDataIntact() {
        val name = "migration-test.db"
        ctx.deleteDatabase(name)
        val file = ctx.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            version1Sql().forEach(db::execSQL)
            db.execSQL("INSERT INTO aliases VALUES('GREEK YOGURT', 'Greek Yogurt', 'Friendly Farms', 'DAIRY', 'FRIDGE', 1)")
            db.execSQL("INSERT INTO receipts (store, date, imagePaths, rawText, createdAt) VALUES('Aldi', 20430, '', '', 1)")
            db.version = 1
        }
        val room = LarderDatabase.build(ctx, name)
        try {
            runBlocking {
                val a = room.aliases().get("GREEK YOGURT")!!
                assertEquals("Greek Yogurt", a.name)
                assertNull(a.shelfDays)
                assertEquals(1, room.receipts().count())
            }
        } finally {
            room.close()
            ctx.deleteDatabase(name)
        }
    }
}
