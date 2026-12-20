package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AgentFollowUpRow(
    val agent: Agent,
    val customerCount: Int,
    val bookingCount: Int,
    val totalBooked: MultiCurrencyBalance,
    val totalPaid: MultiCurrencyBalance,
    val totalDiscount: MultiCurrencyBalance,
    val remaining: MultiCurrencyBalance,
    val surplusCredit: MultiCurrencyBalance
)

data class CustomerStatementRow(
    val customer: Customer,
    val totalBooked: MultiCurrencyBalance,
    val totalPaid: MultiCurrencyBalance,
    val totalDiscount: MultiCurrencyBalance,
    val remaining: MultiCurrencyBalance
)

data class OutstandingRow(
    val id: String,
    val title: String,
    val subtitle: String,
    val scope: AccountScope,
    val agentName: String,
    val seasonOrType: String,
    val currency: CurrencyCode,
    val total: Double,
    val discount: Double,
    val paid: Double,
    val remaining: Double,
    val bookingDate: String
)

data class ProfitRow(
    val id: String,
    val title: String,
    val scope: AccountScope,
    val date: String,
    val saleLabel: String,
    val costLabel: String,
    val profitSar: Double
)

data class ProfitSummary(
    val rows: List<ProfitRow>,
    val grossProfitSar: Double,
    val operatingExpensesSar: Double,
    val netProfitSar: Double,
    val expenseCount: Int
)

data class StatementLedgerRow(
    val date: String,
    val type: String,
    val description: String,
    val debitSar: Double = 0.0,
    val creditSar: Double = 0.0,
    val debitUsd: Double = 0.0,
    val creditUsd: Double = 0.0,
    val debitYer: Double = 0.0,
    val creditYer: Double = 0.0
)

data class HajjSummaryStats(
    val totalPilgrims: Int,
    val bookedPilgrims: Int,
    val eligibleCount: Int,
    val ineligibleCount: Int,
    val docsCompleteCount: Int,
    val docsCompletionPercent: Int,
    val airCount: Int,
    val airExternalCount: Int,
    val landCount: Int,
    val byIssuer: List<Pair<String, Int>>,
    val unassignedIssuerCount: Int
)

data class BankBalanceSummary(
    val bank: BankAccount,
    val netSar: Double,
    val netUsd: Double,
    val netYer: Double,
    val entryCount: Int
)

data class AgencyDataSnapshot(
    val settings: AgencySettings = AgencySettings(),
    val exchangeRates: List<ExchangeRate> = emptyList(),
    val tariffs: List<SeasonTariff> = emptyList(),
    val agents: List<Agent> = emptyList(),
    val customers: List<Customer> = emptyList(),
    val pilgrims: List<Pilgrim> = emptyList(),
    val hajjBookings: List<HajjBooking> = emptyList(),
    val rooms: List<RoomAssignment> = emptyList(),
    val generalBookings: List<GeneralBooking> = emptyList(),
    val receipts: List<Receipt> = emptyList(),
    val issuers: List<Issuer> = emptyList(),
    val banks: List<BankAccount> = emptyList(),
    val bankEntries: List<BankEntry> = emptyList(),
    val expenses: List<Expense> = emptyList(),
    val staffUsers: List<StaffUser> = emptyList()
) {
    val activeRate: ExchangeRate
        get() = exchangeRates.maxByOrNull { it.effectiveDate } ?: ExchangeRate()
}

class AgencyViewModel(
    private val repository: AgencyRepository,
    val outboxStore: OfflineOutboxStore,
    private val currentUserId: String
) : ViewModel() {

    private val _selectedScope = MutableStateFlow(DashboardScope.HAJJ)
    val selectedScope: StateFlow<DashboardScope> = _selectedScope.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _lastIssuedReceipt = MutableStateFlow<Receipt?>(null)
    val lastIssuedReceipt: StateFlow<Receipt?> = _lastIssuedReceipt.asStateFlow()

    private val _activeStaffSession = MutableStateFlow<StaffSession?>(null)
    val activeStaffSession: StateFlow<StaffSession?> = _activeStaffSession.asStateFlow()

    private val _isSessionLocked = MutableStateFlow(false)
    val isSessionLocked: StateFlow<Boolean> = _isSessionLocked.asStateFlow()

    val isOnline: StateFlow<Boolean> = outboxStore.isOnline
    val outboxItems: StateFlow<List<OutboxItem>> = outboxStore.items

    init {
        viewModelScope.launch {
            repository.ensureAgencyDefaults(currentUserId)
                .onFailure { _feedbackMessage.value = it.localizedMessage ?: "تعذر تهيئة الإعدادات الأساسية." }
        }
        // Automatically mark queued outbox items synced when connectivity is restored
        viewModelScope.launch {
            outboxStore.isOnline.collect { online ->
                if (online) {
                    outboxStore.markAllPendingSynced()
                }
            }
        }
    }

    private fun <T> safeListFlow(flow: Flow<List<T>>, fallback: List<T> = emptyList()): Flow<List<T>> =
        flow.catch { error ->
            val fsError = unwrapFirestoreError(error)
            if (fsError == null && error is CancellationException) throw error
            _feedbackMessage.value = (fsError ?: error).message ?: "تعذر تحديث البيانات."
            emit(fallback)
        }

    private val groupA = combine(
        safeListFlow(repository.observeSettings(currentUserId)),
        safeListFlow(repository.observeExchangeRates(currentUserId)),
        safeListFlow(repository.observeTariffs(currentUserId)),
        safeListFlow(repository.observeAgents(currentUserId)),
        safeListFlow(repository.observeCustomers(currentUserId))
    ) { settings, rates, tariffs, agents, customers ->
        listOf(settings, rates, tariffs, agents, customers)
    }

    private val groupB = combine(
        safeListFlow(repository.observePilgrims(currentUserId)),
        safeListFlow(repository.observeHajjBookings(currentUserId)),
        safeListFlow(repository.observeRooms(currentUserId)),
        safeListFlow(repository.observeGeneralBookings(currentUserId)),
        safeListFlow(repository.observeReceipts(currentUserId))
    ) { pilgrims, hajj, rooms, general, receipts ->
        listOf(pilgrims, hajj, rooms, general, receipts)
    }

    private val groupC = combine(
        safeListFlow(repository.observeIssuers(currentUserId)),
        safeListFlow(repository.observeBanks(currentUserId)),
        safeListFlow(repository.observeBankEntries(currentUserId)),
        safeListFlow(repository.observeExpenses(currentUserId)),
        safeListFlow(repository.observeStaffUsers(currentUserId))
    ) { issuers, banks, entries, expenses, staff ->
        listOf(issuers, banks, entries, expenses, staff)
    }

    @Suppress("UNCHECKED_CAST")
    val uiState: StateFlow<UiState<AgencyDataSnapshot>> =
        combine(groupA, groupB, groupC, _activeStaffSession) { a, b, c, session ->
            val settingsList = a[0] as List<AgencySettings>
            val snapshot = AgencyDataSnapshot(
                settings = settingsList.firstOrNull() ?: AgencySettings(),
                exchangeRates = (a[1] as List<ExchangeRate>).sortedByDescending { it.effectiveDate },
                tariffs = a[2] as List<SeasonTariff>,
                agents = (a[3] as List<Agent>).sortedBy { it.name },
                customers = (a[4] as List<Customer>).sortedBy { it.name },
                pilgrims = (b[0] as List<Pilgrim>).sortedBy { it.fullName },
                hajjBookings = (b[1] as List<HajjBooking>).sortedByDescending { it.bookingDate },
                rooms = (b[2] as List<RoomAssignment>).sortedWith(compareBy({ it.city }, { it.hotelName }, { it.roomNumber })),
                generalBookings = (b[3] as List<GeneralBooking>).sortedByDescending { it.bookingDate },
                receipts = (b[4] as List<Receipt>).sortedByDescending { it.receiptDate },
                issuers = (c[0] as List<Issuer>).sortedBy { it.name },
                banks = (c[1] as List<BankAccount>).sortedBy { it.name },
                bankEntries = (c[2] as List<BankEntry>).sortedByDescending { it.entryDate },
                expenses = (c[3] as List<Expense>).sortedByDescending { it.expenseDate },
                staffUsers = (c[4] as List<StaffUser>).sortedWith(compareByDescending<StaffUser> { it.active }.thenBy { it.displayName })
            )
            // Enforce role separation: only General Manager can view ALL combined scope
            val role = session?.role ?: safeEnum(snapshot.settings.userRole, UserRole.GENERAL_MANAGER)
            if (role != UserRole.GENERAL_MANAGER && _selectedScope.value == DashboardScope.ALL) {
                _selectedScope.value = DashboardScope.HAJJ
            }
            UiState.Success(snapshot) as UiState<AgencyDataSnapshot>
        }
            .catch { error ->
                val fsError = unwrapFirestoreError(error)
                if (fsError == null && error is CancellationException) throw error
                emit(UiState.Error((fsError ?: error).message ?: "حدث خطأ في الاتصال بقاعدة البيانات."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    fun setScope(scope: DashboardScope, role: UserRole) {
        if (scope == DashboardScope.ALL && role != UserRole.GENERAL_MANAGER) {
            _feedbackMessage.value = "عرض الكل متاح للمدير العام فقط."
            return
        }
        _selectedScope.value = scope
    }

    fun clearFeedback() { _feedbackMessage.value = null }
    fun clearLastIssuedReceipt() { _lastIssuedReceipt.value = null }

    fun effectiveRole(data: AgencyDataSnapshot): UserRole =
        _activeStaffSession.value?.role ?: safeEnum(data.settings.userRole, UserRole.GENERAL_MANAGER)

    fun isManagerSession(data: AgencyDataSnapshot): Boolean =
        effectiveRole(data) == UserRole.GENERAL_MANAGER

    fun lockSessionForStaffSwitch() {
        _isSessionLocked.value = true
    }

    fun unlockAsOwnerSession(ownerEmail: String) {
        _activeStaffSession.value = StaffSession(
            staffId = "owner",
            displayName = "المدير العام (مالك الحساب)",
            loginId = ownerEmail.ifBlank { "owner" },
            role = UserRole.GENERAL_MANAGER,
            branch = "جميع الفروع",
            isOwnerGoogleSession = true
        )
        _isSessionLocked.value = false
        _feedbackMessage.value = "تم الدخول بصلاحية المدير العام."
    }

    fun loginWithStaffCredentials(
        data: AgencyDataSnapshot,
        rawLoginId: String,
        rawPassword: String,
        onError: (String) -> Unit
    ) {
        val cleanLogin = rawLoginId.trim().lowercase()
        val password = rawPassword.trim()
        if (cleanLogin.isBlank() || password.isBlank()) {
            onError("يرجى إدخال اسم المستخدم/البريد الإلكتروني وكلمة المرور.")
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val match = data.staffUsers.firstOrNull { it.loginId.trim().lowercase() == cleanLogin }
            val verified = if (match != null && match.active) {
                withContext(Dispatchers.Default) { PasswordHasher.verify(password, match.passwordHash) }
            } else {
                false
            }
            _isBusy.value = false
            when {
                match == null -> onError("بيانات الدخول غير صحيحة. الحسابات تُنشأ بواسطة المدير العام فقط.")
                !match.active -> onError("هذا الحساب معطّل حالياً من قبل المدير العام.")
                !verified -> onError("كلمة المرور غير صحيحة.")
                else -> {
                    val assignedRole = safeEnum(match.role, UserRole.ACCOUNTANT)
                    _activeStaffSession.value = StaffSession(
                        staffId = match.id,
                        displayName = match.displayName,
                        loginId = match.loginId,
                        role = assignedRole,
                        branch = match.branch.ifBlank { "المركز الرئيسي - إب" },
                        isOwnerGoogleSession = false
                    )
                    if (assignedRole != UserRole.GENERAL_MANAGER && _selectedScope.value == DashboardScope.ALL) {
                        _selectedScope.value = DashboardScope.HAJJ
                    }
                    _isSessionLocked.value = false
                    _feedbackMessage.value = "مرحباً ${match.displayName} (${assignedRole.labelAr})."
                }
            }
        }
    }

    fun saveStaffUser(
        data: AgencyDataSnapshot,
        staff: StaffUser,
        rawPassword: String?,
        onSuccess: () -> Unit = {}
    ) {
        if (!isManagerSession(data)) {
            _feedbackMessage.value = "إضافة وتعديل المستخدمين مقتصر على المدير العام فقط."
            return
        }
        launchAction(
            if (staff.id.isBlank()) "تم إضافة المستخدم بنجاح" else "تم تحديث بيانات المستخدم بنجاح",
            onSuccess
        ) {
            repository.saveStaffUser(staff, rawPassword, data.staffUsers)
        }
    }

    fun toggleStaffActive(data: AgencyDataSnapshot, staff: StaffUser, active: Boolean) {
        if (!isManagerSession(data)) {
            _feedbackMessage.value = "تعديل حالة المستخدم مقتصر على المدير العام فقط."
            return
        }
        launchAction(if (active) "تم تفعيل حساب ${staff.displayName}" else "تم تعطيل حساب ${staff.displayName}") {
            repository.toggleStaffActive(staff, active)
        }
    }

    fun deleteStaffUser(data: AgencyDataSnapshot, staff: StaffUser, onSuccess: () -> Unit = {}) {
        if (!isManagerSession(data)) {
            _feedbackMessage.value = "حذف المستخدمين مقتصر على المدير العام فقط."
            return
        }
        launchAction("تم حذف حساب ${staff.displayName}", onSuccess) {
            repository.deleteStaffUser(staff.id)
        }
    }

    // --- COMPUTED ACCOUNTING & REPORT VIEWS ---

    fun unbookedPilgrimsForSeason(data: AgencyDataSnapshot, season: String = data.settings.activeSeason): List<Pilgrim> {
        val bookedIds = data.hajjBookings
            .filter { it.season == season && it.status == BookingStatus.ACTIVE.name }
            .map { it.pilgrimId }
            .toSet()
        return data.pilgrims.filter { it.id !in bookedIds }
    }

    fun computeAgentFollowUps(data: AgencyDataSnapshot, scope: DashboardScope): List<AgentFollowUpRow> {
        return data.agents.map { agent ->
            val custCount = data.customers.count { it.agentId == agent.id }
            var booked = MultiCurrencyBalance()
            var paid = MultiCurrencyBalance()
            var disc = MultiCurrencyBalance()
            var count = 0

            if (scope == DashboardScope.HAJJ || scope == DashboardScope.ALL) {
                data.hajjBookings.filter { it.agentId == agent.id && it.status == BookingStatus.ACTIVE.name }.forEach { hb ->
                    count++
                    booked += addToCurrency(safeEnum(hb.programCurrency, CurrencyCode.SAR), hb.programPrice)
                    disc += addToCurrency(safeEnum(hb.programCurrency, CurrencyCode.SAR), hb.discountAmount)
                    paid += addToCurrency(safeEnum(hb.programCurrency, CurrencyCode.SAR), hb.paidProgram)
                    booked += addToCurrency(safeEnum(hb.ticketCurrency, CurrencyCode.USD), hb.ticketPrice)
                    paid += addToCurrency(safeEnum(hb.ticketCurrency, CurrencyCode.USD), hb.paidTicket)
                }
            }
            if (scope == DashboardScope.GENERAL || scope == DashboardScope.ALL) {
                data.generalBookings.filter { it.agentId == agent.id && it.stage != BookingStage.CANCELLED.name }.forEach { gb ->
                    count++
                    val cur = safeEnum(gb.currency, CurrencyCode.SAR)
                    booked += addToCurrency(cur, gb.totalDebt() + gb.discountAmount)
                    disc += addToCurrency(cur, gb.discountAmount)
                    paid += addToCurrency(cur, gb.paidAmount)
                }
            }

            val opening = MultiCurrencyBalance(agent.openingSar, agent.openingUsd, agent.openingYer)
            val remaining = MultiCurrencyBalance(
                sar = calculateRemaining(booked.sar, disc.sar, paid.sar, opening.sar),
                usd = calculateRemaining(booked.usd, disc.usd, paid.usd, opening.usd),
                yer = calculateRemaining(booked.yer, disc.yer, paid.yer, opening.yer)
            )
            AgentFollowUpRow(
                agent = agent,
                customerCount = custCount,
                bookingCount = count,
                totalBooked = booked,
                totalPaid = paid,
                totalDiscount = disc,
                remaining = remaining,
                surplusCredit = MultiCurrencyBalance(agent.creditSar, agent.creditUsd, agent.creditYer)
            )
        }
    }

    fun computeCustomerStatements(data: AgencyDataSnapshot, scope: DashboardScope): List<CustomerStatementRow> {
        return data.customers.map { customer ->
            var booked = MultiCurrencyBalance()
            var paid = MultiCurrencyBalance()
            var disc = MultiCurrencyBalance()

            if (scope == DashboardScope.HAJJ || scope == DashboardScope.ALL) {
                data.hajjBookings.filter { it.customerId == customer.id && it.status == BookingStatus.ACTIVE.name }.forEach { hb ->
                    booked += addToCurrency(safeEnum(hb.programCurrency, CurrencyCode.SAR), hb.programPrice)
                    disc += addToCurrency(safeEnum(hb.programCurrency, CurrencyCode.SAR), hb.discountAmount)
                    paid += addToCurrency(safeEnum(hb.programCurrency, CurrencyCode.SAR), hb.paidProgram)
                    booked += addToCurrency(safeEnum(hb.ticketCurrency, CurrencyCode.USD), hb.ticketPrice)
                    paid += addToCurrency(safeEnum(hb.ticketCurrency, CurrencyCode.USD), hb.paidTicket)
                }
            }
            if (scope == DashboardScope.GENERAL || scope == DashboardScope.ALL) {
                data.generalBookings.filter { it.customerId == customer.id && it.stage != BookingStage.CANCELLED.name }.forEach { gb ->
                    val cur = safeEnum(gb.currency, CurrencyCode.SAR)
                    booked += addToCurrency(cur, gb.totalDebt() + gb.discountAmount)
                    disc += addToCurrency(cur, gb.discountAmount)
                    paid += addToCurrency(cur, gb.paidAmount)
                }
            }

            val opening = MultiCurrencyBalance(customer.openingSar, customer.openingUsd, customer.openingYer)
            CustomerStatementRow(
                customer = customer,
                totalBooked = booked,
                totalPaid = paid,
                totalDiscount = disc,
                remaining = MultiCurrencyBalance(
                    sar = calculateRemaining(booked.sar, disc.sar, paid.sar, opening.sar),
                    usd = calculateRemaining(booked.usd, disc.usd, paid.usd, opening.usd),
                    yer = calculateRemaining(booked.yer, disc.yer, paid.yer, opening.yer)
                )
            )
        }
    }

    fun computeOutstandingRows(data: AgencyDataSnapshot, scope: DashboardScope): List<OutstandingRow> {
        val list = mutableListOf<OutstandingRow>()
        if (scope == DashboardScope.HAJJ || scope == DashboardScope.ALL) {
            data.hajjBookings.filter { it.status == BookingStatus.ACTIVE.name }.forEach { hb ->
                val pCur = safeEnum(hb.programCurrency, CurrencyCode.SAR)
                val pRem = hb.programRemaining()
                if (pRem > 0.01) {
                    list.add(
                        OutstandingRow(
                            id = "${hb.id}_prog",
                            title = "${hb.pilgrimName} (برنامج حج)",
                            subtitle = hb.customerName.ifBlank { hb.agentName.ifBlank { "مباشر" } },
                            scope = AccountScope.HAJJ,
                            agentName = hb.agentName,
                            seasonOrType = hb.season,
                            currency = pCur,
                            total = hb.programPrice,
                            discount = hb.discountAmount,
                            paid = hb.paidProgram,
                            remaining = pRem,
                            bookingDate = hb.bookingDate
                        )
                    )
                }
                val tCur = safeEnum(hb.ticketCurrency, CurrencyCode.USD)
                val tRem = hb.ticketRemaining()
                if (tRem > 0.01) {
                    list.add(
                        OutstandingRow(
                            id = "${hb.id}_tick",
                            title = "${hb.pilgrimName} (تذكرة طيران)",
                            subtitle = hb.customerName.ifBlank { hb.agentName.ifBlank { "مباشر" } },
                            scope = AccountScope.HAJJ,
                            agentName = hb.agentName,
                            seasonOrType = hb.season,
                            currency = tCur,
                            total = hb.ticketPrice,
                            discount = 0.0,
                            paid = hb.paidTicket,
                            remaining = tRem,
                            bookingDate = hb.bookingDate
                        )
                    )
                }
            }
        }
        if (scope == DashboardScope.GENERAL || scope == DashboardScope.ALL) {
            data.generalBookings.filter { it.stage != BookingStage.CANCELLED.name }.forEach { gb ->
                val rem = gb.remaining()
                if (rem > 0.01) {
                    val cur = safeEnum(gb.currency, CurrencyCode.SAR)
                    list.add(
                        OutstandingRow(
                            id = gb.id,
                            title = gb.title,
                            subtitle = gb.customerName.ifBlank { gb.agentName.ifBlank { "مباشر" } },
                            scope = AccountScope.GENERAL,
                            agentName = gb.agentName,
                            seasonOrType = safeEnum(gb.serviceType, GeneralServiceType.UMRAH).labelAr,
                            currency = cur,
                            total = gb.totalDebt() + gb.discountAmount,
                            discount = gb.discountAmount,
                            paid = gb.paidAmount,
                            remaining = rem,
                            bookingDate = gb.bookingDate
                        )
                    )
                }
            }
        }
        return list
    }

    fun computeProfitRows(data: AgencyDataSnapshot, scope: DashboardScope): List<ProfitRow> {
        val list = mutableListOf<ProfitRow>()
        val activeYer = data.activeRate.sarToYer
        if (scope == DashboardScope.HAJJ || scope == DashboardScope.ALL) {
            data.hajjBookings.filter { it.status == BookingStatus.ACTIVE.name }.forEach { hb ->
                val pCur = safeEnum(hb.programCurrency, CurrencyCode.SAR)
                val tCur = safeEnum(hb.ticketCurrency, CurrencyCode.USD)
                list.add(
                    ProfitRow(
                        id = hb.id,
                        title = "حاج: ${hb.pilgrimName}",
                        scope = AccountScope.HAJJ,
                        date = hb.bookingDate,
                        saleLabel = "${formatMoney(hb.programPrice - hb.discountAmount, pCur)} + ${formatMoney(hb.ticketPrice, tCur)}",
                        costLabel = "${formatMoney(hb.programCost, pCur)} + ${formatMoney(hb.ticketCost, tCur)}",
                        profitSar = hb.profitInSar(activeYer)
                    )
                )
            }
        }
        if (scope == DashboardScope.GENERAL || scope == DashboardScope.ALL) {
            data.generalBookings
                .filter { it.stage != BookingStage.CANCELLED.name && it.serviceType != GeneralServiceType.CASH_TRANSFER.name }
                .forEach { gb ->
                    val cur = safeEnum(gb.currency, CurrencyCode.SAR)
                    list.add(
                        ProfitRow(
                            id = gb.id,
                            title = "${safeEnum(gb.serviceType, GeneralServiceType.UMRAH).labelAr}: ${gb.title}",
                            scope = AccountScope.GENERAL,
                            date = gb.bookingDate,
                            saleLabel = formatMoney(gb.totalDebt(), cur),
                            costLabel = formatMoney(gb.costAmount * gb.travelerCount.coerceAtLeast(1L), cur),
                            profitSar = gb.profitInSar(activeYer)
                        )
                    )
                }
        }
        return list.sortedByDescending { it.date }
    }

    /** True Net Profit = Gross Booking Profit (SAR) minus Operating Expenses (SAR) in the same scope. */
    fun computeProfitSummary(data: AgencyDataSnapshot, scope: DashboardScope): ProfitSummary {
        val rows = computeProfitRows(data, scope)
        val gross = rows.sumOf { it.profitSar }
        val rate = data.activeRate
        val scopedExpenses = data.expenses.filter { exp ->
            scope == DashboardScope.ALL ||
                (scope == DashboardScope.HAJJ && exp.accountScope == AccountScope.HAJJ.name) ||
                (scope == DashboardScope.GENERAL && exp.accountScope == AccountScope.GENERAL.name)
        }
        val expSar = scopedExpenses.sumOf { exp ->
            val cur = safeEnum(exp.currency, CurrencyCode.SAR)
            convertCurrency(exp.amount, cur, CurrencyCode.SAR, rate)
        }
        return ProfitSummary(
            rows = rows,
            grossProfitSar = gross,
            operatingExpensesSar = expSar,
            netProfitSar = gross - expSar,
            expenseCount = scopedExpenses.size
        )
    }

    /** Detailed chronological ledger lines for a single Customer or Agent across multi-currency columns. */
    fun buildDetailedStatementRows(
        data: AgencyDataSnapshot,
        scope: DashboardScope,
        payerType: PayerType,
        entityId: String
    ): List<StatementLedgerRow> {
        val rows = mutableListOf<StatementLedgerRow>()
        val isMatchHajj: (HajjBooking) -> Boolean = { hb ->
            hb.status == BookingStatus.ACTIVE.name &&
                (if (payerType == PayerType.AGENT) hb.agentId == entityId else hb.customerId == entityId)
        }
        val isMatchGen: (GeneralBooking) -> Boolean = { gb ->
            gb.stage != BookingStage.CANCELLED.name &&
                (if (payerType == PayerType.AGENT) gb.agentId == entityId else gb.customerId == entityId)
        }

        if (scope == DashboardScope.HAJJ || scope == DashboardScope.ALL) {
            data.hajjBookings.filter(isMatchHajj).forEach { hb ->
                val pCur = safeEnum(hb.programCurrency, CurrencyCode.SAR)
                val tCur = safeEnum(hb.ticketCurrency, CurrencyCode.USD)
                val netProg = (hb.programPrice - hb.discountAmount).coerceAtLeast(0.0)
                if (netProg > 0.0) {
                    rows.add(
                        StatementLedgerRow(
                            date = hb.bookingDate,
                            type = "برنامج حج",
                            description = hb.pilgrimName,
                            debitSar = if (pCur == CurrencyCode.SAR) netProg else 0.0,
                            debitUsd = if (pCur == CurrencyCode.USD) netProg else 0.0,
                            debitYer = if (pCur == CurrencyCode.YER) netProg else 0.0
                        )
                    )
                }
                if (hb.ticketPrice > 0.0) {
                    rows.add(
                        StatementLedgerRow(
                            date = hb.bookingDate,
                            type = "تذكرة حج",
                            description = hb.pilgrimName,
                            debitSar = if (tCur == CurrencyCode.SAR) hb.ticketPrice else 0.0,
                            debitUsd = if (tCur == CurrencyCode.USD) hb.ticketPrice else 0.0,
                            debitYer = if (tCur == CurrencyCode.YER) hb.ticketPrice else 0.0
                        )
                    )
                }
            }
        }
        if (scope == DashboardScope.GENERAL || scope == DashboardScope.ALL) {
            data.generalBookings.filter(isMatchGen).forEach { gb ->
                val cur = safeEnum(gb.currency, CurrencyCode.SAR)
                val debt = gb.totalDebt()
                rows.add(
                    StatementLedgerRow(
                        date = gb.bookingDate,
                        type = safeEnum(gb.serviceType, GeneralServiceType.UMRAH).labelAr,
                        description = gb.title,
                        debitSar = if (cur == CurrencyCode.SAR) debt else 0.0,
                        debitUsd = if (cur == CurrencyCode.USD) debt else 0.0,
                        debitYer = if (cur == CurrencyCode.YER) debt else 0.0
                    )
                )
            }
        }
        data.receipts.filter { r ->
            r.payerType == payerType.name && r.payerId == entityId &&
                (scope == DashboardScope.ALL ||
                    (scope == DashboardScope.HAJJ && r.accountScope == AccountScope.HAJJ.name) ||
                    (scope == DashboardScope.GENERAL && r.accountScope == AccountScope.GENERAL.name))
        }.forEach { r ->
            val cur = safeEnum(r.currency, CurrencyCode.SAR)
            rows.add(
                StatementLedgerRow(
                    date = r.receiptDate,
                    type = "سند قبض ${r.receiptNumber}",
                    description = r.bankName.ifBlank { safeEnum(r.paymentMethod, PaymentMethod.CASH).labelAr },
                    creditSar = if (cur == CurrencyCode.SAR) r.amount else 0.0,
                    creditUsd = if (cur == CurrencyCode.USD) r.amount else 0.0,
                    creditYer = if (cur == CurrencyCode.YER) r.amount else 0.0
                )
            )
        }
        return rows.sortedBy { it.date }
    }

    fun computeHajjSummary(data: AgencyDataSnapshot): HajjSummaryStats {
        val pilgrims = data.pilgrims
        val activeBookedIds = data.hajjBookings
            .filter { it.season == data.settings.activeSeason && it.status == BookingStatus.ACTIVE.name }
            .map { it.pilgrimId }
            .toSet()
        val eligible = pilgrims.count { checkPilgrimEligibility(it.birthDate, it.passportExpiryDate).eligible }
        val complete = pilgrims.count { it.hasPassport && it.hasPhotos && it.hasFeesPaid }
        val percent = if (pilgrims.isEmpty()) 0 else (complete * 100) / pilgrims.size
        val issuerCounts = pilgrims
            .filter { it.issuerName.isNotBlank() }
            .groupingBy { it.issuerName }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }
        val unassigned = pilgrims.count { it.issuerName.isBlank() }

        return HajjSummaryStats(
            totalPilgrims = pilgrims.size,
            bookedPilgrims = activeBookedIds.size,
            eligibleCount = eligible,
            ineligibleCount = pilgrims.size - eligible,
            docsCompleteCount = complete,
            docsCompletionPercent = percent,
            airCount = pilgrims.count { it.travelMode == TravelMode.AIR.name },
            airExternalCount = pilgrims.count { it.travelMode == TravelMode.AIR_EXTERNAL.name },
            landCount = pilgrims.count { it.travelMode == TravelMode.LAND.name },
            byIssuer = issuerCounts,
            unassignedIssuerCount = unassigned
        )
    }

    fun computeBankBalances(data: AgencyDataSnapshot): List<BankBalanceSummary> {
        return data.banks.map { bank ->
            val entries = data.bankEntries.filter { it.bankId == bank.id }
            var sar = bank.openingSar
            var usd = bank.openingUsd
            var yer = bank.openingYer
            entries.forEach { e ->
                val sign = when (safeEnum(e.entryType, BankEntryType.INFLOW)) {
                    BankEntryType.INFLOW, BankEntryType.REFUND -> 1.0
                    BankEntryType.ISSUER_PAYOUT, BankEntryType.EXPENSE -> -1.0
                }
                when (safeEnum(e.currency, CurrencyCode.SAR)) {
                    CurrencyCode.SAR -> sar += sign * e.amount
                    CurrencyCode.USD -> usd += sign * e.amount
                    CurrencyCode.YER -> yer += sign * e.amount
                }
            }
            BankBalanceSummary(bank, sar, usd, yer, entries.size)
        }
    }

    /** Oldest-First allocation preview for agents or customers. */
    fun buildOldestFirstAllocations(
        data: AgencyDataSnapshot,
        scope: AccountScope,
        payerType: PayerType,
        payerId: String,
        paymentAmount: Double,
        paymentCurrency: CurrencyCode
    ): Pair<List<SplitAllocationInput>, Double> {
        var remainingCash = paymentAmount
        val rate = data.activeRate
        val result = mutableListOf<SplitAllocationInput>()

        if (scope == AccountScope.HAJJ) {
            val bookings = data.hajjBookings
                .filter {
                    it.status == BookingStatus.ACTIVE.name && when (payerType) {
                        PayerType.AGENT -> it.agentId == payerId
                        PayerType.CUSTOMER -> it.customerId == payerId
                        PayerType.PILGRIM -> it.pilgrimId == payerId
                    }
                }
                .sortedBy { it.bookingDate }

            for (hb in bookings) {
                if (remainingCash <= 0.005) break
                val pCur = safeEnum(hb.programCurrency, CurrencyCode.SAR)
                val pRem = hb.programRemaining()
                if (pRem > 0.005) {
                    val remInPayCur = convertCurrency(pRem, pCur, paymentCurrency, rate)
                    val payHere = minOf(remainingCash, remInPayCur)
                    val bookedAmt = convertCurrency(payHere, paymentCurrency, pCur, rate)
                    result.add(
                        SplitAllocationInput(
                            bookingId = hb.id,
                            scope = AccountScope.HAJJ,
                            component = "PROGRAM",
                            label = "${hb.pilgrimName} (برنامج حج)",
                            amount = bookedAmt
                        )
                    )
                    remainingCash -= payHere
                }
                if (remainingCash <= 0.005) break
                val tCur = safeEnum(hb.ticketCurrency, CurrencyCode.USD)
                val tRem = hb.ticketRemaining()
                if (tRem > 0.005) {
                    val remInPayCur = convertCurrency(tRem, tCur, paymentCurrency, rate)
                    val payHere = minOf(remainingCash, remInPayCur)
                    val bookedAmt = convertCurrency(payHere, paymentCurrency, tCur, rate)
                    result.add(
                        SplitAllocationInput(
                            bookingId = hb.id,
                            scope = AccountScope.HAJJ,
                            component = "TICKET",
                            label = "${hb.pilgrimName} (تذكرة طيران)",
                            amount = bookedAmt
                        )
                    )
                    remainingCash -= payHere
                }
            }
        } else {
            val bookings = data.generalBookings
                .filter {
                    it.stage != BookingStage.CANCELLED.name && when (payerType) {
                        PayerType.AGENT -> it.agentId == payerId
                        PayerType.CUSTOMER -> it.customerId == payerId
                        PayerType.PILGRIM -> false
                    }
                }
                .sortedBy { it.bookingDate }

            for (gb in bookings) {
                if (remainingCash <= 0.005) break
                val cur = safeEnum(gb.currency, CurrencyCode.SAR)
                val rem = gb.remaining()
                if (rem > 0.005) {
                    val remInPayCur = convertCurrency(rem, cur, paymentCurrency, rate)
                    val payHere = minOf(remainingCash, remInPayCur)
                    val bookedAmt = convertCurrency(payHere, paymentCurrency, cur, rate)
                    result.add(
                        SplitAllocationInput(
                            bookingId = gb.id,
                            scope = AccountScope.GENERAL,
                            component = "GENERAL",
                            label = gb.title,
                            amount = bookedAmt
                        )
                    )
                    remainingCash -= payHere
                }
            }
        }
        return result to remainingCash.coerceAtLeast(0.0)
    }

    /** Validate rooming constraints: city uniqueness, capacity 2..5, strict gender separation. */
    fun validateAndSaveRoom(
        data: AgencyDataSnapshot,
        room: RoomAssignment,
        onSuccess: () -> Unit = {}
    ) {
        val occupants = room.occupantIds.mapNotNull { id -> data.pilgrims.find { it.id == id } }
        if (room.capacity !in 2L..5L) {
            _feedbackMessage.value = "سعة الغرفة يجب أن تكون بين 2 و 5 أسرّة."
            return
        }
        if (occupants.size > room.capacity) {
            _feedbackMessage.value = "عدد المسكّنين يتجاوز سعة الغرفة (${room.capacity})."
            return
        }
        // Prevent assigning pilgrim to more than one room in the same city
        val otherRoomsInCity = data.rooms.filter {
            it.season == room.season && it.city == room.city && it.id != room.id
        }
        for (p in occupants) {
            val conflict = otherRoomsInCity.find { p.id in it.occupantIds }
            if (conflict != null) {
                _feedbackMessage.value = "الحاج (${p.fullName}) مسكّن مسبقاً في غرفة ${conflict.roomNumber} في ${safeEnum(room.city, RoomCity.MAKKAH).labelAr}."
                return
            }
        }
        // Strict gender separation
        when (safeEnum(room.genderType, RoomGenderType.MALE)) {
            RoomGenderType.MALE -> if (occupants.any { it.gender != Gender.MALE.name }) {
                _feedbackMessage.value = "غرفة الرجال لا تقبل إلا الذكور."
                return
            }
            RoomGenderType.FEMALE -> if (occupants.any { it.gender != Gender.FEMALE.name }) {
                _feedbackMessage.value = "غرفة النساء لا تقبل إلا الإناث."
                return
            }
            RoomGenderType.FAMILY -> {
                val hasBoth = occupants.any { it.gender == Gender.MALE.name } && occupants.any { it.gender == Gender.FEMALE.name }
                if (hasBoth) {
                    val femalesWithoutMahram = occupants.filter {
                        it.gender == Gender.FEMALE.name && it.mahramName.isBlank()
                    }
                    if (femalesWithoutMahram.isNotEmpty()) {
                        _feedbackMessage.value = "الغرف المشتركة محصورة بالعوائل والمحارم — يرجى تسجيل المحرم لـ: ${femalesWithoutMahram.first().fullName}."
                        return
                    }
                }
            }
        }
        launchAction("تم حفظ الغرفة بنجاح", onSuccess) {
            repository.saveRoom(room)
        }
    }

    // --- ACTIONS ---
    fun saveSettings(data: AgencyDataSnapshot, settings: AgencySettings) {
        if (!isManagerSession(data)) {
            _feedbackMessage.value = "تعديل إعدادات الوكالة والصلاحيات مقتصر على المدير العام فقط."
            return
        }
        launchAction("تم حفظ إعدادات الوكالة") {
            repository.updateAgencySettings(settings)
        }
    }

    fun saveExchangeRate(rate: ExchangeRate) = launchAction("تم تحديث سعر الصرف اليومي") {
        repository.saveExchangeRate(rate)
    }

    fun saveTariff(tariff: SeasonTariff) = launchAction("تم حفظ تعرفة الموسم") {
        repository.saveTariff(tariff)
    }

    fun saveAgent(agent: Agent, onSuccess: () -> Unit = {}) = launchAction("تم حفظ بيانات الوكيل", onSuccess) {
        repository.saveAgent(agent)
    }

    fun saveCustomer(customer: Customer, onSuccess: () -> Unit = {}) = launchAction("تم حفظ بيانات العميل", onSuccess) {
        repository.saveCustomer(customer)
    }

    fun savePilgrim(pilgrim: Pilgrim, onSuccess: () -> Unit = {}) = launchAction("تم حفظ وثيقة الحاج", onSuccess) {
        repository.savePilgrim(pilgrim)
    }

    fun togglePilgrimChecklist(p: Pilgrim, hasPassport: Boolean, hasPhotos: Boolean, hasFeesPaid: Boolean) =
        launchAction("تم تحديث قائمة المتطلبات") {
            repository.togglePilgrimChecklist(p.id, hasPassport, hasPhotos, hasFeesPaid)
        }

    fun transferPilgrim(
        pilgrimId: String,
        newGroup: String,
        newCustomer: Customer?,
        newAgent: Agent?,
        newIssuerName: String,
        onSuccess: () -> Unit = {}
    ) = launchAction("تم نقل الوثيقة دون فقدان روابطها المحاسبية", onSuccess) {
        repository.transferPilgrimDocument(
            pilgrimId = pilgrimId,
            newRecordGroup = newGroup,
            newCustomerId = newCustomer?.id ?: "",
            newCustomerName = newCustomer?.name ?: "",
            newAgentId = newAgent?.id ?: "",
            newAgentName = newAgent?.name ?: "",
            newIssuerName = newIssuerName
        )
    }

    fun createHajjGroupBooking(
        season: String,
        pilgrims: List<Pilgrim>,
        travelMode: TravelMode,
        customer: Customer?,
        agent: Agent?,
        issuer: Issuer?,
        programPrice: Double,
        programCost: Double,
        programCurrency: CurrencyCode,
        ticketPrice: Double,
        ticketCost: Double,
        ticketCurrency: CurrencyCode,
        exchangeRateUsdToSar: Double,
        onSuccess: () -> Unit = {}
    ) = launchAction("تم إنشاء الحجز الجماعي الذري لعدد ${pilgrims.size} حاج", onSuccess) {
        repository.createHajjGroupBooking(
            season = season,
            pilgrims = pilgrims,
            travelMode = travelMode,
            customerId = customer?.id ?: "",
            customerName = customer?.name ?: "",
            agentId = agent?.id ?: "",
            agentName = agent?.name ?: "",
            issuer = issuer,
            programPrice = programPrice,
            programCost = programCost,
            programCurrency = programCurrency,
            ticketPrice = ticketPrice,
            ticketCost = ticketCost,
            ticketCurrency = ticketCurrency,
            exchangeRateUsdToSar = exchangeRateUsdToSar,
            bookingDate = todayIso()
        )
    }

    fun saveGeneralBooking(booking: GeneralBooking, issuer: Issuer? = null, onSuccess: () -> Unit = {}) =
        launchAction("تم حفظ المعاملة بنجاح", onSuccess) {
            repository.saveGeneralBooking(booking, issuer)
        }

    fun updateGeneralStage(bookingId: String, stage: BookingStage) =
        launchAction("تم تحديث مرحلة المعاملة إلى: ${stage.labelAr}") {
            repository.updateGeneralBookingStage(bookingId, stage)
        }

    fun issueReceipt(
        data: AgencyDataSnapshot,
        accountScope: AccountScope,
        payerType: PayerType,
        payerId: String,
        payerName: String,
        amount: Double,
        currency: CurrencyCode,
        exchangeRate: Double,
        discountAmount: Double,
        discountReason: String,
        paymentMethod: PaymentMethod,
        bank: BankAccount,
        note: String,
        allocations: List<SplitAllocationInput>,
        agentForSurplus: Agent?,
        surplusCredit: Double,
        onSuccess: (Receipt) -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.issueReceiptAtomic(
                accountScope = accountScope,
                payerType = payerType,
                payerId = payerId,
                payerName = payerName,
                amount = amount,
                currency = currency,
                exchangeRate = exchangeRate,
                discountAmount = discountAmount,
                discountReason = discountReason,
                paymentMethod = paymentMethod,
                bank = bank,
                receiptDate = todayIso(),
                note = note,
                allocations = allocations,
                hajjBookingsMap = data.hajjBookings.associateBy { it.id },
                generalBookingsMap = data.generalBookings.associateBy { it.id },
                agentForSurplus = agentForSurplus,
                surplusCreditAmount = surplusCredit,
                nextSeq = data.settings.nextReceiptSeq
            )
            _isBusy.value = false
            result.onSuccess { rcpt ->
                _lastIssuedReceipt.value = rcpt
                _feedbackMessage.value = "تم إصدار سند القبض ${rcpt.receiptNumber} بنجاح."
                onSuccess(rcpt)
            }.onFailure { err ->
                _feedbackMessage.value = err.localizedMessage ?: "تعذر إصدار سند القبض."
            }
        }
    }

    fun saveIssuer(issuer: Issuer, onSuccess: () -> Unit = {}) = launchAction("تم حفظ جهة الإصدار", onSuccess) {
        repository.saveIssuer(issuer)
    }

    fun recordIssuerPayout(
        issuer: Issuer,
        bank: BankAccount,
        scope: AccountScope,
        amount: Double,
        currency: CurrencyCode,
        isRefund: Boolean,
        note: String
    ) = launchAction(if (isRefund) "تم قيد المرتجع الدائن" else "تم تسجيل سداد جهة الإصدار") {
        repository.recordIssuerPayoutAtomic(issuer, bank, scope, amount, currency, isRefund, note, todayIso())
    }

    fun saveBank(bank: BankAccount, onSuccess: () -> Unit = {}) = launchAction("تم حفظ الحساب البنكي/الصندوق", onSuccess) {
        repository.saveBankAccount(bank)
    }

    fun addExpense(
        scope: AccountScope,
        category: String,
        amount: Double,
        currency: CurrencyCode,
        bank: BankAccount,
        description: String
    ) = launchAction("تم تسجيل المصروف التشغيلي") {
        repository.addExpenseAtomic(scope, category, amount, currency, bank, description, todayIso())
    }

    fun syncOutboxNow() {
        if (outboxStore.isOnline.value) {
            outboxStore.markAllPendingSynced()
            _feedbackMessage.value = "تمت مزامنة جميع العمليات المعلقة بنجاح."
        } else {
            _feedbackMessage.value = "لا يوجد اتصال بالإنترنت حالياً — ستتم المزامنة تلقائياً عند توفر الشبكة."
        }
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

    private fun addToCurrency(currency: CurrencyCode, amount: Double): MultiCurrencyBalance = when (currency) {
        CurrencyCode.SAR -> MultiCurrencyBalance(sar = amount)
        CurrencyCode.USD -> MultiCurrencyBalance(usd = amount)
        CurrencyCode.YER -> MultiCurrencyBalance(yer = amount)
    }
}
