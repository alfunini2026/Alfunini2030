package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Hotel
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
fun PilgrimsScreen(
    data: AgencyDataSnapshot,
    initialSubTab: Int,
    viewModel: AgencyViewModel
) {
    var subTab by remember(initialSubTab) { mutableIntStateOf(initialSubTab.coerceIn(0, 3)) }
    val context = LocalContext.current

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollablePillTabs(
            titles = listOf("الوثائق والأهلية", "كشف المحارم", "حجز جماعي", "التسكين"),
            selectedIndex = subTab,
            onSelect = { subTab = it }
        )
        when (subTab) {
            0 -> PilgrimDocumentsTab(data, viewModel) {
                val missing = data.pilgrims.filter {
                    it.missingItems().isNotEmpty() || !checkPilgrimEligibility(it.birthDate, it.passportExpiryDate).eligible
                }
                AgencyPrintHelper.printTableReport(
                    context = context,
                    settings = data.settings,
                    title = "كشف النواقص وشروط أهلية الحجاج",
                    subtitle = "موسم ${data.settings.activeSeason} • التحقق: العمر ≥ 15 سنة والجواز سارٍ بعد 2027-12-31",
                    headers = listOf("الاسم", "الجواز", "الأهلية", "النواقص", "الوكيل"),
                    rows = missing.map { p ->
                        val el = checkPilgrimEligibility(p.birthDate, p.passportExpiryDate)
                        val issues = el.issues.joinToString("، ").ifBlank { "مؤهل" }
                        listOf(p.fullName, p.passportNumber, issues, p.missingItems().joinToString("، ").ifBlank { "مكتمل" }, p.agentName.ifBlank { "—" })
                    },
                    summaryLines = listOf("عدد السجلات غير المستوفية: ${missing.size} من أصل ${data.pilgrims.size}")
                )
            }
            1 -> MahramRosterTab(data) {
                AgencyPrintHelper.printTableReport(
                    context = context,
                    settings = data.settings,
                    title = "كشف المحارم والتواصل",
                    subtitle = "أرقام الهواتف الشخصية أو هواتف العملاء (مستثنى أرقام المستضيفين)",
                    headers = listOf("الحاج", "رقم الجواز", "الجنس", "المحرم", "صلة القرابة", "الوسيلة", "الهاتف"),
                    rows = data.pilgrims.map { p ->
                        val custPhone = data.customers.find { it.id == p.customerId }?.phone ?: ""
                        listOf(
                            p.fullName,
                            p.passportNumber,
                            safeEnum(p.gender, Gender.MALE).labelAr,
                            p.mahramName.ifBlank { "—" },
                            p.mahramRelation.ifBlank { "—" },
                            safeEnum(p.travelMode, TravelMode.AIR).labelAr,
                            p.preferredContactPhone(custPhone)
                        )
                    }
                )
            }
            2 -> GroupHajjBookingTab(data, viewModel)
            3 -> RoomingTab(data, viewModel)
        }
    }
}

@Composable
private fun PilgrimDocumentsTab(
    data: AgencyDataSnapshot,
    viewModel: AgencyViewModel,
    onPrintMissing: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingPilgrim by remember { mutableStateOf<Pilgrim?>(null) }
    var transferTarget by remember { mutableStateOf<Pilgrim?>(null) }

    val filtered = remember(data.pilgrims, search) {
        if (search.isBlank()) data.pilgrims
        else data.pilgrims.filter {
            it.fullName.contains(search, true) ||
                it.passportNumber.contains(search, true) ||
                it.agentName.contains(search, true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionActionHeader(
                title = "وثائق الحجاج والمعتمرين",
                subtitle = "تمييز المخالفين لشروط العمر (≥15) أو الجواز (>2027-12-31) بالأحمر",
                onPrint = onPrintMissing,
                actionLabel = "إضافة حاج",
                actionIcon = Icons.Filled.PersonAdd,
                onAction = { showAddDialog = true }
            )
        }
        item {
            AppTextField(
                value = search,
                onValueChange = { search = it },
                label = "بحث بالاسم أو رقم الجواز أو الوكيل"
            )
        }
        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "لا توجد وثائق مسجلة",
                    tip = "أضف جوازات الحجاج ليتم فحص الأهلية آلياً وتجهيز قائمة النواقص.",
                    icon = Icons.Outlined.Badge,
                    actionLabel = "تسجيل أول حاج",
                    onAction = { showAddDialog = true }
                )
            }
        } else {
            items(filtered, key = { it.id }) { p ->
                val el = checkPilgrimEligibility(p.birthDate, p.passportExpiryDate)
                val borderCol = if (el.eligible) MaterialTheme.colorScheme.outlineVariant else DebitCrimson
                val cardBg = if (el.eligible) MaterialTheme.colorScheme.surface else DebitCrimsonBg.copy(alpha = 0.45f)
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = cardBg),
                    border = BorderStroke(if (el.eligible) 1.dp else 1.5.dp, borderCol),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.fullName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "جواز: ${p.passportNumber} • ينتهي: ${p.passportExpiryDate} • ميلاد: ${p.birthDate}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                text = if (el.eligible) "مؤهل (${el.ageYears ?: "-"}س)" else "مخالف للشروط",
                                bgColor = if (el.eligible) CreditEmeraldBg else DebitCrimsonBg,
                                textColor = if (el.eligible) CreditEmerald else DebitCrimson
                            )
                        }

                        if (!el.eligible) {
                            Text(
                                text = "تحذير: ${el.issues.joinToString(" • ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = DebitCrimson,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            StatusPill(safeEnum(p.travelMode, TravelMode.AIR).labelAr, BrandBlueContainer, OnBrandBlueContainer)
                            StatusPill(p.recordGroup, BrandGoldContainer, OnBrandGoldContainer)
                            if (p.agentName.isNotBlank()) StatusPill(p.agentName, SlateNavyContainer, OnSlateNavyContainer)
                        }

                        // Checklist Toggles
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = p.hasPassport,
                                onClick = { viewModel.togglePilgrimChecklist(p, !p.hasPassport, p.hasPhotos, p.hasFeesPaid) },
                                label = { Text("الجواز", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                            FilterChip(
                                selected = p.hasPhotos,
                                onClick = { viewModel.togglePilgrimChecklist(p, p.hasPassport, !p.hasPhotos, p.hasFeesPaid) },
                                label = { Text("صور 4×6", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                            FilterChip(
                                selected = p.hasFeesPaid,
                                onClick = { viewModel.togglePilgrimChecklist(p, p.hasPassport, p.hasPhotos, !p.hasFeesPaid) },
                                label = { Text("الرسوم", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            IconButton(onClick = { editingPilgrim = p }) {
                                Icon(Icons.Filled.Edit, contentDescription = "تعديل وثيقة الحاج", tint = SlateNavy)
                            }
                            IconButton(onClick = { transferTarget = p }) {
                                Icon(Icons.Filled.DriveFileMove, contentDescription = "نقل الوثيقة لسجل آخر", tint = BrandBlueStrong)
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }

    if (showAddDialog) {
        AddPilgrimDialog(
            data = data,
            onDismiss = { showAddDialog = false },
            onSave = { p ->
                viewModel.savePilgrim(p) { showAddDialog = false }
            }
        )
    }

    editingPilgrim?.let { target ->
        AddPilgrimDialog(
            data = data,
            editing = target,
            onDismiss = { editingPilgrim = null },
            onSave = { p ->
                viewModel.savePilgrim(p) { editingPilgrim = null }
            }
        )
    }

    transferTarget?.let { p ->
        TransferPilgrimDialog(
            pilgrim = p,
            data = data,
            onDismiss = { transferTarget = null },
            onConfirm = { newGroup, newCust, newAgent, newIssuer ->
                viewModel.transferPilgrim(p.id, newGroup, newCust, newAgent, newIssuer) { transferTarget = null }
            }
        )
    }
}

@Composable
private fun MahramRosterTab(data: AgencyDataSnapshot, onPrint: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SectionActionHeader(
                title = "كشف المحارم والتواصل",
                subtitle = "يعرض هاتف الحاج أو هاتف العميل فقط (يتجنب أرقام المستضيفين)",
                onPrint = onPrint
            )
        }
        if (data.pilgrims.isEmpty()) {
            item {
                EmptyStateCard("لا توجد بيانات محارم بعد", "سجل وثائق الحجاج لعرض جدول المحارم والتواصل.")
            }
        } else {
            items(data.pilgrims, key = { it.id }) { p ->
                val custPhone = data.customers.find { it.id == p.customerId }?.phone ?: ""
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(p.fullName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            StatusPill(safeEnum(p.gender, Gender.MALE).labelAr, BrandBlueContainer, OnBrandBlueContainer)
                        }
                        Text("جواز: ${p.passportNumber} • الوسيلة: ${safeEnum(p.travelMode, TravelMode.AIR).labelAr}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("المحرم: ${p.mahramName.ifBlank { "—" }} (${p.mahramRelation.ifBlank { "—" }})", style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = "هاتف التواصل المعتمد: ${p.preferredContactPhone(custPhone)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = BrandBlueStrong,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupHajjBookingTab(data: AgencyDataSnapshot, viewModel: AgencyViewModel) {
    val unbooked = remember(data.pilgrims, data.hajjBookings, data.settings.activeSeason) {
        viewModel.unbookedPilgrimsForSeason(data, data.settings.activeSeason)
    }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var travelMode by remember { mutableStateOf(TravelMode.AIR) }
    var selectedCustomer by remember { mutableStateOf<Customer?>(null) }
    var selectedAgent by remember { mutableStateOf<Agent?>(null) }
    var selectedIssuer by remember { mutableStateOf<Issuer?>(null) }

    val matchingTariff = remember(data.tariffs, travelMode, data.settings.activeSeason) {
        data.tariffs.find { it.season == data.settings.activeSeason && it.travelMode == travelMode.name }
    }
    var progPrice by remember(matchingTariff) { mutableStateOf(matchingTariff?.programPrice?.takeIf { it > 0 }?.toString() ?: "") }
    var progCost by remember(matchingTariff) { mutableStateOf(matchingTariff?.programCost?.takeIf { it > 0 }?.toString() ?: "") }
    var progCurrency by remember(matchingTariff) { mutableStateOf(safeEnum(matchingTariff?.programCurrency ?: "SAR", CurrencyCode.SAR)) }
    var tickPrice by remember(matchingTariff) { mutableStateOf(matchingTariff?.ticketPrice?.takeIf { it > 0 }?.toString() ?: "") }
    var tickCost by remember(matchingTariff) { mutableStateOf(matchingTariff?.ticketCost?.takeIf { it > 0 }?.toString() ?: "") }
    var tickCurrency by remember(matchingTariff) { mutableStateOf(safeEnum(matchingTariff?.ticketCurrency ?: "USD", CurrencyCode.USD)) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionActionHeader(
                title = "الحجز الجماعي الذري",
                subtitle = "يعرض الحجاج غير المحجوزين في موسم ${data.settings.activeSeason} فقط (${unbooked.size})"
            )
        }
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SelectorDropdown(
                        label = "فئة السفر (التعرفة المرجعية)",
                        selectedLabel = travelMode.labelAr,
                        items = TravelMode.entries,
                        itemLabel = { it.labelAr },
                        onSelect = { travelMode = it }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppTextField(progPrice, { progPrice = it }, "سعر البرنامج", Modifier.weight(1f), KeyboardType.Decimal)
                        AppTextField(progCost, { progCost = it }, "تكلفة البرنامج", Modifier.weight(1f), KeyboardType.Decimal)
                    }
                    SelectorDropdown("عملة البرنامج", progCurrency.labelAr, CurrencyCode.entries, { it.labelAr }, { progCurrency = it })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppTextField(tickPrice, { tickPrice = it }, "سعر التذكرة", Modifier.weight(1f), KeyboardType.Decimal)
                        AppTextField(tickCost, { tickCost = it }, "تكلفة التذكرة", Modifier.weight(1f), KeyboardType.Decimal)
                    }
                    SelectorDropdown("عملة التذكرة", tickCurrency.labelAr, CurrencyCode.entries, { it.labelAr }, { tickCurrency = it })

                    if (data.customers.isNotEmpty()) {
                        SelectorDropdown(
                            label = "العميل المسؤول (اختياري)",
                            selectedLabel = selectedCustomer?.name ?: "بدون",
                            items = listOf<Customer?>(null) + data.customers,
                            itemLabel = { it?.name ?: "بدون" },
                            onSelect = { chosen ->
                                selectedCustomer = chosen
                                if (chosen != null && chosen.agentId.isNotBlank()) {
                                    data.agents.find { it.id == chosen.agentId }?.let { linked ->
                                        selectedAgent = linked
                                    }
                                }
                            }
                        )
                    }
                    if (data.agents.isNotEmpty()) {
                        SelectorDropdown(
                            label = "الوكيل (اختياري)",
                            selectedLabel = selectedAgent?.name ?: "بدون",
                            items = listOf<Agent?>(null) + data.agents,
                            itemLabel = { it?.name ?: "بدون" },
                            onSelect = { selectedAgent = it }
                        )
                    }
                    if (data.issuers.isNotEmpty()) {
                        SelectorDropdown(
                            label = "جهة الإصدار (اختياري)",
                            selectedLabel = selectedIssuer?.name ?: "بدون",
                            items = listOf<Issuer?>(null) + data.issuers,
                            itemLabel = { it?.name ?: "بدون" },
                            onSelect = { selectedIssuer = it }
                        )
                    }
                }
            }
        }
        item {
            Text("اختر الحاج الرئيسي والمرافقين (${selectedIds.size} محدد):", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        if (unbooked.isEmpty()) {
            item {
                EmptyStateCard("لا يوجد حجاج غير محجوزين", "جميع الحجاج المسجلين لديهم حجز نشط لهذا الموسم، أو لم يتم تسجيل حجاج بعد.")
            }
        } else {
            items(unbooked, key = { it.id }) { p ->
                val checked = p.id in selectedIds
                val el = checkPilgrimEligibility(p.birthDate, p.passportExpiryDate)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (checked) BrandBlueContainer else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (checked) BrandBlueStrong else MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            selectedIds = if (checked) selectedIds - p.id else selectedIds + p.id
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = checked, onCheckedChange = {
                            selectedIds = if (it) selectedIds + p.id else selectedIds - p.id
                        })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.fullName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("جواز: ${p.passportNumber} • ${if (el.eligible) "مؤهل" else "⚠ مخالف للشروط"}", style = MaterialTheme.typography.labelSmall, color = if (el.eligible) MaterialTheme.colorScheme.onSurfaceVariant else DebitCrimson)
                        }
                    }
                }
            }
            item {
                Button(
                    onClick = {
                        val chosen = unbooked.filter { it.id in selectedIds }
                        viewModel.createHajjGroupBooking(
                            season = data.settings.activeSeason,
                            pilgrims = chosen,
                            travelMode = travelMode,
                            customer = selectedCustomer,
                            agent = selectedAgent,
                            issuer = selectedIssuer,
                            programPrice = progPrice.toDoubleOrNull() ?: 0.0,
                            programCost = progCost.toDoubleOrNull() ?: 0.0,
                            programCurrency = progCurrency,
                            ticketPrice = tickPrice.toDoubleOrNull() ?: 0.0,
                            ticketCost = tickCost.toDoubleOrNull() ?: 0.0,
                            ticketCurrency = tickCurrency,
                            exchangeRateUsdToSar = data.activeRate.usdToSar,
                            onSuccess = { selectedIds = emptySet() }
                        )
                    },
                    enabled = selectedIds.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("create_group_booking_btn")
                ) {
                    Text("تأكيد الحجز الجماعي الذري (${selectedIds.size})")
                }
            }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun RoomingTab(data: AgencyDataSnapshot, viewModel: AgencyViewModel) {
    val context = LocalContext.current
    var cityFilter by remember { mutableStateOf(RoomCity.MAKKAH) }
    var showAddRoom by remember { mutableStateOf(false) }
    var editingRoom by remember { mutableStateOf<RoomAssignment?>(null) }

    val rooms = remember(data.rooms, cityFilter, data.settings.activeSeason) {
        data.rooms.filter { it.city == cityFilter.name && it.season == data.settings.activeSeason }
    }
    val roomedIds = remember(rooms) { rooms.flatMap { it.occupantIds }.toSet() }
    val unroomedCount = remember(data.pilgrims, roomedIds) { data.pilgrims.count { it.id !in roomedIds } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionActionHeader(
                title = "تسكين الحجاج (2–5 أسرّة)",
                subtitle = "فصل تام بين الرجال والنساء • غير مسكّنين في ${cityFilter.labelAr}: $unroomedCount حاج",
                onPrint = {
                    AgencyPrintHelper.printTableReport(
                        context = context,
                        settings = data.settings,
                        title = "كشف تسكين الفنادق — ${cityFilter.labelAr}",
                        subtitle = "موسم ${data.settings.activeSeason} • إجمالي الغرف: ${rooms.size} • غير مسكّنين: $unroomedCount",
                        headers = listOf("الفندق", "الغرفة", "النوع", "الإشغال", "أسماء الحجاج المسكّنين"),
                        rows = rooms.map { r ->
                            listOf(
                                r.hotelName,
                                r.roomNumber,
                                safeEnum(r.genderType, RoomGenderType.MALE).labelAr,
                                "${r.occupantIds.size} / ${r.capacity}",
                                r.occupantNames.joinToString(" ، ").ifBlank { "شاغرة" }
                            )
                        }
                    )
                },
                actionLabel = "غرفة جديدة",
                actionIcon = Icons.Filled.Add,
                onAction = { showAddRoom = true }
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoomCity.entries.forEach { city ->
                    FilterChip(
                        selected = cityFilter == city,
                        onClick = { cityFilter = city },
                        label = { Text(city.labelAr) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
        }
        if (rooms.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "لا توجد غرف في ${cityFilter.labelAr}",
                    tip = "أنشئ غرف الفندق وحدد السعة (2 إلى 5) ونوع الغرفة (رجال/نساء/عائلة).",
                    icon = Icons.Outlined.Hotel,
                    actionLabel = "إضافة غرفة",
                    onAction = { showAddRoom = true }
                )
            }
        } else {
            items(rooms, key = { it.id }) { room ->
                val isFull = room.occupantIds.size >= room.capacity
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, if (isFull) CreditEmerald.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${room.hotelName} • غرفة ${room.roomNumber}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "الإشغال: ${room.occupantIds.size} / ${room.capacity} أسرّة ${if (isFull) "(مكتملة)" else "(متاح ${room.capacity - room.occupantIds.size})"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isFull) CreditEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(safeEnum(room.genderType, RoomGenderType.MALE).labelAr, BrandBlueContainer, OnBrandBlueContainer)
                            IconButton(onClick = { editingRoom = room }) {
                                Icon(Icons.Filled.Edit, contentDescription = "إدارة وتعديل المسكّنين", tint = BrandBlueStrong)
                            }
                        }
                        if (room.occupantNames.isNotEmpty()) {
                            Text("المسكّنون: ${room.occupantNames.joinToString(" • ")}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }

    if (showAddRoom) {
        AddRoomDialog(
            city = cityFilter,
            data = data,
            onDismiss = { showAddRoom = false },
            onSave = { room ->
                viewModel.validateAndSaveRoom(data, room) { showAddRoom = false }
            }
        )
    }

    editingRoom?.let { target ->
        AddRoomDialog(
            city = cityFilter,
            data = data,
            editing = target,
            onDismiss = { editingRoom = null },
            onSave = { room ->
                viewModel.validateAndSaveRoom(data, room) { editingRoom = null }
            }
        )
    }
}

@Composable
private fun AddPilgrimDialog(
    data: AgencyDataSnapshot,
    editing: Pilgrim? = null,
    onDismiss: () -> Unit,
    onSave: (Pilgrim) -> Unit
) {
    var fullName by remember(editing) { mutableStateOf(editing?.fullName ?: "") }
    var passport by remember(editing) { mutableStateOf(editing?.passportNumber ?: "") }
    var expiry by remember(editing) { mutableStateOf(editing?.passportExpiryDate ?: "2029-06-30") }
    var birth by remember(editing) { mutableStateOf(editing?.birthDate ?: "1990-01-01") }
    var gender by remember(editing) { mutableStateOf(safeEnum(editing?.gender ?: "MALE", Gender.MALE)) }
    var phone by remember(editing) { mutableStateOf(editing?.phone ?: "") }
    var hostPhone by remember(editing) { mutableStateOf(editing?.hostPhone ?: "") }
    var mahramName by remember(editing) { mutableStateOf(editing?.mahramName ?: "") }
    var mahramRelation by remember(editing) { mutableStateOf(editing?.mahramRelation ?: "") }
    var travelMode by remember(editing) { mutableStateOf(safeEnum(editing?.travelMode ?: "AIR", TravelMode.AIR)) }
    var recordGroup by remember(editing) { mutableStateOf(editing?.recordGroup ?: "السجل العام") }
    var selectedCustomer by remember(editing) { mutableStateOf(data.customers.find { it.id == editing?.customerId }) }
    var selectedAgent by remember(editing) { mutableStateOf(data.agents.find { it.id == editing?.agentId }) }
    var hasPassport by remember(editing) { mutableStateOf(editing?.hasPassport ?: true) }
    var hasPhotos by remember(editing) { mutableStateOf(editing?.hasPhotos ?: false) }
    var hasFees by remember(editing) { mutableStateOf(editing?.hasFeesPaid ?: false) }
    var notes by remember(editing) { mutableStateOf(editing?.notes ?: "") }

    val eligibility = remember(birth, expiry) { checkPilgrimEligibility(birth, expiry) }
    val normalizedPassport = passport.trim().uppercase()
    val duplicatePilgrim = remember(normalizedPassport, data.pilgrims, editing) {
        if (normalizedPassport.isBlank()) null
        else data.pilgrims.find {
            it.passportNumber.trim().uppercase() == normalizedPassport && it.id != (editing?.id ?: "")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing != null) "تعديل وثيقة حاج" else "تسجيل وثيقة حاج جديد") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextField(fullName, { fullName = it }, "الاسم الرباعي")
                AppTextField(passport, { passport = it }, "رقم الجواز")
                if (duplicatePilgrim != null) {
                    StatusPill(
                        text = "⛔ رقم الجواز مسجل مسبقاً باسم: ${duplicatePilgrim.fullName}",
                        bgColor = DebitCrimsonBg,
                        textColor = DebitCrimson
                    )
                }
                AppTextField(birth, { birth = it }, "تاريخ الميلاد (YYYY-MM-DD)", keyboardType = KeyboardType.Number)
                AppTextField(expiry, { expiry = it }, "انتهاء الجواز (YYYY-MM-DD)", keyboardType = KeyboardType.Number)
                StatusPill(
                    text = if (eligibility.eligible) "✓ مؤهل للحج (${eligibility.ageYears ?: "-"} سنة)" else "⚠ ${eligibility.issues.joinToString(" | ")}",
                    bgColor = if (eligibility.eligible) CreditEmeraldBg else DebitCrimsonBg,
                    textColor = if (eligibility.eligible) CreditEmerald else DebitCrimson
                )
                SelectorDropdown("الجنس", gender.labelAr, Gender.entries, { it.labelAr }, { gender = it })
                SelectorDropdown("وسيلة السفر", travelMode.labelAr, TravelMode.entries, { it.labelAr }, { travelMode = it })
                AppTextField(phone, { phone = it }, "الهاتف الشخصي", keyboardType = KeyboardType.Phone)
                AppTextField(hostPhone, { hostPhone = it }, "هاتف المستضيف (مستبعد من كشف المحارم)", keyboardType = KeyboardType.Phone)
                AppTextField(mahramName, { mahramName = it }, "اسم المحرم (إن وجد)")
                AppTextField(mahramRelation, { mahramRelation = it }, "صلة القرابة")
                AppTextField(recordGroup, { recordGroup = it }, "السجل / المجموعة")
                if (data.customers.isNotEmpty()) {
                    SelectorDropdown(
                        label = "العميل",
                        selectedLabel = selectedCustomer?.name ?: "بدون",
                        items = listOf<Customer?>(null) + data.customers,
                        itemLabel = { it?.name ?: "بدون" },
                        onSelect = { chosen ->
                            selectedCustomer = chosen
                            if (chosen != null && chosen.agentId.isNotBlank()) {
                                data.agents.find { it.id == chosen.agentId }?.let { linked -> selectedAgent = linked }
                            }
                        }
                    )
                }
                if (data.agents.isNotEmpty()) {
                    SelectorDropdown("الوكيل", selectedAgent?.name ?: "بدون", listOf<Agent?>(null) + data.agents, { it?.name ?: "بدون" }, { selectedAgent = it })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(hasPassport, { hasPassport = !hasPassport }, label = { Text("الجواز") }, modifier = Modifier.heightIn(min = 48.dp))
                    FilterChip(hasPhotos, { hasPhotos = !hasPhotos }, label = { Text("الصور") }, modifier = Modifier.heightIn(min = 48.dp))
                    FilterChip(hasFees, { hasFees = !hasFees }, label = { Text("الرسوم") }, modifier = Modifier.heightIn(min = 48.dp))
                }
                AppTextField(notes, { notes = it }, "ملاحظات")
            }
        },
        confirmButton = {
            Button(
                enabled = duplicatePilgrim == null && fullName.isNotBlank() && normalizedPassport.isNotBlank(),
                onClick = {
                    onSave(
                        (editing ?: Pilgrim()).copy(
                            fullName = fullName,
                            passportNumber = normalizedPassport,
                            passportExpiryDate = expiry,
                            birthDate = birth,
                            gender = gender.name,
                            phone = phone,
                            hostPhone = hostPhone,
                            mahramName = mahramName,
                            mahramRelation = mahramRelation,
                            travelMode = travelMode.name,
                            recordGroup = recordGroup,
                            customerId = selectedCustomer?.id ?: "",
                            customerName = selectedCustomer?.name ?: "",
                            agentId = selectedAgent?.id ?: "",
                            agentName = selectedAgent?.name ?: "",
                            hasPassport = hasPassport,
                            hasPhotos = hasPhotos,
                            hasFeesPaid = hasFees,
                            notes = notes
                        )
                    )
                }
            ) { Text(if (editing != null) "حفظ التعديلات" else "حفظ الوثيقة") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun TransferPilgrimDialog(
    pilgrim: Pilgrim,
    data: AgencyDataSnapshot,
    onDismiss: () -> Unit,
    onConfirm: (String, Customer?, Agent?, String) -> Unit
) {
    var newGroup by remember { mutableStateOf(pilgrim.recordGroup) }
    var newCustomer by remember { mutableStateOf(data.customers.find { it.id == pilgrim.customerId }) }
    var newAgent by remember { mutableStateOf(data.agents.find { it.id == pilgrim.agentId }) }
    var newIssuer by remember { mutableStateOf(pilgrim.issuerName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("نقل وثيقة: ${pilgrim.fullName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("سيتم نقل السجل مع الاحتفاظ ببيانات الجواز وروابطه المحاسبية كاملة.", style = MaterialTheme.typography.bodySmall)
                AppTextField(newGroup, { newGroup = it }, "السجل الجديد")
                if (data.customers.isNotEmpty()) {
                    SelectorDropdown("العميل الجديد", newCustomer?.name ?: "بدون", listOf<Customer?>(null) + data.customers, { it?.name ?: "بدون" }, { newCustomer = it })
                }
                if (data.agents.isNotEmpty()) {
                    SelectorDropdown("الوكيل الجديد", newAgent?.name ?: "بدون", listOf<Agent?>(null) + data.agents, { it?.name ?: "بدون" }, { newAgent = it })
                }
                AppTextField(newIssuer, { newIssuer = it }, "جهة الإصدار")
            }
        },
        confirmButton = { Button(onClick = { onConfirm(newGroup, newCustomer, newAgent, newIssuer) }) { Text("نقل الآن") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun AddRoomDialog(
    city: RoomCity,
    data: AgencyDataSnapshot,
    editing: RoomAssignment? = null,
    onDismiss: () -> Unit,
    onSave: (RoomAssignment) -> Unit
) {
    var hotel by remember(editing) { mutableStateOf(editing?.hotelName ?: "") }
    var roomNo by remember(editing) { mutableStateOf(editing?.roomNumber ?: "") }
    var capacity by remember(editing) { mutableStateOf(editing?.capacity ?: 4L) }
    var genderType by remember(editing) { mutableStateOf(safeEnum(editing?.genderType ?: "MALE", RoomGenderType.MALE)) }
    var selectedOccupants by remember(editing) { mutableStateOf(editing?.occupantIds?.toSet() ?: setOf()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing != null) "تعديل الغرفة ${editing.roomNumber}" else "إضافة غرفة في ${city.labelAr}") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextField(hotel, { hotel = it }, "اسم الفندق")
                AppTextField(roomNo, { roomNo = it }, "رقم الغرفة")
                SelectorDropdown("السعة (2–5)", "$capacity أسرّة", listOf(2L, 3L, 4L, 5L), { "$it أسرّة" }, { capacity = it })
                SelectorDropdown("نوع الغرفة", genderType.labelAr, RoomGenderType.entries, { it.labelAr }, { genderType = it })
                Text("المسكّنون (${selectedOccupants.size} / $capacity):", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                data.pilgrims.forEach { p ->
                    val checked = p.id in selectedOccupants
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            selectedOccupants = if (checked) selectedOccupants - p.id else selectedOccupants + p.id
                        },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = checked, onCheckedChange = {
                            selectedOccupants = if (it) selectedOccupants + p.id else selectedOccupants - p.id
                        })
                        Text("${p.fullName} (${safeEnum(p.gender, Gender.MALE).labelAr})", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val chosen = data.pilgrims.filter { it.id in selectedOccupants }
                onSave(
                    (editing ?: RoomAssignment(season = data.settings.activeSeason, city = city.name)).copy(
                        hotelName = hotel.ifBlank { "فندق ${city.labelAr}" },
                        roomNumber = roomNo.ifBlank { "101" },
                        capacity = capacity,
                        genderType = genderType.name,
                        occupantIds = chosen.map { it.id },
                        occupantNames = chosen.map { it.fullName }
                    )
                )
            }) { Text(if (editing != null) "تحديث الغرفة" else "حفظ الغرفة") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}
