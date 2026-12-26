package com.example.importing

import com.example.data.Booking
import com.example.data.StudioExpense

/** The Excel files the app writes: a full export, and the list of rows that were not imported. */
object BookingExcelFiles {
    /** Headings the importer knows, so an exported file can be read back as it is. */
    private val ORDER_FIELDS = listOf(
        ImportField.RECEIPT to 16, ImportField.CLIENT_NAME to 26, ImportField.PHONE to 16, ImportField.PHONE2 to 16,
        ImportField.OCCASION to 16, ImportField.PACKAGE to 22, ImportField.DATE to 18, ImportField.LOCATION to 24,
        ImportField.STATUS to 18, ImportField.TOTAL to 12, ImportField.DEPOSIT to 12, ImportField.REMAINING to 12,
        ImportField.PAYMENT_METHOD to 14, ImportField.PHOTOGRAPHER to 20, ImportField.PHOTOGRAPHER_FEE to 12,
        ImportField.PRINT_COST to 12, ImportField.DELIVERY_STAGE to 16, ImportField.DELIVERY_DATE to 14, ImportField.NOTES to 40
    )

    fun export(bookings: List<Booking>, expenses: List<StudioExpense>): ByteArray {
        val orders = OutSheet(
            name = "الأوردرات",
            headers = ORDER_FIELDS.map { it.first.label.ar },
            widths = ORDER_FIELDS.map { it.second },
            rows = bookings.sortedByDescending { it.sessionDateMillis }.map { b -> ORDER_FIELDS.map { cell(b, it.first) } }
        )
        val spending = OutSheet(
            name = "المصروفات",
            headers = listOf("المصروف", "التصنيف", "التاريخ", "المبلغ", "ملاحظات"),
            widths = listOf(28, 14, 14, 12, 40),
            rows = expenses.sortedByDescending { it.dateMillis }.map { e ->
                listOf(
                    OutCell.Text(e.title), OutCell.Text(e.categoryEnum().arabicLabel),
                    if (e.dateMillis > 0L) OutCell.Moment(e.dateMillis, false) else OutCell.Empty,
                    OutCell.Number(e.amount), OutCell.Text(e.note)
                )
            }
        )
        return XlsxWriter.write(listOf(orders, spending), rightToLeft = true)
    }

    private fun cell(b: Booking, field: ImportField): OutCell {
        val phones = b.resolvedPhones()
        return when (field) {
            ImportField.RECEIPT -> OutCell.Text(b.receiptNumber)
            ImportField.CLIENT_NAME -> OutCell.Text(b.clientName)
            ImportField.PHONE -> OutCell.Text(phones.getOrElse(0) { "" })
            ImportField.PHONE2 -> OutCell.Text(phones.drop(1).joinToString(" / "))
            ImportField.OCCASION -> OutCell.Text(b.occasionType)
            ImportField.PACKAGE -> OutCell.Text(b.packageName)
            ImportField.DATE -> if (b.sessionDateMillis > 0L) OutCell.Moment(b.sessionDateMillis, b.hasExplicitTime) else OutCell.Empty
            ImportField.LOCATION -> OutCell.Text(b.location)
            ImportField.STATUS -> OutCell.Text(b.statusEnum().arabicLabel)
            ImportField.TOTAL -> OutCell.Number(b.totalAmount)
            ImportField.DEPOSIT -> OutCell.Number(b.depositAmount)
            ImportField.REMAINING -> OutCell.Number(b.remainingAmount())
            ImportField.PAYMENT_METHOD -> OutCell.Text(b.paymentMethodEnum().arabicLabel)
            ImportField.PHOTOGRAPHER -> OutCell.Text(b.photographerName)
            ImportField.PHOTOGRAPHER_FEE -> OutCell.Number(b.crewCost())
            ImportField.PRINT_COST -> OutCell.Number(b.printCost)
            ImportField.DELIVERY_STAGE -> OutCell.Text(b.deliveryStageEnum().arabicLabel)
            ImportField.DELIVERY_DATE -> OutCell.Text(b.deliveryDate)
            ImportField.NOTES -> OutCell.Text(b.notes)
            else -> OutCell.Empty
        }
    }

    /** Every row that needs the person: where it is in their file, what it says, and why. */
    fun problems(plan: ImportPlan): ByteArray {
        val rows = plan.rows.filter { it.problems.isNotEmpty() || it.state == RowState.DUPLICATE || it.state == RowState.NOT_ORDER }
        val sheet = OutSheet(
            name = ImportText("مراجعة الملف", "File check").localized(),
            headers = listOf(
                ImportText("الشيت", "Sheet"), ImportText("رقم الصف", "Row"), ImportText("العميل", "Client"),
                ImportText("النتيجة", "Result"), ImportText("السبب", "Reason")
            ).map { it.localized() },
            widths = listOf(20, 10, 28, 18, 90),
            rows = rows.map { r ->
                listOf(
                    OutCell.Text(r.sheet), OutCell.Number(r.number.toDouble()), OutCell.Text(r.title),
                    OutCell.Text(r.state.label().localized()),
                    OutCell.Text(reasons(r).joinToString(" — "))
                )
            }
        )
        return XlsxWriter.write(listOf(sheet), rightToLeft = true)
    }

    fun reasons(row: PlannedRow): List<String> =
        listOfNotNull(row.duplicateReason?.localized()) + row.problems.map { it.text.localized() } +
            listOfNotNull(if (row.state == RowState.NOT_ORDER) ImportText("صف إجمالي أو عنوان، مش أوردر", "A total or heading, not an order").localized() else null)
}

fun RowState.label(): ImportText = when (this) {
    RowState.READY -> ImportText("سليم", "Ready")
    RowState.REVIEW -> ImportText("ناقص أو محتاج مراجعة", "Needs a look")
    RowState.ERROR -> ImportText("فيه خطأ", "Has an error")
    RowState.DUPLICATE -> ImportText("مكرر", "Duplicate")
    RowState.SAME -> ImportText("موجود زي ما هو", "Already there")
    RowState.NOT_ORDER -> ImportText("مش أوردر", "Not an order")
}
