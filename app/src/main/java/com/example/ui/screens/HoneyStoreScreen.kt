package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.*
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.viewmodel.HoneyDataSnapshot
import com.example.viewmodel.HoneyViewModel

@Composable
fun HoneyStoreScreen(
    agencySettings: AgencySettings,
    honeyViewModel: HoneyViewModel
) {
    val uiState by honeyViewModel.uiState.collectAsStateWithLifecycle()
    val isBusy by honeyViewModel.isBusy.collectAsStateWithLifecycle()
    val feedback by honeyViewModel.feedbackMessage.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(feedback) {
        val msg = feedback ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        honeyViewModel.clearFeedback()
    }

    var subTab by remember { mutableIntStateOf(0) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Honey Store Hero Strip (strictly separated ledger from Hajj/Umrah)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.horizontalGradient(listOf(BrandGoldDeep, BrandGold)))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Filled.Storefront, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "متجر العسل والأصناف",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "حساب محاسبي مستقل • مبيعات ومشتروات ووحدات ومتوسط مرجح",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.92f)
                        )
                    }
                }
            }

            ScrollablePillTabs(
                titles = listOf("المخزون والأصناف", "المبيعات", "المشتريات", "الوحدات"),
                selectedIndex = subTab,
                onSelect = { subTab = it }
            )

            when (val state = uiState) {
                is UiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = BrandGoldDeep)
                    }
                }
                is UiState.Error -> {
                    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(state.message, color = DebitCrimson)
                    }
                }
                is UiState.Success -> {
                    val snap = state.data
                    when (subTab) {
                        0 -> HoneyInventoryTab(snap, agencySettings, isBusy, honeyViewModel)
                        1 -> HoneySalesTab(snap, agencySettings, isBusy, honeyViewModel)
                        2 -> HoneyPurchasesTab(snap, agencySettings, isBusy, honeyViewModel)
                        3 -> HoneyUnitsTab(snap, honeyViewModel)
                    }
                }
            }
        }

        if (isBusy) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                color = BrandGoldDeep
            )
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
private fun HoneyInventoryTab(
    snap: HoneyDataSnapshot,
    settings: AgencySettings,
    isBusy: Boolean,
    vm: HoneyViewModel
) {
    val context = LocalContext.current
    var categoryFilter by remember { mutableStateOf<HoneyItemCategory?>(null) }
    var search by remember { mutableStateOf("") }
    var editingItem by remember { mutableStateOf<HoneyItem?>(null) }
    var showItemDialog by remember { mutableStateOf(false) }
    var quickSellItem by remember { mutableStateOf<HoneyItem?>(null) }
    var quickBuyItem by remember { mutableStateOf<HoneyItem?>(null) }
    var pendingDelete by remember { mutableStateOf<HoneyItem?>(null) }

    val filtered = remember(snap.items, categoryFilter, search) {
        snap.items.filter { item ->
            val catOk = categoryFilter == null || item.category == categoryFilter!!.name
            val qOk = search.isBlank() || item.name.contains(search, true) || item.origin.contains(search, true) || item.sku.contains(search, true)
            catOk && qOk
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.65f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MultiCurrencyGrid(
                        title = "قيمة المخزون الحالي (بالمتوسط المرجح للتكلفة)",
                        balance = snap.inventoryValueByCurrency,
                        positiveColor = BrandGoldDeep
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MultiCurrencyGrid(
                        title = "مجمل أرباح متجر العسل (مستقل عن الحج والعمرة)",
                        balance = snap.grossProfitByCurrency,
                        positiveColor = CreditEmerald
                    )
                    if (snap.lowStockCount > 0) {
                        StatusPill("تنبيه: ${snap.lowStockCount} صنف وصل للحد الأدنى للمخزون", DebitCrimsonBg, DebitCrimson)
                    }
                }
            }
        }
        item {
            SectionActionHeader(
                title = "دليل أصناف العسل والأصناف الأخرى",
                subtitle = "يدعم العسل بالوزن (كجم/جرام) وأي أصناف أخرى بالقطعة",
                onPrint = {
                    AgencyPrintHelper.printTableReport(
                        context = context,
                        settings = settings,
                        title = "كشف مخزون وتقييم متجر العسل",
                        subtitle = "التقييم بالتكلفة المرجحة (WAC) ومفصول حسب العملة",
                        headers = listOf("الصنف", "التصنيف", "المصدر", "الرصيد", "متوسط التكلفة", "القيمة"),
                        rows = filtered.map { it ->
                            val cur = it.currencyEnum()
                            listOf(
                                it.name,
                                it.categoryEnum().labelAr,
                                it.origin.ifBlank { "—" },
                                formatBaseStock(it.stockBaseQty, it.kind()),
                                "${formatMoney(it.avgCostPerMain(), cur)}/${it.kind().mainUnitLabelAr}",
                                formatMoney(it.inventoryValue(), cur)
                            )
                        },
                        summaryLines = listOf(
                            "عدد الأصناف: ${filtered.size} | أصناف منخفضة الرصيد: ${snap.lowStockCount}",
                            "قيمة المخزون SAR: ${formatMoney(snap.inventoryValueByCurrency.sar, CurrencyCode.SAR)} | USD: ${formatMoney(snap.inventoryValueByCurrency.usd, CurrencyCode.USD)} | YER: ${formatMoney(snap.inventoryValueByCurrency.yer, CurrencyCode.YER)}"
                        )
                    )
                },
                actionLabel = "إضافة صنف",
                actionIcon = Icons.Filled.Add,
                onAction = { editingItem = null; showItemDialog = true }
            )
        }
        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("بحث باسم الصنف أو المصدر أو الرمز...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("honey_item_search")
            )
        }
        item {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = categoryFilter == null,
                    onClick = { categoryFilter = null },
                    label = { Text("الكل (${snap.items.size})") },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
                HoneyItemCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = categoryFilter == cat,
                        onClick = { categoryFilter = cat },
                        label = { Text(cat.labelAr) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
        }
        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "لا توجد أصناف مسجلة بعد",
                    tip = "أضف أنواع العسل (سدر، سمر، مراعي...) أو منتجات النحل أو أي أصناف أخرى للبدء بالبيع والشراء.",
                    icon = Icons.Filled.Inventory2,
                    actionLabel = "إضافة أول صنف",
                    onAction = { editingItem = null; showItemDialog = true }
                )
            }
        } else {
            items(filtered, key = { it.id }) { item ->
                val cur = item.currencyEnum()
                val low = item.isLowStock()
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, if (low) DebitCrimson.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "${item.categoryEnum().labelAr}${if (item.origin.isNotBlank()) " • ${item.origin}" else ""}${if (item.sku.isNotBlank()) " • ${item.sku}" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                text = formatBaseStock(item.stockBaseQty, item.kind()),
                                bgColor = if (low) DebitCrimsonBg else CreditEmeraldBg,
                                textColor = if (low) DebitCrimson else CreditEmerald
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("التكلفة: ${formatMoney(item.avgCostPerMain(), cur)}/${item.kind().mainUnitLabelAr}", style = MaterialTheme.typography.labelSmall)
                            Text("البيع: ${formatMoney(item.defaultSalePricePerMain, cur)}/${item.kind().mainUnitLabelAr}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = BrandBlueStrong)
                            Text("القيمة: ${formatMoney(item.inventoryValue(), cur)}", style = MaterialTheme.typography.labelSmall, color = BrandGoldDeep)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            FilledTonalButton(
                                onClick = { quickSellItem = item },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) { Text("بيع") }
                            OutlinedButton(
                                onClick = { quickBuyItem = item },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) { Text("شراء") }
                            IconButton(onClick = { editingItem = item; showItemDialog = true }) {
                                Icon(Icons.Filled.Edit, contentDescription = "تعديل الصنف")
                            }
                            IconButton(onClick = { pendingDelete = item }) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "حذف الصنف", tint = DebitCrimson)
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }

    if (showItemDialog) {
        HoneyItemEditorDialog(
            existing = editingItem,
            onDismiss = { showItemDialog = false },
            onSave = { item -> vm.saveItem(item) { showItemDialog = false } }
        )
    }
    quickBuyItem?.let { target ->
        HoneyPurchaseDialog(
            items = snap.items,
            units = snap.units,
            initialItem = target,
            isBusy = isBusy,
            onDismiss = { quickBuyItem = null },
            onSave = { item, unit, qty, wastage, cost, paid, cur, sup, supPhone, batch, date, notes ->
                vm.recordPurchase(snap, item, unit, qty, wastage, cost, paid, cur, sup, supPhone, batch, date, notes) { quickBuyItem = null }
            }
        )
    }
    quickSellItem?.let { target ->
        HoneySaleDialog(
            items = snap.items,
            units = snap.units,
            initialItem = target,
            isBusy = isBusy,
            onDismiss = { quickSellItem = null },
            onSave = { item, unit, qty, price, disc, paid, cur, method, cust, custPhone, date, notes ->
                vm.recordSale(snap, item, unit, qty, price, disc, paid, cur, method, cust, custPhone, date, notes) { quickSellItem = null }
            }
        )
    }
    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("تأكيد حذف الصنف") },
            text = { Text("هل تريد حذف الصنف (${item.name}) من الدليل؟ الفواتير السابقة تبقى محفوظة.") },
            confirmButton = {
                Button(onClick = { vm.deleteItem(item.id); pendingDelete = null }, colors = ButtonDefaults.buttonColors(containerColor = DebitCrimson), modifier = Modifier.heightIn(min = 48.dp)) { Text("حذف") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }, modifier = Modifier.heightIn(min = 48.dp)) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun HoneySalesTab(
    snap: HoneyDataSnapshot,
    settings: AgencySettings,
    isBusy: Boolean,
    vm: HoneyViewModel
) {
    val context = LocalContext.current
    var showAdd by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var settleTarget by remember { mutableStateOf<HoneySale?>(null) }

    val filtered = remember(snap.sales, search) {
        if (search.isBlank()) snap.sales
        else snap.sales.filter {
            it.invoiceNo.contains(search, true) || it.itemName.contains(search, true) || it.customerName.contains(search, true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, CreditEmerald.copy(alpha = 0.45f))) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MultiCurrencyGrid("إجمالي صافي المبيعات", snap.salesNetByCurrency, CreditEmerald)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MultiCurrencyGrid("المتبقي آجل عند العملاء", snap.salesReceivableByCurrency, DebitCrimson)
                }
            }
        }
        item {
            SectionActionHeader(
                title = "فواتير مبيعات العسل والأصناف",
                subtitle = "خصم آلي من المخزون وحساب الربح بتكلفة المتوسط المرجح",
                onPrint = {
                    AgencyPrintHelper.printTableReport(
                        context = context,
                        settings = settings,
                        title = "كشف مبيعات متجر العسل والأصناف",
                        subtitle = "إجمالي الفواتير: ${filtered.size}",
                        headers = listOf("الفاتورة", "التاريخ", "الصنف", "الكمية / الوحدة", "الصافي", "المدفوع", "الربح"),
                        rows = filtered.map { s ->
                            val c = safeEnum(s.currency, CurrencyCode.SAR)
                            listOf(s.invoiceNo, s.saleDate, s.itemName, "${formatMoney(s.quantity)} ${s.unitName}", formatMoney(s.netAmount, c), formatMoney(s.paidAmount, c), formatMoney(s.profit(), c))
                        },
                        summaryLines = listOf(
                            "المبيعات SAR: ${formatMoney(snap.salesNetByCurrency.sar, CurrencyCode.SAR)} | USD: ${formatMoney(snap.salesNetByCurrency.usd, CurrencyCode.USD)} | YER: ${formatMoney(snap.salesNetByCurrency.yer, CurrencyCode.YER)}",
                            "مجمل الربح SAR: ${formatMoney(snap.grossProfitByCurrency.sar, CurrencyCode.SAR)} | USD: ${formatMoney(snap.grossProfitByCurrency.usd, CurrencyCode.USD)} | YER: ${formatMoney(snap.grossProfitByCurrency.yer, CurrencyCode.YER)}"
                        )
                    )
                },
                actionLabel = "فاتورة بيع",
                actionIcon = Icons.Filled.AddShoppingCart,
                onAction = { showAdd = true }
            )
        }
        item {
            OutlinedTextField(value = search, onValueChange = { search = it }, label = { Text("بحث برقم الفاتورة أو الصنف أو العميل...") }, leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
        }
        if (filtered.isEmpty()) {
            item { EmptyStateCard("لا توجد فواتير بيع", "أصدر أول فاتورة بيع للعسل أو الأصناف الأخرى بعد إضافتها في المخزون.", Icons.Filled.PointOfSale) }
        } else {
            items(filtered, key = { it.id }) { sale ->
                val cur = safeEnum(sale.currency, CurrencyCode.SAR)
                val rem = sale.remaining()
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${sale.invoiceNo} • ${sale.itemName}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text("${sale.saleDate} • ${sale.customerName.ifBlank { "عميل نقدي" }} • ${formatMoney(sale.quantity)} ${sale.unitName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusPill(if (rem > 0.01) "آجل" else "مسدد", if (rem > 0.01) WarningAmberBg else CreditEmeraldBg, if (rem > 0.01) WarningAmber else CreditEmerald)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("الصافي: ${formatMoney(sale.netAmount, cur)}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text("المدفوع: ${formatMoney(sale.paidAmount, cur)}", style = MaterialTheme.typography.labelMedium, color = CreditEmerald)
                            Text("الربح: ${formatMoney(sale.profit(), cur)}", style = MaterialTheme.typography.labelMedium, color = BrandGoldDeep, fontWeight = FontWeight.Bold)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (rem > 0.01) {
                                FilledTonalButton(onClick = { settleTarget = sale }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                    Text("تحصيل المتبقي (${formatMoney(rem, cur)})")
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    AgencyPrintHelper.printTableReport(
                                        context = context,
                                        settings = settings,
                                        title = "فاتورة بيع رقم ${sale.invoiceNo}",
                                        subtitle = "متجر العسل والأصناف • العميل: ${sale.customerName.ifBlank { "عميل نقدي" }} • التاريخ: ${sale.saleDate}",
                                        headers = listOf("الصنف", "الوحدة", "الكمية", "سعر الوحدة", "الخصم", "الصافي"),
                                        rows = listOf(listOf(sale.itemName, sale.unitName, formatMoney(sale.quantity), formatMoney(sale.unitPrice, cur), formatMoney(sale.discountAmount, cur), formatMoney(sale.netAmount, cur))),
                                        summaryLines = listOf(
                                            "المدفوع: ${formatMoney(sale.paidAmount, cur)} | المتبقي: ${formatMoney(rem, cur)}",
                                            "طريقة الدفع: ${safeEnum(sale.paymentMethod, PaymentMethod.CASH).labelAr}"
                                        )
                                    )
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("طباعة")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        HoneySaleDialog(
            items = snap.items,
            units = snap.units,
            isBusy = isBusy,
            onDismiss = { showAdd = false },
            onSave = { item, unit, qty, price, disc, paid, cur, method, cust, custPhone, date, notes ->
                vm.recordSale(snap, item, unit, qty, price, disc, paid, cur, method, cust, custPhone, date, notes) { showAdd = false }
            }
        )
    }
    settleTarget?.let { sale ->
        HoneySettlePaymentDialog("تحصيل فاتورة ${sale.invoiceNo}", sale.remaining(), safeEnum(sale.currency, CurrencyCode.SAR), { settleTarget = null }) { amt ->
            vm.settleSalePayment(sale, amt) { settleTarget = null }
        }
    }
}

@Composable
private fun HoneyPurchasesTab(
    snap: HoneyDataSnapshot,
    settings: AgencySettings,
    isBusy: Boolean,
    vm: HoneyViewModel
) {
    val context = LocalContext.current
    var showAdd by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var settleTarget by remember { mutableStateOf<HoneyPurchase?>(null) }

    val filtered = remember(snap.purchases, search) {
        if (search.isBlank()) snap.purchases
        else snap.purchases.filter {
            it.invoiceNo.contains(search, true) || it.itemName.contains(search, true) || it.supplierName.contains(search, true) || it.batchNo.contains(search, true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, BrandBlue.copy(alpha = 0.45f))) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MultiCurrencyGrid("إجمالي مشتريات العسل والأصناف", snap.purchasesTotalByCurrency, BrandBlueStrong)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MultiCurrencyGrid("المتبقي للموردين والنحالين", snap.purchasesPayableByCurrency, DebitCrimson)
                }
            }
        }
        item {
            SectionActionHeader(
                title = "فواتير مشتريات العسل والموردين",
                subtitle = "حساب فاقد التصفية والتعبئة وتحديث متوسط التكلفة المرجح آلياً",
                onPrint = {
                    AgencyPrintHelper.printTableReport(
                        context = context,
                        settings = settings,
                        title = "كشف مشتريات متجر العسل والموردين",
                        subtitle = "إجمالي الفواتير: ${filtered.size}",
                        headers = listOf("الفاتورة", "التاريخ", "الصنف / الدفعة", "المورد", "صافي الكمية", "الإجمالي", "المتبقي"),
                        rows = filtered.map { p ->
                            val c = safeEnum(p.currency, CurrencyCode.SAR)
                            val k = safeEnum(p.unitKind, HoneyUnitKind.WEIGHT_GRAM)
                            listOf(p.invoiceNo, p.purchaseDate, "${p.itemName}${if (p.batchNo.isNotBlank()) " (${p.batchNo})" else ""}", p.supplierName.ifBlank { "مباشر" }, formatBaseStock(p.netBaseQty, k), formatMoney(p.totalCost, c), formatMoney(p.remaining(), c))
                        },
                        summaryLines = listOf(
                            "المشتريات SAR: ${formatMoney(snap.purchasesTotalByCurrency.sar, CurrencyCode.SAR)} | USD: ${formatMoney(snap.purchasesTotalByCurrency.usd, CurrencyCode.USD)} | YER: ${formatMoney(snap.purchasesTotalByCurrency.yer, CurrencyCode.YER)}"
                        )
                    )
                },
                actionLabel = "فاتورة شراء",
                actionIcon = Icons.Filled.Add,
                onAction = { showAdd = true }
            )
        }
        item {
            OutlinedTextField(value = search, onValueChange = { search = it }, label = { Text("بحث برقم الفاتورة أو الصنف أو المورد أو الدفعة...") }, leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
        }
        if (filtered.isEmpty()) {
            item { EmptyStateCard("لا توجد فواتير شراء", "سجل مشتريات العسل بالجملة (جالونات / دبات / سطول) مع فاقد التصفية لتحديث المخزون.", Icons.Filled.LocalShipping) }
        } else {
            items(filtered, key = { it.id }) { p ->
                val cur = safeEnum(p.currency, CurrencyCode.SAR)
                val k = safeEnum(p.unitKind, HoneyUnitKind.WEIGHT_GRAM)
                val rem = p.remaining()
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${p.invoiceNo} • ${p.itemName}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text("${p.purchaseDate} • ${p.supplierName.ifBlank { "مورد مباشر" }}${if (p.batchNo.isNotBlank()) " • دفعة: ${p.batchNo}" else ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusPill(if (rem > 0.01) "متبقي" else "مسدد", if (rem > 0.01) WarningAmberBg else CreditEmeraldBg, if (rem > 0.01) WarningAmber else CreditEmerald)
                        }
                        Text(
                            "الإجمالي: ${formatBaseStock(p.grossBaseQty, k)}${if (p.wastageBaseQty > 0) " • فاقد: ${formatBaseStock(p.wastageBaseQty, k)}" else ""} • صافي مضاف: ${formatBaseStock(p.netBaseQty, k)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("قيمة الفاتورة: ${formatMoney(p.totalCost, cur)}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text("فعلي/${k.mainUnitLabelAr}: ${formatMoney(p.effectiveCostPerMain(), cur)}", style = MaterialTheme.typography.labelMedium, color = BrandBlueStrong)
                        }
                        if (rem > 0.01) {
                            FilledTonalButton(onClick = { settleTarget = p }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                Text("سداد متبقي للمورد (${formatMoney(rem, cur)})")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        HoneyPurchaseDialog(
            items = snap.items,
            units = snap.units,
            isBusy = isBusy,
            onDismiss = { showAdd = false },
            onSave = { item, unit, qty, wastage, cost, paid, cur, sup, supPhone, batch, date, notes ->
                vm.recordPurchase(snap, item, unit, qty, wastage, cost, paid, cur, sup, supPhone, batch, date, notes) { showAdd = false }
            }
        )
    }
    settleTarget?.let { p ->
        HoneySettlePaymentDialog("سداد مورد فاتورة ${p.invoiceNo}", p.remaining(), safeEnum(p.currency, CurrencyCode.SAR), { settleTarget = null }) { amt ->
            vm.settlePurchasePayment(p, amt) { settleTarget = null }
        }
    }
}

@Composable
private fun HoneyUnitsTab(snap: HoneyDataSnapshot, vm: HoneyViewModel) {
    var showAdd by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SectionActionHeader(
                title = "دليل الوحدات ومعاملات التحويل",
                subtitle = "تحويل تلقائي بين الجالونات والدبات والكيلو والأوقية والعبوات",
                actionLabel = "إضافة وحدة",
                actionIcon = Icons.Filled.Add,
                onAction = { showAdd = true }
            )
        }
        items(snap.units, key = { it.id }) { unit ->
            val kind = safeEnum(unit.unitKind, HoneyUnitKind.WEIGHT_GRAM)
            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(unit.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("${kind.labelAr} • تعادل ${formatUnitFactor(unit.factorToBase, kind)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (unit.isDefault) {
                        StatusPill("أساسية", BrandGoldContainer, OnBrandGoldContainer)
                    } else {
                        IconButton(onClick = { vm.deleteUnit(unit.id) }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "حذف الوحدة", tint = DebitCrimson)
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        HoneyUnitEditorDialog(
            onDismiss = { showAdd = false },
            onSave = { unit -> vm.saveUnit(unit) { showAdd = false } }
        )
    }
}
