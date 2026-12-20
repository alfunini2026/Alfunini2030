package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.*
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.viewmodel.AgencyDataSnapshot
import com.example.viewmodel.AgencyViewModel

@Composable
fun HomeScreen(
    data: AgencyDataSnapshot,
    selectedScope: DashboardScope,
    isOnline: Boolean,
    pendingOutboxCount: Int,
    viewModel: AgencyViewModel,
    onNavigateToPilgrims: (Int) -> Unit,
    onNavigateToOperations: (Int) -> Unit,
    onNavigateToFinance: (Int) -> Unit,
    onNavigateToReports: (Int) -> Unit,
    onNavigateToHoney: () -> Unit = {}
) {
    val context = LocalContext.current
    val role = viewModel.effectiveRole(data)
    val summary = viewModel.computeHajjSummary(data)
    val outstandingRows = viewModel.computeOutstandingRows(data, selectedScope)
    val totalOutstanding = outstandingRows.fold(MultiCurrencyBalance()) { acc, r ->
        acc + when (r.currency) {
            CurrencyCode.SAR -> MultiCurrencyBalance(sar = r.remaining)
            CurrencyCode.USD -> MultiCurrencyBalance(usd = r.remaining)
            CurrencyCode.YER -> MultiCurrencyBalance(yer = r.remaining)
        }
    }
    val receiptsInScope = data.receipts.filter {
        selectedScope == DashboardScope.ALL ||
            (selectedScope == DashboardScope.HAJJ && it.accountScope == AccountScope.HAJJ.name) ||
            (selectedScope == DashboardScope.GENERAL && it.accountScope == AccountScope.GENERAL.name)
    }
    val totalCollected = receiptsInScope.fold(MultiCurrencyBalance()) { acc, r ->
        acc + when (safeEnum(r.currency, CurrencyCode.SAR)) {
            CurrencyCode.SAR -> MultiCurrencyBalance(sar = r.amount)
            CurrencyCode.USD -> MultiCurrencyBalance(usd = r.amount)
            CurrencyCode.YER -> MultiCurrencyBalance(yer = r.amount)
        }
    }
    val profitSummary = viewModel.computeProfitSummary(data, selectedScope)
    val activeProfitSar = profitSummary.netProfitSar

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Banner Header
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth(),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    BrandBlueDeep,
                                    BrandBlueStrong,
                                    BrandBlue
                                )
                            )
                        )
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color.White,
                                    border = BorderStroke(1.5.dp, BrandGold),
                                    shadowElevation = 2.dp,
                                    modifier = Modifier.size(56.dp)
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.alfonini_logo_mark),
                                        contentDescription = "شعار وكالة الفنيني",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(5.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = data.settings.agencyName,
                                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = AmiriFontFamily),
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "وخدمات الحج والعمرة • ${data.settings.branchName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.88f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "موسم ${data.settings.activeSeason}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = BrandGold
                                    )
                                }
                                SyncStatusBadge(
                                    isOnline = isOnline,
                                    pendingCount = pendingOutboxCount,
                                    onClick = { onNavigateToReports(3) }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusPill(
                                    text = "الدور: ${role.labelAr}",
                                    bgColor = BrandGold.copy(alpha = 0.25f),
                                    textColor = Color.White
                                )
                                if (role == UserRole.GENERAL_MANAGER) {
                                    Surface(
                                        onClick = { onNavigateToReports(4) },
                                        shape = RoundedCornerShape(999.dp),
                                        color = Color.White.copy(alpha = 0.22f),
                                        modifier = Modifier.minimumInteractiveComponentSize().heightIn(min = 32.dp).testTag("home_users_chip")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Filled.ManageAccounts, contentDescription = "المستخدمون والأدوار", tint = BrandGold, modifier = Modifier.size(14.dp))
                                            Text("المستخدمون (${data.staffUsers.size})", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                        }
                                    }
                                } else {
                                    StatusPill(
                                        text = "صرف الدولار: ${formatMoney(data.activeRate.usdToSar)} ر.س",
                                        bgColor = Color.White.copy(alpha = 0.18f),
                                        textColor = Color.White
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .background(BrandGold)
                        )
                    }
                }
            }
        }

        // Strict Account Separation Switcher
        item {
            AccountScopeSwitcher(
                selectedScope = selectedScope,
                userRole = role,
                onSelect = { viewModel.setScope(it, role) }
            )
        }

        // Independent Multi-Currency Collected & Outstanding Cards
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    MultiCurrencyGrid(
                        title = "إجمالي المقبوضات (${selectedScope.labelAr}) — عملات مستقلة",
                        balance = totalCollected,
                        positiveColor = CreditEmerald
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MultiCurrencyGrid(
                        title = "المبالغ المتبقية المستحقة — عملات مستقلة",
                        balance = totalOutstanding,
                        positiveColor = DebitCrimson
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BrandGoldContainer,
                        border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "صافي الأرباح المقدرة (مقومة بالريال السعودي)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OnBrandGoldContainer
                                )
                                Text(
                                    text = "بعد خصم المصروفات التشغيلية (${formatMoney(profitSummary.operatingExpensesSar, CurrencyCode.SAR)}) واستبعاد الحوالة",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OnBrandGoldContainer.copy(alpha = 0.78f)
                                )
                            }
                            Text(
                                text = formatMoney(activeProfitSar, CurrencyCode.SAR),
                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                color = OnBrandGoldContainer,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Quick Actions Grid
        item {
            Text(
                text = "إجراءات تشغيلية سريعة",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickActionTile(
                    icon = Icons.Filled.PersonAdd,
                    label = "تسجيل حاج",
                    color = BrandBlueStrong,
                    tag = "quick_add_pilgrim",
                    onClick = { onNavigateToPilgrims(0) },
                    modifier = Modifier.weight(1f)
                )
                QuickActionTile(
                    icon = Icons.Filled.Groups,
                    label = "حجز جماعي",
                    color = BrandGoldDeep,
                    tag = "quick_group_booking",
                    onClick = { onNavigateToPilgrims(2) },
                    modifier = Modifier.weight(1f)
                )
                QuickActionTile(
                    icon = Icons.Filled.Receipt,
                    label = "سند قبض",
                    color = CreditEmerald,
                    tag = "quick_receipt",
                    onClick = { onNavigateToFinance(0) },
                    modifier = Modifier.weight(1f)
                )
                QuickActionTile(
                    icon = Icons.Filled.FlightTakeoff,
                    label = "معاملة عامة",
                    color = SlateNavy,
                    tag = "quick_general_booking",
                    onClick = { onNavigateToOperations(0) },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                onClick = onNavigateToHoney,
                shape = RoundedCornerShape(16.dp),
                color = BrandGoldContainer,
                border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.85f)),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("home_honey_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier.size(40.dp).background(BrandGoldDeep, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Storefront, contentDescription = "متجر العسل", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("قسم متجر العسل والأصناف (مستقل)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = OnBrandGoldContainer)
                        Text("مبيعات، مشتريات مع الفاقد، وحدات وزن/قطعة، ومتوسط تكلفة مرجح", style = MaterialTheme.typography.labelSmall, color = OnBrandGoldContainer.copy(alpha = 0.82f))
                    }
                    Icon(Icons.Filled.ArrowBack, contentDescription = null, tint = OnBrandGoldContainer)
                }
            }
        }

        // Eligibility & Operational Alerts
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MiniStatCard(
                    title = "إجمالي الحجاج",
                    value = "${summary.totalPilgrims}",
                    subtitle = "محجوز: ${summary.bookedPilgrims}",
                    accent = BrandBlueStrong,
                    onClick = { onNavigateToPilgrims(0) },
                    modifier = Modifier.weight(1f)
                )
                MiniStatCard(
                    title = "مخالفو الشروط",
                    value = "${summary.ineligibleCount}",
                    subtitle = "العمر/الجواز",
                    accent = if (summary.ineligibleCount > 0) DebitCrimson else CreditEmerald,
                    onClick = { onNavigateToPilgrims(0) },
                    modifier = Modifier.weight(1f)
                )
                MiniStatCard(
                    title = "اكتمال الوثائق",
                    value = "${summary.docsCompletionPercent}%",
                    subtitle = "${summary.docsCompleteCount} مكتمل",
                    accent = BrandGoldDeep,
                    onClick = { onNavigateToReports(2) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Recent Receipts Section
        item {
            SectionActionHeader(
                title = "أحدث سندات القبض",
                subtitle = "اضغط على أي سند لطباعة الكليشة الرسمية",
                actionLabel = "إدارة السندات",
                onAction = { onNavigateToFinance(0) }
            )
        }

        if (receiptsInScope.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "لا توجد سندات قبض بعد",
                    tip = "ابدأ بإصدار أول سند قبض موزع للحجاج أو العملاء مع دعم الطباعة الرسمية.",
                    icon = Icons.Outlined.ReceiptLong,
                    actionLabel = "إصدار سند قبض",
                    onAction = { onNavigateToFinance(0) }
                )
            }
        } else {
            items(receiptsInScope.take(5), key = { it.id }) { receipt ->
                val cur = safeEnum(receipt.currency, CurrencyCode.SAR)
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            AgencyPrintHelper.printOfficialReceipt(
                                context = context,
                                settings = data.settings,
                                receipt = receipt,
                                meta = AgencyPrintHelper.resolveReceiptMeta(data, receipt)
                            )
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .background(CreditEmeraldBg, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Receipt, contentDescription = null, tint = CreditEmerald)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${receipt.receiptNumber} • ${receipt.payerName}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${receipt.receiptDate} • ${safeEnum(receipt.paymentMethod, PaymentMethod.CASH).labelAr} • ${receipt.bankName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = formatMoney(receipt.amount, cur),
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                color = CreditEmerald,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "طباعة",
                                style = MaterialTheme.typography.labelSmall,
                                color = BrandBlueStrong
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    color: Color,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .heightIn(min = 84.dp)
            .testTag(tag)
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(color.copy(alpha = 0.12f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MiniStatCard(
    title: String,
    value: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(text = title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                color = accent,
                fontWeight = FontWeight.Bold
            )
            Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
