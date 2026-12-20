package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.print.PrintAttributes
import android.print.PrintManager
import android.util.Base64
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.R
import com.example.viewmodel.AgencyDataSnapshot
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class ReceiptPrintMeta(
    val payerPhone: String = "",
    val remainingDueText: String = "",
    val referenceText: String = ""
)

private data class LetterheadSlices(
    val headerUri: String,
    val watermarkUri: String,
    val footerUri: String
)

/**
 * Generates pixel-aligned official Arabic RTL documents via Android PrintManager directly onto:
 * - Official A4 Portrait Letterhead (`R.drawable.template_letterhead_a4`)
 * - Official Landscape Receipt Voucher (`R.drawable.template_receipt_voucher`)
 *
 * Key print-reliability design:
 * - Decodes raw unscaled pixels (`inScaled = false`) so DPI never shifts coordinates.
 * - Splits the A4 letterhead into exact Header (0..17.53%), Watermark (17.53..91.07%),
 *   and Footer (91.07..100%) bands.
 * - Places Header inside `<thead>` and Footer inside `<tfoot>` so BOTH repeat crisply
 *   on every printed page — never hidden behind `body` white background or dropped by WebView.
 * - Keeps a strong reference to the active print WebView and waits until all embedded images
 *   finish decoding (`naturalWidth > 0`) before opening Android PrintManager.
 * - Supports "Pre-printed Stationery Mode" (replaces images with exact-height empty spacers).
 */
object AgencyPrintHelper {

    private const val PREFS_NAME = "alfonini_print_prefs"
    private const val KEY_PRE_PRINTED = "pre_printed_stationery_mode"

    // Exact calibrated ratios measured on template_letterhead_a4.jpg (1240 x 1746)
    private const val LH_HEADER_END_RATIO = 306f / 1746f    // 17.53% (~52mm on 297mm A4)
    private const val LH_FOOTER_START_RATIO = 1590f / 1746f // 91.07% (~26.5mm footer band)
    private const val LH_HEADER_MM = "52mm"
    private const val LH_FOOTER_MM = "26.5mm"

    @Volatile
    private var cachedLetterheadSlices: LetterheadSlices? = null

    @Volatile
    private var cachedReceiptDataUri: String? = null

    // Prevent WebView GC before Android PrintManager finishes creating the PDF document
    @Volatile
    private var activePrintWebView: WebView? = null

    fun isPrePrintedMode(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_PRE_PRINTED, false)

    fun setPrePrintedMode(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PRE_PRINTED, enabled)
            .apply()
    }

    private fun decodeUnscaled(context: Context, resId: Int): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply {
                inScaled = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeResource(context.resources, resId, opts)
        } catch (_: Exception) {
            null
        }
    }

    private fun bitmapToJpegDataUri(bitmap: Bitmap, quality: Int = 92): String {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private fun getLetterheadSlices(context: Context): LetterheadSlices? {
        cachedLetterheadSlices?.let { return it }
        return try {
            val full = decodeUnscaled(context, R.drawable.template_letterhead_a4) ?: return null
            val w = full.width
            val h = full.height
            val headerEnd = (h * LH_HEADER_END_RATIO).roundToInt().coerceIn(1, h - 2)
            val footerStart = (h * LH_FOOTER_START_RATIO).roundToInt().coerceIn(headerEnd + 1, h - 1)

            val headerBmp = Bitmap.createBitmap(full, 0, 0, w, headerEnd)
            val watermarkBmp = Bitmap.createBitmap(full, 0, headerEnd, w, footerStart - headerEnd)
            val footerBmp = Bitmap.createBitmap(full, 0, footerStart, w, h - footerStart)

            val slices = LetterheadSlices(
                headerUri = bitmapToJpegDataUri(headerBmp, 94),
                watermarkUri = bitmapToJpegDataUri(watermarkBmp, 82),
                footerUri = bitmapToJpegDataUri(footerBmp, 94)
            )
            if (headerBmp !== full) headerBmp.recycle()
            if (watermarkBmp !== full) watermarkBmp.recycle()
            if (footerBmp !== full) footerBmp.recycle()
            full.recycle()

            cachedLetterheadSlices = slices
            slices
        } catch (_: Exception) {
            null
        }
    }

    private fun getReceiptDataUri(context: Context): String {
        cachedReceiptDataUri?.let { return it }
        return try {
            val raw = decodeUnscaled(context, R.drawable.template_receipt_voucher) ?: return ""
            val uri = bitmapToJpegDataUri(raw, 92)
            raw.recycle()
            cachedReceiptDataUri = uri
            uri
        } catch (_: Exception) {
            ""
        }
    }

    /** Look up payer phone & current remaining balance to fill the bottom boxes of the receipt voucher. */
    fun resolveReceiptMeta(data: AgencyDataSnapshot, receipt: Receipt): ReceiptPrintMeta {
        val payerType = safeEnum(receipt.payerType, PayerType.CUSTOMER)
        val scope = safeEnum(receipt.accountScope, AccountScope.HAJJ)
        val cur = safeEnum(receipt.currency, CurrencyCode.SAR)

        val phone = when (payerType) {
            PayerType.AGENT -> data.agents.find { it.id == receipt.payerId }?.phone.orEmpty()
            PayerType.CUSTOMER -> data.customers.find { it.id == receipt.payerId }?.phone.orEmpty()
            PayerType.PILGRIM -> data.pilgrims.find { it.id == receipt.payerId }?.let { p ->
                val fallback = data.customers.find { it.id == p.customerId }?.phone.orEmpty()
                p.preferredContactPhone(fallback).takeIf { it != "—" }.orEmpty()
            }.orEmpty()
        }

        val remainingSameCurrency: Double = if (receipt.payerId.isBlank() || receipt.payerId == "direct") {
            0.0
        } else if (scope == AccountScope.HAJJ) {
            data.hajjBookings
                .filter {
                    it.status == BookingStatus.ACTIVE.name && when (payerType) {
                        PayerType.AGENT -> it.agentId == receipt.payerId
                        PayerType.CUSTOMER -> it.customerId == receipt.payerId
                        PayerType.PILGRIM -> it.pilgrimId == receipt.payerId
                    }
                }
                .sumOf { hb ->
                    val pDue = if (hb.programCurrency == cur.name) hb.programRemaining() else 0.0
                    val tDue = if (hb.ticketCurrency == cur.name) hb.ticketRemaining() else 0.0
                    pDue + tDue
                }
        } else {
            data.generalBookings
                .filter {
                    it.stage != BookingStage.CANCELLED.name && it.currency == cur.name && when (payerType) {
                        PayerType.AGENT -> it.agentId == receipt.payerId
                        PayerType.CUSTOMER -> it.customerId == receipt.payerId
                        PayerType.PILGRIM -> false
                    }
                }
                .sumOf { it.remaining() }
        }

        val refText = if (scope == AccountScope.HAJJ) "حساب الحج" else "عمرة / خدمات"
        val dueText = if (remainingSameCurrency > 0.005) {
            formatMoney(remainingSameCurrency, cur)
        } else {
            "0 ${cur.symbol}"
        }

        return ReceiptPrintMeta(
            payerPhone = phone,
            remainingDueText = dueText,
            referenceText = refText
        )
    }

    fun printOfficialReceipt(
        context: Context,
        settings: AgencySettings,
        receipt: Receipt,
        meta: ReceiptPrintMeta = ReceiptPrintMeta(),
        prePrintedMode: Boolean = isPrePrintedMode(context)
    ) {
        val currency = safeEnum(receipt.currency, CurrencyCode.SAR)
        val scopeLabel = safeEnum(receipt.accountScope, AccountScope.HAJJ).labelAr
        val method = safeEnum(receipt.paymentMethod, PaymentMethod.CASH)
        val isCash = method == PaymentMethod.CASH

        val dateParts = parseDateParts(receipt.receiptDate)
        val bgUri = if (prePrintedMode) "" else getReceiptDataUri(context)

        val yerValue = if (currency == CurrencyCode.YER) formatMoney(receipt.amount) else ""
        val foreignValue = if (currency != CurrencyCode.YER) {
            "${formatMoney(receipt.amount)} ${currency.symbol}"
        } else ""

        val amountWords = amountToArabicWords(receipt.amount, currency)
        val rateText = when (currency) {
            CurrencyCode.SAR -> "1.00 (أساس)"
            CurrencyCode.USD -> "1 USD = ${formatMoney(receipt.exchangeRate)} ر.س"
            CurrencyCode.YER -> {
                val inv = if (receipt.exchangeRate > 0.0) 1.0 / receipt.exchangeRate else 0.0
                if (inv > 1.0) "1 ر.س = ${formatMoney(inv)} ر.ي"
                else "1 ر.ي = ${String.format(java.util.Locale.US, "%.4f", receipt.exchangeRate)} ر.س"
            }
        }

        val methodDetail = if (isCash) "نقداً" else "تحويل / شيك"
        val bankDisplay = if (receipt.bankName.isNotBlank()) receipt.bankName else if (isCash) "الصندوق الرئيسي" else "—"

        val purposeRaw = buildString {
            if (receipt.allocationLines.isNotEmpty()) {
                append(receipt.allocationLines.take(3).joinToString(" ، ") { line ->
                    line.substringBefore(" | ").trim()
                })
                if (receipt.allocationLines.size > 3) {
                    append(" (+${receipt.allocationLines.size - 3} أخرى)")
                }
            } else {
                append("دفعة لحساب ${receipt.payerName.ifBlank { "العميل" }} ($scopeLabel)")
            }
            if (receipt.discountAmount > 0.0) {
                append(" — خصم: ${formatMoney(receipt.discountAmount, currency)}")
            }
            if (receipt.note.isNotBlank()) {
                append(" — ${receipt.note}")
            }
        }

        val referenceDisplay = meta.referenceText.ifBlank {
            if (receipt.accountScope == AccountScope.HAJJ.name) "حساب الحج" else "عمرة / خدمات"
        }

        val bgStyle = if (bgUri.isNotBlank()) {
            """<img class="tpl-bg" src="$bgUri" alt="سند قبض رسمي" />"""
        } else ""

        // Exact percentage coordinates calibrated from template_receipt_voucher.jpg (1600 x 988)
        val html = """
        <!DOCTYPE html>
        <html lang="ar" dir="rtl">
        <head>
            <meta charset="utf-8" />
            <style>
                @page { size: A5 landscape; margin: 0; }
                * { box-sizing: border-box; }
                html, body {
                    margin: 0;
                    padding: 0;
                    width: 210mm;
                    height: 148mm;
                    font-family: sans-serif;
                    color: #0E395C;
                    background: transparent;
                    -webkit-print-color-adjust: exact;
                    print-color-adjust: exact;
                }
                .page-wrap {
                    width: 210mm;
                    height: 148mm;
                    display: flex;
                    align-items: center;
                    justify-content: center;
                    background: #FFFFFF;
                }
                .voucher {
                    position: relative;
                    width: 210mm;
                    height: 129.68mm;
                    overflow: hidden;
                    isolation: isolate;
                }
                .tpl-bg {
                    position: absolute;
                    top: 0;
                    left: 0;
                    width: 100%;
                    height: 100%;
                    display: block;
                    z-index: 0;
                }
                .f {
                    position: absolute;
                    z-index: 2;
                    display: flex;
                    align-items: center;
                    font-weight: 700;
                    color: #0E395C;
                    line-height: 1.15;
                    overflow: hidden;
                    white-space: nowrap;
                }
                .center { justify-content: center; text-align: center; }
                .right { justify-content: flex-start; text-align: right; }
                .ltr { direction: ltr; unicode-bidi: embed; }
                .tnum { font-variant-numeric: tabular-nums; }
                .num-red { color: #B3261E; font-size: 11.5pt; letter-spacing: 0.3px; }
                .amt-text { font-size: 10.5pt; color: #0B3A5E; }
                .chk { font-size: 15pt; color: #0E395C; font-weight: 900; }
                .field-main { font-size: 10.5pt; color: #102A43; }
                .field-words { font-size: 9pt; color: #0E395C; white-space: normal; line-height: 1.15; }
                .field-sm { font-size: 8.6pt; color: #0E395C; }
                .purpose {
                    font-size: 9pt;
                    color: #102A43;
                    white-space: normal;
                    align-items: flex-end;
                    padding-bottom: 1px;
                }
                .meta-note {
                    font-size: 7.3pt;
                    color: #4E5B68;
                    font-weight: 600;
                }
            </style>
        </head>
        <body>
            <div class="page-wrap">
                <div class="voucher">
                    $bgStyle

                    <!-- Top-Right Amount Boxes (يمني / أجنبي) -->
                    <div class="f center tnum amt-text ltr" style="left: 77.2%; width: 8.8%; top: 37.35%; height: 4.95%;">${escapeHtml(yerValue)}</div>
                    <div class="f center tnum amt-text ltr" style="left: 77.2%; width: 8.8%; top: 43.75%; height: 4.95%;">${escapeHtml(foreignValue)}</div>

                    <!-- Payment Method Radio Marks (نقداً / شيك) -->
                    ${if (isCash) """<div class="f center chk" style="left: 59.9%; width: 2.8%; top: 36.8%; height: 3.6%;">✓</div>""" else ""}
                    ${if (!isCash) """<div class="f center chk" style="left: 52.9%; width: 2.8%; top: 36.8%; height: 3.6%;">✓</div>""" else ""}

                    <!-- Top-Left Receipt No, Date (DD / MM / YYYY), Reference -->
                    <div class="f center num-red tnum ltr" style="left: 19.3%; width: 11.4%; top: 31.8%; height: 4.1%;">${escapeHtml(receipt.receiptNumber)}</div>

                    <div class="f center field-sm tnum ltr" style="left: 27.6%; width: 2.8%; top: 37.4%; height: 3.9%;">${dateParts.day}</div>
                    <div class="f center field-sm tnum ltr" style="left: 23.0%; width: 4.1%; top: 37.4%; height: 3.9%;">${dateParts.month}</div>
                    <div class="f center field-sm tnum ltr" style="left: 18.2%; width: 4.3%; top: 37.4%; height: 3.9%;">${dateParts.yearFull}</div>

                    <div class="f center field-sm" style="left: 19.8%; width: 13.1%; top: 44.0%; height: 4.4%;">${escapeHtml(referenceDisplay)}</div>

                    <!-- Row 1: إستلمت من الأخ / -->
                    <div class="f right field-main" style="left: 35.5%; width: 45.2%; top: 49.4%; height: 3.8%;">${escapeHtml(receipt.payerName.ifBlank { "—" })}</div>

                    <!-- Row 2: مبلغ وقدره / + سعر الصرف -->
                    <div class="f right field-words" style="left: 48.6%; width: 33.1%; top: 57.6%; height: 4.05%;">${escapeHtml(amountWords)}</div>
                    <div class="f center field-sm tnum ltr" style="left: 19.5%; width: 17.4%; top: 57.6%; height: 4.05%;">${escapeHtml(rateText)}</div>

                    <!-- Row 3: نقداً / شيك رقم + على بنك + بتاريخ -->
                    <div class="f center field-sm" style="left: 69.9%; width: 10.6%; top: 63.3%; height: 3.8%;">${escapeHtml(methodDetail)}</div>
                    <div class="f center field-sm" style="left: 36.5%; width: 13.4%; top: 63.3%; height: 3.8%;">${escapeHtml(bankDisplay)}</div>
                    <div class="f center field-sm tnum ltr" style="left: 24.7%; width: 2.3%; top: 63.6%; height: 3.6%;">${dateParts.day}</div>
                    <div class="f center field-sm tnum ltr" style="left: 21.2%; width: 3.1%; top: 63.6%; height: 3.6%;">${dateParts.month}</div>
                    <div class="f center field-sm tnum ltr" style="left: 18.0%; width: 2.8%; top: 63.6%; height: 3.6%;">${dateParts.yearShort}</div>

                    <!-- Row 4: وذلك مقابل / -->
                    <div class="f right purpose" style="left: 25.0%; width: 56.6%; top: 69.8%; height: 4.1%;">${escapeHtml(purposeRaw)}</div>

                    <!-- Row 5: رقم التلفون + المبلغ المستحق -->
                    <div class="f center field-sm tnum ltr" style="left: 64.5%; width: 18.2%; top: 77.9%; height: 4.3%;">${escapeHtml(meta.payerPhone)}</div>
                    <div class="f center field-sm tnum" style="left: 34.5%; width: 18.3%; top: 78.0%; height: 4.3%;">${escapeHtml(meta.remainingDueText)}</div>

                    <!-- Subtle Signature & Agency Stamp Footer inside safe reconstructed bottom zone -->
                    <div class="f center meta-note" style="left: 64.5%; width: 18.2%; top: 86.2%; height: 3.5%;">أمين الصندوق / المحاسب</div>
                    <div class="f center meta-note" style="left: 39.5%; width: 18.2%; top: 86.2%; height: 3.5%;">توقيع المستلم</div>
                    <div class="f center meta-note" style="left: 18.2%; width: 16.5%; top: 86.2%; height: 3.5%;">الختم الرسمي</div>
                    <div class="f center meta-note" style="left: 18.2%; width: 64.5%; top: 90.0%; height: 2.5%; opacity: 0.65;">${escapeHtml(settings.agencyName)} • طبعة النظام بتاريخ ${todayIso()}</div>
                </div>
            </div>
        </body>
        </html>
        """.trimIndent()

        val mediaA5Landscape = PrintAttributes.MediaSize.ISO_A5.asLandscape()
        printHtml(context, "سند_قبض_${receipt.receiptNumber}", html, mediaA5Landscape)
    }

    /**
     * Prints statements, Umrah reports, Hajj rosters, and financial reports directly on the
     * Official A4 Portrait Letterhead (`template_letterhead_a4`).
     *
     * Header and Footer bands are rendered inside `<thead>` and `<tfoot>` so they ALWAYS
     * appear cleanly on every page — never masked by CSS `z-index` or dropped on page 2+.
     */
    fun printTableReport(
        context: Context,
        settings: AgencySettings,
        title: String,
        subtitle: String,
        headers: List<String>,
        rows: List<List<String>>,
        summaryLines: List<String> = emptyList(),
        prePrintedMode: Boolean = isPrePrintedMode(context)
    ) {
        val slices = if (prePrintedMode) null else getLetterheadSlices(context)

        val thead = headers.joinToString("") { "<th>${escapeHtml(it)}</th>" }
        val tbody = if (rows.isEmpty()) {
            "<tr><td colspan='${headers.size}' style='text-align:center; padding:16px;'>لا توجد بيانات مطابقة</td></tr>"
        } else {
            rows.joinToString("") { cols ->
                "<tr>" + cols.joinToString("") { "<td>${escapeHtml(it)}</td>" } + "</tr>"
            }
        }
        val summaryHtml = if (summaryLines.isEmpty()) "" else {
            "<div class='summary-box'>" + summaryLines.joinToString("") { "<div class='summary-line'>${escapeHtml(it)}</div>" } + "</div>"
        }

        val headerCellHtml = if (slices != null) {
            """<img class="lh-band" src="${slices.headerUri}" alt="ترويسة وكالة الفنيني الرسمية" />"""
        } else {
            """<div class="lh-spacer-top"></div>"""
        }

        val footerCellHtml = if (slices != null) {
            """<img class="lh-band" src="${slices.footerUri}" alt="تذييل وكالة الفنيني الرسمي" />"""
        } else {
            """<div class="lh-spacer-bottom"></div>"""
        }

        val watermarkHtml = if (slices != null) {
            """<img class="lh-watermark" src="${slices.watermarkUri}" alt="" />"""
        } else ""

        val html = """
        <!DOCTYPE html>
        <html lang="ar" dir="rtl">
        <head>
            <meta charset="utf-8" />
            <style>
                @page {
                    size: A4 portrait;
                    margin: 0;
                }
                * { box-sizing: border-box; }
                html, body {
                    margin: 0;
                    padding: 0;
                    width: 100%;
                    font-family: sans-serif;
                    color: #141C24;
                    background: transparent;
                    line-height: 1.45;
                    -webkit-print-color-adjust: exact;
                    print-color-adjust: exact;
                }
                .lh-watermark {
                    position: fixed;
                    top: $LH_HEADER_MM;
                    left: 0;
                    width: 100%;
                    height: auto;
                    max-height: 218mm;
                    z-index: 0;
                    opacity: 0.72;
                    pointer-events: none;
                }
                table.page-frame {
                    position: relative;
                    z-index: 2;
                    width: 100%;
                    border-collapse: collapse;
                    background: transparent;
                }
                table.page-frame > thead {
                    display: table-header-group;
                }
                table.page-frame > tfoot {
                    display: table-footer-group;
                }
                table.page-frame > thead > tr > td,
                table.page-frame > tfoot > tr > td {
                    padding: 0;
                    margin: 0;
                    border: none;
                    background: transparent;
                    line-height: 0;
                }
                .lh-band {
                    display: block;
                    width: 100%;
                    height: auto;
                    margin: 0;
                    padding: 0;
                    border: 0;
                }
                .lh-spacer-top {
                    width: 100%;
                    height: $LH_HEADER_MM;
                }
                .lh-spacer-bottom {
                    width: 100%;
                    height: $LH_FOOTER_MM;
                }
                table.page-frame > tbody > tr > td {
                    padding: 4mm 12mm 6mm 12mm;
                    border: none;
                    vertical-align: top;
                    background: transparent;
                }
                .doc-head {
                    display: flex;
                    justify-content: space-between;
                    align-items: flex-end;
                    border-bottom: 2px solid #56A1DC;
                    padding-bottom: 7px;
                    margin-bottom: 11px;
                    background: transparent;
                }
                .doc-title {
                    margin: 0;
                    font-size: 15.5pt;
                    color: #144B7A;
                    font-weight: 800;
                }
                .doc-sub {
                    margin: 3px 0 0 0;
                    font-size: 9pt;
                    color: #4E5B68;
                }
                .doc-meta {
                    text-align: left;
                    font-size: 8.6pt;
                    color: #2874B0;
                    font-weight: 700;
                    white-space: nowrap;
                    padding-right: 12px;
                }
                .summary-box {
                    border: 1px solid #E0C75F;
                    background: rgba(251, 245, 218, 0.90);
                    border-radius: 6px;
                    padding: 8px 12px;
                    margin-bottom: 11px;
                    font-size: 9.2pt;
                    color: #4F3E07;
                    break-inside: avoid;
                }
                .summary-line { margin: 2px 0; font-weight: 600; }
                table.data-table {
                    width: 100%;
                    border-collapse: collapse;
                    margin-top: 4px;
                    font-size: 9pt;
                    background: transparent;
                }
                table.data-table thead {
                    display: table-header-group;
                }
                table.data-table th {
                    background: #2874B0;
                    color: #FFFFFF;
                    padding: 7px 6px;
                    border: 1px solid #1E5F93;
                    text-align: right;
                    font-weight: 700;
                }
                table.data-table td {
                    padding: 6px;
                    border: 1px solid #CBD5E1;
                    text-align: right;
                    background: rgba(255, 255, 255, 0.86);
                    vertical-align: top;
                }
                table.data-table tr:nth-child(even) td {
                    background: rgba(244, 248, 252, 0.90);
                }
                table.data-table tr { break-inside: avoid; }
                .sig-row {
                    display: flex;
                    justify-content: space-between;
                    margin-top: 26px;
                    padding-top: 10px;
                    border-top: 1.5px dashed #E0C75F;
                    font-size: 9.5pt;
                    font-weight: 700;
                    color: #144B7A;
                    break-inside: avoid;
                }
            </style>
        </head>
        <body>
            $watermarkHtml
            <table class="page-frame">
                <thead><tr><td>$headerCellHtml</td></tr></thead>
                <tfoot><tr><td>$footerCellHtml</td></tr></tfoot>
                <tbody>
                    <tr>
                        <td>
                            <div class="doc-head">
                                <div>
                                    <h1 class="doc-title">${escapeHtml(title)}</h1>
                                    <p class="doc-sub">${escapeHtml(subtitle)}</p>
                                </div>
                                <div class="doc-meta">
                                    <div>تاريخ الطباعة: ${todayIso()}</div>
                                    <div>الموسم: ${escapeHtml(settings.activeSeason)}</div>
                                </div>
                            </div>
                            $summaryHtml
                            <table class="data-table">
                                <thead><tr>$thead</tr></thead>
                                <tbody>$tbody</tbody>
                            </table>
                            <div class="sig-row">
                                <div>أُعد بواسطة النظام</div>
                                <div>المراجعة المالية</div>
                                <div>اعتماد المدير العام</div>
                            </div>
                        </td>
                    </tr>
                </tbody>
            </table>
        </body>
        </html>
        """.trimIndent()

        printHtml(context, title.replace(" ", "_"), html, PrintAttributes.MediaSize.ISO_A4)
    }

    /** Sample print to test physical printer coordinate alignment on the Official Receipt Voucher. */
    fun printTestReceipt(context: Context, settings: AgencySettings) {
        val sample = Receipt(
            id = "test",
            receiptNumber = "RC-${settings.nextReceiptSeq}",
            accountScope = AccountScope.HAJJ.name,
            payerType = PayerType.CUSTOMER.name,
            payerName = "محمد أحمد عبد الله اليماني",
            amount = 1500.0,
            currency = CurrencyCode.SAR.name,
            exchangeRate = 1.0,
            paymentMethod = PaymentMethod.CASH.name,
            bankName = "الصندوق الرئيسي",
            receiptDate = todayIso(),
            allocationLines = listOf("حجز حج موسمي تجريبي لاختبار محاذاة الطباعة"),
            note = "نسخة تجريبية"
        )
        printOfficialReceipt(
            context = context,
            settings = settings,
            receipt = sample,
            meta = ReceiptPrintMeta(
                payerPhone = "772509868",
                remainingDueText = "500 ر.س",
                referenceText = "تجربة طباعة"
            )
        )
    }

    /** Sample print to test physical printer margins on the Official A4 Letterhead. */
    fun printTestLetterhead(context: Context, settings: AgencySettings) {
        printTableReport(
            context = context,
            settings = settings,
            title = "اختبار محاذاة الليتر هيد الرسمي",
            subtitle = "التحقق من ظهور الترويسة والتذييل وتكرارهما في كل صفحة",
            headers = listOf("#", "البند التجريبي", "القيمة", "الملاحظة"),
            rows = listOf(
                listOf("1", "الترويسة العلوية", "52 ملم (مكررة في كل صفحة)", "شعار وكالة الفنيني + الاسم الرسمي"),
                listOf("2", "التذييل السفلي", "26.5 ملم (مكرر في كل صفحة)", "عناوين إب ومأرب وأرقام الهواتف"),
                listOf("3", "الهوامش الجانبية", "12 ملم", "متناسقة مع عرض الكليشة الرسمية")
            ),
            summaryLines = listOf("عند الطباعة على ورق مطبوع مسبقاً، فعّل خيار «ورق مطبوع مسبقاً» من الإعدادات لإخفاء صور الترويسة والتذييل.")
        )
    }

    private data class DateParts(val day: String, val month: String, val yearFull: String, val yearShort: String)

    private fun parseDateParts(iso: String): DateParts {
        val clean = iso.trim()
        val parts = clean.split("-")
        return if (parts.size == 3) {
            val y = parts[0].padStart(4, '0')
            val m = parts[1].padStart(2, '0')
            val d = parts[2].padStart(2, '0')
            DateParts(day = d, month = m, yearFull = y, yearShort = y.takeLast(2))
        } else {
            DateParts("—", "—", clean.take(4), clean.takeLast(2))
        }
    }

    /** Converts positive monetary amounts into clean Arabic Tafqeet words for the official receipt voucher. */
    internal fun amountToArabicWords(amount: Double, currency: CurrencyCode): String {
        val absVal = abs(amount)
        val whole = absVal.toLong()
        val frac = ((absVal - whole) * 100.0).roundToLong().toInt()
        val unitName = when (currency) {
            CurrencyCode.SAR -> when {
                whole == 1L -> "ريال سعودي"
                whole == 2L -> "ريالان سعوديان"
                whole in 3L..10L -> "ريالات سعودية"
                else -> "ريالاً سعودياً"
            }
            CurrencyCode.USD -> when {
                whole == 1L -> "دولار أمريكي"
                whole == 2L -> "دولاران أمريكيان"
                whole in 3L..10L -> "دولارات أمريكية"
                else -> "دولاراً أمريكياً"
            }
            CurrencyCode.YER -> when {
                whole == 1L -> "ريال يمني"
                whole == 2L -> "ريالان يمنيان"
                whole in 3L..10L -> "ريالات يمنية"
                else -> "ريالاً يمنياً"
            }
        }
        val subUnit = if (currency == CurrencyCode.USD) "سنت" else "هللة"
        val words = integerToArabic(whole)
        val fracPart = if (frac > 0) " و${integerToArabic(frac.toLong())} $subUnit" else ""
        return "فقط $words $unitName$fracPart لا غير"
    }

    private fun integerToArabic(n: Long): String {
        if (n == 0L) return "صفر"
        val ones = arrayOf("", "واحد", "اثنان", "ثلاثة", "أربعة", "خمسة", "ستة", "سبعة", "ثمانية", "تسعة")
        val teens = arrayOf(
            "عشرة", "أحد عشر", "اثنا عشر", "ثلاثة عشر", "أربعة عشر",
            "خمسة عشر", "ستة عشر", "سبعة عشر", "ثمانية عشر", "تسعة عشر"
        )
        val tens = arrayOf("", "عشرة", "عشرون", "ثلاثون", "أربعون", "خمسون", "ستون", "سبعون", "ثمانون", "تسعون")
        val hundreds = arrayOf("", "مائة", "مائتان", "ثلاثمائة", "أربعمائة", "خمسمائة", "ستمائة", "سبعمائة", "ثمانمائة", "تسعمائة")

        fun under1000(num: Int): String {
            val h = num / 100
            val rem = num % 100
            val parts = mutableListOf<String>()
            if (h > 0) parts.add(hundreds[h])
            when {
                rem in 1..9 -> parts.add(ones[rem])
                rem in 10..19 -> parts.add(teens[rem - 10])
                rem >= 20 -> {
                    val o = rem % 10
                    val t = rem / 10
                    if (o > 0) parts.add("${ones[o]} و${tens[t]}") else parts.add(tens[t])
                }
            }
            return parts.joinToString(" و")
        }

        val millions = (n / 1_000_000L).toInt()
        val thousands = ((n % 1_000_000L) / 1_000L).toInt()
        val rest = (n % 1_000L).toInt()

        val result = mutableListOf<String>()
        if (millions > 0) {
            result.add(
                when (millions) {
                    1 -> "مليون"
                    2 -> "مليونان"
                    in 3..10 -> "${under1000(millions)} ملايين"
                    else -> "${under1000(millions)} مليون"
                }
            )
        }
        if (thousands > 0) {
            result.add(
                when (thousands) {
                    1 -> "ألف"
                    2 -> "ألفان"
                    in 3..10 -> "${under1000(thousands)} آلاف"
                    else -> "${under1000(thousands)} ألف"
                }
            )
        }
        if (rest > 0) result.add(under1000(rest))
        return result.joinToString(" و")
    }

    private fun escapeHtml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun printHtml(
        context: Context,
        jobName: String,
        html: String,
        mediaSize: PrintAttributes.MediaSize
    ) {
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            val webView = WebView(context)
            activePrintWebView = webView
            webView.settings.apply {
                allowFileAccess = false
                allowContentAccess = false
                loadsImagesAutomatically = true
                blockNetworkImage = true
                javaScriptEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
            }

            var triggered = false
            fun triggerPrint() {
                if (triggered) return
                triggered = true
                val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
                val adapter = webView.createPrintDocumentAdapter(jobName)
                val attrs = PrintAttributes.Builder()
                    .setMediaSize(mediaSize)
                    .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                    .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                    .build()
                printManager.print(jobName, adapter, attrs)
            }

            fun pollImagesAndPrint(attempt: Int) {
                if (triggered) return
                if (attempt >= 8) {
                    triggerPrint()
                    return
                }
                webView.evaluateJavascript(
                    "(function(){var imgs=document.images;for(var i=0;i<imgs.length;i++){if(!imgs[i].complete||imgs[i].naturalWidth===0)return 'loading';}return 'ready';})();"
                ) { state ->
                    if (state?.contains("ready") == true) {
                        mainHandler.postDelayed({ triggerPrint() }, 120L)
                    } else {
                        mainHandler.postDelayed({ pollImagesAndPrint(attempt + 1) }, 160L)
                    }
                }
            }

            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    mainHandler.postDelayed({ pollImagesAndPrint(0) }, 100L)
                }
            }
            webView.loadDataWithBaseURL("about:blank", html, "text/html", "UTF-8", null)
        }
    }
}
