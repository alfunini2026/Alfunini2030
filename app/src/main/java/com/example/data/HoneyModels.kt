package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlin.math.abs

enum class HoneyItemCategory(val labelAr: String) {
    HONEY("عسل طبيعي"),
    BEE_PRODUCT("منتجات نحل"),
    OTHER("أصناف أخرى")
}

enum class HoneyUnitKind(val labelAr: String, val baseLabelAr: String, val mainUnitLabelAr: String, val mainUnitFactor: Double) {
    WEIGHT_GRAM("وزن (جرام / كيلو)", "جرام", "كجم", 1000.0),
    PIECE("عدد / قطعة", "قطعة", "قطعة", 1.0)
}

@Keep
@IgnoreExtraProperties
data class HoneyUnit(
    @DocumentId val id: String = "",
    val name: String = "",
    val unitKind: String = HoneyUnitKind.WEIGHT_GRAM.name,
    val factorToBase: Double = 1000.0,
    val isDefault: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class HoneyItem(
    @DocumentId val id: String = "",
    val name: String = "",
    val category: String = HoneyItemCategory.HONEY.name,
    val baseUnitKind: String = HoneyUnitKind.WEIGHT_GRAM.name,
    val origin: String = "",
    val sku: String = "",
    val stockBaseQty: Double = 0.0,
    val minStockAlertBase: Double = 0.0,
    /** Weighted average cost per 1 base unit (per 1 gram for WEIGHT_GRAM, per 1 piece for PIECE). */
    val avgCostPerBase: Double = 0.0,
    /** Default selling price per main unit (per 1 kg for WEIGHT_GRAM, per 1 piece for PIECE). */
    val defaultSalePricePerMain: Double = 0.0,
    val currency: String = CurrencyCode.SAR.name,
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun kind(): HoneyUnitKind = safeEnum(baseUnitKind, HoneyUnitKind.WEIGHT_GRAM)
    fun categoryEnum(): HoneyItemCategory = safeEnum(category, HoneyItemCategory.HONEY)
    fun currencyEnum(): CurrencyCode = safeEnum(currency, CurrencyCode.SAR)

    fun avgCostPerMain(): Double = avgCostPerBase * kind().mainUnitFactor
    fun inventoryValue(): Double = (stockBaseQty * avgCostPerBase).coerceAtLeast(0.0)
    fun isLowStock(): Boolean = minStockAlertBase > 0.0 && stockBaseQty <= minStockAlertBase
}

@Keep
@IgnoreExtraProperties
data class HoneyPurchase(
    @DocumentId val id: String = "",
    val invoiceNo: String = "",
    val itemId: String = "",
    val itemName: String = "",
    val supplierName: String = "",
    val supplierPhone: String = "",
    val unitId: String = "",
    val unitName: String = "",
    val unitKind: String = HoneyUnitKind.WEIGHT_GRAM.name,
    val quantity: Double = 1.0,
    val factorToBase: Double = 1000.0,
    val grossBaseQty: Double = 1000.0,
    /** Filtration / bottling / tare loss in base units (grams or pieces). */
    val wastageBaseQty: Double = 0.0,
    val netBaseQty: Double = 1000.0,
    val unitCost: Double = 0.0,
    val totalCost: Double = 0.0,
    val paidAmount: Double = 0.0,
    val currency: String = CurrencyCode.SAR.name,
    val batchNo: String = "",
    val purchaseDate: String = todayIso(),
    val notes: String = "",
    val clientRequestId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun remaining(): Double = (totalCost - paidAmount).coerceAtLeast(0.0)
    fun effectiveCostPerMain(): Double {
        val factor = safeEnum(unitKind, HoneyUnitKind.WEIGHT_GRAM).mainUnitFactor
        return if (netBaseQty > 0.0) (totalCost / netBaseQty) * factor else 0.0
    }
}

@Keep
@IgnoreExtraProperties
data class HoneySale(
    @DocumentId val id: String = "",
    val invoiceNo: String = "",
    val itemId: String = "",
    val itemName: String = "",
    val customerName: String = "",
    val customerPhone: String = "",
    val unitId: String = "",
    val unitName: String = "",
    val unitKind: String = HoneyUnitKind.WEIGHT_GRAM.name,
    val quantity: Double = 1.0,
    val factorToBase: Double = 1000.0,
    val baseQtySold: Double = 1000.0,
    val unitPrice: Double = 0.0,
    val grossAmount: Double = 0.0,
    val discountAmount: Double = 0.0,
    val netAmount: Double = 0.0,
    /** Cost of goods sold snapshot calculated from weighted average cost at sale time. */
    val costSnapshot: Double = 0.0,
    val paidAmount: Double = 0.0,
    val currency: String = CurrencyCode.SAR.name,
    val paymentMethod: String = PaymentMethod.CASH.name,
    val saleDate: String = todayIso(),
    val notes: String = "",
    val clientRequestId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun remaining(): Double = (netAmount - paidAmount).coerceAtLeast(0.0)
    fun profit(): Double = netAmount - costSnapshot
}

// --- HONEY ACCOUNTING HELPERS ---

fun computeWeightedAvgCost(
    currentStockBase: Double,
    currentAvgCostPerBase: Double,
    addedNetBaseQty: Double,
    addedTotalCost: Double
): Double {
    val safeOldStock = currentStockBase.coerceAtLeast(0.0)
    val safeAdded = addedNetBaseQty.coerceAtLeast(0.0)
    val newTotal = safeOldStock + safeAdded
    if (newTotal <= 0.0001) return 0.0
    val oldVal = safeOldStock * currentAvgCostPerBase.coerceAtLeast(0.0)
    return (oldVal + addedTotalCost.coerceAtLeast(0.0)) / newTotal
}

fun formatBaseStock(qtyBase: Double, kind: HoneyUnitKind): String {
    return if (kind == HoneyUnitKind.WEIGHT_GRAM) {
        if (abs(qtyBase) >= 1000.0) {
            val kg = qtyBase / 1000.0
            "${formatMoney(kg)} كجم"
        } else {
            "${formatMoney(qtyBase)} جم"
        }
    } else {
        "${formatMoney(qtyBase)} قطعة"
    }
}

fun formatUnitFactor(factorToBase: Double, kind: HoneyUnitKind): String {
    return if (kind == HoneyUnitKind.WEIGHT_GRAM) {
        if (factorToBase >= 1000.0 && factorToBase % 1000.0 == 0.0) {
            "${formatMoney(factorToBase / 1000.0)} كجم (${formatMoney(factorToBase)} جم)"
        } else {
            "${formatMoney(factorToBase)} جم"
        }
    } else {
        "${formatMoney(factorToBase)} قطعة"
    }
}

/** Standard measurement units seeded once per agency (zero fake products, customers, or invoices). */
fun defaultHoneyUnits(): List<HoneyUnit> = listOf(
    HoneyUnit(id = "hu_kg", name = "كيلو جرام", unitKind = HoneyUnitKind.WEIGHT_GRAM.name, factorToBase = 1000.0, isDefault = true),
    HoneyUnit(id = "hu_half_kg", name = "نصف كيلو", unitKind = HoneyUnitKind.WEIGHT_GRAM.name, factorToBase = 500.0, isDefault = true),
    HoneyUnit(id = "hu_quarter_kg", name = "ربع كيلو", unitKind = HoneyUnitKind.WEIGHT_GRAM.name, factorToBase = 250.0, isDefault = true),
    HoneyUnit(id = "hu_eighth_kg", name = "ثُمن كيلو (125 جم)", unitKind = HoneyUnitKind.WEIGHT_GRAM.name, factorToBase = 125.0, isDefault = true),
    HoneyUnit(id = "hu_oz", name = "أوقية (28 جم)", unitKind = HoneyUnitKind.WEIGHT_GRAM.name, factorToBase = 28.0, isDefault = true),
    HoneyUnit(id = "hu_gal_5", name = "جالون 5 كجم", unitKind = HoneyUnitKind.WEIGHT_GRAM.name, factorToBase = 5000.0, isDefault = true),
    HoneyUnit(id = "hu_gal_7", name = "دبة / جالون 7 كجم", unitKind = HoneyUnitKind.WEIGHT_GRAM.name, factorToBase = 7000.0, isDefault = true),
    HoneyUnit(id = "hu_gal_20", name = "جالون جملة 20 كجم", unitKind = HoneyUnitKind.WEIGHT_GRAM.name, factorToBase = 20000.0, isDefault = true),
    HoneyUnit(id = "hu_piece", name = "حبة / قطعة", unitKind = HoneyUnitKind.PIECE.name, factorToBase = 1.0, isDefault = true),
    HoneyUnit(id = "hu_jar", name = "عبوة / برطمان", unitKind = HoneyUnitKind.PIECE.name, factorToBase = 1.0, isDefault = true),
    HoneyUnit(id = "hu_carton_12", name = "كرتون (12 عبوة)", unitKind = HoneyUnitKind.PIECE.name, factorToBase = 12.0, isDefault = true)
)
