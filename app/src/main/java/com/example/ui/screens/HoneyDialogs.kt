package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.*
import com.example.ui.components.AppTextField
import com.example.ui.components.SelectorDropdown
import com.example.ui.theme.*
import kotlin.math.roundToLong

@Composable
fun HoneyItemEditorDialog(
    existing: HoneyItem?,
    onDismiss: () -> Unit,
    onSave: (HoneyItem) -> Unit
) {
    val isEdit = existing != null
    var name by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var category by remember(existing) { mutableStateOf(safeEnum(existing?.category.orEmpty(), HoneyItemCategory.HONEY)) }
    var unitKind by remember(existing) { mutableStateOf(safeEnum(existing?.baseUnitKind.orEmpty(), HoneyUnitKind.WEIGHT_GRAM)) }
    var origin by remember(existing) { mutableStateOf(existing?.origin.orEmpty()) }
    var sku by remember(existing) { mutableStateOf(existing?.sku.orEmpty()) }
    var currency by remember(existing) { mutableStateOf(safeEnum(existing?.currency.orEmpty(), CurrencyCode.SAR)) }
    var stockMainStr by remember(existing) {
        mutableStateOf(
            if (existing == null) "0"
            else (existing.stockBaseQty / existing.kind().mainUnitFactor).let { if (it == 0.0) "0" else formatCleanInput(it) }
        )
    }
    var minAlertMainStr by remember(existing) {
        mutableStateOf(
            if (existing == null) "1"
            else formatCleanInput(existing.minStockAlertBase / existing.kind().mainUnitFactor)
        )
    }
    var costPerMainStr by remember(existing) {
        mutableStateOf(
            if (existing == null) "0" else formatCleanInput(existing.avgCostPerMain())
        )
    }
    var salePerMainStr by remember(existing) {
        mutableStateOf(
            if (existing == null) "" else formatCleanInput(existing.defaultSalePricePerMain)
        )
    }
    var notes by remember(existing) { mutableStateOf(existing?.notes.orEmpty()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val mainLabel = unitKind.mainUnitLabelAr

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEdit) "تعديل صنف" else "إضافة صنف جديد (عسل / أخرى)", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AppTextField(name, { name = it; errorMsg = null }, "اسم الصنف (مثال: عسل سدر دوعني، غذاء ملكات، زيت سمسم) *")
                SelectorDropdown(
                    label = "التصنيف",
                    selectedLabel = category.labelAr,
                    items = HoneyItemCategory.entries,
                    itemLabel = { it.labelAr },
                    onSelect = { category = it }
                )
                if (!isEdit) {
                    SelectorDropdown(
                        label = "نوع الوحدة الأساسية",
                        selectedLabel = unitKind.labelAr,
                        items = HoneyUnitKind.entries,
                        itemLabel = { it.labelAr },
                        onSelect = { unitKind = it }
                    )
                } else {
                    Text(
                        text = "نظام القياس: ${unitKind.labelAr}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(origin, { origin = it }, "المصدر / المنشأ", Modifier.weight(1f))
                    AppTextField(sku, { sku = it }, "رمز الصنف", Modifier.weight(1f))
                }
                SelectorDropdown(
                    label = "العملة الأساسية للتسعير",
                    selectedLabel = "${currency.labelAr} (${currency.symbol})",
                    items = CurrencyCode.entries,
                    itemLabel = { "${it.labelAr} (${it.symbol})" },
                    onSelect = { currency = it }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(
                        stockMainStr,
                        { stockMainStr = it; errorMsg = null },
                        if (isEdit) "الرصيد الحالي ($mainLabel)" else "رصيد افتتاحي ($mainLabel)",
                        Modifier.weight(1f),
                        KeyboardType.Decimal
                    )
                    AppTextField(
                        minAlertMainStr,
                        { minAlertMainStr = it },
                        "حد التنبيه ($mainLabel)",
                        Modifier.weight(1f),
                        KeyboardType.Decimal
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(
                        costPerMainStr,
                        { costPerMainStr = it },
                        "التكلفة / $mainLabel",
                        Modifier.weight(1f),
                        KeyboardType.Decimal
                    )
                    AppTextField(
                        salePerMainStr,
                        { salePerMainStr = it; errorMsg = null },
                        "سعر البيع / $mainLabel *",
                        Modifier.weight(1f),
                        KeyboardType.Decimal
                    )
                }
                AppTextField(notes, { notes = it }, "ملاحظات (اختياري)", singleLine = false)
                errorMsg?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = DebitCrimson, fontWeight = FontWeight.Bold) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val stockMain = stockMainStr.toDoubleOrNull() ?: 0.0
                    val minMain = minAlertMainStr.toDoubleOrNull() ?: 0.0
                    val costMain = costPerMainStr.toDoubleOrNull() ?: 0.0
                    val saleMain = salePerMainStr.toDoubleOrNull() ?: -1.0
                    when {
                        name.isBlank() -> errorMsg = "اسم الصنف مطلوب."
                        stockMain < 0.0 -> errorMsg = "الرصيد لا يمكن أن يكون سالباً."
                        costMain < 0.0 -> errorMsg = "التكلفة لا يمكن أن تكون سالبة."
                        saleMain < 0.0 -> errorMsg = "أدخل سعر بيع صحيح للصنف."
                        else -> {
                            val factor = unitKind.mainUnitFactor
                            onSave(
                                (existing ?: HoneyItem()).copy(
                                    name = name.trim(),
                                    category = category.name,
                                    baseUnitKind = unitKind.name,
                                    origin = origin.trim(),
                                    sku = sku.trim(),
                                    stockBaseQty = stockMain * factor,
                                    minStockAlertBase = minMain.coerceAtLeast(0.0) * factor,
                                    avgCostPerBase = (costMain / factor).coerceAtLeast(0.0),
                                    defaultSalePricePerMain = saleMain,
                                    currency = currency.name,
                                    notes = notes.trim()
                                )
                            )
                        }
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp).testTag("save_honey_item_btn")
            ) { Text(if (isEdit) "حفظ التعديلات" else "إضافة الصنف") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("إلغاء") }
        }
    )
}

@Composable
fun HoneyUnitEditorDialog(
    onDismiss: () -> Unit,
    onSave: (HoneyUnit) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(HoneyUnitKind.WEIGHT_GRAM) }
    var factorStr by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة وحدة قياس مخصصة", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppTextField(name, { name = it; errorMsg = null }, "اسم الوحدة (مثال: دبة 3.5 كجم، كرتون 24 عبوة) *")
                SelectorDropdown(
                    label = "نوع الوحدة",
                    selectedLabel = kind.labelAr,
                    items = HoneyUnitKind.entries,
                    itemLabel = { it.labelAr },
                    onSelect = { kind = it }
                )
                AppTextField(
                    factorStr,
                    { factorStr = it; errorMsg = null },
                    if (kind == HoneyUnitKind.WEIGHT_GRAM) "الوزن بالجرام (مثال: 3500 لدبة 3.5 كجم) *" else "عدد القطع داخل الوحدة (مثال: 24) *",
                    keyboardType = KeyboardType.Decimal
                )
                errorMsg?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = DebitCrimson, fontWeight = FontWeight.Bold) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val f = factorStr.toDoubleOrNull() ?: 0.0
                    when {
                        name.isBlank() -> errorMsg = "اسم الوحدة مطلوب."
                        f <= 0.0 -> errorMsg = "أدخل معامل تحويل أكبر من الصفر."
                        else -> onSave(HoneyUnit(name = name.trim(), unitKind = kind.name, factorToBase = f, isDefault = false))
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("حفظ الوحدة") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("إلغاء") }
        }
    )
}

@Composable
fun HoneyPurchaseDialog(
    items: List<HoneyItem>,
    units: List<HoneyUnit>,
    initialItem: HoneyItem? = null,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        item: HoneyItem,
        unit: HoneyUnit,
        qty: Double,
        wastageBase: Double,
        unitCost: Double,
        paid: Double,
        currency: CurrencyCode,
        supplierName: String,
        supplierPhone: String,
        batchNo: String,
        date: String,
        notes: String
    ) -> Unit
) {
    var selectedItem by remember { mutableStateOf(initialItem ?: items.firstOrNull()) }
    val matchingUnits = remember(selectedItem, units) {
        val kind = selectedItem?.baseUnitKind ?: HoneyUnitKind.WEIGHT_GRAM.name
        units.filter { it.unitKind == kind }
    }
    var selectedUnit by remember(matchingUnits) { mutableStateOf(matchingUnits.firstOrNull()) }
    var qtyStr by remember { mutableStateOf("1") }
    var wastageStr by remember { mutableStateOf("0") }
    var unitCostStr by remember(selectedItem, selectedUnit) {
        val item = selectedItem
        val unit = selectedUnit
        val suggested = if (item != null && unit != null && item.avgCostPerBase > 0.0) {
            formatCleanInput(item.avgCostPerBase * unit.factorToBase)
        } else ""
        mutableStateOf(suggested)
    }
    var currency by remember(selectedItem) { mutableStateOf(selectedItem?.currencyEnum() ?: CurrencyCode.SAR) }
    var paidStr by remember { mutableStateOf("") }
    var supplierName by remember { mutableStateOf("") }
    var supplierPhone by remember { mutableStateOf("") }
    var batchNo by remember { mutableStateOf("") }
    var dateIso by remember { mutableStateOf(todayIso()) }
    var notes by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val qty = qtyStr.toDoubleOrNull() ?: 0.0
    val wastageBase = wastageStr.toDoubleOrNull() ?: 0.0
    val unitCost = unitCostStr.toDoubleOrNull() ?: 0.0
    val factor = selectedUnit?.factorToBase ?: 1.0
    val grossBase = qty * factor
    val netBase = (grossBase - wastageBase).coerceAtLeast(0.0)
    val totalCost = qty * unitCost
    val paid = if (paidStr.isBlank()) totalCost else (paidStr.toDoubleOrNull() ?: 0.0)
    val remaining = (totalCost - paid).coerceAtLeast(0.0)
    val effCostPerMain = selectedItem?.let { item ->
        if (netBase > 0.0) (totalCost / netBase) * item.kind().mainUnitFactor else 0.0
    } ?: 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("فاتورة شراء عسل / أصناف", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SelectorDropdown(
                    label = "الصنف *",
                    selectedLabel = selectedItem?.name ?: "اختر الصنف",
                    items = items,
                    itemLabel = { "${it.name} (${formatBaseStock(it.stockBaseQty, it.kind())})" },
                    onSelect = { selectedItem = it; errorMsg = null }
                )
                SelectorDropdown(
                    label = "وحدة الشراء *",
                    selectedLabel = selectedUnit?.name ?: "اختر الوحدة",
                    items = matchingUnits,
                    itemLabel = { "${it.name} (${formatUnitFactor(it.factorToBase, safeEnum(it.unitKind, HoneyUnitKind.WEIGHT_GRAM))})" },
                    onSelect = { selectedUnit = it; errorMsg = null }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(qtyStr, { qtyStr = it; errorMsg = null }, "الكمية *", Modifier.weight(1f), KeyboardType.Decimal)
                    AppTextField(
                        wastageStr,
                        { wastageStr = it; errorMsg = null },
                        if (selectedItem?.kind() == HoneyUnitKind.WEIGHT_GRAM) "فاقد تصفية (جم)" else "فاقد (قطعة)",
                        Modifier.weight(1f),
                        KeyboardType.Decimal
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(unitCostStr, { unitCostStr = it; errorMsg = null }, "تكلفة الوحدة *", Modifier.weight(1f), KeyboardType.Decimal)
                    Box(modifier = Modifier.weight(1f)) {
                        SelectorDropdown("العملة", currency.symbol, CurrencyCode.entries, { "${it.labelAr} (${it.symbol})" }, { currency = it })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(paidStr, { paidStr = it; errorMsg = null }, "المدفوع الآن (فارغ=كامل)", Modifier.weight(1f), KeyboardType.Decimal)
                    AppTextField(dateIso, { dateIso = it }, "التاريخ", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(supplierName, { supplierName = it }, "اسم المورد / النحال", Modifier.weight(1f))
                    AppTextField(batchNo, { batchNo = it }, "رقم الدفعة/الموسم", Modifier.weight(1f))
                }
                AppTextField(supplierPhone, { supplierPhone = it }, "هاتف المورد (اختياري)", keyboardType = KeyboardType.Phone)
                AppTextField(notes, { notes = it }, "ملاحظات", singleLine = false)

                selectedItem?.let { item ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BrandGoldContainer,
                        border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("صافي المخزون المضاف: ${formatBaseStock(netBase, item.kind())}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = OnBrandGoldContainer)
                            Text("إجمالي الفاتورة: ${formatMoney(totalCost, currency)} • المتبقي للمورد: ${formatMoney(remaining, currency)}", style = MaterialTheme.typography.labelSmall, color = OnBrandGoldContainer)
                            Text("التكلفة الفعلية بعد الفاقد: ${formatMoney(effCostPerMain, currency)} / ${item.kind().mainUnitLabelAr}", style = MaterialTheme.typography.labelSmall, color = OnBrandGoldContainer)
                        }
                    }
                }
                errorMsg?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = DebitCrimson, fontWeight = FontWeight.Bold) }
            }
        },
        confirmButton = {
            Button(
                enabled = !isBusy,
                onClick = {
                    val item = selectedItem
                    val unit = selectedUnit
                    when {
                        item == null -> errorMsg = "يرجى اختيار الصنف أولاً."
                        unit == null -> errorMsg = "لا توجد وحدة متوافقة مع نوع الصنف."
                        qty <= 0.0 -> errorMsg = "أدخل كمية أكبر من الصفر."
                        wastageBase < 0.0 || wastageBase >= grossBase -> errorMsg = "الفاقد يجب أن يكون أقل من الكمية الإجمالية."
                        unitCost < 0.0 -> errorMsg = "التكلفة لا يمكن أن تكون سالبة."
                        paid < 0.0 || paid > totalCost -> errorMsg = "المدفوع يجب أن يكون بين 0 وإجمالي الفاتورة."
                        else -> onSave(item, unit, qty, wastageBase, unitCost, paid, currency, supplierName, supplierPhone, batchNo, dateIso, notes)
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp).testTag("save_honey_purchase_btn")
            ) { Text("حفظ الشراء") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("إلغاء") }
        }
    )
}

@Composable
fun HoneySaleDialog(
    items: List<HoneyItem>,
    units: List<HoneyUnit>,
    initialItem: HoneyItem? = null,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        item: HoneyItem,
        unit: HoneyUnit,
        qty: Double,
        unitPrice: Double,
        discount: Double,
        paid: Double,
        currency: CurrencyCode,
        method: PaymentMethod,
        customerName: String,
        customerPhone: String,
        date: String,
        notes: String
    ) -> Unit
) {
    var selectedItem by remember { mutableStateOf(initialItem ?: items.firstOrNull()) }
    val matchingUnits = remember(selectedItem, units) {
        val kind = selectedItem?.baseUnitKind ?: HoneyUnitKind.WEIGHT_GRAM.name
        units.filter { it.unitKind == kind }
    }
    var selectedUnit by remember(matchingUnits) { mutableStateOf(matchingUnits.firstOrNull()) }
    var qtyStr by remember { mutableStateOf("1") }
    var unitPriceStr by remember(selectedItem, selectedUnit) {
        val item = selectedItem
        val unit = selectedUnit
        val suggested = if (item != null && unit != null) {
            val ratio = unit.factorToBase / item.kind().mainUnitFactor
            formatCleanInput(item.defaultSalePricePerMain * ratio)
        } else ""
        mutableStateOf(suggested)
    }
    var discountStr by remember { mutableStateOf("0") }
    var currency by remember(selectedItem) { mutableStateOf(selectedItem?.currencyEnum() ?: CurrencyCode.SAR) }
    var method by remember { mutableStateOf(PaymentMethod.CASH) }
    var paidStr by remember { mutableStateOf("") }
    var customerName by remember { mutableStateOf("") }
    var customerPhone by remember { mutableStateOf("") }
    var dateIso by remember { mutableStateOf(todayIso()) }
    var notes by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val qty = qtyStr.toDoubleOrNull() ?: 0.0
    val unitPrice = unitPriceStr.toDoubleOrNull() ?: 0.0
    val discount = discountStr.toDoubleOrNull() ?: 0.0
    val factor = selectedUnit?.factorToBase ?: 1.0
    val baseSold = qty * factor
    val gross = qty * unitPrice
    val net = (gross - discount).coerceAtLeast(0.0)
    val paid = if (paidStr.isBlank()) net else (paidStr.toDoubleOrNull() ?: 0.0)
    val remaining = (net - paid).coerceAtLeast(0.0)
    val estCogs = selectedItem?.let { baseSold * it.avgCostPerBase } ?: 0.0
    val estProfit = net - estCogs
    val insufficientStock = selectedItem != null && baseSold > selectedItem!!.stockBaseQty + 0.0001

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("فاتورة بيع عسل / أصناف", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SelectorDropdown(
                    label = "الصنف *",
                    selectedLabel = selectedItem?.name ?: "اختر الصنف",
                    items = items,
                    itemLabel = { "${it.name} (متوفر: ${formatBaseStock(it.stockBaseQty, it.kind())})" },
                    onSelect = { selectedItem = it; errorMsg = null }
                )
                SelectorDropdown(
                    label = "وحدة البيع *",
                    selectedLabel = selectedUnit?.name ?: "اختر الوحدة",
                    items = matchingUnits,
                    itemLabel = { "${it.name} (${formatUnitFactor(it.factorToBase, safeEnum(it.unitKind, HoneyUnitKind.WEIGHT_GRAM))})" },
                    onSelect = { selectedUnit = it; errorMsg = null }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(qtyStr, { qtyStr = it; errorMsg = null }, "الكمية *", Modifier.weight(1f), KeyboardType.Decimal)
                    AppTextField(unitPriceStr, { unitPriceStr = it; errorMsg = null }, "سعر الوحدة *", Modifier.weight(1f), KeyboardType.Decimal)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(discountStr, { discountStr = it; errorMsg = null }, "الخصم", Modifier.weight(1f), KeyboardType.Decimal)
                    AppTextField(paidStr, { paidStr = it; errorMsg = null }, "المدفوع (فارغ=كامل)", Modifier.weight(1f), KeyboardType.Decimal)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(modifier = Modifier.weight(1f)) {
                        SelectorDropdown("العملة", currency.symbol, CurrencyCode.entries, { "${it.labelAr} (${it.symbol})" }, { currency = it })
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        SelectorDropdown("طريقة الدفع", method.labelAr, PaymentMethod.entries, { it.labelAr }, { method = it })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(customerName, { customerName = it }, "اسم العميل (اختياري)", Modifier.weight(1f))
                    AppTextField(dateIso, { dateIso = it }, "التاريخ", Modifier.weight(1f))
                }
                AppTextField(customerPhone, { customerPhone = it }, "هاتف العميل (اختياري)", keyboardType = KeyboardType.Phone)
                AppTextField(notes, { notes = it }, "ملاحظات", singleLine = false)

                selectedItem?.let { item ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (insufficientStock) DebitCrimsonBg else CreditEmeraldBg,
                        border = BorderStroke(1.dp, if (insufficientStock) DebitCrimson else CreditEmerald.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (insufficientStock) {
                                Text("⚠ الكمية المطلوبة (${formatBaseStock(baseSold, item.kind())}) أكبر من المتوفر (${formatBaseStock(item.stockBaseQty, item.kind())})", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = DebitCrimson)
                            } else {
                                Text("الصافي: ${formatMoney(net, currency)} • المتبقي آجل: ${formatMoney(remaining, currency)}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = CreditEmerald)
                                Text("الربح التقديري (حسب المتوسط المرجح): ${formatMoney(estProfit, currency)}", style = MaterialTheme.typography.labelSmall, color = CreditEmerald)
                            }
                        }
                    }
                }
                errorMsg?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = DebitCrimson, fontWeight = FontWeight.Bold) }
            }
        },
        confirmButton = {
            Button(
                enabled = !isBusy && !insufficientStock,
                onClick = {
                    val item = selectedItem
                    val unit = selectedUnit
                    when {
                        item == null -> errorMsg = "يرجى اختيار الصنف أولاً."
                        unit == null -> errorMsg = "لا توجد وحدة متوافقة."
                        qty <= 0.0 -> errorMsg = "أدخل كمية أكبر من الصفر."
                        insufficientStock -> errorMsg = "الكمية تتجاوز الرصيد المتاح."
                        discount < 0.0 || discount > gross -> errorMsg = "الخصم لا يمكن أن يتجاوز الإجمالي."
                        paid < 0.0 || paid > net -> errorMsg = "المدفوع يجب أن يكون بين 0 والصافي."
                        else -> onSave(item, unit, qty, unitPrice, discount, paid, currency, method, customerName, customerPhone, dateIso, notes)
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp).testTag("save_honey_sale_btn")
            ) { Text("إصدار الفاتورة") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("إلغاء") }
        }
    )
}

@Composable
fun HoneySettlePaymentDialog(
    title: String,
    remaining: Double,
    currency: CurrencyCode,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    var amtStr by remember { mutableStateOf(formatCleanInput(remaining)) }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("المبلغ المتبقي: ${formatMoney(remaining, currency)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                AppTextField(amtStr, { amtStr = it; err = null }, "مبلغ الدفعة المسددة *", keyboardType = KeyboardType.Decimal)
                err?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = DebitCrimson, fontWeight = FontWeight.Bold) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val v = amtStr.toDoubleOrNull() ?: 0.0
                    if (v <= 0.0 || v > remaining + 0.005) err = "أدخل مبلغاً بين 0 و ${formatMoney(remaining)}."
                    else onConfirm(v)
                },
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("تأكيد السداد") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("إلغاء") }
        }
    )
}

private fun formatCleanInput(v: Double): String {
    val rounded = (v * 100.0).roundToLong() / 100.0
    return if (rounded % 1.0 == 0.0) rounded.toLong().toString() else rounded.toString()
}
