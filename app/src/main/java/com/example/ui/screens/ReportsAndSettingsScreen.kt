package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.auth.signOutUser
import com.example.data.*
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.viewmodel.AgencyDataSnapshot
import com.example.viewmodel.AgencyViewModel

@Composable
fun ReportsAndSettingsScreen(
    data: AgencyDataSnapshot,
    selectedScope: DashboardScope,
    initialSubTab: Int,
    isOnline: Boolean,
    outboxItems: List<OutboxItem>,
    viewModel: AgencyViewModel
) {
    val isManager = viewModel.isManagerSession(data)
    val maxIndex = if (isManager) 4 else 3
    var subTab by remember(initialSubTab, isManager) { mutableIntStateOf(initialSubTab.coerceIn(0, maxIndex)) }

    val tabTitles = if (isManager) {
        listOf("المبالغ المتبقية", "الأرباح", "خلاصة الحجاج", "الإعدادات والمزامنة", "المستخدمون والأدوار")
    } else {
        listOf("المبالغ المتبقية", "الأرباح", "خلاصة الحجاج", "الإعدادات والمزامنة")
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollablePillTabs(
            titles = tabTitles,
            selectedIndex = subTab.coerceIn(0, tabTitles.lastIndex),
            onSelect = { subTab = it }
        )
        when (subTab) {
            0 -> OutstandingBalancesTab(data, selectedScope, viewModel)
            1 -> ProfitReportTab(data, selectedScope, viewModel)
            2 -> HajjSummaryTab(data, viewModel)
            3 -> SettingsAndOutboxTab(
                data = data,
                isOnline = isOnline,
                outboxItems = outboxItems,
                viewModel = viewModel,
                onOpenUsersTab = if (isManager) ({ subTab = 4 }) else null
            )
            4 -> StaffManagementTab(data, viewModel)
        }
    }
}

@Composable
private fun OutstandingBalancesTab(
    data: AgencyDataSnapshot,
    scope: DashboardScope,
    viewModel: AgencyViewModel
) {
    val context = LocalContext.current
    var sortDesc by remember { mutableStateOf(true) }
    var agentFilter by remember { mutableStateOf("الكل") }

    val rawRows = remember(data, scope) { viewModel.computeOutstandingRows(data, scope) }
    val agentNames = remember(rawRows) { listOf("الكل") + rawRows.mapNotNull { it.agentName.ifBlank { null } }.distinct() }
    val filtered = remember(rawRows, sortDesc, agentFilter) {
        val base = if (agentFilter == "الكل") rawRows else rawRows.filter { it.agentName == agentFilter }
        if (sortDesc) base.sortedByDescending { it.remaining } else base.sortedBy { it.remaining }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SectionActionHeader(
                title = "تقرير المبالغ المتبقية",
                subtitle = "ترتيب وفلترة حسب الوكيل والحساب (${scope.labelAr})",
                onPrint = {
                    AgencyPrintHelper.printTableReport(
                        context = context,
                        settings = data.settings,
                        title = "تقرير المبالغ المتبقية (${scope.labelAr})",
                        subtitle = "فلتر الوكيل: $agentFilter • الترتيب: ${if (sortDesc) "من الأعلى للأدنى" else "من الأدنى للأعلى"}",
                        headers = listOf("البيان", "الوكيل", "الفئة", "المطلوب", "المدفوع", "المتبقي"),
                        rows = filtered.map { r ->
                            listOf(r.title, r.agentName.ifBlank { "مباشر" }, r.seasonOrType, formatMoney(r.total, r.currency), formatMoney(r.paid, r.currency), formatMoney(r.remaining, r.currency))
                        }
                    )
                }
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = sortDesc,
                    onClick = { sortDesc = !sortDesc },
                    label = { Text(if (sortDesc) "الأعلى أولاً ↓" else "الأدنى أولاً ↑") },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
                Box(modifier = Modifier.weight(1f)) {
                    SelectorDropdown("تصفية حسب الوكيل", agentFilter, agentNames, { it }, { agentFilter = it })
                }
            }
        }
        if (filtered.isEmpty()) {
            item { EmptyStateCard("لا توجد مبالغ متبقية 🎉", "جميع الحجوزات في هذا النطاق مسددة بالكامل أو لا توجد حجوزات نشطة.") }
        } else {
            items(filtered, key = { it.id }) { row ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(row.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("${row.subtitle} • ${row.seasonOrType}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(formatMoney(row.remaining, row.currency), style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"), color = DebitCrimson, fontWeight = FontWeight.Bold)
                            Text("من ${formatMoney(row.total)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfitReportTab(
    data: AgencyDataSnapshot,
    scope: DashboardScope,
    viewModel: AgencyViewModel
) {
    val context = LocalContext.current
    val summary = remember(data, scope) { viewModel.computeProfitSummary(data, scope) }
    val rows = summary.rows

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SectionActionHeader(
                title = "تقرير الأرباح الصافية (بالريال السعودي)",
                subtitle = "مجمل ربح الحجوزات مطروحاً منه المصروفات التشغيلية بسعر الصرف الفعلي",
                onPrint = {
                    AgencyPrintHelper.printTableReport(
                        context = context,
                        settings = data.settings,
                        title = "تقرير الأرباح والخسائر (${scope.labelAr})",
                        subtitle = "تحويل USD بسعر تاريخ الحجز و YER بسعر الصرف النشط (${formatMoney(data.activeRate.sarToYer)})",
                        headers = listOf("العملية", "التاريخ", "البيع", "التكلفة", "مجمل الربح (SAR)"),
                        rows = rows.map { r ->
                            listOf(r.title, r.date, r.saleLabel, r.costLabel, formatMoney(r.profitSar, CurrencyCode.SAR))
                        },
                        summaryLines = listOf(
                            "مجمل ربح الحجوزات (${rows.size} عملية): ${formatMoney(summary.grossProfitSar, CurrencyCode.SAR)}",
                            "يُخصم المصروفات التشغيلية (${summary.expenseCount} بند): -${formatMoney(summary.operatingExpensesSar, CurrencyCode.SAR)}",
                            "صافي الربح النهائي: ${formatMoney(summary.netProfitSar, CurrencyCode.SAR)}"
                        )
                    )
                }
            )
        }
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = BrandGoldContainer),
                border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.8f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("مجمل ربح الحجوزات (${rows.size} عملية)", style = MaterialTheme.typography.bodySmall, color = OnBrandGoldContainer)
                        Text(formatMoney(summary.grossProfitSar, CurrencyCode.SAR), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = OnBrandGoldContainer, fontWeight = FontWeight.SemiBold)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("المصروفات التشغيلية (${summary.expenseCount} بند)", style = MaterialTheme.typography.bodySmall, color = DebitCrimson)
                        Text("-${formatMoney(summary.operatingExpensesSar, CurrencyCode.SAR)}", style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = DebitCrimson, fontWeight = FontWeight.SemiBold)
                    }
                    HorizontalDivider(color = BrandGold.copy(alpha = 0.6f))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("صافي الربح الحقيقي", style = MaterialTheme.typography.titleSmall, color = OnBrandGoldContainer, fontWeight = FontWeight.Bold)
                        Text(
                            formatMoney(summary.netProfitSar, CurrencyCode.SAR),
                            style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                            color = if (summary.netProfitSar >= 0.0) OnBrandGoldContainer else DebitCrimson,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
        if (rows.isEmpty()) {
            item { EmptyStateCard("لا توجد عمليات لحساب الأرباح", "أضف حجوزات حج أو خدمات عامة مع أسعار البيع والتكلفة لعرض الربحية.") }
        } else {
            items(rows, key = { it.id }) { row ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(row.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("بيع: ${row.saleLabel} • تكلفة: ${row.costLabel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            text = formatMoney(row.profitSar, CurrencyCode.SAR),
                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                            color = if (row.profitSar >= 0) CreditEmerald else DebitCrimson,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HajjSummaryTab(data: AgencyDataSnapshot, viewModel: AgencyViewModel) {
    val context = LocalContext.current
    val s = remember(data) { viewModel.computeHajjSummary(data) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionActionHeader(
                title = "خلاصة الحجاج (${data.settings.activeSeason})",
                subtitle = "إحصائيات الفئات واكتمال الوثائق وتوزيع جهات الإصدار",
                onPrint = {
                    AgencyPrintHelper.printTableReport(
                        context = context,
                        settings = data.settings,
                        title = "خلاصة الحجاج — موسم ${data.settings.activeSeason}",
                        subtitle = "توزيع الحجاج حسب جهة الإصدار الفعلية والفئات",
                        headers = listOf("جهة الإصدار", "عدد الحجاج"),
                        rows = s.byIssuer.map { listOf(it.first, "${it.second}") } + listOf(listOf("غير مسجل لدى جهة", "${s.unassignedIssuerCount}")),
                        summaryLines = listOf(
                            "إجمالي الحجاج: ${s.totalPilgrims} | محجوزون: ${s.bookedPilgrims}",
                            "اكتمال الوثائق: ${s.docsCompletionPercent}% (${s.docsCompleteCount}/${s.totalPilgrims})",
                            "الفئات — جوًا: ${s.airCount} | جوًا من الخارج: ${s.airExternalCount} | برًا: ${s.landCount}"
                        )
                    )
                }
            )
        }
        item {
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("نسبة اكتمال الوثائق", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("${s.docsCompletionPercent}%", style = MaterialTheme.typography.titleSmall, color = BrandBlueStrong, fontWeight = FontWeight.Bold)
                    }
                    LinearProgressIndicator(
                        progress = { (s.docsCompletionPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(10.dp),
                        color = BrandBlue,
                        trackColor = BrandBlueContainer
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("جوًا: ${s.airCount}", style = MaterialTheme.typography.bodySmall)
                        Text("من الخارج: ${s.airExternalCount}", style = MaterialTheme.typography.bodySmall)
                        Text("برًا: ${s.landCount}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item {
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("التوزيع حسب جهة الإصدار الفعلية", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    if (s.byIssuer.isEmpty()) {
                        Text("لم يتم إسناد حجاج لأي جهة إصدار بعد.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        s.byIssuer.forEach { (name, count) ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(name, style = MaterialTheme.typography.bodyMedium)
                                StatusPill("$count حاج", BrandBlueContainer, OnBrandBlueContainer)
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("غير مسجلين لدى أي جهة", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        StatusPill("${s.unassignedIssuerCount} حاج", WarningAmberBg, WarningAmber)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsAndOutboxTab(
    data: AgencyDataSnapshot,
    isOnline: Boolean,
    outboxItems: List<OutboxItem>,
    viewModel: AgencyViewModel,
    onOpenUsersTab: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val isManager = viewModel.isManagerSession(data)
    val effectiveRole = viewModel.effectiveRole(data)

    var agencyName by remember(data.settings.agencyName) { mutableStateOf(data.settings.agencyName) }
    var branchName by remember(data.settings.branchName) { mutableStateOf(data.settings.branchName) }
    var phone by remember(data.settings.phone) { mutableStateOf(data.settings.phone) }
    var activeSeason by remember(data.settings.activeSeason) { mutableStateOf(data.settings.activeSeason) }
    var userRole by remember(data.settings.userRole) { mutableStateOf(safeEnum(data.settings.userRole, UserRole.GENERAL_MANAGER)) }

    var usdToSar by remember(data.activeRate.usdToSar) { mutableStateOf(data.activeRate.usdToSar.toString()) }
    var sarToYer by remember(data.activeRate.sarToYer) { mutableStateOf(data.activeRate.sarToYer.toString()) }
    var usdToYer by remember(data.activeRate.usdToYer) { mutableStateOf(data.activeRate.usdToYer.toString()) }

    var tariffMode by remember { mutableStateOf(TravelMode.AIR) }
    var tProgPrice by remember { mutableStateOf("") }
    var tProgCost by remember { mutableStateOf("") }
    var tTickPrice by remember { mutableStateOf("") }
    var tTickCost by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Offline Outbox Queue
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, if (isOnline) CreditEmerald.copy(alpha = 0.4f) else WarningAmber)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("محرك العمل دون اتصال (Outbox)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(if (isOnline) "متصل — المزامنة السحابية الفورية مفعلة" else "دون اتصال — تُحفظ العمليات محلياً وتُزامن عند عودة الإنترنت", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FilledTonalButton(onClick = { viewModel.syncOutboxNow() }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("مزامنة")
                        }
                    }
                    if (outboxItems.isEmpty()) {
                        Text("لا توجد عمليات في سجل المزامنة بعد.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        outboxItems.take(6).forEach { item ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${item.entityType}: ${item.summary}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text("معرف عدم التكرار: ${item.clientRequestId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                StatusPill(
                                    item.status.labelAr,
                                    if (item.status == OutboxStatus.SYNCED) CreditEmeraldBg else WarningAmberBg,
                                    if (item.status == OutboxStatus.SYNCED) CreditEmerald else WarningAmber
                                )
                            }
                        }
                    }
                }
            }
        }

        // Daily Exchange Rates
        item {
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("أسعار الصرف اليومية (${todayIso()})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppTextField(usdToSar, { usdToSar = it }, "USD → SAR", Modifier.weight(1f), KeyboardType.Decimal)
                        AppTextField(sarToYer, { sarToYer = it }, "SAR → YER", Modifier.weight(1f), KeyboardType.Decimal)
                        AppTextField(usdToYer, { usdToYer = it }, "USD → YER", Modifier.weight(1f), KeyboardType.Decimal)
                    }
                    Button(
                        onClick = {
                            viewModel.saveExchangeRate(
                                ExchangeRate(
                                    effectiveDate = todayIso(),
                                    usdToSar = usdToSar.toDoubleOrNull() ?: 3.75,
                                    sarToYer = sarToYer.toDoubleOrNull() ?: 140.0,
                                    usdToYer = usdToYer.toDoubleOrNull() ?: 525.0
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) { Text("حفظ سعر الصرف لليوم") }
                }
            }
        }

        // Season Tariff Setup
        item {
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("تعرفة موسم الحج المرجعية", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    SelectorDropdown("فئة السفر", tariffMode.labelAr, TravelMode.entries, { it.labelAr }, { tariffMode = it })
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppTextField(tProgPrice, { tProgPrice = it }, "سعر البرنامج SAR", Modifier.weight(1f), KeyboardType.Decimal)
                        AppTextField(tProgCost, { tProgCost = it }, "تكلفة البرنامج", Modifier.weight(1f), KeyboardType.Decimal)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppTextField(tTickPrice, { tTickPrice = it }, "سعر التذكرة USD", Modifier.weight(1f), KeyboardType.Decimal)
                        AppTextField(tTickCost, { tTickCost = it }, "تكلفة التذكرة", Modifier.weight(1f), KeyboardType.Decimal)
                    }
                    FilledTonalButton(
                        onClick = {
                            viewModel.saveTariff(
                                SeasonTariff(
                                    season = data.settings.activeSeason,
                                    travelMode = tariffMode.name,
                                    programPrice = tProgPrice.toDoubleOrNull() ?: 0.0,
                                    programCost = tProgCost.toDoubleOrNull() ?: 0.0,
                                    programCurrency = CurrencyCode.SAR.name,
                                    ticketPrice = tTickPrice.toDoubleOrNull() ?: 0.0,
                                    ticketCost = tTickCost.toDoubleOrNull() ?: 0.0,
                                    ticketCurrency = CurrencyCode.USD.name
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) { Text("حفظ تعرفة الفئة") }
                }
            }
        }

        // Agency Profile & Role Separation
        item {
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("بيانات الوكالة والكليشة الرسمية", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    AppTextField(agencyName, { agencyName = it }, "اسم الوكالة")
                    AppTextField(branchName, { branchName = it }, "الفرع")
                    AppTextField(phone, { phone = it }, "هاتف الوكالة", keyboardType = KeyboardType.Phone)
                    AppTextField(activeSeason, { activeSeason = it }, "موسم الحج النشط")
                    if (isManager) {
                        SelectorDropdown("الصلاحية / الدور", userRole.labelAr, UserRole.entries, { it.labelAr }, { userRole = it })
                        Button(
                            onClick = {
                                viewModel.saveSettings(
                                    data,
                                    data.settings.copy(
                                        agencyName = agencyName,
                                        branchName = branchName,
                                        phone = phone,
                                        activeSeason = activeSeason,
                                        userRole = userRole.name
                                    )
                                )
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) { Text("حفظ الإعدادات") }
                    } else {
                        StatusPill(
                            text = "الصلاحية الحالية: ${effectiveRole.labelAr} (مقفلة من المدير العام)",
                            bgColor = BrandBlueContainer,
                            textColor = OnBrandBlueContainer
                        )
                    }
                }
            }
        }

        // Users & Staff Switch Card
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.65f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("إدارة المستخدمين وتبديل الجلسة", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "التسجيل الذاتي مغلق تماماً. المدير العام فقط يضيف الموظفين باسم مستخدم أو بريد إلكتروني ويحدد أدوارهم وكلمات مرورهم.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (onOpenUsersTab != null) {
                            Button(
                                onClick = onOpenUsersTab,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("open_users_roles_btn")
                            ) {
                                Icon(Icons.Filled.ManageAccounts, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("المستخدمون (${data.staffUsers.size})", maxLines = 1)
                            }
                        }
                        FilledTonalButton(
                            onClick = { viewModel.lockSessionForStaffSwitch() },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("lock_switch_staff_btn")
                        ) {
                            Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("قفل / تبديل موظف", maxLines = 1)
                        }
                    }
                }
            }
        }

        // Official Print Templates & Alignment Card
        item {
            var prePrintedMode by remember { mutableStateOf(AgencyPrintHelper.isPrePrintedMode(context)) }
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, BrandBlue.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("قوالب الطباعة الرسمية ومحاذاة الإحداثيات", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "تُطبع الترويسة العلوية (52 ملم) والتذييل السفلي (26.5 ملم) وتُكرر تلقائياً في كل صفحة لجميع الكشوفات، تقارير العمرة والحج، والتقارير المالية على الليتر هيد الرسمي (A4)، والسندات على (A5 أفقي).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("ورق مطبوع مسبقاً (إخفاء الخلفية)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "فعّله عند الطباعة على دفاتر السندات أو الأوراق المطبوعة جاهزةً في المطبعة.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = prePrintedMode,
                            onCheckedChange = { enabled ->
                                prePrintedMode = enabled
                                AgencyPrintHelper.setPrePrintedMode(context, enabled)
                            },
                            modifier = Modifier.testTag("pre_printed_mode_switch")
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { AgencyPrintHelper.printTestReceipt(context, data.settings) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("test_print_receipt_btn")
                        ) {
                            Icon(Icons.Filled.Receipt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("تجربة السند", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { AgencyPrintHelper.printTestLetterhead(context, data.settings) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("test_print_letterhead_btn")
                        ) {
                            Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("تجربة الليتر هيد", maxLines = 1)
                        }
                    }
                }
            }
        }

        // Sign Out
        item {
            OutlinedButton(
                onClick = { signOutUser(credentialManager, scope) },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = DebitCrimson),
                border = BorderStroke(1.dp, DebitCrimson.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("sign_out_button")
            ) {
                Icon(Icons.Filled.Logout, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("تسجيل الخروج من الحساب")
            }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}
