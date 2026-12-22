package com.l0gic0l.larder.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.ItemStatus
import com.l0gic0l.larder.domain.Kind
import com.l0gic0l.larder.domain.Storage
import java.time.LocalDate
import java.time.temporal.ChronoUnit

@Entity(tableName = "receipts")
data class ReceiptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val store: String,
    val date: LocalDate,
    val subtotal: Double? = null,
    val tax: Double? = null,
    val total: Double? = null,
    /** Absolute paths of the scanned page images, '|' separated. */
    val imagePaths: String = "",
    val rawText: String = "",
    val createdAt: Long = System.currentTimeMillis(),
) {
    val images: List<String> get() = imagePaths.split('|').filter { it.isNotBlank() }
}

/** How an item's identity was worked out: shown as a small badge so the user knows what to double-check. */
enum class MatchSource(val label: String) {
    LEARNED("Learned"), CATALOG("Catalog"), AI("AI"), RULES("Rules"), BARCODE("Barcode"), MANUAL("Manual")
}

@Entity(
    tableName = "items",
    foreignKeys = [ForeignKey(
        entity = ReceiptEntity::class, parentColumns = ["id"], childColumns = ["receiptId"],
        onDelete = ForeignKey.SET_NULL,
    )],
    indices = [Index("receiptId"), Index("status"), Index("expiryDate")],
)
data class ItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val receiptId: Long? = null,
    val name: String,
    val rawName: String = "",
    val brand: String = "",
    val category: Category,
    val storage: Storage,
    val quantity: Double = 1.0,
    /** Line total paid, after discounts. */
    val price: Double = 0.0,
    val store: String = "",
    val purchaseDate: LocalDate,
    val expiryDate: LocalDate? = null,
    val expiryEstimated: Boolean = true,
    val openedDate: LocalDate? = null,
    val status: ItemStatus = ItemStatus.ACTIVE,
    val statusDate: LocalDate? = null,
    val returnBy: LocalDate? = null,
    val warrantyUntil: LocalDate? = null,
    val location: String = "",
    val notes: String = "",
    val barcode: String = "",
    val source: MatchSource = MatchSource.MANUAL,
    val createdAt: Long = System.currentTimeMillis(),
) {
    val kind: Kind get() = category.kind
    fun daysLeft(today: LocalDate = LocalDate.now()): Long? = expiryDate?.let { ChronoUnit.DAYS.between(today, it) }
}

/** A raw receipt line the user corrected once, so the same line resolves instantly next time. */
@Entity(tableName = "aliases")
data class AliasEntity(
    @PrimaryKey val key: String,
    val name: String,
    val brand: String,
    val category: Category,
    val storage: Storage,
    val updatedAt: Long = System.currentTimeMillis(),
    /** Days from purchase to the date on the sealed package, from a date the user set or scanned. */
    val shelfDays: Int? = null,
)

@Entity(tableName = "shopping")
data class ShoppingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: Category = Category.OTHER,
    val done: Boolean = false,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

class Converters {
    @TypeConverter fun dateToLong(d: LocalDate?): Long? = d?.toEpochDay()
    @TypeConverter fun longToDate(l: Long?): LocalDate? = l?.let(LocalDate::ofEpochDay)
    @TypeConverter fun catToString(c: Category): String = c.name
    @TypeConverter fun stringToCat(s: String): Category = Category.fromKey(s) ?: Category.OTHER
    @TypeConverter fun storageToString(s: Storage): String = s.name
    @TypeConverter fun stringToStorage(s: String): Storage = runCatching { Storage.valueOf(s) }.getOrDefault(Storage.NONE)
    @TypeConverter fun statusToString(s: ItemStatus): String = s.name
    @TypeConverter fun stringToStatus(s: String): ItemStatus = runCatching { ItemStatus.valueOf(s) }.getOrDefault(ItemStatus.ACTIVE)
    @TypeConverter fun sourceToString(s: MatchSource): String = s.name
    @TypeConverter fun stringToSource(s: String): MatchSource = runCatching { MatchSource.valueOf(s) }.getOrDefault(MatchSource.MANUAL)
}

fun aliasKey(raw: String): String = raw.uppercase().replace(Regex("[^A-Z0-9]+"), " ").trim()
