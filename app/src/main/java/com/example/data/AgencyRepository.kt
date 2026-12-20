package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class SplitAllocationInput(
    val bookingId: String,
    val scope: AccountScope,
    val component: String, // "PROGRAM", "TICKET", or "GENERAL"
    val label: String,
    val amount: Double,
    val discountAmount: Double = 0.0,
    val discountReason: String = ""
)

class AgencyRepository(
    private val db: FirebaseFirestore,
    private val outboxStore: OfflineOutboxStore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    init {
        // Configure generous persistent offline cache for offline-first mobile operation
        try {
            val settings = firestoreSettings {
                setLocalCacheSettings(
                    PersistentCacheSettings.newBuilder()
                        .setSizeBytes(100L * 1024L * 1024L)
                        .build()
                )
            }
            db.firestoreSettings = settings
        } catch (_: Exception) {
            // Firestore settings already locked once initialized
        }
    }

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("يجب تسجيل الدخول بحساب Google قبل الوصول إلى قاعدة البيانات.")

    private fun userCol(uid: String, name: String) =
        db.collection("users").document(uid).collection(name)

    private inline fun <reified T : Any> observeCollection(
        userId: String,
        collectionName: String
    ): Flow<List<T>> = flow {
        val path = "users/$userId/$collectionName"
        emitAll(
            userCol(userId, collectionName)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(T::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsError = unwrapFirestoreError(error)
                    if (fsError == null && error is CancellationException) throw error
                    val toLog = fsError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    // --- REALTIME STREAMS ---
    fun observeSettings(uid: String): Flow<List<AgencySettings>> = observeCollection(uid, "agency_settings")
    fun observeExchangeRates(uid: String): Flow<List<ExchangeRate>> = observeCollection(uid, "exchange_rates")
    fun observeTariffs(uid: String): Flow<List<SeasonTariff>> = observeCollection(uid, "tariffs")
    fun observeAgents(uid: String): Flow<List<Agent>> = observeCollection(uid, "agents")
    fun observeCustomers(uid: String): Flow<List<Customer>> = observeCollection(uid, "customers")
    fun observePilgrims(uid: String): Flow<List<Pilgrim>> = observeCollection(uid, "pilgrims")
    fun observeHajjBookings(uid: String): Flow<List<HajjBooking>> = observeCollection(uid, "hajj_bookings")
    fun observeRooms(uid: String): Flow<List<RoomAssignment>> = observeCollection(uid, "rooms")
    fun observeGeneralBookings(uid: String): Flow<List<GeneralBooking>> = observeCollection(uid, "general_bookings")
    fun observeReceipts(uid: String): Flow<List<Receipt>> = observeCollection(uid, "receipts")
    fun observeIssuers(uid: String): Flow<List<Issuer>> = observeCollection(uid, "issuers")
    fun observeBanks(uid: String): Flow<List<BankAccount>> = observeCollection(uid, "banks")
    fun observeBankEntries(uid: String): Flow<List<BankEntry>> = observeCollection(uid, "bank_entries")
    fun observeExpenses(uid: String): Flow<List<Expense>> = observeCollection(uid, "expenses")
    fun observeStaffUsers(uid: String): Flow<List<StaffUser>> = observeCollection(uid, "staff_users")

    // --- BOOTSTRAP ESSENTIAL DEFAULTS ONLY (No fake customers/pilgrims) ---
    suspend fun ensureAgencyDefaults(uid: String): Result<Unit> = runMutation(OperationType.WRITE, "users/$uid/agency_settings/default") {
        val settingsRef = userCol(uid, "agency_settings").document("default")
        val snap = settingsRef.get().await()
        if (!snap.exists()) {
            val batch = db.batch()
            batch.set(
                settingsRef,
                mapOf(
                    "agencyName" to "وكالة الفنيني للسفريات والسياحة",
                    "branchName" to "المركز الرئيسي - إب - شارع تعز",
                    "phone" to "772509868 - 712305070",
                    "licenseNo" to "",
                    "activeSeason" to "1448هـ - 2027م",
                    "userRole" to UserRole.GENERAL_MANAGER.name,
                    "nextReceiptSeq" to 1001L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            // Initial daily exchange rate configuration
            batch.set(
                userCol(uid, "exchange_rates").document("rate_initial"),
                mapOf(
                    "effectiveDate" to todayIso(),
                    "usdToSar" to 3.75,
                    "sarToYer" to 140.0,
                    "usdToYer" to 525.0,
                    "note" to "السعر المرجعي الافتراضي",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            // Default main cashbox so receipts & expenses can be posted immediately
            batch.set(
                userCol(uid, "banks").document("cashbox_main"),
                mapOf(
                    "name" to "الصندوق الرئيسي",
                    "accountNumber" to "CASH-01",
                    "kind" to BankKind.CASHBOX.name,
                    "openingSar" to 0.0,
                    "openingUsd" to 0.0,
                    "openingYer" to 0.0,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
        } else {
            val existingName = snap.getString("agencyName").orEmpty().trim()
            if (existingName.isBlank() || existingName == "مناسك للسفر والسياحة") {
                settingsRef.update(
                    mapOf(
                        "agencyName" to "وكالة الفنيني للسفريات والسياحة",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        }
    }

    // --- SETTINGS, RATES & TARIFFS ---
    suspend fun updateAgencySettings(settings: AgencySettings): Result<Unit> =
        runMutation(OperationType.UPDATE, "agency_settings/default") {
            val uid = requireUserId()
            userCol(uid, "agency_settings").document("default").update(
                mapOf(
                    "agencyName" to settings.agencyName.trim().take(120).ifBlank { "وكالة الفنيني للسفريات والسياحة" },
                    "branchName" to settings.branchName.trim().take(100),
                    "phone" to settings.phone.trim().take(40),
                    "licenseNo" to settings.licenseNo.trim().take(60),
                    "activeSeason" to settings.activeSeason.trim().take(60).ifBlank { "1448هـ - 2027م" },
                    "userRole" to settings.userRole,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }

    suspend fun saveExchangeRate(rate: ExchangeRate): Result<Unit> =
        runMutation(OperationType.CREATE, "exchange_rates") {
            val uid = requireUserId()
            require(rate.usdToSar > 0.0 && rate.sarToYer > 0.0 && rate.usdToYer > 0.0) { "أسعار الصرف يجب أن تكون أكبر من الصفر." }
            val docRef = userCol(uid, "exchange_rates").document(sanitizeDocId("rate_${rate.effectiveDate}"))
            val exists = try { docRef.get().await().exists() } catch (_: Exception) { false }
            val payload = mutableMapOf<String, Any>(
                "effectiveDate" to rate.effectiveDate.trim(),
                "usdToSar" to rate.usdToSar,
                "sarToYer" to rate.sarToYer,
                "usdToYer" to rate.usdToYer,
                "note" to rate.note.trim().take(200),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (exists) {
                docRef.update(payload).await()
            } else {
                payload["createdAt"] = FieldValue.serverTimestamp()
                docRef.set(payload).await()
            }
            outboxStore.enqueue(outboxStore.newIdempotencyKey("rate"), "سعر صرف", "تحديث صرف ${rate.effectiveDate}")
        }

    suspend fun saveTariff(tariff: SeasonTariff): Result<Unit> =
        runMutation(OperationType.WRITE, "tariffs") {
            val uid = requireUserId()
            val id = sanitizeDocId("tariff_${tariff.season}_${tariff.travelMode}")
            val docRef = userCol(uid, "tariffs").document(id)
            val exists = try { docRef.get().await().exists() } catch (_: Exception) { false }
            val payload = mutableMapOf<String, Any>(
                "season" to tariff.season.trim(),
                "travelMode" to tariff.travelMode,
                "programPrice" to tariff.programPrice.coerceAtLeast(0.0),
                "programCost" to tariff.programCost.coerceAtLeast(0.0),
                "programCurrency" to tariff.programCurrency,
                "ticketPrice" to tariff.ticketPrice.coerceAtLeast(0.0),
                "ticketCost" to tariff.ticketCost.coerceAtLeast(0.0),
                "ticketCurrency" to tariff.ticketCurrency,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (exists) {
                docRef.update(payload).await()
            } else {
                payload["createdAt"] = FieldValue.serverTimestamp()
                docRef.set(payload).await()
            }
        }

    // --- AGENTS & CUSTOMERS ---
    suspend fun saveAgent(agent: Agent): Result<Unit> =
        runMutation(OperationType.WRITE, "agents") {
            val uid = requireUserId()
            require(agent.name.isNotBlank()) { "اسم الوكيل مطلوب." }
            val isNew = agent.id.isBlank()
            val docRef = if (isNew) userCol(uid, "agents").document() else userCol(uid, "agents").document(agent.id)
            val payload = mutableMapOf<String, Any>(
                "name" to agent.name.trim().take(120),
                "phone" to agent.phone.trim().take(40),
                "city" to agent.city.trim().take(80),
                "openingSar" to agent.openingSar,
                "openingUsd" to agent.openingUsd,
                "openingYer" to agent.openingYer,
                "creditSar" to agent.creditSar.coerceAtLeast(0.0),
                "creditUsd" to agent.creditUsd.coerceAtLeast(0.0),
                "creditYer" to agent.creditYer.coerceAtLeast(0.0),
                "notes" to agent.notes.trim().take(500),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isNew) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                docRef.set(payload).await()
            } else {
                docRef.update(payload).await()
            }
            outboxStore.enqueue(outboxStore.newIdempotencyKey("agt"), "وكيل", "${if (isNew) "إضافة" else "تعديل"} الوكيل: ${agent.name}")
        }

    suspend fun saveCustomer(customer: Customer): Result<Unit> =
        runMutation(OperationType.WRITE, "customers") {
            val uid = requireUserId()
            require(customer.name.isNotBlank()) { "اسم العميل مطلوب." }
            val isNew = customer.id.isBlank()
            val docRef = if (isNew) userCol(uid, "customers").document() else userCol(uid, "customers").document(customer.id)
            val payload = mutableMapOf<String, Any>(
                "name" to customer.name.trim().take(120),
                "phone" to customer.phone.trim().take(40),
                "city" to customer.city.trim().take(80),
                "agentId" to customer.agentId.trim().take(128),
                "agentName" to customer.agentName.trim().take(120),
                "openingSar" to customer.openingSar,
                "openingUsd" to customer.openingUsd,
                "openingYer" to customer.openingYer,
                "notes" to customer.notes.trim().take(500),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isNew) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                docRef.set(payload).await()
            } else {
                docRef.update(payload).await()
            }
            outboxStore.enqueue(outboxStore.newIdempotencyKey("cust"), "عميل", "${if (isNew) "إضافة" else "تعديل"} العميل: ${customer.name}")
        }

    // --- PILGRIMS & DOCUMENTS ---
    suspend fun savePilgrim(pilgrim: Pilgrim): Result<Unit> =
        runMutation(OperationType.WRITE, "pilgrims") {
            val uid = requireUserId()
            require(pilgrim.fullName.isNotBlank()) { "اسم الحاج الرباعي مطلوب." }
            require(pilgrim.passportNumber.isNotBlank()) { "رقم الجواز مطلوب." }
            require(parseIsoDate(pilgrim.birthDate) != null) { "تاريخ الميلاد بصيغة YYYY-MM-DD." }
            require(parseIsoDate(pilgrim.passportExpiryDate) != null) { "تاريخ انتهاء الجواز بصيغة YYYY-MM-DD." }

            val isNew = pilgrim.id.isBlank()
            val docRef = if (isNew) userCol(uid, "pilgrims").document() else userCol(uid, "pilgrims").document(pilgrim.id)
            val payload = mutableMapOf<String, Any>(
                "fullName" to pilgrim.fullName.trim().take(140),
                "passportNumber" to pilgrim.passportNumber.trim().uppercase().take(40),
                "passportExpiryDate" to pilgrim.passportExpiryDate.trim(),
                "birthDate" to pilgrim.birthDate.trim(),
                "gender" to pilgrim.gender,
                "phone" to pilgrim.phone.trim().take(40),
                "hostPhone" to pilgrim.hostPhone.trim().take(40),
                "mahramName" to pilgrim.mahramName.trim().take(120),
                "mahramRelation" to pilgrim.mahramRelation.trim().take(60),
                "travelMode" to pilgrim.travelMode,
                "customerId" to pilgrim.customerId.trim().take(128),
                "customerName" to pilgrim.customerName.trim().take(120),
                "agentId" to pilgrim.agentId.trim().take(128),
                "agentName" to pilgrim.agentName.trim().take(120),
                "issuerName" to pilgrim.issuerName.trim().take(120),
                "recordGroup" to pilgrim.recordGroup.trim().take(80).ifBlank { "السجل العام" },
                "hasPassport" to pilgrim.hasPassport,
                "hasPhotos" to pilgrim.hasPhotos,
                "hasFeesPaid" to pilgrim.hasFeesPaid,
                "notes" to pilgrim.notes.trim().take(500),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isNew) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                docRef.set(payload).await()
            } else {
                docRef.update(payload).await()
            }
            outboxStore.enqueue(outboxStore.newIdempotencyKey("pil"), "وثيقة حاج", "${if (isNew) "تسجيل" else "تحديث"}: ${pilgrim.fullName}")
        }

    /** Safely transfers a pilgrim document to another record group/customer/agent without losing accounting links. */
    suspend fun transferPilgrimDocument(
        pilgrimId: String,
        newRecordGroup: String,
        newCustomerId: String,
        newCustomerName: String,
        newAgentId: String,
        newAgentName: String,
        newIssuerName: String
    ): Result<Unit> = runMutation(OperationType.UPDATE, "pilgrims/$pilgrimId") {
        val uid = requireUserId()
        require(pilgrimId.isNotBlank())
        userCol(uid, "pilgrims").document(pilgrimId).update(
            mapOf(
                "recordGroup" to newRecordGroup.trim().take(80).ifBlank { "السجل العام" },
                "customerId" to newCustomerId.trim().take(128),
                "customerName" to newCustomerName.trim().take(120),
                "agentId" to newAgentId.trim().take(128),
                "agentName" to newAgentName.trim().take(120),
                "issuerName" to newIssuerName.trim().take(120),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        outboxStore.enqueue(outboxStore.newIdempotencyKey("xfer"), "نقل وثيقة", "نقل سجل الحاج إلى: $newRecordGroup")
    }

    suspend fun togglePilgrimChecklist(
        pilgrimId: String,
        hasPassport: Boolean,
        hasPhotos: Boolean,
        hasFeesPaid: Boolean
    ): Result<Unit> = runMutation(OperationType.UPDATE, "pilgrims/$pilgrimId") {
        val uid = requireUserId()
        userCol(uid, "pilgrims").document(pilgrimId).update(
            mapOf(
                "hasPassport" to hasPassport,
                "hasPhotos" to hasPhotos,
                "hasFeesPaid" to hasFeesPaid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    // --- ATOMIC GROUP HAJJ BOOKING ---
    suspend fun createHajjGroupBooking(
        season: String,
        pilgrims: List<Pilgrim>,
        travelMode: TravelMode,
        customerId: String,
        customerName: String,
        agentId: String,
        agentName: String,
        issuer: Issuer?,
        programPrice: Double,
        programCost: Double,
        programCurrency: CurrencyCode,
        ticketPrice: Double,
        ticketCost: Double,
        ticketCurrency: CurrencyCode,
        exchangeRateUsdToSar: Double,
        bookingDate: String
    ): Result<Unit> = runMutation(OperationType.WRITE, "hajj_bookings") {
        val uid = requireUserId()
        require(pilgrims.isNotEmpty()) { "يرجى اختيار حاج واحد على الأقل." }
        val reqId = outboxStore.newIdempotencyKey("hgrp")
        val groupId = sanitizeDocId("grp_${reqId}")
        val batch = db.batch()

        pilgrims.forEachIndexed { index, p ->
            val bookingDocId = sanitizeDocId("hb_${groupId}_${index}")
            val docRef = userCol(uid, "hajj_bookings").document(bookingDocId)
            batch.set(
                docRef,
                mapOf(
                    "groupId" to groupId,
                    "primaryMember" to (index == 0),
                    "season" to season,
                    "pilgrimId" to p.id,
                    "pilgrimName" to p.fullName,
                    "customerId" to customerId,
                    "customerName" to customerName,
                    "agentId" to agentId,
                    "agentName" to agentName,
                    "issuerId" to (issuer?.id ?: ""),
                    "issuerName" to (issuer?.name ?: ""),
                    "travelMode" to travelMode.name,
                    "programPrice" to programPrice.coerceAtLeast(0.0),
                    "programCost" to programCost.coerceAtLeast(0.0),
                    "programCurrency" to programCurrency.name,
                    "ticketPrice" to ticketPrice.coerceAtLeast(0.0),
                    "ticketCost" to ticketCost.coerceAtLeast(0.0),
                    "ticketCurrency" to ticketCurrency.name,
                    "exchangeRateUsdToSar" to exchangeRateUsdToSar.coerceAtLeast(0.01),
                    "discountAmount" to 0.0,
                    "discountReason" to "",
                    "paidProgram" to 0.0,
                    "paidTicket" to 0.0,
                    "status" to BookingStatus.ACTIVE.name,
                    "bookingDate" to bookingDate,
                    "clientRequestId" to reqId,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            // Update issuer link on pilgrim if selected
            if (issuer != null && p.id.isNotBlank()) {
                batch.update(
                    userCol(uid, "pilgrims").document(p.id),
                    mapOf(
                        "issuerName" to issuer.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
        }

        // Accumulate issuer dues separating program & ticket components
        if (issuer != null && issuer.id.isNotBlank()) {
            val count = pilgrims.size.toDouble()
            val progSarDelta = if (programCurrency == CurrencyCode.SAR) programCost * count else 0.0
            val tickSarDelta = if (ticketCurrency == CurrencyCode.SAR) ticketCost * count else 0.0
            val usdDelta = (if (programCurrency == CurrencyCode.USD) programCost * count else 0.0) +
                (if (ticketCurrency == CurrencyCode.USD) ticketCost * count else 0.0)
            val yerDelta = (if (programCurrency == CurrencyCode.YER) programCost * count else 0.0) +
                (if (ticketCurrency == CurrencyCode.YER) ticketCost * count else 0.0)
            batch.update(
                userCol(uid, "issuers").document(issuer.id),
                mapOf(
                    "dueProgramSar" to FieldValue.increment(progSarDelta),
                    "dueTicketSar" to FieldValue.increment(tickSarDelta),
                    "dueUsd" to FieldValue.increment(usdDelta),
                    "dueYer" to FieldValue.increment(yerDelta),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }

        batch.commit().await()
        outboxStore.enqueue(reqId, "حجز حج جماعي", "حجز ${pilgrims.size} حاج - الرئيسي: ${pilgrims.first().fullName}")
    }

    suspend fun cancelHajjBooking(bookingId: String): Result<Unit> =
        runMutation(OperationType.UPDATE, "hajj_bookings/$bookingId") {
            val uid = requireUserId()
            userCol(uid, "hajj_bookings").document(bookingId).update(
                mapOf(
                    "status" to BookingStatus.CANCELLED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }

    // --- ROOMING (MAKKAH & MADINAH) ---
    suspend fun saveRoom(room: RoomAssignment): Result<Unit> =
        runMutation(OperationType.WRITE, "rooms") {
            val uid = requireUserId()
            require(room.capacity in 2L..5L) { "سعة الغرفة يجب أن تكون بين 2 و 5 أسرّة." }
            require(room.occupantIds.size <= room.capacity) { "عدد المسكّنين يتجاوز سعة الغرفة." }
            val isNew = room.id.isBlank()
            val docRef = if (isNew) userCol(uid, "rooms").document() else userCol(uid, "rooms").document(room.id)
            val payload = mutableMapOf<String, Any>(
                "hotelName" to room.hotelName.trim().take(120),
                "roomNumber" to room.roomNumber.trim().take(40),
                "capacity" to room.capacity,
                "genderType" to room.genderType,
                "occupantIds" to room.occupantIds.take(5),
                "occupantNames" to room.occupantNames.take(5),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isNew) {
                payload["season"] = room.season
                payload["city"] = room.city
                payload["createdAt"] = FieldValue.serverTimestamp()
                docRef.set(payload).await()
            } else {
                docRef.update(payload).await()
            }
            outboxStore.enqueue(outboxStore.newIdempotencyKey("rm"), "تسكين", "غرفة ${room.roomNumber} (${room.hotelName})")
        }

    // --- GENERAL BOOKINGS & CASH TRANSFER ---
    suspend fun saveGeneralBooking(booking: GeneralBooking, issuer: Issuer? = null): Result<Unit> =
        runMutation(OperationType.WRITE, "general_bookings") {
            val uid = requireUserId()
            val isTransfer = booking.serviceType == GeneralServiceType.CASH_TRANSFER.name
            require(booking.title.isNotBlank()) { "عنوان المعاملة أو اسم المسافر مطلوب." }
            require(booking.saleAmount > 0.0) { if (isTransfer) "مبلغ الحوالة يجب أن يكون أكبر من الصفر." else "سعر البيع يجب أن يكون أكبر من الصفر." }
            require(booking.costAmount >= 0.0) { "التكلفة لا يمكن أن تكون سالبة." }
            val safeDate = booking.bookingDate.trim().ifBlank { todayIso() }
            require(parseIsoDate(safeDate) != null) { "تاريخ الحجز يجب أن يكون بصيغة YYYY-MM-DD." }
            val safeTravelers = if (isTransfer) 1L else booking.travelerCount.coerceIn(1L, 200L)
            val safeCost = if (isTransfer) 0.0 else booking.costAmount.coerceAtLeast(0.0)
            val effectiveIssuer = if (isTransfer) null else issuer
            val safeDiscount = booking.discountAmount.coerceAtLeast(0.0)
            val grossTotal = if (isTransfer) booking.saleAmount else booking.saleAmount * safeTravelers
            require(safeDiscount <= grossTotal) { "الخصم لا يمكن أن يتجاوز إجمالي قيمة المعاملة." }

            val isNew = booking.id.isBlank()
            val reqId = booking.clientRequestId.ifBlank { outboxStore.newIdempotencyKey("gb") }
            val docRef = if (isNew) userCol(uid, "general_bookings").document(sanitizeDocId("gb_$reqId")) else userCol(uid, "general_bookings").document(booking.id)
            val batch = db.batch()
            if (isNew) {
                batch.set(
                    docRef,
                    mapOf(
                        "serviceType" to booking.serviceType,
                        "title" to booking.title.trim().take(160),
                        "customerId" to booking.customerId.trim().take(128),
                        "customerName" to booking.customerName.trim().take(120),
                        "agentId" to booking.agentId.trim().take(128),
                        "agentName" to booking.agentName.trim().take(120),
                        "issuerId" to (effectiveIssuer?.id ?: if (isTransfer) "" else booking.issuerId.trim().take(128)),
                        "issuerName" to (effectiveIssuer?.name ?: if (isTransfer) "" else booking.issuerName.trim().take(120)),
                        "travelerCount" to safeTravelers,
                        "saleAmount" to booking.saleAmount,
                        "costAmount" to safeCost,
                        "currency" to booking.currency,
                        "exchangeRateUsdToSar" to booking.exchangeRateUsdToSar.coerceAtLeast(0.01),
                        "discountAmount" to safeDiscount,
                        "discountReason" to booking.discountReason.trim().take(300),
                        "paidAmount" to 0.0,
                        "stage" to booking.stage,
                        "bookingDate" to safeDate,
                        "notes" to booking.notes.trim().take(500),
                        "clientRequestId" to reqId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (effectiveIssuer != null && effectiveIssuer.id.isNotBlank() && safeCost > 0.0) {
                    val costTotal = safeCost * safeTravelers
                    batch.update(
                        userCol(uid, "issuers").document(effectiveIssuer.id),
                        mapOf(
                            "dueProgramSar" to FieldValue.increment(if (booking.currency == CurrencyCode.SAR.name) costTotal else 0.0),
                            "dueUsd" to FieldValue.increment(if (booking.currency == CurrencyCode.USD.name) costTotal else 0.0),
                            "dueYer" to FieldValue.increment(if (booking.currency == CurrencyCode.YER.name) costTotal else 0.0),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            } else {
                batch.update(
                    docRef,
                    mapOf(
                        "title" to booking.title.trim().take(160),
                        "issuerId" to if (isTransfer) "" else booking.issuerId.trim().take(128),
                        "issuerName" to if (isTransfer) "" else booking.issuerName.trim().take(120),
                        "travelerCount" to safeTravelers,
                        "saleAmount" to booking.saleAmount,
                        "costAmount" to safeCost,
                        "discountAmount" to safeDiscount,
                        "discountReason" to booking.discountReason.trim().take(300),
                        "stage" to booking.stage,
                        "bookingDate" to safeDate,
                        "notes" to booking.notes.trim().take(500),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            outboxStore.enqueue(reqId, "معاملة عامة", booking.title)
        }

    suspend fun updateGeneralBookingStage(bookingId: String, stage: BookingStage): Result<Unit> =
        runMutation(OperationType.UPDATE, "general_bookings/$bookingId") {
            val uid = requireUserId()
            userCol(uid, "general_bookings").document(bookingId).update(
                mapOf(
                    "stage" to stage.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }

    // --- ATOMIC SPLIT RECEIPT & OLDEST-FIRST ALLOCATION ---
    suspend fun issueReceiptAtomic(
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
        receiptDate: String,
        note: String,
        allocations: List<SplitAllocationInput>,
        hajjBookingsMap: Map<String, HajjBooking>,
        generalBookingsMap: Map<String, GeneralBooking>,
        agentForSurplus: Agent?,
        surplusCreditAmount: Double,
        nextSeq: Long
    ): Result<Receipt> = runMutationValue(OperationType.WRITE, "receipts") {
        val uid = requireUserId()
        require(amount > 0.0) { "مبلغ السند يجب أن يكون أكبر من الصفر." }
        val reqId = outboxStore.newIdempotencyKey("rcpt")
        val receiptNo = "RC-${nextSeq}"
        val receiptDocId = sanitizeDocId("rcpt_${reqId}")
        val batch = db.batch()

        val lineSummaries = allocations.map { alloc ->
            val discPart = if (alloc.discountAmount > 0.0) " | خصم: ${formatMoney(alloc.discountAmount)}" else ""
            "${alloc.label} | ${formatMoney(alloc.amount, currency)}$discPart"
        }.take(50)

        // 1. Receipt Document (immutable amount & exchange rate after create)
        val receiptRef = userCol(uid, "receipts").document(receiptDocId)
        batch.set(
            receiptRef,
            mapOf(
                "receiptNumber" to receiptNo,
                "accountScope" to accountScope.name,
                "payerType" to payerType.name,
                "payerId" to payerId.ifBlank { "direct" },
                "payerName" to payerName.trim().take(140).ifBlank { "عميل مباشر" },
                "amount" to amount,
                "currency" to currency.name,
                "exchangeRate" to exchangeRate.coerceAtLeast(0.0001),
                "discountAmount" to discountAmount.coerceAtLeast(0.0),
                "discountReason" to discountReason.trim().take(300),
                "paymentMethod" to paymentMethod.name,
                "bankId" to bank.id,
                "bankName" to bank.name,
                "receiptDate" to receiptDate,
                "allocationLines" to lineSummaries,
                "note" to note.trim().take(500),
                "clientRequestId" to reqId,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )

        // 2. Apply allocations to Hajj/General bookings
        val hajjPaidProgramAccum = mutableMapOf<String, Double>()
        val hajjPaidTicketAccum = mutableMapOf<String, Double>()
        val hajjDiscAccum = mutableMapOf<String, Double>()
        val hajjDiscReason = mutableMapOf<String, String>()
        val generalPaidAccum = mutableMapOf<String, Double>()
        val generalDiscAccum = mutableMapOf<String, Double>()

        allocations.forEach { alloc ->
            if (alloc.bookingId.isBlank()) return@forEach
            when (alloc.scope) {
                AccountScope.HAJJ -> {
                    if (alloc.component == "TICKET") {
                        hajjPaidTicketAccum[alloc.bookingId] = (hajjPaidTicketAccum[alloc.bookingId] ?: 0.0) + alloc.amount
                    } else {
                        hajjPaidProgramAccum[alloc.bookingId] = (hajjPaidProgramAccum[alloc.bookingId] ?: 0.0) + alloc.amount
                    }
                    if (alloc.discountAmount > 0.0) {
                        hajjDiscAccum[alloc.bookingId] = (hajjDiscAccum[alloc.bookingId] ?: 0.0) + alloc.discountAmount
                        if (alloc.discountReason.isNotBlank()) hajjDiscReason[alloc.bookingId] = alloc.discountReason
                    }
                }
                AccountScope.GENERAL -> {
                    generalPaidAccum[alloc.bookingId] = (generalPaidAccum[alloc.bookingId] ?: 0.0) + alloc.amount
                    if (alloc.discountAmount > 0.0) {
                        generalDiscAccum[alloc.bookingId] = (generalDiscAccum[alloc.bookingId] ?: 0.0) + alloc.discountAmount
                    }
                }
            }
        }

        (hajjPaidProgramAccum.keys + hajjPaidTicketAccum.keys + hajjDiscAccum.keys).distinct().forEach { bid ->
            val current = hajjBookingsMap[bid] ?: return@forEach
            batch.update(
                userCol(uid, "hajj_bookings").document(bid),
                mapOf(
                    "paidProgram" to (current.paidProgram + (hajjPaidProgramAccum[bid] ?: 0.0)),
                    "paidTicket" to (current.paidTicket + (hajjPaidTicketAccum[bid] ?: 0.0)),
                    "discountAmount" to (current.discountAmount + (hajjDiscAccum[bid] ?: 0.0)),
                    "discountReason" to (hajjDiscReason[bid] ?: current.discountReason),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }

        (generalPaidAccum.keys + generalDiscAccum.keys).distinct().forEach { bid ->
            val current = generalBookingsMap[bid] ?: return@forEach
            batch.update(
                userCol(uid, "general_bookings").document(bid),
                mapOf(
                    "paidAmount" to (current.paidAmount + (generalPaidAccum[bid] ?: 0.0)),
                    "discountAmount" to (current.discountAmount + (generalDiscAccum[bid] ?: 0.0)),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }

        // 3. Record Agent surplus credit if payment exceeds allocated bookings
        if (agentForSurplus != null && surplusCreditAmount > 0.005) {
            val creditField = when (currency) {
                CurrencyCode.SAR -> "creditSar" to (agentForSurplus.creditSar + surplusCreditAmount)
                CurrencyCode.USD -> "creditUsd" to (agentForSurplus.creditUsd + surplusCreditAmount)
                CurrencyCode.YER -> "creditYer" to (agentForSurplus.creditYer + surplusCreditAmount)
            }
            batch.update(
                userCol(uid, "agents").document(agentForSurplus.id),
                mapOf(
                    creditField,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }

        // 4. Bank Ledger INFLOW entry
        val bankEntryRef = userCol(uid, "bank_entries").document(sanitizeDocId("be_$reqId"))
        batch.set(
            bankEntryRef,
            mapOf(
                "bankId" to bank.id,
                "bankName" to bank.name,
                "accountScope" to accountScope.name,
                "entryType" to BankEntryType.INFLOW.name,
                "amount" to amount,
                "currency" to currency.name,
                "referenceNo" to receiptNo,
                "description" to "سند قبض $receiptNo - $payerName",
                "entryDate" to receiptDate,
                "clientRequestId" to reqId,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )

        // 5. Increment receipt sequence counter
        batch.update(
            userCol(uid, "agency_settings").document("default"),
            mapOf(
                "nextReceiptSeq" to (nextSeq + 1L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )

        batch.commit().await()
        outboxStore.enqueue(reqId, "سند قبض $receiptNo", "$payerName - ${formatMoney(amount, currency)}")

        Receipt(
            id = receiptDocId,
            receiptNumber = receiptNo,
            accountScope = accountScope.name,
            payerType = payerType.name,
            payerId = payerId,
            payerName = payerName,
            amount = amount,
            currency = currency.name,
            exchangeRate = exchangeRate,
            discountAmount = discountAmount,
            discountReason = discountReason,
            paymentMethod = paymentMethod.name,
            bankId = bank.id,
            bankName = bank.name,
            receiptDate = receiptDate,
            allocationLines = lineSummaries,
            note = note,
            clientRequestId = reqId
        )
    }

    // --- ISSUERS, BANKS & EXPENSES ---
    suspend fun saveIssuer(issuer: Issuer): Result<Unit> =
        runMutation(OperationType.WRITE, "issuers") {
            val uid = requireUserId()
            require(issuer.name.isNotBlank()) { "اسم جهة الإصدار مطلوب." }
            val isNew = issuer.id.isBlank()
            val docRef = if (isNew) userCol(uid, "issuers").document() else userCol(uid, "issuers").document(issuer.id)
            val payload = mutableMapOf<String, Any>(
                "name" to issuer.name.trim().take(140),
                "accountScope" to issuer.accountScope,
                "phone" to issuer.phone.trim().take(40),
                "dueProgramSar" to issuer.dueProgramSar.coerceAtLeast(0.0),
                "dueTicketSar" to issuer.dueTicketSar.coerceAtLeast(0.0),
                "dueUsd" to issuer.dueUsd.coerceAtLeast(0.0),
                "dueYer" to issuer.dueYer.coerceAtLeast(0.0),
                "creditRefundSar" to issuer.creditRefundSar.coerceAtLeast(0.0),
                "paidSar" to issuer.paidSar.coerceAtLeast(0.0),
                "paidUsd" to issuer.paidUsd.coerceAtLeast(0.0),
                "paidYer" to issuer.paidYer.coerceAtLeast(0.0),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isNew) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                docRef.set(payload).await()
            } else {
                docRef.update(payload).await()
            }
        }

    suspend fun recordIssuerPayoutAtomic(
        issuer: Issuer,
        bank: BankAccount,
        accountScope: AccountScope,
        amount: Double,
        currency: CurrencyCode,
        isRefund: Boolean,
        note: String,
        dateIso: String
    ): Result<Unit> = runMutation(OperationType.WRITE, "issuers/${issuer.id}") {
        val uid = requireUserId()
        require(amount > 0.0) { "المبلغ يجب أن يكون أكبر من الصفر." }
        if (isRefund) {
            require(currency == CurrencyCode.SAR) { "المرتجع الدائن للجهة يُقيد بالريال السعودي (SAR) حالياً لمنع خلط العملات." }
        }
        val reqId = outboxStore.newIdempotencyKey("isp")
        val batch = db.batch()
        val issuerUpdate = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
        if (isRefund) {
            issuerUpdate["creditRefundSar"] = FieldValue.increment(amount)
        } else {
            when (currency) {
                CurrencyCode.SAR -> issuerUpdate["paidSar"] = FieldValue.increment(amount)
                CurrencyCode.USD -> issuerUpdate["paidUsd"] = FieldValue.increment(amount)
                CurrencyCode.YER -> issuerUpdate["paidYer"] = FieldValue.increment(amount)
            }
        }
        batch.update(userCol(uid, "issuers").document(issuer.id), issuerUpdate)
        batch.set(
            userCol(uid, "bank_entries").document(sanitizeDocId("be_$reqId")),
            mapOf(
                "bankId" to bank.id,
                "bankName" to bank.name,
                "accountScope" to accountScope.name,
                "entryType" to if (isRefund) BankEntryType.REFUND.name else BankEntryType.ISSUER_PAYOUT.name,
                "amount" to amount,
                "currency" to currency.name,
                "referenceNo" to reqId.takeLast(8).uppercase(),
                "description" to "${if (isRefund) "مرتجع دائن من" else "سداد لـ"} ${issuer.name}${if (note.isNotBlank()) " - $note" else ""}",
                "entryDate" to dateIso,
                "clientRequestId" to reqId,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()
        outboxStore.enqueue(reqId, if (isRefund) "مرتجع جهة" else "سداد جهة", "${issuer.name} - ${formatMoney(amount, currency)}")
    }

    suspend fun saveBankAccount(bank: BankAccount): Result<Unit> =
        runMutation(OperationType.WRITE, "banks") {
            val uid = requireUserId()
            require(bank.name.isNotBlank()) { "اسم البنك أو الصندوق مطلوب." }
            val isNew = bank.id.isBlank()
            val docRef = if (isNew) userCol(uid, "banks").document() else userCol(uid, "banks").document(bank.id)
            val payload = mutableMapOf<String, Any>(
                "name" to bank.name.trim().take(120),
                "accountNumber" to bank.accountNumber.trim().take(80),
                "kind" to bank.kind,
                "openingSar" to bank.openingSar,
                "openingUsd" to bank.openingUsd,
                "openingYer" to bank.openingYer,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isNew) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                docRef.set(payload).await()
            } else {
                docRef.update(payload).await()
            }
        }

    suspend fun addExpenseAtomic(
        accountScope: AccountScope,
        category: String,
        amount: Double,
        currency: CurrencyCode,
        bank: BankAccount,
        description: String,
        dateIso: String
    ): Result<Unit> = runMutation(OperationType.CREATE, "expenses") {
        val uid = requireUserId()
        require(amount > 0.0) { "مبلغ المصروف يجب أن يكون أكبر من الصفر." }
        require(category.isNotBlank()) { "تصنيف المصروف مطلوب." }
        val reqId = outboxStore.newIdempotencyKey("exp")
        val batch = db.batch()
        batch.set(
            userCol(uid, "expenses").document(sanitizeDocId("exp_$reqId")),
            mapOf(
                "accountScope" to accountScope.name,
                "category" to category.trim().take(100),
                "amount" to amount,
                "currency" to currency.name,
                "bankId" to bank.id,
                "bankName" to bank.name,
                "description" to description.trim().take(300).ifBlank { category.trim() },
                "expenseDate" to dateIso,
                "clientRequestId" to reqId,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.set(
            userCol(uid, "bank_entries").document(sanitizeDocId("be_$reqId")),
            mapOf(
                "bankId" to bank.id,
                "bankName" to bank.name,
                "accountScope" to accountScope.name,
                "entryType" to BankEntryType.EXPENSE.name,
                "amount" to amount,
                "currency" to currency.name,
                "referenceNo" to reqId.takeLast(8).uppercase(),
                "description" to "مصروف [$category]: ${description.ifBlank { category }}",
                "entryDate" to dateIso,
                "clientRequestId" to reqId,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()
        outboxStore.enqueue(reqId, "مصروف تشغيلي", "$category - ${formatMoney(amount, currency)}")
    }

    // --- STAFF USERS & ROLES (GM-ONLY PROVISIONING, HASHED PASSWORDS ONLY) ---
    suspend fun saveStaffUser(
        staff: StaffUser,
        rawPassword: String?,
        existingStaff: List<StaffUser>
    ): Result<Unit> = runMutation(OperationType.WRITE, "staff_users") {
        val uid = requireUserId()
        val cleanName = staff.displayName.trim().take(120)
        val cleanLogin = staff.loginId.trim().lowercase().take(120)
        require(cleanName.isNotBlank()) { "الاسم الكامل للمستخدم مطلوب." }
        require(cleanLogin.length >= 3) { "اسم المستخدم أو البريد الإلكتروني يجب أن لا يقل عن 3 أحرف." }
        require(!cleanLogin.contains(' ')) { "اسم المستخدم أو البريد الإلكتروني لا يجب أن يحتوي على مسافات." }

        val detectedType = if (cleanLogin.contains('@')) StaffLoginType.EMAIL else StaffLoginType.USERNAME
        if (detectedType == StaffLoginType.EMAIL) {
            val emailOk = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(cleanLogin)
            require(emailOk) { "صيغة البريد الإلكتروني غير صحيحة." }
        } else {
            val userOk = Regex("^[a-z0-9._\\-]{3,60}$").matches(cleanLogin)
            require(userOk) { "اسم المستخدم يقبل أحرف إنجليزية وأرقام والنقطة والشرطة فقط (مثال: ahmed_acc)." }
        }

        val duplicate = existingStaff.any {
            it.id != staff.id && it.loginId.trim().lowercase() == cleanLogin
        }
        require(!duplicate) { "اسم المستخدم أو البريد الإلكتروني مسجل مسبقاً لموظف آخر." }

        val isNew = staff.id.isBlank()
        val passwordToUse = rawPassword?.trim().orEmpty()
        if (isNew && passwordToUse.length < 6) {
            throw IllegalArgumentException("كلمة المرور مطلوبة ويجب أن تكون 6 أحرف على الأقل.")
        }
        if (!isNew && passwordToUse.isNotEmpty() && passwordToUse.length < 6) {
            throw IllegalArgumentException("كلمة المرور الجديدة يجب أن تكون 6 أحرف على الأقل.")
        }

        val passwordHash = if (passwordToUse.isNotEmpty()) {
            withContext(Dispatchers.Default) { PasswordHasher.hash(passwordToUse) }
        } else {
            staff.passwordHash
        }
        require(passwordHash.length >= 20) { "تعذر تجهيز كلمة المرور المشفرة." }

        val docRef = if (isNew) {
            userCol(uid, "staff_users").document(sanitizeDocId("stf_${outboxStore.newIdempotencyKey("u")}"))
        } else {
            userCol(uid, "staff_users").document(staff.id)
        }

        val payload = mutableMapOf<String, Any>(
            "displayName" to cleanName,
            "loginId" to cleanLogin,
            "loginType" to detectedType.name,
            "passwordHash" to passwordHash,
            "role" to staff.role,
            "branch" to staff.branch.trim().take(100),
            "active" to staff.active,
            "mustChangePassword" to staff.mustChangePassword,
            "notes" to staff.notes.trim().take(300),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (isNew) {
            payload["createdByEmail"] = auth.currentUser?.email.orEmpty().take(120)
            payload["createdAt"] = FieldValue.serverTimestamp()
            docRef.set(payload).await()
        } else {
            docRef.update(payload).await()
        }
        outboxStore.enqueue(
            outboxStore.newIdempotencyKey("stf"),
            "مستخدم",
            "${if (isNew) "إضافة" else "تحديث"}: $cleanName ($cleanLogin)"
        )
    }

    suspend fun toggleStaffActive(staff: StaffUser, active: Boolean): Result<Unit> =
        runMutation(OperationType.UPDATE, "staff_users/${staff.id}") {
            val uid = requireUserId()
            require(staff.id.isNotBlank()) { "معرف المستخدم غير صالح." }
            userCol(uid, "staff_users").document(staff.id).update(
                mapOf(
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }

    suspend fun deleteStaffUser(staffId: String): Result<Unit> =
        runMutation(OperationType.DELETE, "staff_users/$staffId") {
            val uid = requireUserId()
            require(staffId.isNotBlank()) { "معرف المستخدم غير صالح." }
            userCol(uid, "staff_users").document(staffId).delete().await()
        }

    private suspend inline fun runMutation(
        op: OperationType,
        path: String,
        crossinline block: suspend () -> Unit
    ): Result<Unit> = try {
        block()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, op, path)
        Result.failure(e)
    }

    private suspend inline fun <T> runMutationValue(
        op: OperationType,
        path: String,
        crossinline block: suspend () -> T
    ): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, op, path)
        Result.failure(e)
    }
}
