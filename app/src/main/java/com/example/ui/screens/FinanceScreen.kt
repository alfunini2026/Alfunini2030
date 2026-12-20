package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.*
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.viewmodel.AgencyDataSnapshot
import com.example.viewmodel.AgencyViewModel

@Composable
fun FinanceScreen(
    data: AgencyDataSnapshot,
    initialSubTab: Int,
    viewModel: AgencyViewModel
) {
    var subTab by remember(initialSubTab) { mutableIntStateOf(initialSubTab.coerceIn(0, 3)) }

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollablePillTabs(
            titles = listOf("سندات القبض", "جهات الإصدار", "البنوك والصناديق", "المصروفات"),
            selectedIndex = subTab,
            onSelect = { subTab = it }
        )
        when (subTab) {
            0 -> ReceiptsTab(data, viewModel)
            1 -> IssuersTab(data, viewModel)
            2 -> BanksTab(data, viewModel)
            3 -> ExpensesTab(data, viewModel)
        }
    }
}

@Composable
private fun ReceiptsTab(data: AgencyDataSnapshot, viewModel: AgencyViewModel) {
    val context = LocalContext.current
    var showIssueDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionActionHeader(
                title = "سندات القبض الموزعة",
                subtitle = "توزيع آلي بالأقدمية مع حفظ أصل المبلغ وسعر الصرف وطباعة الكليشة الرسمية",
                onPrint = {
                    val sumSar = data.receipts.filter { it.currency == CurrencyCode.SAR.name }.sumOf { it.amount }
                    val sumUsd = data.receipts.filter { it.currency == CurrencyCode.USD.name }.sumOf { it.amount }
                    val sumYer = data.receipts.filter { it.currency == CurrencyCode.YER.name }.sumOf { it.amount }
                    AgencyPrintHelper.printTableReport(
                        context = context,
                        settings = data.settings,
                        title = "كشف سندات القبض المالية",
                        subtitle = "إجمالي المقبوضات الصادرة مفصولة حسب العملة",
                        headers = listOf("رقم السند", "التاريخ", "الدافع", "الحساب", "الطريقة / البنك", "المبلغ"),
                        rows = data.receipts.map { r ->
                            val c = safeEnum(r.currency, CurrencyCode.SAR)
                            listOf(
                                r.receiptNumber,
                                r.receiptDate,
                                r.payerName,
                                safeEnum(r.accountScope, AccountScope.HAJJ).labelAr,
                                "${safeEnum(r.paymentMethod, PaymentMethod.CASH).labelAr} / ${r.bankName}",
                                formatMoney(r.amount, c)
                            )
                        },
                        summaryLines = listOf(
                            "عدد السندات: ${data.receipts.size}",
                            "الإجمالي SAR: ${formatMoney(sumSar, CurrencyCode.SAR)} | USD: ${formatMoney(sumUsd, CurrencyCode.USD)} | YER: ${formatMoney(sumYer, CurrencyCode.YER)}"
                        )
                    )
                },
                actionLabel = "إصدار سند",
                actionIcon = Icons.Filled.Receipt,
                onAction = { showIssueDialog = true }
            )
        }
        if (data.receipts.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "لا توجد سندات قبض صادرة",
                    tip = "أصدر سند قبض موزع للحج أو العمرة مع دعم الخصم النقدي وفائض الوكيل والطباعة الفورية.",
                    icon = Icons.Outlined.ReceiptLong,
                    actionLabel = "إصدار أول سند",
                    onAction = { showIssueDialog = true }
                )
            }
        } else {
            items(data.receipts, key = { it.id }) { rcpt ->
                val cur = safeEnum(rcpt.currency, CurrencyCode.SAR)
                val sc = safeEnum(rcpt.accountScope, AccountScope.HAJJ)
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${rcpt.receiptNumber} • ${rcpt.payerName}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text("${rcpt.receiptDate} • ${safeEnum(rcpt.paymentMethod, PaymentMethod.CASH).labelAr} • ${rcpt.bankName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusPill(
                                sc.labelAr,
                                if (sc == AccountScope.HAJJ) BrandBlueContainer else SlateNavyContainer,
                                if (sc == AccountScope.HAJJ) OnBrandBlueContainer else OnSlateNavyContainer
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "المبلغ: ${formatMoney(rcpt.amount, cur)} (صرف: ${rcpt.exchangeRate})",
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                color = CreditEmerald,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(
                                onClick = {
                                    AgencyPrintHelper.printOfficialReceipt(
                                        context = context,
                                        settings = data.settings,
                                        receipt = rcpt,
                                        meta = AgencyPrintHelper.resolveReceiptMeta(data, rcpt)
                                    )
                                }
                            ) {
                                Icon(Icons.Filled.Print, contentDescription = "طباعة السند الرسمي", tint = BrandBlueStrong)
                            }
                        }
                        if (rcpt.discountAmount > 0) {
                            Text("الخصم النقدي: ${formatMoney(rcpt.discountAmount, cur)} — ${rcpt.discountReason}", style = MaterialTheme.typography.labelSmall, color = WarningAmber)
                        }
                        if (rcpt.allocationLines.isNotEmpty()) {
                            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("جدول التوزيع:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    rcpt.allocationLines.forEach { line ->
                                        Text("• $line", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showIssueDialog) {
        IssueReceiptDialog(
            data = data,
            viewModel = viewModel,
            onDismiss = { showIssueDialog = false }
        )
    }
}

@Composable
private fun IssuersTab(data: AgencyDataSnapshot, viewModel: AgencyViewModel) {
    val context = LocalContext.current
    var showAdd by remember { mutableStateOf(false) }
    var payoutTarget by remember { mutableStateOf<Issuer?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionActionHeader(
                title = "حسابات جهات الإصدار",
                subtitle = "فصل مستحقات البرنامج والتذكرة والعملات مع المرتجعات الدائنة",
                onPrint = {
                    AgencyPrintHelper.printTableReport(
                        context = context,
                        settings = data.settings,
                        title = "كشف مستحقات جهات الإصدار",
                        subtitle = "الأرصدة الصافية مستقلة لكل عملة بعد خصم المرتجعات والسداد",
                        headers = listOf("الجهة", "النطاق", "صافي SAR", "صافي USD", "صافي YER"),
                        rows = data.issuers.map { iss ->
                            listOf(
                                iss.name,
                                safeEnum(iss.accountScope, IssuerScope.BOTH).labelAr,
                                formatMoney(iss.netRemainingSar()),
                                formatMoney(iss.netRemainingUsd()),
                                formatMoney(iss.netRemainingYer())
                            )
                        },
                        summaryLines = listOf(
                            "إجمالي المستحق SAR: ${formatMoney(data.issuers.sumOf { it.netRemainingSar() }, CurrencyCode.SAR)} | USD: ${formatMoney(data.issuers.sumOf { it.netRemainingUsd() }, CurrencyCode.USD)} | YER: ${formatMoney(data.issuers.sumOf { it.netRemainingYer() }, CurrencyCode.YER)}"
                        )
                    )
                },
                actionLabel = "إضافة جهة",
                actionIcon = Icons.Filled.Add,
                onAction = { showAdd = true }
            )
        }
        if (data.issuers.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "لا توجد جهات إصدار",
                    tip = "أضف شركات الحج والعمرة والطيران لتتبع الرسوم المستحقة والمرتجعات والتسديدات.",
                    icon = Icons.Outlined.AccountBalance,
                    actionLabel = "إضافة جهة إصدار",
                    onAction = { showAdd = true }
                )
            }
        } else {
            items(data.issuers, key = { it.id }) { issuer ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(issuer.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            StatusPill(safeEnum(issuer.accountScope, IssuerScope.BOTH).labelAr, BrandBlueContainer, OnBrandBlueContainer)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("برامج SAR: ${formatMoney(issuer.dueProgramSar)}", style = MaterialTheme.typography.labelSmall)
                            Text("تذاكر SAR: ${formatMoney(issuer.dueTicketSar)}", style = MaterialTheme.typography.labelSmall)
                            Text("مرتجعات: ${formatMoney(issuer.creditRefundSar)}", style = MaterialTheme.typography.labelSmall, color = CreditEmerald)
                        }
                        MultiCurrencyGrid(
                            title = "صافي المتبقي للجهة",
                            balance = MultiCurrencyBalance(
                                sar = issuer.netRemainingSar(),
                                usd = issuer.netRemainingUsd(),
                                yer = issuer.netRemainingYer()
                            ),
                            positiveColor = DebitCrimson
                        )
                        FilledTonalButton(
                            onClick = { payoutTarget = issuer },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Text("تسجيل سداد أو مرتجع دائن")
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddIssuerDialog(onDismiss = { showAdd = false }) { iss ->
            viewModel.saveIssuer(iss) { showAdd = false }
        }
    }
    payoutTarget?.let { iss ->
        IssuerPayoutDialog(
            issuer = iss,
            banks = data.banks,
            onDismiss = { payoutTarget = null },
            onConfirm = { bank, scope, amt, cur, isRefund, note ->
                viewModel.recordIssuerPayout(iss, bank, scope, amt, cur, isRefund, note)
                payoutTarget = null
            }
        )
    }
}

@Composable
private fun BanksTab(data: AgencyDataSnapshot, viewModel: AgencyViewModel) {
    val context = LocalContext.current
    var showAddBank by remember { mutableStateOf(false) }
    val summaries = remember(data) { viewModel.computeBankBalances(data) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionActionHeader(
                title = "حركة البنوك والصناديق",
                subtitle = "رصيد صافي تراكمي لكل عملة من الوارد والمنصرف والمصروفات",
                onPrint = {
                    AgencyPrintHelper.printTableReport(
                        context = context,
                        settings = data.settings,
                        title = "كشف أرصدة البنوك والصناديق",
                        subtitle = "الأرصدة مستقلة لكل عملة",
                        headers = listOf("البنك/الصندوق", "النوع", "الرصيد SAR", "الرصيد USD", "الرصيد YER"),
                        rows = summaries.map { s ->
                            listOf(
                                s.bank.name,
                                safeEnum(s.bank.kind, BankKind.CASHBOX).labelAr,
                                formatMoney(s.netSar),
                                formatMoney(s.netUsd),
                                formatMoney(s.netYer)
                            )
                        },
                        summaryLines = listOf(
                            "الإجمالي الصافي SAR: ${formatMoney(summaries.sumOf { it.netSar }, CurrencyCode.SAR)} | USD: ${formatMoney(summaries.sumOf { it.netUsd }, CurrencyCode.USD)} | YER: ${formatMoney(summaries.sumOf { it.netYer }, CurrencyCode.YER)}"
                        )
                    )
                },
                actionLabel = "إضافة بنك",
                actionIcon = Icons.Filled.Add,
                onAction = { showAddBank = true }
            )
        }
        items(summaries, key = { it.bank.id }) { s ->
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text(s.bank.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("${safeEnum(s.bank.kind, BankKind.CASHBOX).labelAr} • ${s.bank.accountNumber}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusPill("${s.entryCount} حركة", BrandGoldContainer, OnBrandGoldContainer)
                    }
                    MultiCurrencyGrid(
                        title = "الرصيد الصافي التراكمي",
                        balance = MultiCurrencyBalance(s.netSar, s.netUsd, s.netYer),
                        positiveColor = BrandBlueStrong
                    )
                }
            }
        }
        if (data.bankEntries.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("سجل الحركات الأخيرة", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    TextButton(
                        onClick = {
                            AgencyPrintHelper.printTableReport(
                                context = context,
                                settings = data.settings,
                                title = "كشف حركة البنوك والصناديق",
                                subtitle = "تفاصيل الحركات المالية الواردة والمنصرفة (${data.bankEntries.size} حركة)",
                                headers = listOf("التاريخ", "البنك/الصندوق", "النوع", "البيان", "المرجع", "المبلغ"),
                                rows = data.bankEntries.map { e ->
                                    val t = safeEnum(e.entryType, BankEntryType.INFLOW)
                                    val c = safeEnum(e.currency, CurrencyCode.SAR)
                                    val sign = if (t == BankEntryType.INFLOW || t == BankEntryType.REFUND) "+" else "-"
                                    listOf(e.entryDate, e.bankName, t.labelAr, e.description, e.referenceNo, "$sign${formatMoney(e.amount, c)}")
                                }
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("طباعة الحركات")
                    }
                }
            }
            items(data.bankEntries.take(20), key = { it.id }) { entry ->
                val type = safeEnum(entry.entryType, BankEntryType.INFLOW)
                val isPositive = type == BankEntryType.INFLOW || type == BankEntryType.REFUND
                val cur = safeEnum(entry.currency, CurrencyCode.SAR)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.description, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Text("${entry.entryDate} • ${entry.bankName} • ${type.labelAr}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            text = "${if (isPositive) "+" else "-"}${formatMoney(entry.amount, cur)}",
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            color = if (isPositive) CreditEmerald else DebitCrimson,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    if (showAddBank) {
        AddBankDialog(onDismiss = { showAddBank = false }) { bank ->
            viewModel.saveBank(bank) { showAddBank = false }
        }
    }
}

@Composable
private fun ExpensesTab(data: AgencyDataSnapshot, viewModel: AgencyViewModel) {
    val context = LocalContext.current
    var showAdd by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionActionHeader(
                title = "المصروفات التشغيلية",
                subtitle = "تُسجل مباشرةً في كشف البنك والصندوق بحسب التصنيف والحساب",
                onPrint = {
                    val sumSar = data.expenses.filter { it.currency == CurrencyCode.SAR.name }.sumOf { it.amount }
                    val sumUsd = data.expenses.filter { it.currency == CurrencyCode.USD.name }.sumOf { it.amount }
                    val sumYer = data.expenses.filter { it.currency == CurrencyCode.YER.name }.sumOf { it.amount }
                    AgencyPrintHelper.printTableReport(
                        context = context,
                        settings = data.settings,
                        title = "كشف المصروفات التشغيلية",
                        subtitle = "المصروفات مفصولة حسب الحساب والعملة",
                        headers = listOf("التاريخ", "التصنيف", "البيان", "الحساب", "البنك/الصندوق", "المبلغ"),
                        rows = data.expenses.map { e ->
                            listOf(
                                e.expenseDate,
                                e.category,
                                e.description,
                                safeEnum(e.accountScope, AccountScope.GENERAL).labelAr,
                                e.bankName,
                                formatMoney(e.amount, safeEnum(e.currency, CurrencyCode.SAR))
                            )
                        },
                        summaryLines = listOf(
                            "عدد البنود: ${data.expenses.size}",
                            "إجمالي المصروفات SAR: ${formatMoney(sumSar, CurrencyCode.SAR)} | USD: ${formatMoney(sumUsd, CurrencyCode.USD)} | YER: ${formatMoney(sumYer, CurrencyCode.YER)}"
                        )
                    )
                },
                actionLabel = "مصروف جديد",
                actionIcon = Icons.Filled.Add,
                onAction = { showAdd = true }
            )
        }
        if (data.expenses.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "لا توجد مصروفات مسجلة",
                    tip = "سجل الإيجارات والرواتب والاتصالات والمصروفات الدورية مع ربطها بالصندوق أو البنك.",
                    icon = Icons.Outlined.Payments,
                    actionLabel = "تسجيل مصروف",
                    onAction = { showAdd = true }
                )
            }
        } else {
            items(data.expenses, key = { it.id }) { exp ->
                val cur = safeEnum(exp.currency, CurrencyCode.SAR)
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${exp.category} • ${exp.description}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("${exp.expenseDate} • ${exp.bankName} • ${safeEnum(exp.accountScope, AccountScope.GENERAL).labelAr}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(formatMoney(exp.amount, cur), style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"), color = DebitCrimson, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddExpenseDialog(
            banks = data.banks,
            onDismiss = { showAdd = false },
            onSave = { scope, cat, amt, cur, bank, desc ->
                viewModel.addExpense(scope, cat, amt, cur, bank, desc)
                showAdd = false
            }
        )
    }
}

@Composable
private fun IssueReceiptDialog(
    data: AgencyDataSnapshot,
    viewModel: AgencyViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var scope by remember { mutableStateOf(AccountScope.HAJJ) }
    var payerType by remember { mutableStateOf(PayerType.AGENT) }
    var selectedAgent by remember { mutableStateOf(data.agents.firstOrNull()) }
    var selectedCustomer by remember { mutableStateOf(data.customers.firstOrNull()) }
    var selectedPilgrim by remember { mutableStateOf(data.pilgrims.firstOrNull()) }
    var amountStr by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf(CurrencyCode.SAR) }
    var discountStr by remember { mutableStateOf("0") }
    var discountReason by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(PaymentMethod.CASH) }
    var selectedBank by remember { mutableStateOf(data.banks.firstOrNull()) }
    var note by remember { mutableStateOf("") }

    val payerId = when (payerType) {
        PayerType.AGENT -> selectedAgent?.id ?: ""
        PayerType.CUSTOMER -> selectedCustomer?.id ?: ""
        PayerType.PILGRIM -> selectedPilgrim?.id ?: ""
    }
    val payerName = when (payerType) {
        PayerType.AGENT -> selectedAgent?.name ?: "عميل مباشر"
        PayerType.CUSTOMER -> selectedCustomer?.name ?: "عميل مباشر"
        PayerType.PILGRIM -> selectedPilgrim?.fullName ?: "حاج"
    }
    val amountVal = amountStr.toDoubleOrNull() ?: 0.0
    val rateValue = when (currency) {
        CurrencyCode.SAR -> 1.0
        CurrencyCode.USD -> data.activeRate.usdToSar
        CurrencyCode.YER -> 1.0 / data.activeRate.sarToYer.coerceAtLeast(1.0)
    }
    val previewAlloc = remember(scope, payerType, payerId, amountVal, currency, data) {
        if (payerId.isBlank() || amountVal <= 0.0) emptyList<SplitAllocationInput>() to 0.0
        else viewModel.buildOldestFirstAllocations(data, scope, payerType, payerId, amountVal, currency)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إصدار سند قبض رسمي (${data.settings.nextReceiptSeq})") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectorDropdown("الحساب المحاسبي", scope.labelAr, AccountScope.entries, { it.labelAr }, { scope = it })
                SelectorDropdown("نوع الدافع", payerType.labelAr, PayerType.entries, { it.labelAr }, { payerType = it })
                when (payerType) {
                    PayerType.AGENT -> if (data.agents.isNotEmpty()) SelectorDropdown("الوكيل", selectedAgent?.name ?: "", data.agents, { it.name }, { selectedAgent = it })
                    PayerType.CUSTOMER -> if (data.customers.isNotEmpty()) SelectorDropdown("العميل", selectedCustomer?.name ?: "", data.customers, { it.name }, { selectedCustomer = it })
                    PayerType.PILGRIM -> if (data.pilgrims.isNotEmpty()) SelectorDropdown("الحاج", selectedPilgrim?.fullName ?: "", data.pilgrims, { it.fullName }, { selectedPilgrim = it })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(amountStr, { amountStr = it }, "المبلغ النقدي", Modifier.weight(1f), KeyboardType.Decimal)
                    SelectorDropdown("العملة", currency.name, CurrencyCode.entries, { it.name }, { currency = it }, Modifier.weight(0.8f))
                }
                Text("سعر الصرف المعتمد وقت السند: $rateValue (ثابت عند إعادة الطباعة)", style = MaterialTheme.typography.labelSmall, color = BrandBlueStrong)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(discountStr, { discountStr = it }, "الخصم النقدي", Modifier.weight(1f), KeyboardType.Decimal)
                    AppTextField(discountReason, { discountReason = it }, "سبب الخصم", Modifier.weight(1.2f))
                }
                SelectorDropdown("طريقة الدفع", method.labelAr, PaymentMethod.entries, { it.labelAr }, { method = it })
                if (data.banks.isNotEmpty()) {
                    SelectorDropdown("البنك / الصندوق", selectedBank?.name ?: "", data.banks, { it.name }, { selectedBank = it })
                }
                AppTextField(note, { note = it }, "ملاحظات السند")

                if (previewAlloc.first.isNotEmpty() || previewAlloc.second > 0.01) {
                    Surface(shape = RoundedCornerShape(10.dp), color = BrandBlueContainer, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("معاينة التوزيع الآلي بالأقدمية:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = OnBrandBlueContainer)
                            previewAlloc.first.forEach { line ->
                                Text("• ${line.label}: ${formatMoney(line.amount)}", style = MaterialTheme.typography.labelSmall, color = OnBrandBlueContainer)
                            }
                            if (previewAlloc.second > 0.01) {
                                Text("★ فائض رصيد دائن للوكيل: ${formatMoney(previewAlloc.second, currency)}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = OnBrandGoldContainer)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val bank = selectedBank ?: return@Button
                    val allocs = previewAlloc.first.toMutableList()
                    val disc = discountStr.toDoubleOrNull() ?: 0.0
                    if (disc > 0 && allocs.isNotEmpty()) {
                        allocs[0] = allocs[0].copy(discountAmount = disc, discountReason = discountReason)
                    }
                    viewModel.issueReceipt(
                        data = data,
                        accountScope = scope,
                        payerType = payerType,
                        payerId = payerId,
                        payerName = payerName,
                        amount = amountVal,
                        currency = currency,
                        exchangeRate = rateValue,
                        discountAmount = disc,
                        discountReason = discountReason,
                        paymentMethod = method,
                        bank = bank,
                        note = note,
                        allocations = allocs,
                        agentForSurplus = if (payerType == PayerType.AGENT) selectedAgent else null,
                        surplusCredit = previewAlloc.second,
                        onSuccess = { issued ->
                            onDismiss()
                            AgencyPrintHelper.printOfficialReceipt(
                                context = context,
                                settings = data.settings,
                                receipt = issued,
                                meta = AgencyPrintHelper.resolveReceiptMeta(data, issued)
                            )
                        }
                    )
                },
                enabled = amountVal > 0 && selectedBank != null,
                modifier = Modifier.testTag("confirm_issue_receipt_btn")
            ) { Text("اعتماد وطباعة") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun AddIssuerDialog(onDismiss: () -> Unit, onSave: (Issuer) -> Unit) {
    var name by remember { mutableStateOf("") }
    var scope by remember { mutableStateOf(IssuerScope.BOTH) }
    var phone by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة جهة إصدار") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextField(name, { name = it }, "اسم الجهة / الشركة")
                SelectorDropdown("نطاق الحساب", scope.labelAr, IssuerScope.entries, { it.labelAr }, { scope = it })
                AppTextField(phone, { phone = it }, "رقم التواصل", keyboardType = KeyboardType.Phone)
            }
        },
        confirmButton = { Button(onClick = { onSave(Issuer(name = name, accountScope = scope.name, phone = phone)) }) { Text("حفظ") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun IssuerPayoutDialog(
    issuer: Issuer,
    banks: List<BankAccount>,
    onDismiss: () -> Unit,
    onConfirm: (BankAccount, AccountScope, Double, CurrencyCode, Boolean, String) -> Unit
) {
    var selectedBank by remember { mutableStateOf(banks.firstOrNull()) }
    var scope by remember { mutableStateOf(AccountScope.HAJJ) }
    var amount by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf(CurrencyCode.SAR) }
    var isRefund by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("حركة مالية: ${issuer.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!isRefund, { isRefund = false }, label = { Text("سداد منصرف") }, modifier = Modifier.heightIn(min = 48.dp))
                    FilterChip(isRefund, { isRefund = true; currency = CurrencyCode.SAR }, label = { Text("مرتجع دائن") }, modifier = Modifier.heightIn(min = 48.dp))
                }
                if (isRefund) {
                    StatusPill("المرتجع الدائن يُقيد بالريال السعودي (SAR) فقط منعاً لخلط العملات", BrandGoldContainer, OnBrandGoldContainer)
                }
                if (banks.isNotEmpty()) {
                    SelectorDropdown("البنك / الصندوق", selectedBank?.name ?: "", banks, { it.name }, { selectedBank = it })
                }
                SelectorDropdown("الحساب", scope.labelAr, AccountScope.entries, { it.labelAr }, { scope = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(amount, { amount = it }, "المبلغ", Modifier.weight(1f), KeyboardType.Decimal)
                    if (!isRefund) {
                        SelectorDropdown("العملة", currency.name, CurrencyCode.entries, { it.name }, { currency = it }, Modifier.weight(0.8f))
                    } else {
                        SelectorDropdown("العملة", CurrencyCode.SAR.name, listOf(CurrencyCode.SAR), { it.name }, { currency = it }, Modifier.weight(0.8f))
                    }
                }
                AppTextField(note, { note = it }, "بيان / رقم مرجع")
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val b = selectedBank ?: return@Button
                    onConfirm(b, scope, amount.toDoubleOrNull() ?: 0.0, currency, isRefund, note)
                },
                enabled = (amount.toDoubleOrNull() ?: 0.0) > 0 && selectedBank != null
            ) { Text("تسجيل") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun AddBankDialog(onDismiss: () -> Unit, onSave: (BankAccount) -> Unit) {
    var name by remember { mutableStateOf("") }
    var accNo by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(BankKind.BANK) }
    var openSar by remember { mutableStateOf("0") }
    var openUsd by remember { mutableStateOf("0") }
    var openYer by remember { mutableStateOf("0") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة بنك أو صندوق") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextField(name, { name = it }, "الاسم")
                AppTextField(accNo, { accNo = it }, "رقم الحساب")
                SelectorDropdown("النوع", kind.labelAr, BankKind.entries, { it.labelAr }, { kind = it })
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppTextField(openSar, { openSar = it }, "SAR", Modifier.weight(1f), KeyboardType.Decimal)
                    AppTextField(openUsd, { openUsd = it }, "USD", Modifier.weight(1f), KeyboardType.Decimal)
                    AppTextField(openYer, { openYer = it }, "YER", Modifier.weight(1f), KeyboardType.Decimal)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(BankAccount(name = name, accountNumber = accNo, kind = kind.name, openingSar = openSar.toDoubleOrNull() ?: 0.0, openingUsd = openUsd.toDoubleOrNull() ?: 0.0, openingYer = openYer.toDoubleOrNull() ?: 0.0))
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun AddExpenseDialog(
    banks: List<BankAccount>,
    onDismiss: () -> Unit,
    onSave: (AccountScope, String, Double, CurrencyCode, BankAccount, String) -> Unit
) {
    var scope by remember { mutableStateOf(AccountScope.GENERAL) }
    var category by remember { mutableStateOf("إيجار ومرافق") }
    var amount by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf(CurrencyCode.SAR) }
    var bank by remember { mutableStateOf(banks.firstOrNull()) }
    var desc by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تسجيل مصروف تشغيلي") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectorDropdown("الحساب", scope.labelAr, AccountScope.entries, { it.labelAr }, { scope = it })
                SelectorDropdown(
                    "التصنيف",
                    category,
                    listOf("إيجار ومرافق", "رواتب وأجور", "اتصالات وإنترنت", "مطبوعات وضيافة", "مواصلات", "متنوعة"),
                    { it },
                    { category = it }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(amount, { amount = it }, "المبلغ", Modifier.weight(1f), KeyboardType.Decimal)
                    SelectorDropdown("العملة", currency.name, CurrencyCode.entries, { it.name }, { currency = it }, Modifier.weight(0.8f))
                }
                if (banks.isNotEmpty()) {
                    SelectorDropdown("الصندوق / البنك", bank?.name ?: "", banks, { it.name }, { bank = it })
                }
                AppTextField(desc, { desc = it }, "البيان والتفاصيل")
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val b = bank ?: return@Button
                    onSave(scope, category, amount.toDoubleOrNull() ?: 0.0, currency, b, desc)
                },
                enabled = (amount.toDoubleOrNull() ?: 0.0) > 0 && bank != null
            ) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}
