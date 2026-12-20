package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class HoneyDataSnapshot(
    val units: List<HoneyUnit> = emptyList(),
    val items: List<HoneyItem> = emptyList(),
    val purchases: List<HoneyPurchase> = emptyList(),
    val sales: List<HoneySale> = emptyList()
) {
    val lowStockCount: Int
        get() = items.count { it.isLowStock() }

    val inventoryValueByCurrency: MultiCurrencyBalance
        get() = items.fold(MultiCurrencyBalance()) { acc, item ->
            val v = item.inventoryValue()
            acc + when (item.currencyEnum()) {
                CurrencyCode.SAR -> MultiCurrencyBalance(sar = v)
                CurrencyCode.USD -> MultiCurrencyBalance(usd = v)
                CurrencyCode.YER -> MultiCurrencyBalance(yer = v)
            }
        }

    val salesNetByCurrency: MultiCurrencyBalance
        get() = sales.fold(MultiCurrencyBalance()) { acc, s ->
            acc + when (safeEnum(s.currency, CurrencyCode.SAR)) {
                CurrencyCode.SAR -> MultiCurrencyBalance(sar = s.netAmount)
                CurrencyCode.USD -> MultiCurrencyBalance(usd = s.netAmount)
                CurrencyCode.YER -> MultiCurrencyBalance(yer = s.netAmount)
            }
        }

    val salesReceivableByCurrency: MultiCurrencyBalance
        get() = sales.fold(MultiCurrencyBalance()) { acc, s ->
            val rem = s.remaining()
            acc + when (safeEnum(s.currency, CurrencyCode.SAR)) {
                CurrencyCode.SAR -> MultiCurrencyBalance(sar = rem)
                CurrencyCode.USD -> MultiCurrencyBalance(usd = rem)
                CurrencyCode.YER -> MultiCurrencyBalance(yer = rem)
            }
        }

    val purchasesTotalByCurrency: MultiCurrencyBalance
        get() = purchases.fold(MultiCurrencyBalance()) { acc, p ->
            acc + when (safeEnum(p.currency, CurrencyCode.SAR)) {
                CurrencyCode.SAR -> MultiCurrencyBalance(sar = p.totalCost)
                CurrencyCode.USD -> MultiCurrencyBalance(usd = p.totalCost)
                CurrencyCode.YER -> MultiCurrencyBalance(yer = p.totalCost)
            }
        }

    val purchasesPayableByCurrency: MultiCurrencyBalance
        get() = purchases.fold(MultiCurrencyBalance()) { acc, p ->
            val rem = p.remaining()
            acc + when (safeEnum(p.currency, CurrencyCode.SAR)) {
                CurrencyCode.SAR -> MultiCurrencyBalance(sar = rem)
                CurrencyCode.USD -> MultiCurrencyBalance(usd = rem)
                CurrencyCode.YER -> MultiCurrencyBalance(yer = rem)
            }
        }

    val grossProfitByCurrency: MultiCurrencyBalance
        get() = sales.fold(MultiCurrencyBalance()) { acc, s ->
            val prof = s.profit()
            acc + when (safeEnum(s.currency, CurrencyCode.SAR)) {
                CurrencyCode.SAR -> MultiCurrencyBalance(sar = prof)
                CurrencyCode.USD -> MultiCurrencyBalance(usd = prof)
                CurrencyCode.YER -> MultiCurrencyBalance(yer = prof)
            }
        }

    fun nextPurchaseSeq(): Int = purchases.size + 101
    fun nextSaleSeq(): Int = sales.size + 201
}

class HoneyViewModel(
    private val repository: HoneyRepository,
    private val currentUserId: String
) : ViewModel() {

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureDefaultUnits(currentUserId)
                .onFailure { _feedbackMessage.value = it.localizedMessage ?: "تعذر تهيئة وحدات العسل الافتراضية." }
        }
    }

    private fun <T> safeList(flow: Flow<List<T>>): Flow<List<T>> = flow.catch { error ->
        val fsError = unwrapFirestoreError(error)
        if (fsError == null && error is CancellationException) throw error
        _feedbackMessage.value = (fsError ?: error).message ?: "تعذر تحديث بيانات متجر العسل."
        emit(emptyList())
    }

    val uiState: StateFlow<UiState<HoneyDataSnapshot>> = combine(
        safeList(repository.observeUnits(currentUserId)),
        safeList(repository.observeItems(currentUserId)),
        safeList(repository.observePurchases(currentUserId)),
        safeList(repository.observeSales(currentUserId))
    ) { units, items, purchases, sales ->
        UiState.Success(
            HoneyDataSnapshot(
                units = units.sortedWith(compareBy({ it.unitKind }, { it.factorToBase })),
                items = items.sortedWith(compareBy({ it.category }, { it.name })),
                purchases = purchases.sortedByDescending { it.purchaseDate },
                sales = sales.sortedByDescending { it.saleDate }
            )
        ) as UiState<HoneyDataSnapshot>
    }
        .catch { err ->
            val fsError = unwrapFirestoreError(err)
            if (fsError == null && err is CancellationException) throw err
            emit(UiState.Error((fsError ?: err).message ?: "خطأ في تحميل قسم متجر العسل."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    fun clearFeedback() { _feedbackMessage.value = null }

    fun saveUnit(unit: HoneyUnit, onSuccess: () -> Unit = {}) =
        launchAction(if (unit.id.isBlank()) "تم إضافة الوحدة بنجاح" else "تم تعديل الوحدة", onSuccess) {
            repository.saveUnit(unit)
        }

    fun deleteUnit(unitId: String) = launchAction("تم حذف الوحدة") {
        repository.deleteUnit(unitId)
    }

    fun saveItem(item: HoneyItem, onSuccess: () -> Unit = {}) =
        launchAction(if (item.id.isBlank()) "تم إضافة الصنف إلى المخزون" else "تم تحديث بيانات الصنف", onSuccess) {
            repository.saveItem(item)
        }

    fun deleteItem(itemId: String) = launchAction("تم حذف الصنف") {
        repository.deleteItem(itemId)
    }

    fun recordPurchase(
        snapshot: HoneyDataSnapshot,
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
        onSuccess: () -> Unit = {}
    ) = launchAction("تم تسجيل فاتورة الشراء وتحديث المخزون والمتوسط المرجح", onSuccess) {
        repository.recordPurchaseAtomic(
            item = item,
            unit = unit,
            quantity = quantity,
            wastageBaseQty = wastageBaseQty,
            unitCost = unitCost,
            paidAmount = paidAmount,
            currency = currency,
            supplierName = supplierName,
            supplierPhone = supplierPhone,
            batchNo = batchNo,
            purchaseDate = purchaseDate,
            notes = notes,
            nextInvoiceSeq = snapshot.nextPurchaseSeq()
        )
    }

    fun recordSale(
        snapshot: HoneyDataSnapshot,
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
        onSuccess: (HoneySale) -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.recordSaleAtomic(
                item = item,
                unit = unit,
                quantity = quantity,
                unitPrice = unitPrice,
                discountAmount = discountAmount,
                paidAmount = paidAmount,
                currency = currency,
                paymentMethod = paymentMethod,
                customerName = customerName,
                customerPhone = customerPhone,
                saleDate = saleDate,
                notes = notes,
                nextInvoiceSeq = snapshot.nextSaleSeq()
            )
            _isBusy.value = false
            res.onSuccess { sale ->
                _feedbackMessage.value = "تم إصدار فاتورة البيع ${sale.invoiceNo} وخصم الكمية من المخزون."
                onSuccess(sale)
            }.onFailure { err ->
                _feedbackMessage.value = err.localizedMessage ?: "تعذر حفظ فاتورة البيع."
            }
        }
    }

    fun settleSalePayment(sale: HoneySale, amount: Double, onSuccess: () -> Unit = {}) =
        launchAction("تم تسجيل سداد العميل على الفاتورة ${sale.invoiceNo}", onSuccess) {
            repository.settleSalePayment(sale, amount)
        }

    fun settlePurchasePayment(purchase: HoneyPurchase, amount: Double, onSuccess: () -> Unit = {}) =
        launchAction("تم تسجيل سداد المورد على الفاتورة ${purchase.invoiceNo}", onSuccess) {
            repository.settlePurchasePayment(purchase, amount)
        }

    private fun launchAction(
        successMsg: String,
        onSuccess: () -> Unit = {},
        block: suspend () -> Result<Unit>
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = block()
            _isBusy.value = false
            res.onSuccess {
                _feedbackMessage.value = successMsg
                onSuccess()
            }.onFailure { err ->
                _feedbackMessage.value = err.localizedMessage ?: "تعذر إتمام العملية."
            }
        }
    }
}
