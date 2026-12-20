package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Isolated Firestore repository for the Honey & Apiary Store sub-ledger.
 * Keeps inventory, units, purchases, sales, and weighted average cost strictly separate
 * from Hajj/Umrah travel agency accounting.
 */
class HoneyRepository(
    private val db: FirebaseFirestore,
    private val outboxStore: OfflineOutboxStore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("يجب تسجيل الدخول أولاً قبل الوصول إلى قسم متجر العسل.")

    private fun userCol(uid: String, name: String) =
        db.collection("users").document(uid).collection(name)

    private inline fun <reified T : Any> observeCollection(
        userId: String,
        collectionName: String
    ): Flow<List<T>> = flow {
        val path = "users/$userId/$collectionName"
        emitAll(
            userCol(userId, collectionName)
                .snapshots()
                .map { snap -> snap.toObjects(T::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    val toLog = fsError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeUnits(uid: String): Flow<List<HoneyUnit>> = observeCollection(uid, "honey_units")
    fun observeItems(uid: String): Flow<List<HoneyItem>> = observeCollection(uid, "honey_items")
    fun observePurchases(uid: String): Flow<List<HoneyPurchase>> = observeCollection(uid, "honey_purchases")
    fun observeSales(uid: String): Flow<List<HoneySale>> = observeCollection(uid, "honey_sales")

    /** Seeds standard honey weight & piece units once if the catalog is empty (zero fake products or invoices). */
    suspend fun ensureDefaultUnits(uid: String): Result<Unit> = runMutation(OperationType.WRITE, "users/$uid/honey_units") {
        val existing = userCol(uid, "honey_units").limit(1).get().await()
        if (existing.isEmpty) {
            val batch = db.batch()
            defaultHoneyUnits().forEach { u ->
                batch.set(
                    userCol(uid, "honey_units").document(u.id),
                    mapOf(
                        "name" to u.name,
                        "unitKind" to u.unitKind,
                        "factorToBase" to u.factorToBase,
                        "isDefault" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
        }
    }

    suspend fun saveUnit(unit: HoneyUnit): Result<Unit> = runMutation(OperationType.WRITE, "honey_units") {
        val uid = requireUserId()
        require(unit.name.isNotBlank()) { "اسم الوحدة مطلوب." }
        require(unit.factorToBase > 0.0) { "معامل التحويل للوحدة الأساسية يجب أن يكون أكبر من الصفر." }
        val isNew = unit.id.isBlank()
        val ref = if (isNew) {
            userCol(uid, "honey_units").document(sanitizeDocId("hu_${outboxStore.newIdempotencyKey("u")}"))
        } else {
            userCol(uid, "honey_units").document(unit.id)
        }
        val payload = mutableMapOf<String, Any>(
            "name" to unit.name.trim().take(80),
            "unitKind" to unit.unitKind,
            "factorToBase" to unit.factorToBase,
            "isDefault" to unit.isDefault,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (isNew) {
            payload["createdAt"] = FieldValue.serverTimestamp()
            ref.set(payload).await()
        } else {
            ref.update(payload).await()
        }
    }

    suspend fun deleteUnit(unitId: String): Result<Unit> = runMutation(OperationType.DELETE, "honey_units/$unitId") {
        val uid = requireUserId()
        userCol(uid, "honey_units").document(unitId).delete().await()
    }

    suspend fun saveItem(item: HoneyItem): Result<Unit> = runMutation(OperationType.WRITE, "honey_items") {
        val uid = requireUserId()
        require(item.name.isNotBlank()) { "اسم الصنف مطلوب." }
        require(item.defaultSalePricePerMain >= 0.0) { "سعر البيع الافتراضي لا يمكن أن يكون سالباً." }
        require(item.stockBaseQty >= 0.0) { "الرصيد الافتتاحي لا يمكن أن يكون سالباً." }
        val isNew = item.id.isBlank()
        val ref = if (isNew) {
            userCol(uid, "honey_items").document(sanitizeDocId("hi_${outboxStore.newIdempotencyKey("p")}"))
        } else {
            userCol(uid, "honey_items").document(item.id)
        }
        val payload = mutableMapOf<String, Any>(
            "name" to item.name.trim().take(140),
            "category" to item.category,
            "origin" to item.origin.trim().take(100),
            "sku" to item.sku.trim().take(60),
            "stockBaseQty" to item.stockBaseQty.coerceAtLeast(0.0),
            "minStockAlertBase" to item.minStockAlertBase.coerceAtLeast(0.0),
            "avgCostPerBase" to item.avgCostPerBase.coerceAtLeast(0.0),
            "defaultSalePricePerMain" to item.defaultSalePricePerMain.coerceAtLeast(0.0),
            "currency" to item.currency,
            "notes" to item.notes.trim().take(400),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (isNew) {
            payload["baseUnitKind"] = item.baseUnitKind
            payload["createdAt"] = FieldValue.serverTimestamp()
            ref.set(payload).await()
        } else {
            ref.update(payload).await()
        }
        outboxStore.enqueue(
            outboxStore.newIdempotencyKey("hitem"),
            "متجر العسل",
            "${if (isNew) "إضافة" else "تحديث"} صنف: ${item.name}"
        )
    }

    suspend fun deleteItem(itemId: String): Result<Unit> = runMutation(OperationType.DELETE, "honey_items/$itemId") {
        val uid = requireUserId()
        userCol(uid, "honey_items").document(itemId).delete().await()
    }

    /**
     * Records a purchase invoice atomically:
     * - Accounts for filtration / bottling / tare wastage (`wastageBaseQty`)
     * - Increments stock by `netBaseQty = grossBaseQty - wastageBaseQty`
     * - Recalculates Weighted Average Cost (WAC) spread across the net usable quantity
     */
    suspend fun recordPurchaseAtomic(
        item: HoneyItem,
        unit: HoneyUnit,
        quantity: Double,
        wastageBaseQty: Double,
        unitCost: Double,
        paidAmount: Double,
        currency: CurrencyCode,
        supplierName: String,
        supplierPhone: String,
        batchNo: String,
        purchaseDate: String,
        notes: String,
        nextInvoiceSeq: Int
    ): Result<Unit> = runMutation(OperationType.WRITE, "honey_purchases") {
        val uid = requireUserId()
        require(item.id.isNotBlank()) { "يرجى اختيار الصنف." }
        require(unit.unitKind == item.baseUnitKind) { "الوحدة المختارة لا تطابق نوع وحدة الصنف." }
        require(quantity > 0.0) { "الكمية يجب أن تكون أكبر من الصفر." }
        require(unitCost >= 0.0) { "تكلفة الوحدة لا يمكن أن تكون سالبة." }
        require(wastageBaseQty >= 0.0) { "الفاقد لا يمكن أن يكون سالباً." }

        val grossBase = quantity * unit.factorToBase
        require(wastageBaseQty < grossBase) { "الفاقد يجب أن يكون أقل من الكمية الإجمالية." }
        val netBase = grossBase - wastageBaseQty
        val totalCost = quantity * unitCost
        require(paidAmount in 0.0..totalCost) { "المبلغ المدفوع يجب أن يكون بين 0 وإجمالي الفاتورة." }

        val newAvgCostPerBase = computeWeightedAvgCost(
            currentStockBase = item.stockBaseQty,
            currentAvgCostPerBase = item.avgCostPerBase,
            addedNetBaseQty = netBase,
            addedTotalCost = totalCost
        )
        val reqId = outboxStore.newIdempotencyKey("hp")
        val invoiceNo = "HP-${nextInvoiceSeq}"
        val safeDate = purchaseDate.trim().ifBlank { todayIso() }
        require(parseIsoDate(safeDate) != null) { "صيغة التاريخ غير صحيحة (YYYY-MM-DD)." }

        val batch = db.batch()
        batch.set(
            userCol(uid, "honey_purchases").document(sanitizeDocId("hp_$reqId")),
            mapOf(
                "invoiceNo" to invoiceNo,
                "itemId" to item.id,
                "itemName" to item.name,
                "supplierName" to supplierName.trim().take(120),
                "supplierPhone" to supplierPhone.trim().take(40),
                "unitId" to unit.id,
                "unitName" to unit.name,
                "unitKind" to unit.unitKind,
                "quantity" to quantity,
                "factorToBase" to unit.factorToBase,
                "grossBaseQty" to grossBase,
                "wastageBaseQty" to wastageBaseQty,
                "netBaseQty" to netBase,
                "unitCost" to unitCost,
                "totalCost" to totalCost,
                "paidAmount" to paidAmount,
                "currency" to currency.name,
                "batchNo" to batchNo.trim().take(60),
                "purchaseDate" to safeDate,
                "notes" to notes.trim().take(400),
                "clientRequestId" to reqId,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.update(
            userCol(uid, "honey_items").document(item.id),
            mapOf(
                "stockBaseQty" to (item.stockBaseQty + netBase),
                "avgCostPerBase" to newAvgCostPerBase,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()
        outboxStore.enqueue(reqId, "شراء عسل $invoiceNo", "${item.name} - ${formatBaseStock(netBase, item.kind())}")
    }

    /**
     * Records a honey sale atomically:
     * - Verifies sufficient available stock (prevents negative inventory)
     * - Snapshots Cost of Goods Sold (COGS) at current Weighted Average Cost
     * - Decrements stock atomically via `FieldValue.increment(-baseQtySold)`
     */
    suspend fun recordSaleAtomic(
        item: HoneyItem,
        unit: HoneyUnit,
        quantity: Double,
        unitPrice: Double,
        discountAmount: Double,
        paidAmount: Double,
        currency: CurrencyCode,
        paymentMethod: PaymentMethod,
        customerName: String,
        customerPhone: String,
        saleDate: String,
        notes: String,
        nextInvoiceSeq: Int
    ): Result<HoneySale> = runMutationValue(OperationType.WRITE, "honey_sales") {
        val uid = requireUserId()
        require(item.id.isNotBlank()) { "يرجى اختيار الصنف." }
        require(unit.unitKind == item.baseUnitKind) { "الوحدة المختارة لا تطابق نوع وحدة الصنف." }
        require(quantity > 0.0) { "الكمية يجب أن تكون أكبر من الصفر." }
        require(unitPrice >= 0.0) { "سعر البيع لا يمكن أن يكون سالباً." }

        val baseQtySold = quantity * unit.factorToBase
        require(baseQtySold <= item.stockBaseQty + 0.0001) {
            "الرصيد المتاح غير كافٍ. المتوفر حالياً: ${formatBaseStock(item.stockBaseQty, item.kind())}."
        }
        val gross = quantity * unitPrice
        val safeDiscount = discountAmount.coerceAtLeast(0.0)
        require(safeDiscount <= gross) { "الخصم لا يمكن أن يتجاوز إجمالي الفاتورة." }
        val net = (gross - safeDiscount).coerceAtLeast(0.0)
        require(paidAmount in 0.0..net) { "المبلغ المدفوع يجب أن يكون بين 0 وصافي الفاتورة." }
        val cogsSnapshot = (baseQtySold * item.avgCostPerBase).coerceAtLeast(0.0)

        val reqId = outboxStore.newIdempotencyKey("hs")
        val invoiceNo = "HS-${nextInvoiceSeq}"
        val docId = sanitizeDocId("hs_$reqId")
        val safeDate = saleDate.trim().ifBlank { todayIso() }
        require(parseIsoDate(safeDate) != null) { "صيغة التاريخ غير صحيحة (YYYY-MM-DD)." }

        val batch = db.batch()
        batch.set(
            userCol(uid, "honey_sales").document(docId),
            mapOf(
                "invoiceNo" to invoiceNo,
                "itemId" to item.id,
                "itemName" to item.name,
                "customerName" to customerName.trim().take(120),
                "customerPhone" to customerPhone.trim().take(40),
                "unitId" to unit.id,
                "unitName" to unit.name,
                "unitKind" to unit.unitKind,
                "quantity" to quantity,
                "factorToBase" to unit.factorToBase,
                "baseQtySold" to baseQtySold,
                "unitPrice" to unitPrice,
                "grossAmount" to gross,
                "discountAmount" to safeDiscount,
                "netAmount" to net,
                "costSnapshot" to cogsSnapshot,
                "paidAmount" to paidAmount,
                "currency" to currency.name,
                "paymentMethod" to paymentMethod.name,
                "saleDate" to safeDate,
                "notes" to notes.trim().take(400),
                "clientRequestId" to reqId,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.update(
            userCol(uid, "honey_items").document(item.id),
            mapOf(
                "stockBaseQty" to FieldValue.increment(-baseQtySold),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()
        outboxStore.enqueue(reqId, "بيع عسل $invoiceNo", "${item.name} - ${formatMoney(net, currency)}")

        HoneySale(
            id = docId,
            invoiceNo = invoiceNo,
            itemId = item.id,
            itemName = item.name,
            customerName = customerName.trim(),
            customerPhone = customerPhone.trim(),
            unitId = unit.id,
            unitName = unit.name,
            unitKind = unit.unitKind,
            quantity = quantity,
            factorToBase = unit.factorToBase,
            baseQtySold = baseQtySold,
            unitPrice = unitPrice,
            grossAmount = gross,
            discountAmount = safeDiscount,
            netAmount = net,
            costSnapshot = cogsSnapshot,
            paidAmount = paidAmount,
            currency = currency.name,
            paymentMethod = paymentMethod.name,
            saleDate = safeDate,
            notes = notes.trim(),
            clientRequestId = reqId
        )
    }

    suspend fun settleSalePayment(sale: HoneySale, addPayment: Double): Result<Unit> =
        runMutation(OperationType.UPDATE, "honey_sales/${sale.id}") {
            val uid = requireUserId()
            require(addPayment > 0.0 && addPayment <= sale.remaining() + 0.005) {
                "مبلغ السداد يجب أن يكون أكبر من 0 ولا يتجاوز المتبقي (${formatMoney(sale.remaining())})."
            }
            val newPaid = (sale.paidAmount + addPayment).coerceAtMost(sale.netAmount)
            userCol(uid, "honey_sales").document(sale.id).update(
                mapOf(
                    "paidAmount" to newPaid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }

    suspend fun settlePurchasePayment(purchase: HoneyPurchase, addPayment: Double): Result<Unit> =
        runMutation(OperationType.UPDATE, "honey_purchases/${purchase.id}") {
            val uid = requireUserId()
            require(addPayment > 0.0 && addPayment <= purchase.remaining() + 0.005) {
                "مبلغ السداد يجب أن يكون أكبر من 0 ولا يتجاوز المتبقي (${formatMoney(purchase.remaining())})."
            }
            val newPaid = (purchase.paidAmount + addPayment).coerceAtMost(purchase.totalCost)
            userCol(uid, "honey_purchases").document(purchase.id).update(
                mapOf(
                    "paidAmount" to newPaid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }

    private suspend inline fun runMutation(
        op: OperationType,
        path: String,
        crossinline block: suspend () -> Unit
    ): Result<Unit> = try {
        block()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, op, path)
        Result.failure(e)
    }

    private suspend inline fun <T> runMutationValue(
        op: OperationType,
        path: String,
        crossinline block: suspend () -> T
    ): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, op, path)
        Result.failure(e)
    }
}
