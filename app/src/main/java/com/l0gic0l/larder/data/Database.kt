package com.l0gic0l.larder.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

data class CategorySpend(val category: String, val total: Double, val count: Int)
data class StoreSpend(val store: String, val total: Double, val visits: Int)
data class MonthSpend(val month: String, val total: Double)
data class ReceiptSummary(
    val id: Long, val store: String, val date: LocalDate, val total: Double?, val imagePaths: String, val itemCount: Int,
)

@Dao
interface ItemDao {
    @Query("SELECT * FROM items WHERE status = 'ACTIVE' ORDER BY CASE WHEN expiryDate IS NULL THEN 1 ELSE 0 END, expiryDate, name")
    fun active(): Flow<List<ItemEntity>>

    @Query("SELECT * FROM items ORDER BY purchaseDate DESC, id DESC")
    fun all(): Flow<List<ItemEntity>>

    @Query("SELECT * FROM items WHERE status != 'ACTIVE' ORDER BY statusDate DESC, id DESC LIMIT 200")
    fun history(): Flow<List<ItemEntity>>

    @Query("SELECT * FROM items WHERE receiptId = :receiptId ORDER BY id")
    fun forReceipt(receiptId: Long): Flow<List<ItemEntity>>

    @Query("SELECT * FROM items WHERE id = :id")
    fun observe(id: Long): Flow<ItemEntity?>

    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun get(id: Long): ItemEntity?

    @Query(
        "SELECT * FROM items WHERE name LIKE '%' || :q || '%' OR brand LIKE '%' || :q || '%' OR rawName LIKE '%' || :q || '%' " +
            "OR notes LIKE '%' || :q || '%' OR store LIKE '%' || :q || '%' OR location LIKE '%' || :q || '%' " +
            "ORDER BY status = 'ACTIVE' DESC, purchaseDate DESC LIMIT 100"
    )
    fun search(q: String): Flow<List<ItemEntity>>

    @Query("SELECT * FROM items WHERE status = 'ACTIVE' AND expiryDate IS NOT NULL AND expiryDate <= :until ORDER BY expiryDate")
    suspend fun expiringBy(until: LocalDate): List<ItemEntity>

    @Query("SELECT * FROM items WHERE status = 'ACTIVE' AND returnBy IS NOT NULL AND returnBy >= :from AND returnBy <= :until ORDER BY returnBy")
    suspend fun returnsClosing(from: LocalDate, until: LocalDate): List<ItemEntity>

    @Query("SELECT * FROM items WHERE status = 'ACTIVE'")
    suspend fun activeNow(): List<ItemEntity>

    @Query("SELECT * FROM items")
    suspend fun everything(): List<ItemEntity>

    @Query("SELECT COUNT(*) FROM items") suspend fun count(): Int

    @Insert suspend fun insert(item: ItemEntity): Long
    @Insert suspend fun insertAll(items: List<ItemEntity>): List<Long>
    @Upsert suspend fun upsert(item: ItemEntity): Long
    @Delete suspend fun delete(item: ItemEntity)

    @Query("SELECT category, SUM(price) AS total, COUNT(*) AS count FROM items WHERE purchaseDate >= :from GROUP BY category ORDER BY total DESC")
    fun spendByCategory(from: LocalDate): Flow<List<CategorySpend>>

    @Query("SELECT COUNT(*) FROM items WHERE status = 'WASTED' AND statusDate >= :from")
    fun wastedSince(from: LocalDate): Flow<Int>

    @Query("SELECT COUNT(*) FROM items WHERE status = 'USED' AND statusDate >= :from")
    fun usedSince(from: LocalDate): Flow<Int>

    @Query("SELECT COALESCE(SUM(price), 0) FROM items WHERE status = 'WASTED' AND statusDate >= :from")
    fun wastedValueSince(from: LocalDate): Flow<Double>
}

@Dao
interface ReceiptDao {
    @Query(
        "SELECT r.id, r.store, r.date, r.total, r.imagePaths, (SELECT COUNT(*) FROM items i WHERE i.receiptId = r.id) AS itemCount " +
            "FROM receipts r ORDER BY r.date DESC, r.id DESC"
    )
    fun summaries(): Flow<List<ReceiptSummary>>

    @Query("SELECT * FROM receipts WHERE id = :id")
    fun observe(id: Long): Flow<ReceiptEntity?>

    @Query("SELECT * FROM receipts")
    suspend fun everything(): List<ReceiptEntity>

    @Query("SELECT * FROM receipts WHERE date = :date")
    suspend fun onDate(date: LocalDate): List<ReceiptEntity>

    @Query("SELECT COUNT(*) FROM receipts") suspend fun count(): Int

    /** After a restore onto another phone: photo paths start with this phone's app folder. */
    @Query("UPDATE receipts SET imagePaths = REPLACE(imagePaths, :from, :to)")
    suspend fun movePhotos(from: String, to: String)

    @Insert suspend fun insert(r: ReceiptEntity): Long
    @Upsert suspend fun upsert(r: ReceiptEntity): Long
    @Delete suspend fun delete(r: ReceiptEntity)

    @Query("SELECT store, SUM(COALESCE(total, 0)) AS total, COUNT(*) AS visits FROM receipts WHERE date >= :from GROUP BY store ORDER BY total DESC")
    fun spendByStore(from: LocalDate): Flow<List<StoreSpend>>

    @Query(
        "SELECT strftime('%Y-%m', date * 86400, 'unixepoch') AS month, SUM(COALESCE(total, 0)) AS total FROM receipts " +
            "WHERE date >= :from GROUP BY month ORDER BY month"
    )
    fun spendByMonth(from: LocalDate): Flow<List<MonthSpend>>
}

@Dao
interface AliasDao {
    @Query("SELECT * FROM aliases WHERE `key` = :key")
    suspend fun get(key: String): AliasEntity?
    @Upsert suspend fun upsert(a: AliasEntity)
    @Query("SELECT * FROM aliases") suspend fun everything(): List<AliasEntity>
    @Query("SELECT COUNT(*) FROM aliases") fun count(): Flow<Int>
    @Query("DELETE FROM aliases") suspend fun clear()
}

@Dao
interface ShoppingDao {
    @Query("SELECT * FROM shopping ORDER BY done, createdAt DESC")
    fun all(): Flow<List<ShoppingEntity>>
    @Query("SELECT * FROM shopping WHERE done = 0 AND name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findOpen(name: String): ShoppingEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(s: ShoppingEntity): Long
    @Upsert suspend fun upsert(s: ShoppingEntity)
    @Delete suspend fun delete(s: ShoppingEntity)
    @Query("DELETE FROM shopping WHERE id = :id") suspend fun deleteById(id: Long)
    @Query("DELETE FROM shopping WHERE done = 1") suspend fun clearDone()
}

@Database(
    entities = [ReceiptEntity::class, ItemEntity::class, AliasEntity::class, ShoppingEntity::class],
    version = 2,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class LarderDatabase : RoomDatabase() {
    abstract fun items(): ItemDao
    abstract fun receipts(): ReceiptDao
    abstract fun aliases(): AliasDao
    abstract fun shopping(): ShoppingDao

    companion object {
        /** 1 -> 2 (1.0.6): learned corrections also remember a shelf life the user set. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE aliases ADD COLUMN shelfDays INTEGER")
            }
        }

        fun build(context: Context, name: String = "larder.db"): LarderDatabase =
            Room.databaseBuilder(context, LarderDatabase::class.java, name).addMigrations(MIGRATION_1_2).build()
    }
}

