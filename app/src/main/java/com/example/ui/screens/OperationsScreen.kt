package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.FlightTakeoff
import androidx.compose.material.icons.outlined.People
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
fun OperationsScreen(
    data: AgencyDataSnapshot,
    initialSubTab: Int,
    selectedScope: DashboardScope,
    viewModel: AgencyViewModel,
    onJumpToReceipt: () -> Unit
) {
    var subTab by remember(initialSubTab) { mutableIntStateOf(initialSubTab.coerceIn(0, 2)) }

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollablePillTabs(
            titles = listOf("المعاملات العامة", "الوكلاء", "العملاء"),
            selectedIndex = subTab,
            onSelect = { subTab = it }
        )
        when (subTab) {
            0 -> GeneralBookingsTab(data, viewModel)
            1 -> AgentsTab(data, selectedScope, viewModel, onJumpToReceipt)
            2 -> CustomersTab(data, selectedScope, viewModel)
        }
    }
}

@Composable
private fun GeneralBookingsTab(data: AgencyDataSnapshot, viewModel: AgencyViewModel) {
    val context = LocalContext.current
    var stageFilter by remember { mutableStateOf<BookingStage?>(null) }
    var search by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }

    val filtered = remember(data.generalBookings, stageFilter, search) {
        data.generalBookings.filter { gb ->
            val stageOk = stageFilter == null || gb.stage == stageFilter!!.name
            val searchOk = search.isBlank() ||
                gb.title.contains(search, true) ||
                gb.customerName.contains(search, true) ||
                gb.agentName.contains(search, true)
            stageOk && searchOk
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionActionHeader(
                title = "العمرة والخدمات والحوالات النقدية",
                subtitle = "تتبع المراحل من جديد حتى مكتمل، والحوالة النقدية تُقيّد كمديونية دون أرباح",
                onPrint = {
                    val active = filtered.filter { it.stage != BookingStage.CANCELLED.name }
                    val umrahCount = active.count { it.serviceType == GeneralServiceType.UMRAH.name }
                    val remSar = active.filter { it.currency == CurrencyCode.SAR.name }.sumOf { it.remaining() }
                    val remUsd = active.filter { it.currency == CurrencyCode.USD.name }.sumOf { it.remaining() }
                    val remYer = active.filter { it.currency == CurrencyCode.YER.name }.sumOf { it.remaining() }
                    AgencyPrintHelper.printTableReport(
                        context = context,
                        settings = data.settings,
                        title = "كشف حجوزات العمرة والخدمات العامة",
                        subtitle = "تصفية: ${stageFilter?.labelAr ?: "جميع الحالات"} • إجمالي السجلات: ${filtered.size} (منها عمرة: $umrahCount)",
                        headers = listOf("المعاملة", "النوع", "العميل/الوكيل", "الحالة", "الإجمالي", "المتبقي"),
                        rows = filtered.map { gb ->
                            val cur = safeEnum(gb.currency, CurrencyCode.SAR)
                            listOf(
                                gb.title,
                                safeEnum(gb.serviceType, GeneralServiceType.UMRAH).labelAr,
                                gb.customerName.ifBlank { gb.agentName.ifBlank { "—" } },
                                safeEnum(gb.stage, BookingStage.NEW).labelAr,
                                formatMoney(gb.totalDebt(), cur),
                                formatMoney(gb.remaining(), cur)
                            )
                        },
                        summaryLines = listOf(
                            "المتبقي SAR: ${formatMoney(remSar, CurrencyCode.SAR)} | USD: ${formatMoney(remUsd, CurrencyCode.USD)} | YER: ${formatMoney(remYer, CurrencyCode.YER)}"
                        )
                    )
                },
                actionLabel = "معاملة جديدة",
                actionIcon = Icons.Filled.Add,
                onAction = { showAddDialog = true }
            )
        }
        item {
            AppTextField(search, { search = it }, "بحث بعنوان المعاملة أو العميل أو الوكيل")
        }
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = stageFilter == null,
                    onClick = { stageFilter = null },
                    label = { Text("الكل (${data.generalBookings.size})") },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
                BookingStage.entries.forEach { st ->
                    FilterChip(
                        selected = stageFilter == st,
                        onClick = { stageFilter = st },
                        label = { Text(st.labelAr) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
        }
        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "لا توجد معاملات حالياً",
                    tip = "أضف معاملات العمرة، الزيارات، التأشيرات، التذاكر أو الحوالات النقدية.",
                    icon = Icons.Outlined.FlightTakeoff,
                    actionLabel = "إضافة معاملة",
                    onAction = { showAddDialog = true }
                )
            }
        } else {
            items(filtered, key = { it.id }) { gb ->
                val svc = safeEnum(gb.serviceType, GeneralServiceType.UMRAH)
                val st = safeEnum(gb.stage, BookingStage.NEW)
                val cur = safeEnum(gb.currency, CurrencyCode.SAR)
                val isTransfer = svc == GeneralServiceType.CASH_TRANSFER
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, if (isTransfer) BrandGold.copy(alpha = 0.85f) else MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(gb.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "${svc.labelAr} • ${gb.bookingDate} • مسافرون: ${gb.travelerCount}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                text = st.labelAr,
                                bgColor = when (st) {
                                    BookingStage.COMPLETED, BookingStage.VISA_ISSUED -> CreditEmeraldBg
                                    BookingStage.CANCELLED -> DebitCrimsonBg
                                    BookingStage.MINISTRY -> BrandGoldContainer
                                    BookingStage.NEW -> SlateNavyContainer
                                },
                                textColor = when (st) {
                                    BookingStage.COMPLETED, BookingStage.VISA_ISSUED -> CreditEmerald
                                    BookingStage.CANCELLED -> DebitCrimson
                                    BookingStage.MINISTRY -> OnBrandGoldContainer
                                    BookingStage.NEW -> OnSlateNavyContainer
                                }
                            )
                        }

                        if (isTransfer) {
                            StatusPill(
                                text = "حوالة نقدية: تُقيّد كمديونية دون مضاعفة ودون أرباح خدمات",
                                bgColor = BrandGoldContainer,
                                textColor = OnBrandGoldContainer
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("المطلوب: ${formatMoney(gb.totalDebt(), cur)}", style = MaterialTheme.typography.labelMedium)
                            Text("المدفوع: ${formatMoney(gb.paidAmount, cur)}", style = MaterialTheme.typography.labelMedium, color = CreditEmerald)
                            Text("المتبقي: ${formatMoney(gb.remaining(), cur)}", style = MaterialTheme.typography.labelMedium, color = DebitCrimson, fontWeight = FontWeight.Bold)
                        }

                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            BookingStage.entries.forEach { target ->
                                if (target != st) {
                                    AssistChip(
                                        onClick = { viewModel.updateGeneralStage(gb.id, target) },
                                        label = { Text("← ${target.labelAr}", style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddGeneralBookingDialog(
            data = data,
            isBusy = viewModel.isBusy.collectAsState().value,
            onDismiss = { showAddDialog = false },
            onSave = { gb, issuer -> viewModel.saveGeneralBooking(gb, issuer) { showAddDialog = false } }
        )
    }
}

@Composable
private fun AgentsTab(
    data: AgencyDataSnapshot,
    scope: DashboardScope,
    viewModel: AgencyViewModel,
    onJumpToReceipt: () -> Unit
) {
    val context = LocalContext.current
    var showAdd by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    val allFollowUps = remember(data, scope) { viewModel.computeAgentFollowUps(data, scope) }
    val followUps = remember(allFollowUps, search) {
        if (search.isBlank()) allFollowUps
        else allFollowUps.filter {
            it.agent.name.contains(search, true) || it.agent.city.contains(search, true) || it.agent.phone.contains(search, true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionActionHeader(
                title = "دليل الوكلاء وكشف المتابعة",
                subtitle = "أرصدة مستقلة لكل عملة مع تتبع الفائض الدائن والتوزيع بالأقدمية",
                onPrint = {
                    AgencyPrintHelper.printTableReport(
                        context = context,
                        settings = data.settings,
                        title = "كشف متابعة الوكلاء (${scope.labelAr})",
                        subtitle = "الأعمدة المالية مستقلة لكل عملة",
                        headers = listOf("الوكيل", "العملاء", "الحجوزات", "متبقي SAR", "متبقي USD", "متبقي YER"),
                        rows = followUps.map { r ->
                            listOf(
                                r.agent.name,
                                "${r.customerCount}",
                                "${r.bookingCount}",
                                formatMoney(r.remaining.sar),
                                formatMoney(r.remaining.usd),
                                formatMoney(r.remaining.yer)
                            )
                        }
                    )
                },
                actionLabel = "إضافة وكيل",
                actionIcon = Icons.Filled.PersonAdd,
                onAction = { showAdd = true }
            )
        }
        item { AppTextField(search, { search = it }, "بحث باسم الوكيل أو المدينة أو الهاتف") }
        if (followUps.isEmpty()) {
            item {
                EmptyStateCard(
                    title = if (search.isBlank()) "لا يوجد وكلاء مسجلون" else "لا توجد نتائج مطابقة للبحث",
                    tip = "أضف وكلاء السفر لمتابعة عملائهم ومديونياتهم وتوزيع دفعاتهم آلياً حسب الأقدمية.",
                    icon = Icons.Outlined.Business,
                    actionLabel = "إضافة وكيل",
                    onAction = { showAdd = true }
                )
            }
        } else {
            items(followUps, key = { it.agent.id }) { row ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text(row.agent.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("${row.agent.city.ifBlank { "—" }} • ${row.agent.phone.ifBlank { "—" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusPill("${row.customerCount} عميل • ${row.bookingCount} حجز", BrandBlueContainer, OnBrandBlueContainer)
                        }
                        CompactCurrencyBadges(row.totalBooked, label = "الحجوزات")
                        CompactCurrencyBadges(row.totalPaid, label = "المسدد")
                        CompactCurrencyBadges(row.remaining, label = "المتبقي")
                        if (row.surplusCredit.hasNonZero()) {
                            CompactCurrencyBadges(row.surplusCredit, label = "فائض دائن")
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = onJumpToReceipt,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text("قبض دفعة", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    val lines = viewModel.buildDetailedStatementRows(data, scope, PayerType.AGENT, row.agent.id)
                                    AgencyPrintHelper.printTableReport(
                                        context = context,
                                        settings = data.settings,
                                        title = "كشف حساب تفصيلي للوكيل: ${row.agent.name}",
                                        subtitle = "النطاق: ${scope.labelAr} • هاتف: ${row.agent.phone.ifBlank { "—" }}",
                                        headers = listOf("التاريخ", "النوع", "البيان", "SAR مدين/دائن", "USD مدين/دائن", "YER مدين/دائن"),
                                        rows = lines.map { l ->
                                            listOf(
                                                l.date,
                                                l.type,
                                                l.description,
                                                formatDebitCredit(l.debitSar, l.creditSar),
                                                formatDebitCredit(l.debitUsd, l.creditUsd),
                                                formatDebitCredit(l.debitYer, l.creditYer)
                                            )
                                        },
                                        summaryLines = listOf(
                                            "الرصيد المتبقي — SAR: ${formatMoney(row.remaining.sar)} | USD: ${formatMoney(row.remaining.usd)} | YER: ${formatMoney(row.remaining.yer)}",
                                            "فائض دائن — SAR: ${formatMoney(row.surplusCredit.sar)} | USD: ${formatMoney(row.surplusCredit.usd)} | YER: ${formatMoney(row.surplusCredit.yer)}"
                                        )
                                    )
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("كشف تفصيلي", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddAgentDialog(
            onDismiss = { showAdd = false },
            onSave = { agent -> viewModel.saveAgent(agent) { showAdd = false } }
        )
    }
}

@Composable
private fun CustomersTab(
    data: AgencyDataSnapshot,
    scope: DashboardScope,
    viewModel: AgencyViewModel
) {
    val context = LocalContext.current
    var showAdd by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var bookingCustomer by remember { mutableStateOf<Customer?>(null) }
    val allStatements = remember(data, scope) { viewModel.computeCustomerStatements(data, scope) }
    val statements = remember(allStatements, search) {
        if (search.isBlank()) allStatements
        else allStatements.filter {
            it.customer.name.contains(search, true) || it.customer.phone.contains(search, true) || it.customer.agentName.contains(search, true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionActionHeader(
                title = "دليل العملاء وكشف الحساب",
                subtitle = "الأرصدة التفصيلية بعملات مستقلة (SAR / USD / YER)",
                onPrint = {
                    AgencyPrintHelper.printTableReport(
                        context = context,
                        settings = data.settings,
                        title = "كشف أرصدة العملاء (${scope.labelAr})",
                        subtitle = "صيغة المتبقي: الحجوزات - الخصومات - المدفوعات + الرصيد الافتتاحي",
                        headers = listOf("العميل", "الهاتف", "الوكيل", "متبقي SAR", "متبقي USD", "متبقي YER"),
                        rows = statements.map { s ->
                            listOf(
                                s.customer.name,
                                s.customer.phone.ifBlank { "—" },
                                s.customer.agentName.ifBlank { "مباشر" },
                                formatMoney(s.remaining.sar),
                                formatMoney(s.remaining.usd),
                                formatMoney(s.remaining.yer)
                            )
                        }
                    )
                },
                actionLabel = "إضافة عميل",
                actionIcon = Icons.Filled.PersonAdd,
                onAction = { showAdd = true }
            )
        }
        item { AppTextField(search, { search = it }, "بحث باسم العميل أو الهاتف أو الوكيل") }
        if (statements.isEmpty()) {
            item {
                EmptyStateCard(
                    title = if (search.isBlank()) "لا يوجد عملاء مسجلون" else "لا توجد نتائج مطابقة للبحث",
                    tip = "أضف العملاء المباشرين أو التابعين للوكلاء لتتبع حجوزاتهم ومدفوعاتهم.",
                    icon = Icons.Outlined.People,
                    actionLabel = "إضافة عميل",
                    onAction = { showAdd = true }
                )
            }
        } else {
            items(statements, key = { it.customer.id }) { st ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text(st.customer.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("${st.customer.phone.ifBlank { "—" }} • ${st.customer.city.ifBlank { "—" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (st.customer.agentName.isNotBlank()) {
                                StatusPill("وكيل: ${st.customer.agentName}", SlateNavyContainer, OnSlateNavyContainer)
                            }
                        }
                        CompactCurrencyBadges(st.totalBooked, label = "الحجوزات")
                        CompactCurrencyBadges(st.totalPaid, label = "المسدد")
                        CompactCurrencyBadges(st.remaining, label = "المتبقي")
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { bookingCustomer = st.customer },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("customer_new_booking_btn")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("حجز جديد", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    val lines = viewModel.buildDetailedStatementRows(data, scope, PayerType.CUSTOMER, st.customer.id)
                                    AgencyPrintHelper.printTableReport(
                                        context = context,
                                        settings = data.settings,
                                        title = "كشف حساب تفصيلي للعميل: ${st.customer.name}",
                                        subtitle = "النطاق: ${scope.labelAr} • هاتف: ${st.customer.phone.ifBlank { "—" }}",
                                        headers = listOf("التاريخ", "النوع", "البيان", "SAR مدين/دائن", "USD مدين/دائن", "YER مدين/دائن"),
                                        rows = lines.map { l ->
                                            listOf(
                                                l.date,
                                                l.type,
                                                l.description,
                                                formatDebitCredit(l.debitSar, l.creditSar),
                                                formatDebitCredit(l.debitUsd, l.creditUsd),
                                                formatDebitCredit(l.debitYer, l.creditYer)
                                            )
                                        },
                                        summaryLines = listOf(
                                            "الرصيد المتبقي — SAR: ${formatMoney(st.remaining.sar)} | USD: ${formatMoney(st.remaining.usd)} | YER: ${formatMoney(st.remaining.yer)}"
                                        )
                                    )
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("كشف تفصيلي", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddCustomerDialog(
            agents = data.agents,
            onDismiss = { showAdd = false },
            onSave = { cust -> viewModel.saveCustomer(cust) { showAdd = false } }
        )
    }

    bookingCustomer?.let { selected ->
        AddGeneralBookingDialog(
            data = data,
            preselectedCustomer = selected,
            isBusy = viewModel.isBusy.collectAsState().value,
            onDismiss = { bookingCustomer = null },
            onSave = { gb, issuer -> viewModel.saveGeneralBooking(gb, issuer) { bookingCustomer = null } }
        )
    }
}

@Composable
private fun AddGeneralBookingDialog(
    data: AgencyDataSnapshot,
    preselectedCustomer: Customer? = null,
    isBusy: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (GeneralBooking, Issuer?) -> Unit
) {
    var serviceType by remember { mutableStateOf(GeneralServiceType.UMRAH) }
    var title by remember { mutableStateOf("") }
    var travelers by remember { mutableStateOf("1") }
    var sale by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var discount by remember { mutableStateOf("0") }
    var currency by remember { mutableStateOf(CurrencyCode.SAR) }
    var bookingDate by remember { mutableStateOf(todayIso()) }
    var customer by remember(preselectedCustomer) { mutableStateOf(preselectedCustomer) }
    var agent by remember(preselectedCustomer, data.agents) {
        mutableStateOf(
            if (preselectedCustomer != null && preselectedCustomer.agentId.isNotBlank()) {
                data.agents.find { it.id == preselectedCustomer.agentId }
            } else null
        )
    }
    var issuer by remember { mutableStateOf<Issuer?>(null) }
    var notes by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val isTransfer = serviceType == GeneralServiceType.CASH_TRANSFER
    val travelerCountVal = if (isTransfer) 1L else (travelers.toLongOrNull() ?: 0L)
    val saleVal = sale.toDoubleOrNull() ?: 0.0
    val costVal = if (isTransfer) 0.0 else (cost.toDoubleOrNull() ?: 0.0)
    val discountVal = discount.toDoubleOrNull() ?: 0.0
    val grossDebt = if (isTransfer) saleVal else saleVal * travelerCountVal.coerceAtLeast(1L)
    val netDebt = (grossDebt - discountVal.coerceAtLeast(0.0)).coerceAtLeast(0.0)
    val totalCost = if (isTransfer) 0.0 else costVal * travelerCountVal.coerceAtLeast(1L)
    val estProfit = if (isTransfer) 0.0 else netDebt - totalCost

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Text(
                if (preselectedCustomer != null) "حجز جديد: ${preselectedCustomer.name}"
                else "معاملة أو خدمة جديدة"
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectorDropdown(
                    label = "نوع الخدمة",
                    selectedLabel = serviceType.labelAr,
                    items = GeneralServiceType.entries,
                    itemLabel = { it.labelAr },
                    onSelect = {
                        serviceType = it
                        if (it == GeneralServiceType.CASH_TRANSFER) {
                            issuer = null
                            cost = ""
                            travelers = "1"
                        }
                        errorMsg = null
                    }
                )
                if (isTransfer) {
                    StatusPill("الحوالة النقدية تُسجل كمديونية مفردة بدون أرباح وبدون جهة إصدار", BrandGoldContainer, OnBrandGoldContainer)
                }
                AppTextField(title, { title = it; errorMsg = null }, "عنوان المعاملة / اسم المسافر")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!isTransfer) {
                        AppTextField(travelers, { travelers = it; errorMsg = null }, "عدد المسافرين", Modifier.weight(0.8f), KeyboardType.Number)
                    }
                    AppTextField(bookingDate, { bookingDate = it; errorMsg = null }, "تاريخ الحجز (YYYY-MM-DD)", Modifier.weight(1.2f), KeyboardType.Number)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(sale, { sale = it; errorMsg = null }, if (isTransfer) "مبلغ الحوالة" else "سعر البيع للفرد", Modifier.weight(1f), KeyboardType.Decimal)
                    if (!isTransfer) {
                        AppTextField(cost, { cost = it; errorMsg = null }, "التكلفة للفرد", Modifier.weight(1f), KeyboardType.Decimal)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectorDropdown("العملة", currency.labelAr, CurrencyCode.entries, { it.labelAr }, { currency = it }, Modifier.weight(1.2f))
                    AppTextField(discount, { discount = it; errorMsg = null }, "خصم (اختياري)", Modifier.weight(0.8f), KeyboardType.Decimal)
                }

                if (data.customers.isNotEmpty()) {
                    SelectorDropdown(
                        label = "العميل",
                        selectedLabel = customer?.name ?: "بدون (عميل مباشر)",
                        items = listOf<Customer?>(null) + data.customers,
                        itemLabel = { it?.name ?: "بدون (عميل مباشر)" },
                        onSelect = { chosen ->
                            customer = chosen
                            // Auto-sync agent linked to the selected customer to keep statements accurate
                            if (chosen != null && chosen.agentId.isNotBlank()) {
                                data.agents.find { it.id == chosen.agentId }?.let { linked -> agent = linked }
                            }
                        }
                    )
                } else {
                    Text(
                        "ملاحظة: لا يوجد عملاء مسجلون حالياً — يمكنك إضافة عميل من تبويب «العملاء».",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (data.agents.isNotEmpty()) {
                    SelectorDropdown("الوكيل", agent?.name ?: "بدون", listOf<Agent?>(null) + data.agents, { it?.name ?: "بدون" }, { agent = it })
                }
                if (data.issuers.isNotEmpty() && !isTransfer) {
                    SelectorDropdown("جهة الإصدار", issuer?.name ?: "بدون", listOf<Issuer?>(null) + data.issuers, { it?.name ?: "بدون" }, { issuer = it })
                }
                AppTextField(notes, { notes = it }, "ملاحظات")

                // Live Financial Preview
                if (saleVal > 0.0 || costVal > 0.0) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BrandBlueContainer,
                        border = BorderStroke(1.dp, BrandBlue.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("ملخص الحجز قبل الاعتماد:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = OnBrandBlueContainer)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("إجمالي المطلوب: ${formatMoney(netDebt, currency)}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = OnBrandBlueContainer)
                                if (!isTransfer) {
                                    Text("التكلفة: ${formatMoney(totalCost, currency)}", style = MaterialTheme.typography.labelSmall, color = OnBrandBlueContainer)
                                }
                            }
                            if (!isTransfer) {
                                Text(
                                    "صافي الربح المقدر: ${formatMoney(estProfit, currency)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (estProfit >= 0.0) CreditEmerald else DebitCrimson
                                )
                            }
                            if (discountVal > 0.0) {
                                Text("يتضمن خصم بقيمة ${formatMoney(discountVal, currency)}", style = MaterialTheme.typography.labelSmall, color = OnBrandGoldContainer)
                            }
                        }
                    }
                }

                errorMsg?.let { msg ->
                    Text(msg, style = MaterialTheme.typography.labelSmall, color = DebitCrimson, fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isBusy,
                onClick = {
                    val safeTitle = title.trim().ifBlank {
                        customer?.name?.let { "${serviceType.labelAr} - $it" } ?: ""
                    }
                    when {
                        safeTitle.isBlank() -> {
                            errorMsg = "يرجى إدخال عنوان المعاملة أو اختيار عميل."
                        }
                        saleVal <= 0.0 -> {
                            errorMsg = if (isTransfer) "يرجى إدخال مبلغ حوالة أكبر من الصفر." else "يرجى إدخال سعر بيع أكبر من الصفر."
                        }
                        !isTransfer && travelerCountVal < 1L -> {
                            errorMsg = "عدد المسافرين يجب أن يكون 1 على الأقل."
                        }
                        costVal < 0.0 -> {
                            errorMsg = "التكلفة لا يمكن أن تكون سالبة."
                        }
                        discountVal < 0.0 || discountVal > grossDebt -> {
                            errorMsg = "قيمة الخصم غير صالحة أو تتجاوز إجمالي المطلوب."
                        }
                        parseIsoDate(bookingDate.trim()) == null -> {
                            errorMsg = "يرجى إدخال التاريخ بصيغة YYYY-MM-DD (مثال: ${todayIso()})."
                        }
                        else -> {
                            errorMsg = null
                            val cleanIssuer = if (isTransfer) null else issuer
                            onSave(
                                GeneralBooking(
                                    serviceType = serviceType.name,
                                    title = safeTitle,
                                    customerId = customer?.id ?: "",
                                    customerName = customer?.name ?: "",
                                    agentId = agent?.id ?: "",
                                    agentName = agent?.name ?: "",
                                    issuerId = cleanIssuer?.id ?: "",
                                    issuerName = cleanIssuer?.name ?: "",
                                    travelerCount = if (isTransfer) 1L else travelerCountVal,
                                    saleAmount = saleVal,
                                    costAmount = if (isTransfer) 0.0 else costVal,
                                    discountAmount = discountVal,
                                    currency = currency.name,
                                    exchangeRateUsdToSar = data.activeRate.usdToSar,
                                    stage = BookingStage.NEW.name,
                                    bookingDate = bookingDate.trim(),
                                    notes = notes
                                ),
                                cleanIssuer
                            )
                        }
                    }
                },
                modifier = Modifier.testTag("save_general_booking_btn")
            ) {
                Text(if (isBusy) "جاري الحفظ..." else "حفظ الحجز")
            }
        },
        dismissButton = { TextButton(enabled = !isBusy, onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun AddAgentDialog(onDismiss: () -> Unit, onSave: (Agent) -> Unit) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var openSar by remember { mutableStateOf("0") }
    var openUsd by remember { mutableStateOf("0") }
    var openYer by remember { mutableStateOf("0") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة وكيل جديد") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextField(name, { name = it }, "اسم الوكيل / المكتب")
                AppTextField(phone, { phone = it }, "رقم الهاتف", keyboardType = KeyboardType.Phone)
                AppTextField(city, { city = it }, "المدينة / الفرع")
                Text("الرصيد الافتتاحي (مستقل لكل عملة):", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppTextField(openSar, { openSar = it }, "SAR", Modifier.weight(1f), KeyboardType.Decimal)
                    AppTextField(openUsd, { openUsd = it }, "USD", Modifier.weight(1f), KeyboardType.Decimal)
                    AppTextField(openYer, { openYer = it }, "YER", Modifier.weight(1f), KeyboardType.Decimal)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    Agent(
                        name = name,
                        phone = phone,
                        city = city,
                        openingSar = openSar.toDoubleOrNull() ?: 0.0,
                        openingUsd = openUsd.toDoubleOrNull() ?: 0.0,
                        openingYer = openYer.toDoubleOrNull() ?: 0.0
                    )
                )
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun AddCustomerDialog(agents: List<Agent>, onDismiss: () -> Unit, onSave: (Customer) -> Unit) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var selectedAgent by remember { mutableStateOf<Agent?>(null) }
    var openSar by remember { mutableStateOf("0") }
    var openUsd by remember { mutableStateOf("0") }
    var openYer by remember { mutableStateOf("0") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة عميل جديد") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextField(name, { name = it }, "اسم العميل")
                AppTextField(phone, { phone = it }, "رقم الهاتف", keyboardType = KeyboardType.Phone)
                AppTextField(city, { city = it }, "المدينة")
                if (agents.isNotEmpty()) {
                    SelectorDropdown("تابع لوكيل (اختياري)", selectedAgent?.name ?: "مباشر", listOf<Agent?>(null) + agents, { it?.name ?: "مباشر" }, { selectedAgent = it })
                }
                Text("الرصيد الافتتاحي:", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppTextField(openSar, { openSar = it }, "SAR", Modifier.weight(1f), KeyboardType.Decimal)
                    AppTextField(openUsd, { openUsd = it }, "USD", Modifier.weight(1f), KeyboardType.Decimal)
                    AppTextField(openYer, { openYer = it }, "YER", Modifier.weight(1f), KeyboardType.Decimal)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    Customer(
                        name = name,
                        phone = phone,
                        city = city,
                        agentId = selectedAgent?.id ?: "",
                        agentName = selectedAgent?.name ?: "",
                        openingSar = openSar.toDoubleOrNull() ?: 0.0,
                        openingUsd = openUsd.toDoubleOrNull() ?: 0.0,
                        openingYer = openYer.toDoubleOrNull() ?: 0.0
                    )
                )
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

private fun formatDebitCredit(debit: Double, credit: Double): String = when {
    debit > 0.005 -> "مدين: ${formatMoney(debit)}"
    credit > 0.005 -> "دائن: ${formatMoney(credit)}"
    else -> "—"
}
