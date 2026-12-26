package com.example.data

import com.example.ui.i18n.AppLocalization
import kotlin.math.abs

/** What saving the editor should do with an order another phone may have changed while it was open. */
sealed interface BookingEditOutcome {
    data class Save(val booking: Booking) : BookingEditOutcome
    /** Two people changed the same money: nobody's number is chosen for them. */
    data class Ask(val message: String) : BookingEditOutcome
}

object BookingEditMerge {

    /**
     * @param opened the order as it was when the editor opened
     * @param edited what the person is saving
     * @param live the order as it is now
     */
    fun merge(opened: Booking, edited: Booking, live: Booking): BookingEditOutcome {
        if (opened.statusEnum().isEditable && !live.statusEnum().isEditable) {
            return BookingEditOutcome.Ask(
                AppLocalization.tr(
                    "الأوردر ده بقى «${live.statusEnum().displayLabel()}» من موبايل تاني وانت بتعدّله، فالتعديل ما اتحفظش.",
                    "This order became “${live.statusEnum().displayLabel()}” on another phone while you were editing, so nothing was saved."
                )
            )
        }
        moneyConflict(opened.depositAmount, edited.depositAmount, live.depositAmount)?.let {
            return askAboutMoney("المدفوع", "The paid amount", it)
        }
        moneyConflict(opened.totalAmount, edited.totalAmount, live.totalAmount)?.let {
            return askAboutMoney("الإجمالي", "The total", it)
        }

        fun <T> pick(of: (Booking) -> T): T = if (of(edited) == of(opened)) of(live) else of(edited)
        fun pickText(of: (Booking) -> String): String = if (of(edited).trim() == of(opened).trim()) of(live) else of(edited)
        val samePhones = edited.resolvedPhones() == opened.resolvedPhones()
        val sameVenue = edited.venueLat == opened.venueLat && edited.venueLng == opened.venueLng
        val venue = if (sameVenue && edited.location.trim() == opened.location.trim()) live else edited
        // The editor keeps hours and minutes only.
        val sameDay = edited.sessionDateMillis / 60_000L == opened.sessionDateMillis / 60_000L &&
            edited.hasExplicitTime == opened.hasExplicitTime
        val sameExtras = edited.extrasList() == opened.extrasList()
        fun fees(booking: Booking) = booking.crewFees.filterValues { it > 0.0 }
        return BookingEditOutcome.Save(
            live.copy(
                receiptNumber = pickText { it.receiptNumber },
                clientName = pickText { it.clientName },
                clientPhone = if (samePhones) live.clientPhone else edited.clientPhone,
                clientPhone2 = if (samePhones) live.clientPhone2 else edited.clientPhone2,
                occasionType = pickText { it.occasionType },
                packageName = pickText { it.packageName },
                sessionDateMillis = if (sameDay) live.sessionDateMillis else edited.sessionDateMillis,
                hasExplicitTime = if (sameDay) live.hasExplicitTime else edited.hasExplicitTime,
                deliveryDate = pickText { it.deliveryDate },
                location = pickText { it.location },
                totalAmount = pick { it.totalAmount },
                depositAmount = pick { it.depositAmount },
                extrasSummary = if (sameExtras) live.extrasSummary else edited.extrasSummary,
                extrasTotal = if (sameExtras) live.extrasTotal else edited.extrasTotal,
                photographerName = pickText { it.photographerName },
                printCost = pick { it.printCost },
                photographerFee = pick { it.photographerFee },
                paymentMethod = pick { it.paymentMethod },
                status = pick { it.status },
                reminderMinutesBefore = pick { it.reminderMinutesBefore },
                notes = pickText { it.notes },
                followUpNote = pick { it.followUpNote },
                followUpDone = pick { it.followUpDone },
                deliveryStage = pick { it.deliveryStage },
                galleryLink = pick { it.galleryLink },
                photographerPaid = pick { it.photographerPaid },
                venueLat = venue.venueLat,
                venueLng = venue.venueLng,
                venueRadiusMeters = venue.venueRadiusMeters,
                assignedEmails = if (edited.assignedEmails.toSet() == opened.assignedEmails.toSet()) live.assignedEmails else edited.assignedEmails,
                crewFees = if (fees(edited) == fees(opened)) live.crewFees else edited.crewFees,
                crewNote = pickText { it.crewNote }
            )
        )
    }

    /** What to compare with if the person, now told the new numbers, saves again: their number then wins. */
    fun afterAsking(opened: Booking, live: Booking): Booking =
        opened.copy(depositAmount = live.depositAmount, totalAmount = live.totalAmount)

    /** The other phone's number, when both sides changed it and disagree. */
    private fun moneyConflict(opened: Double, edited: Double, live: Double): Double? {
        fun differ(a: Double, b: Double) = abs(a - b) >= 0.005
        return live.takeIf { differ(opened, edited) && differ(opened, live) && differ(edited, live) }
    }

    private fun askAboutMoney(ar: String, en: String, now: Double): BookingEditOutcome.Ask {
        val amount = StudioMoneyText.plain(now)
        return BookingEditOutcome.Ask(
            AppLocalization.tr(
                "$ar اتغيّر من موبايل تاني وبقى $amount. راجع الرقم واحفظ تاني.",
                "$en changed on another phone and is now $amount. Check the number and save again."
            )
        )
    }
}

private object StudioMoneyText {
    fun plain(value: Double): String =
        java.math.BigDecimal.valueOf(value).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
}
