package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// --- ENUMS (exact casing matches firestore.rules) ---

enum class AccountScope(val labelAr: String) {
    HAJJ("الحج الموسمي"),
    GENERAL("العمرة والخدمات العامة")
}

enum class DashboardScope(val labelAr: String) {
    HAJJ("الحج الموسمي"),
    GENERAL("العمرة والخدمات"),
    ALL("الكل (المدير العام)")
}

enum class UserRole(val labelAr: String) {
    GENERAL_MANAGER("مدير عام"),
    ACCOUNTANT("محاسب"),
    HAJJ_OPS("عمليات الحج")
}

enum class CurrencyCode(val labelAr: String, val symbol: String) {
    SAR("ريال سعودي", "ر.س"),
    USD("دولار أمريكي", "$"),
    YER("ريال يمني", "ر.ي")
}

enum class TravelMode(val labelAr: String) {
    AIR("جوًا"),
    AIR_EXTERNAL("جوًا من الخارج"),
    LAND("برًا")
}

enum class Gender(val labelAr: String) {
    MALE("ذكر"),
    FEMALE("أنثى")
}

enum class RoomCity(val labelAr: String) {
    MAKKAH("مكة المكرمة"),
    MADINAH("المدينة المنورة")
}

enum class RoomGenderType(val labelAr: String) {
    MALE("رجال"),
    FEMALE("نساء"),
    FAMILY("عائلة / محارم")
}

enum class GeneralServiceType(val labelAr: String) {
    UMRAH("عمرة"),
    FAMILY_VISIT("زيارة عائلية"),
    WORK_VISA("تأشيرة عمل"),
    FLIGHT_TICKET("تذكرة طيران مستقلة"),
    SECURITY_CLEARANCE("موافقة أمنية"),
    OMAN_VISA("تأشيرة عُمان"),
    UMRAH_RENEWAL("تجديد عمرة"),
    CASH_TRANSFER("حوالة نقدية")
}

enum class BookingStage(val labelAr: String) {
    NEW("جديد"),
    MINISTRY("في الوزارة"),
    VISA_ISSUED("صدرت التأشيرة"),
    CANCELLED("ملغي"),
    COMPLETED("مكتمل")
}

enum class BookingStatus(val labelAr: String) {
    ACTIVE("نشط"),
    CANCELLED("ملغي")
}

enum class PayerType(val labelAr: String) {
    CUSTOMER("عميل"),
    AGENT("وكيل"),
    PILGRIM("حاج")
}

enum class PaymentMethod(val labelAr: String) {
    CASH("نقدًا"),
    BANK("تحويل بنكي")
}

enum class IssuerScope(val labelAr: String) {
    HAJJ("الحج"),
    GENERAL("العمرة والخدمات"),
    BOTH("الكل")
}

enum class BankKind(val labelAr: String) {
    BANK("بنك"),
    CASHBOX("صندوق")
}

enum class BankEntryType(val labelAr: String) {
    INFLOW("وارد عملاء"),
    ISSUER_PAYOUT("سداد جهة إصدار"),
    EXPENSE("مصروف تشغيلي"),
    REFUND("مرتجع دائن")
}

enum class StaffLoginType(val labelAr: String) {
    USERNAME("اسم مستخدم"),
    EMAIL("بريد إلكتروني")
}

inline fun <reified T : Enum<T>> safeEnum(raw: String, fallback: T): T =
    enumValues<T>().firstOrNull { it.name == raw } ?: fallback

// --- MULTI-CURRENCY INDEPENDENT BALANCES (NEVER MERGED) ---

data class MultiCurrencyBalance(
    val sar: Double = 0.0,
    val usd: Double = 0.0,
    val yer: Double = 0.0
) {
    fun byCurrency(code: CurrencyCode): Double = when (code) {
        CurrencyCode.SAR -> sar
        CurrencyCode.USD -> usd
        CurrencyCode.YER -> yer
    }

    operator fun plus(other: MultiCurrencyBalance): MultiCurrencyBalance =
        MultiCurrencyBalance(sar + other.sar, usd + other.usd, yer + other.yer)

    operator fun minus(other: MultiCurrencyBalance): MultiCurrencyBalance =
        MultiCurrencyBalance(sar - other.sar, usd - other.usd, yer - other.yer)

    fun hasNonZero(): Boolean =
        kotlin.math.abs(sar) > 0.005 || kotlin.math.abs(usd) > 0.005 || kotlin.math.abs(yer) > 0.005
}

// --- FIRESTORE DATA MODELS ---

@Keep
@IgnoreExtraProperties
data class AgencySettings(
    @DocumentId val id: String = "",
    val agencyName: String = "وكالة الفنيني للسفريات والسياحة",
    val branchName: String = "المركز الرئيسي - إب - شارع تعز",
    val phone: String = "772509868 - 712305070",
    val licenseNo: String = "",
    val activeSeason: String = "1448هـ - 2027م",
    val userRole: String = UserRole.GENERAL_MANAGER.name,
    val nextReceiptSeq: Long = 1001L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StaffUser(
    @DocumentId val id: String = "",
    val displayName: String = "",
    val loginId: String = "",
    val loginType: String = StaffLoginType.USERNAME.name,
    val passwordHash: String = "",
    val role: String = UserRole.ACCOUNTANT.name,
    val branch: String = "المركز الرئيسي - إب",
    val active: Boolean = true,
    val mustChangePassword: Boolean = false,
    val notes: String = "",
    val createdByEmail: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class StaffSession(
    val staffId: String,
    val displayName: String,
    val loginId: String,
    val role: UserRole,
    val branch: String,
    val isOwnerGoogleSession: Boolean = false
)

@Keep
@IgnoreExtraProperties
data class ExchangeRate(
    @DocumentId val id: String = "",
    val effectiveDate: String = todayIso(),
    val usdToSar: Double = 3.75,
    val sarToYer: Double = 140.0,
    val usdToYer: Double = 525.0,
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SeasonTariff(
    @DocumentId val id: String = "",
    val season: String = "1448هـ - 2027م",
    val travelMode: String = TravelMode.AIR.name,
    val programPrice: Double = 0.0,
    val programCost: Double = 0.0,
    val programCurrency: String = CurrencyCode.SAR.name,
    val ticketPrice: Double = 0.0,
    val ticketCost: Double = 0.0,
    val ticketCurrency: String = CurrencyCode.USD.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Agent(
    @DocumentId val id: String = "",
    val name: String = "",
    val phone: String = "",
    val city: String = "",
    val openingSar: Double = 0.0,
    val openingUsd: Double = 0.0,
    val openingYer: Double = 0.0,
    val creditSar: Double = 0.0,
    val creditUsd: Double = 0.0,
    val creditYer: Double = 0.0,
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Customer(
    @DocumentId val id: String = "",
    val name: String = "",
    val phone: String = "",
    val city: String = "",
    val agentId: String = "",
    val agentName: String = "",
    val openingSar: Double = 0.0,
    val openingUsd: Double = 0.0,
    val openingYer: Double = 0.0,
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Pilgrim(
    @DocumentId val id: String = "",
    val fullName: String = "",
    val passportNumber: String = "",
    val passportExpiryDate: String = "",
    val birthDate: String = "",
    val gender: String = Gender.MALE.name,
    val phone: String = "",
    val hostPhone: String = "",
    val mahramName: String = "",
    val mahramRelation: String = "",
    val travelMode: String = TravelMode.AIR.name,
    val customerId: String = "",
    val customerName: String = "",
    val agentId: String = "",
    val agentName: String = "",
    val issuerName: String = "",
    val recordGroup: String = "السجل العام",
    val hasPassport: Boolean = false,
    val hasPhotos: Boolean = false,
    val hasFeesPaid: Boolean = false,
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    /** Priority contact phone for Mahram/Contact roster (never exposes host phone). */
    fun preferredContactPhone(fallbackCustomerPhone: String = ""): String =
        when {
            phone.isNotBlank() -> phone
            fallbackCustomerPhone.isNotBlank() -> fallbackCustomerPhone
            else -> "—"
        }

    fun missingItems(): List<String> = buildList {
        if (!hasPassport) add("الجواز الأصلي")
        if (!hasPhotos) add("صور 4×6 خلفية بيضاء")
        if (!hasFeesPaid) add("الرسوم الأولية")
    }
}

@Keep
@IgnoreExtraProperties
data class HajjBooking(
    @DocumentId val id: String = "",
    val groupId: String = "",
    val primaryMember: Boolean = true,
    val season: String = "1448هـ - 2027م",
    val pilgrimId: String = "",
    val pilgrimName: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val agentId: String = "",
    val agentName: String = "",
    val issuerId: String = "",
    val issuerName: String = "",
    val travelMode: String = TravelMode.AIR.name,
    val programPrice: Double = 0.0,
    val programCost: Double = 0.0,
    val programCurrency: String = CurrencyCode.SAR.name,
    val ticketPrice: Double = 0.0,
    val ticketCost: Double = 0.0,
    val ticketCurrency: String = CurrencyCode.USD.name,
    val exchangeRateUsdToSar: Double = 3.75,
    val discountAmount: Double = 0.0,
    val discountReason: String = "",
    val paidProgram: Double = 0.0,
    val paidTicket: Double = 0.0,
    val status: String = BookingStatus.ACTIVE.name,
    val bookingDate: String = todayIso(),
    val clientRequestId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun programRemaining(): Double = (programPrice - discountAmount - paidProgram).coerceAtLeast(0.0)
    fun ticketRemaining(): Double = (ticketPrice - paidTicket).coerceAtLeast(0.0)

    /** Profit evaluated strictly in SAR using booking-date USD rate and active YER rate. */
    fun profitInSar(sarToYer: Double = 140.0): Double {
        if (status == BookingStatus.CANCELLED.name) return 0.0
        val progDiff = (programPrice - discountAmount - programCost) * toSarRate(programCurrency, exchangeRateUsdToSar, sarToYer)
        val tickDiff = (ticketPrice - ticketCost) * toSarRate(ticketCurrency, exchangeRateUsdToSar, sarToYer)
        return progDiff + tickDiff
    }
}

@Keep
@IgnoreExtraProperties
data class RoomAssignment(
    @DocumentId val id: String = "",
    val season: String = "1448هـ - 2027م",
    val city: String = RoomCity.MAKKAH.name,
    val hotelName: String = "",
    val roomNumber: String = "",
    val capacity: Long = 4L,
    val genderType: String = RoomGenderType.MALE.name,
    val occupantIds: List<String> = emptyList(),
    val occupantNames: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GeneralBooking(
    @DocumentId val id: String = "",
    val serviceType: String = GeneralServiceType.UMRAH.name,
    val title: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val agentId: String = "",
    val agentName: String = "",
    val issuerId: String = "",
    val issuerName: String = "",
    val travelerCount: Long = 1L,
    val saleAmount: Double = 0.0,
    val costAmount: Double = 0.0,
    val currency: String = CurrencyCode.SAR.name,
    val exchangeRateUsdToSar: Double = 3.75,
    val discountAmount: Double = 0.0,
    val discountReason: String = "",
    val paidAmount: Double = 0.0,
    val stage: String = BookingStage.NEW.name,
    val bookingDate: String = todayIso(),
    val notes: String = "",
    val clientRequestId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    /** Cash Transfer is strictly booked as customer debt WITHOUT multiplying by travelers. */
    fun totalDebt(): Double {
        if (stage == BookingStage.CANCELLED.name) return 0.0
        val gross = if (serviceType == GeneralServiceType.CASH_TRANSFER.name) {
            saleAmount
        } else {
            saleAmount * travelerCount.coerceAtLeast(1L)
        }
        return (gross - discountAmount).coerceAtLeast(0.0)
    }

    fun remaining(): Double = (totalDebt() - paidAmount).coerceAtLeast(0.0)

    /** Cash Transfer yields ZERO service revenue/profit. */
    fun profitInSar(sarToYer: Double = 140.0): Double {
        if (stage == BookingStage.CANCELLED.name) return 0.0
        if (serviceType == GeneralServiceType.CASH_TRANSFER.name) return 0.0
        val grossSale = saleAmount * travelerCount.coerceAtLeast(1L) - discountAmount
        val grossCost = costAmount * travelerCount.coerceAtLeast(1L)
        return (grossSale - grossCost) * toSarRate(currency, exchangeRateUsdToSar, sarToYer)
    }
}

@Keep
@IgnoreExtraProperties
data class Receipt(
    @DocumentId val id: String = "",
    val receiptNumber: String = "",
    val accountScope: String = AccountScope.HAJJ.name,
    val payerType: String = PayerType.CUSTOMER.name,
    val payerId: String = "",
    val payerName: String = "",
    val amount: Double = 0.0,
    val currency: String = CurrencyCode.SAR.name,
    val exchangeRate: Double = 1.0,
    val discountAmount: Double = 0.0,
    val discountReason: String = "",
    val paymentMethod: String = PaymentMethod.CASH.name,
    val bankId: String = "",
    val bankName: String = "",
    val receiptDate: String = todayIso(),
    val allocationLines: List<String> = emptyList(),
    val note: String = "",
    val clientRequestId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Issuer(
    @DocumentId val id: String = "",
    val name: String = "",
    val accountScope: String = IssuerScope.BOTH.name,
    val phone: String = "",
    val dueProgramSar: Double = 0.0,
    val dueTicketSar: Double = 0.0,
    val dueUsd: Double = 0.0,
    val dueYer: Double = 0.0,
    val creditRefundSar: Double = 0.0,
    val paidSar: Double = 0.0,
    val paidUsd: Double = 0.0,
    val paidYer: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun netRemainingSar(): Double = (dueProgramSar + dueTicketSar - creditRefundSar - paidSar)
    fun netRemainingUsd(): Double = (dueUsd - paidUsd)
    fun netRemainingYer(): Double = (dueYer - paidYer)
}

@Keep
@IgnoreExtraProperties
data class BankAccount(
    @DocumentId val id: String = "",
    val name: String = "",
    val accountNumber: String = "",
    val kind: String = BankKind.CASHBOX.name,
    val openingSar: Double = 0.0,
    val openingUsd: Double = 0.0,
    val openingYer: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BankEntry(
    @DocumentId val id: String = "",
    val bankId: String = "",
    val bankName: String = "",
    val accountScope: String = AccountScope.HAJJ.name,
    val entryType: String = BankEntryType.INFLOW.name,
    val amount: Double = 0.0,
    val currency: String = CurrencyCode.SAR.name,
    val referenceNo: String = "",
    val description: String = "",
    val entryDate: String = todayIso(),
    val clientRequestId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Expense(
    @DocumentId val id: String = "",
    val accountScope: String = AccountScope.GENERAL.name,
    val category: String = "",
    val amount: Double = 0.0,
    val currency: String = CurrencyCode.SAR.name,
    val bankId: String = "",
    val bankName: String = "",
    val description: String = "",
    val expenseDate: String = todayIso(),
    val clientRequestId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

// --- ELIGIBILITY & ACCOUNTING HELPERS ---

data class PilgrimEligibility(
    val eligible: Boolean,
    val ageYears: Int?,
    val ageValid: Boolean,
    val passportValid: Boolean,
    val issues: List<String>
)

private const val MIN_HAJJ_AGE_YEARS = 15
private const val PASSPORT_MIN_VALIDITY_ISO = "2027-12-31"

fun checkPilgrimEligibility(
    birthDateIso: String,
    passportExpiryIso: String,
    referenceDateIso: String = todayIso()
): PilgrimEligibility {
    val age = computeAgeYears(birthDateIso, referenceDateIso)
    val ageValid = age != null && age >= MIN_HAJJ_AGE_YEARS
    val passportValid = passportExpiryIso.trim().length >= 10 &&
        passportExpiryIso.trim() > PASSPORT_MIN_VALIDITY_ISO
    val issues = buildList {
        if (age == null) add("تاريخ الميلاد غير صالح")
        else if (!ageValid) add("العمر أقل من 15 سنة ($age سنة)")
        if (!passportValid) add("الجواز ينتهي قبل أو في 2027-12-31")
    }
    return PilgrimEligibility(
        eligible = ageValid && passportValid,
        ageYears = age,
        ageValid = ageValid,
        passportValid = passportValid,
        issues = issues
    )
}

fun computeAgeYears(birthDateIso: String, referenceDateIso: String = todayIso()): Int? {
    val birth = parseIsoDate(birthDateIso) ?: return null
    val ref = parseIsoDate(referenceDateIso) ?: return null
    val bCal = Calendar.getInstance().apply { time = birth }
    val rCal = Calendar.getInstance().apply { time = ref }
    var age = rCal.get(Calendar.YEAR) - bCal.get(Calendar.YEAR)
    val rMonth = rCal.get(Calendar.MONTH)
    val bMonth = bCal.get(Calendar.MONTH)
    if (rMonth < bMonth || (rMonth == bMonth && rCal.get(Calendar.DAY_OF_MONTH) < bCal.get(Calendar.DAY_OF_MONTH))) {
        age--
    }
    return age
}

fun parseIsoDate(raw: String): Date? = try {
    SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(raw.trim())
} catch (_: Exception) {
    null
}

fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

fun toSarRate(currency: String, usdToSar: Double, sarToYer: Double = 140.0): Double = when (currency) {
    CurrencyCode.SAR.name -> 1.0
    CurrencyCode.USD.name -> usdToSar.coerceAtLeast(0.01)
    CurrencyCode.YER.name -> 1.0 / sarToYer.coerceAtLeast(0.01)
    else -> 1.0
}

fun convertCurrency(
    amount: Double,
    from: CurrencyCode,
    to: CurrencyCode,
    rate: ExchangeRate
): Double {
    if (from == to) return amount
    val inSar = when (from) {
        CurrencyCode.SAR -> amount
        CurrencyCode.USD -> amount * rate.usdToSar.coerceAtLeast(0.01)
        CurrencyCode.YER -> amount / rate.sarToYer.coerceAtLeast(0.01)
    }
    return when (to) {
        CurrencyCode.SAR -> inSar
        CurrencyCode.USD -> inSar / rate.usdToSar.coerceAtLeast(0.01)
        CurrencyCode.YER -> inSar * rate.sarToYer.coerceAtLeast(0.01)
    }
}

fun formatMoney(amount: Double, currency: CurrencyCode? = null): String {
    val symbols = DecimalFormatSymbols(Locale.US)
    val df = DecimalFormat("#,##0.##", symbols)
    val formatted = df.format(amount)
    return if (currency == null) formatted else "$formatted ${currency.symbol}"
}

/** Standard accounting remaining balance formula: Bookings - Discounts - Payments + Opening */
fun calculateRemaining(
    totalBookings: Double,
    discounts: Double,
    payments: Double,
    openingBalance: Double = 0.0
): Double = totalBookings - discounts - payments + openingBalance

/** Firestore safe document ID generator */
fun sanitizeDocId(raw: String): String =
    raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120).ifBlank { "doc_${System.currentTimeMillis()}" }
