package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.*
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.viewmodel.AgencyDataSnapshot
import com.example.viewmodel.AgencyViewModel

private val AGENCY_BRANCHES = listOf(
    "المركز الرئيسي - إب",
    "الفرع - مأرب",
    "جميع الفروع"
)

@Composable
fun StaffManagementTab(
    data: AgencyDataSnapshot,
    viewModel: AgencyViewModel
) {
    val context = LocalContext.current
    val isManager = viewModel.isManagerSession(data)

    if (!isManager) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, DebitCrimson.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .background(DebitCrimson.copy(alpha = 0.12f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.AdminPanelSettings,
                            contentDescription = null,
                            tint = DebitCrimson,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Text(
                        text = "صلاحية المدير العام فقط",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "إدارة حسابات المستخدمين وتحديد الأدوار وإعداد كلمات المرور متاحة للمدير العام لوكالة الفنيني فقط.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        return
    }

    var searchQuery by remember { mutableStateOf("") }
    var editingStaff by remember { mutableStateOf<StaffUser?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<StaffUser?>(null) }

    val filtered = remember(data.staffUsers, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) data.staffUsers
        else data.staffUsers.filter { s ->
            s.displayName.lowercase().contains(q) ||
                s.loginId.lowercase().contains(q) ||
                s.branch.lowercase().contains(q) ||
                safeEnum(s.role, UserRole.ACCOUNTANT).labelAr.contains(q)
        }
    }

    val totalCount = data.staffUsers.size
    val activeCount = data.staffUsers.count { it.active }
    val disabledCount = totalCount - activeCount
    val managerCount = data.staffUsers.count { it.role == UserRole.GENERAL_MANAGER.name && it.active }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionActionHeader(
                title = "المستخدمون والأدوار والصلاحيات",
                subtitle = "إضافة الموظفين باسم مستخدم أو بريد إلكتروني مع كلمات مرور يحددها المدير العام",
                actionLabel = "إضافة مستخدم",
                onAction = {
                    editingStaff = null
                    showEditor = true
                },
                onPrint = {
                    AgencyPrintHelper.printTableReport(
                        context = context,
                        settings = data.settings,
                        title = "كشف المستخدمين والأدوار المعتمدة",
                        subtitle = "وكالة الفنيني للسفريات والسياحة • يُحظر إظهار كلمات المرور في التقارير المطبوعة",
                        headers = listOf("الاسم الكامل", "معرف الدخول", "النوع", "الدور", "الفرع", "الحالة"),
                        rows = data.staffUsers.map { s ->
                            listOf(
                                s.displayName,
                                s.loginId,
                                safeEnum(s.loginType, StaffLoginType.USERNAME).labelAr,
                                safeEnum(s.role, UserRole.ACCOUNTANT).labelAr,
                                s.branch.ifBlank { "المركز الرئيسي" },
                                if (s.active) "نشط" else "معطّل"
                            )
                        },
                        summaryLines = listOf(
                            "إجمالي الحسابات: $totalCount | النشطون: $activeCount | المعطلون: $disabledCount"
                        )
                    )
                }
            )
        }

        // Security & Admin-Only Policy Banner
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = BrandGoldContainer),
                border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.75f))
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.LockPerson,
                        contentDescription = null,
                        tint = OnBrandGoldContainer,
                        modifier = Modifier.size(26.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "التسجيل الذاتي مغلق تماماً",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = OnBrandGoldContainer
                        )
                        Text(
                            text = "تُحفظ كلمات المرور مشفرة بتقنية التمليح والتجزئة ولا يمكن استرجاعها نصياً — يمكنك إعادة تعيينها في أي وقت.",
                            style = MaterialTheme.typography.labelSmall,
                            color = OnBrandGoldContainer.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }

        // Summary Stats Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StaffStatChip("الإجمالي", "$totalCount", BrandBlueStrong, Modifier.weight(1f))
                StaffStatChip("النشطون", "$activeCount", CreditEmerald, Modifier.weight(1f))
                StaffStatChip("المعطلون", "$disabledCount", DebitCrimson, Modifier.weight(1f))
                StaffStatChip("المدراء", "$managerCount", BrandGoldDeep, Modifier.weight(1f))
            }
        }

        // Search Bar
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text("بحث بالاسم أو اسم المستخدم أو البريد أو الدور...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Clear, contentDescription = "مسح البحث")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("staff_search_input")
            )
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    title = if (data.staffUsers.isEmpty()) "لا يوجد مستخدمون مضافون بعد" else "لا توجد نتائج مطابقة للبحث",
                    tip = if (data.staffUsers.isEmpty()) {
                        "أضف المحاسبين وموظفي عمليات الحج عبر اسم مستخدم أو بريد إلكتروني مع تحديد أدوارهم وكلمات مرورهم."
                    } else {
                        "جرّب البحث باسم آخر أو امسح عبارة البحث."
                    },
                    icon = Icons.Filled.ManageAccounts,
                    actionLabel = if (data.staffUsers.isEmpty()) "إضافة أول مستخدم" else null,
                    onAction = if (data.staffUsers.isEmpty()) {
                        { editingStaff = null; showEditor = true }
                    } else null
                )
            }
        } else {
            items(filtered, key = { it.id }) { staff ->
                val role = safeEnum(staff.role, UserRole.ACCOUNTANT)
                val loginType = safeEnum(staff.loginType, StaffLoginType.USERNAME)
                val accent = when (role) {
                    UserRole.GENERAL_MANAGER -> BrandGoldDeep
                    UserRole.ACCOUNTANT -> BrandBlueStrong
                    UserRole.HAJJ_OPS -> CreditEmerald
                }
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        1.dp,
                        if (staff.active) MaterialTheme.colorScheme.outlineVariant else DebitCrimson.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .background(accent.copy(alpha = 0.14f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = staff.displayName.trim().take(1).ifBlank { "م" },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = accent
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = staff.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (loginType == StaffLoginType.EMAIL) Icons.Filled.Email else Icons.Filled.AlternateEmail,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = staff.loginId,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "${staff.branch.ifBlank { "المركز الرئيسي - إب" }} • ${loginType.labelAr}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                StatusPill(
                                    text = role.labelAr,
                                    bgColor = accent.copy(alpha = 0.14f),
                                    textColor = accent
                                )
                                StatusPill(
                                    text = if (staff.active) "نشط" else "معطّل",
                                    bgColor = if (staff.active) CreditEmeraldBg else DebitCrimson.copy(alpha = 0.12f),
                                    textColor = if (staff.active) CreditEmerald else DebitCrimson
                                )
                            }
                        }

                        if (staff.notes.isNotBlank()) {
                            Text(
                                text = staff.notes,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    editingStaff = staff
                                    showEditor = true
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("edit_staff_${staff.id}")
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("تعديل / كلمة مرور", maxLines = 1)
                            }

                            OutlinedButton(
                                onClick = { viewModel.toggleStaffActive(data, staff, !staff.active) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("toggle_staff_${staff.id}")
                            ) {
                                Icon(
                                    imageVector = if (staff.active) Icons.Filled.Block else Icons.Filled.CheckCircle,
                                    contentDescription = if (staff.active) "تعطيل الحساب" else "تفعيل الحساب",
                                    tint = if (staff.active) WarningAmber else CreditEmerald,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (staff.active) "تعطيل" else "تفعيل")
                            }

                            IconButton(
                                onClick = { pendingDelete = staff },
                                modifier = Modifier.testTag("delete_staff_${staff.id}")
                            ) {
                                Icon(
                                    Icons.Filled.DeleteOutline,
                                    contentDescription = "حذف المستخدم",
                                    tint = DebitCrimson
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }

    if (showEditor) {
        StaffUserEditorDialog(
            existing = editingStaff,
            onDismiss = { showEditor = false },
            onSave = { staff, rawPassword ->
                viewModel.saveStaffUser(data, staff, rawPassword) {
                    showEditor = false
                }
            }
        )
    }

    pendingDelete?.let { staff ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            icon = { Icon(Icons.Filled.Warning, contentDescription = null, tint = DebitCrimson) },
            title = { Text("تأكيد حذف المستخدم") },
            text = { Text("هل أنت متأكد من حذف حساب (${staff.displayName})؟ لن يتمكن بعد الحذف من الدخول للنظام.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteStaffUser(data, staff) { pendingDelete = null }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DebitCrimson),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("حذف نهائي") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("إلغاء")
                }
            }
        )
    }
}

@Composable
private fun StaffStatChip(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun StaffUserEditorDialog(
    existing: StaffUser?,
    onDismiss: () -> Unit,
    onSave: (StaffUser, String?) -> Unit
) {
    val isEdit = existing != null
    var displayName by remember(existing) { mutableStateOf(existing?.displayName.orEmpty()) }
    var loginType by remember(existing) {
        mutableStateOf(safeEnum(existing?.loginType.orEmpty(), StaffLoginType.USERNAME))
    }
    var loginId by remember(existing) { mutableStateOf(existing?.loginId.orEmpty()) }
    var role by remember(existing) {
        mutableStateOf(safeEnum(existing?.role.orEmpty(), UserRole.ACCOUNTANT))
    }
    var branch by remember(existing) {
        mutableStateOf(existing?.branch?.ifBlank { AGENCY_BRANCHES.first() } ?: AGENCY_BRANCHES.first())
    }
    var rawPassword by remember(existing) { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var active by remember(existing) { mutableStateOf(existing?.active ?: true) }
    var notes by remember(existing) { mutableStateOf(existing?.notes.orEmpty()) }
    var localError by remember { mutableStateOf<String?>(null) }

    val roleDescription = when (role) {
        UserRole.GENERAL_MANAGER -> "صلاحية كاملة: جميع الحسابات، عرض الكل، إدارة المستخدمين والإعدادات."
        UserRole.ACCOUNTANT -> "المالية وسندات القبض والوكلاء والعملاء والمصروفات وجهات الإصدار."
        UserRole.HAJJ_OPS -> "ملفات الحجاج، الجوازات، التحقق من الشروط، التسكين والحجز الجماعي."
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isEdit) "تعديل مستخدم / إعادة تعيين كلمة المرور" else "إضافة مستخدم جديد",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AppTextField(
                    value = displayName,
                    onValueChange = { displayName = it; localError = null },
                    label = "الاسم الكامل للموظف *",
                    modifier = Modifier.testTag("staff_name_input")
                )

                Text(
                    text = "نوع معرف الدخول",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StaffLoginType.entries.forEach { t ->
                        FilterChip(
                            selected = loginType == t,
                            onClick = { loginType = t; localError = null },
                            label = { Text(t.labelAr) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        )
                    }
                }

                AppTextField(
                    value = loginId,
                    onValueChange = { input ->
                        loginId = input
                        if (input.contains('@')) loginType = StaffLoginType.EMAIL
                        localError = null
                    },
                    label = if (loginType == StaffLoginType.EMAIL) "البريد الإلكتروني *" else "اسم المستخدم (مثال: ahmed_acc) *",
                    keyboardType = if (loginType == StaffLoginType.EMAIL) KeyboardType.Email else KeyboardType.Ascii,
                    modifier = Modifier.testTag("staff_login_input")
                )

                SelectorDropdown(
                    label = "الدور والصلاحية",
                    selectedLabel = role.labelAr,
                    items = UserRole.entries,
                    itemLabel = { it.labelAr },
                    onSelect = { role = it }
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BrandBlueContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = roleDescription,
                        style = MaterialTheme.typography.labelSmall,
                        color = OnBrandBlueContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                SelectorDropdown(
                    label = "الفرع",
                    selectedLabel = branch,
                    items = AGENCY_BRANCHES,
                    itemLabel = { it },
                    onSelect = { branch = it }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = rawPassword,
                        onValueChange = { rawPassword = it; localError = null },
                        label = {
                            Text(if (isEdit) "كلمة مرور جديدة (اختياري)" else "كلمة المرور (6 أحرف فأكثر) *")
                        },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (showPassword) "إخفاء كلمة المرور" else "إظهار كلمة المرور"
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("staff_password_input")
                    )
                    FilledTonalButton(
                        onClick = {
                            rawPassword = PasswordHasher.generateTemporaryPassword(10)
                            showPassword = true
                            localError = null
                        },
                        modifier = Modifier.heightIn(min = 56.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Text("توليد")
                    }
                }

                if (isEdit) {
                    Text(
                        text = "اترك خانة كلمة المرور فارغة للإبقاء على كلمة المرور الحالية.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("الحساب نشط ويسمح بالدخول", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = active, onCheckedChange = { active = it })
                }

                AppTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = "ملاحظات إدارية (اختياري)",
                    singleLine = false
                )

                if (localError != null) {
                    Text(
                        text = localError!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = DebitCrimson,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = displayName.trim()
                    val cleanLogin = loginId.trim().lowercase()
                    val pw = rawPassword.trim()
                    when {
                        cleanName.isBlank() -> localError = "الاسم الكامل مطلوب."
                        cleanLogin.length < 3 || cleanLogin.contains(' ') ->
                            localError = "أدخل اسم مستخدم أو بريد إلكتروني صحيح بدون مسافات."
                        !isEdit && pw.length < 6 -> localError = "كلمة المرور يجب أن تكون 6 أحرف على الأقل."
                        isEdit && pw.isNotEmpty() && pw.length < 6 ->
                            localError = "كلمة المرور الجديدة يجب أن تكون 6 أحرف على الأقل."
                        else -> {
                            val updated = (existing ?: StaffUser()).copy(
                                displayName = cleanName,
                                loginId = cleanLogin,
                                loginType = if (cleanLogin.contains('@')) StaffLoginType.EMAIL.name else StaffLoginType.USERNAME.name,
                                role = role.name,
                                branch = branch,
                                active = active,
                                notes = notes.trim()
                            )
                            onSave(updated, pw.ifEmpty { null })
                        }
                    }
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("save_staff_button")
            ) {
                Text(if (isEdit) "حفظ التعديلات" else "إنشاء الحساب")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("إلغاء")
            }
        }
    )
}
