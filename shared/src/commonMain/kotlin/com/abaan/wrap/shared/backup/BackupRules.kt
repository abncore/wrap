package com.abaan.wrap.shared.backup

import com.abaan.wrap.shared.model.ChaseKind
import com.abaan.wrap.shared.model.JobStatus
import com.abaan.wrap.shared.model.PaymentMethod
import com.abaan.wrap.shared.model.RateType
import com.abaan.wrap.shared.model.SpendCategory
import com.abaan.wrap.shared.money.MoneyFormat

/**
 * Checks a backup before it replaces anything. A backup is a file from outside the app, so it gets
 * the same limits as the forms (no negative amounts, no job ending before it starts...) plus the
 * things the app relies on when reading its data back: known statuses and categories, valid times
 * and links to rows that exist. A value that breaks these would otherwise crash the app on every
 * launch.
 */
object BackupRules {
    // About the years 1696 to 2517: wide enough for any real date, small enough to be a valid date.
    private val EPOCH_DAYS = -100_000L..200_000L
    private const val MINUTES_PER_DAY = 24 * 60L
    private val currencyPattern = Regex("^[A-Z]{3}$")

    /** Throws [InvalidBackupException] naming the first problem found. */
    fun check(file: BackupFile) {
        val problem = problems(file).firstOrNull() ?: return
        throw InvalidBackupException("Backup has invalid data: $problem")
    }

    fun problems(file: BackupFile): List<String> = buildList {
        fun expect(ok: Boolean, problem: () -> String) {
            if (!ok) add(problem())
        }
        fun amount(value: Long, positive: Boolean = false) =
            value in (if (positive) 1L else 0L)..MoneyFormat.MAX_AMOUNT
        fun date(value: Long) = value in EPOCH_DAYS
        fun dayLength(value: Double) = value > 0.0 && value <= 24.0
        fun multiplier(value: Double) = value in 0.0..10.0
        fun terms(value: Long) = value in 0L..365L
        fun uniqueIds(table: String, ids: List<Long>) {
            expect(ids.all { it > 0 }) { "$table has an id below 1" }
            expect(ids.toSet().size == ids.size) { "$table has duplicate ids" }
        }

        val tables = mapOf(
            "clients" to file.clients, "jobs" to file.jobs, "time logs" to file.timeLogs, "payments" to file.payments,
            "spending" to file.spends, "monthly costs" to file.recurringSpends, "crew" to file.crew, "chase log" to file.chaseLog,
        )
        tables.forEach { (table, rows) -> expect(rows.size <= BackupLimits.MAX_ROWS) { "too many $table" } }
        expect(texts(file).all { it.length <= BackupLimits.MAX_TEXT_LENGTH }) { "a piece of text is too long" }

        with(file.settings) {
            expect(amount(defaultRate)) { "default rate out of range" }
            expect(dayLength(dayLengthHours)) { "day length out of range" }
            expect(multiplier(otMultiplier)) { "overtime multiplier out of range" }
            expect(terms(paymentTermsDays)) { "payment terms out of range" }
            expect(currencyPattern.matches(currency)) { "currency is not a 3-letter code" }
            expect(amount(monthlyBudget)) { "budget out of range" }
            expect(callReminderMinutes in 0L..MINUTES_PER_DAY) { "call reminder out of range" }
        }
        expect(file.profile.nextInvoiceNumber >= 1) { "next invoice number below 1" }

        uniqueIds("clients", file.clients.map { it.id })
        uniqueIds("jobs", file.jobs.map { it.id })
        uniqueIds("time logs", file.timeLogs.map { it.id })
        uniqueIds("payments", file.payments.map { it.id })
        uniqueIds("spending", file.spends.map { it.id })
        uniqueIds("monthly costs", file.recurringSpends.map { it.id })
        uniqueIds("crew", file.crew.map { it.id })
        uniqueIds("chase log", file.chaseLog.map { it.id })

        val clientIds = file.clients.map { it.id }.toSet()
        val jobIds = file.jobs.map { it.id }.toSet()
        val recurringIds = file.recurringSpends.map { it.id }.toSet()

        file.clients.forEach { client ->
            expect(client.name.isNotBlank()) { "client ${client.id} has no name" }
            expect(client.paymentTermsDays?.let(::terms) ?: true) { "client ${client.id} payment terms out of range" }
            expect(client.defaultRate?.let { amount(it) } ?: true) { "client ${client.id} rate out of range" }
        }
        file.jobs.forEach { job ->
            val name = "job ${job.id}"
            expect(job.clientId in clientIds) { "$name belongs to a missing client" }
            expect(job.title.isNotBlank()) { "$name has no title" }
            expect(date(job.startDate) && date(job.endDate)) { "$name has an impossible date" }
            expect(job.endDate >= job.startDate) { "$name ends before it starts" }
            expect(job.dueDate?.let(::date) ?: true) { "$name has an impossible due date" }
            expect(job.callTime?.let { it in 0 until MINUTES_PER_DAY } ?: true) { "$name has an impossible call time" }
            expect(RateType.entries.any { it.name == job.rateType }) { "$name has an unknown rate type" }
            expect(JobStatus.entries.any { it.name == job.status }) { "$name has an unknown status" }
            expect(amount(job.rate) && amount(job.kitRental) && amount(job.expenses)) { "$name has an amount out of range" }
            expect(dayLength(job.dayLengthHours)) { "$name day length out of range" }
            expect(multiplier(job.otMultiplier)) { "$name overtime multiplier out of range" }
            expect(job.vatRate in 0.0..1.0) { "$name VAT rate out of range" }
        }
        file.timeLogs.forEach { log ->
            expect(log.jobId in jobIds) { "time log ${log.id} belongs to a missing job" }
            expect(log.clockIn >= 0) { "time log ${log.id} has an impossible time" }
            expect(log.clockOut?.let { it >= log.clockIn } ?: true) { "time log ${log.id} ends before it starts" }
        }
        expect(file.timeLogs.count { it.clockOut == null } <= 1) { "more than one clock is running" }
        file.payments.forEach { payment ->
            expect(payment.jobId in jobIds) { "payment ${payment.id} belongs to a missing job" }
            expect(amount(payment.amount, positive = true)) { "payment ${payment.id} amount out of range" }
            expect(date(payment.dateReceived)) { "payment ${payment.id} has an impossible date" }
            expect(PaymentMethod.entries.any { it.name == payment.method }) { "payment ${payment.id} has an unknown method" }
        }
        file.spends.forEach { spend ->
            expect(amount(spend.amount, positive = true)) { "spending ${spend.id} amount out of range" }
            expect(date(spend.date)) { "spending ${spend.id} has an impossible date" }
            expect(SpendCategory.entries.any { it.name == spend.category }) { "spending ${spend.id} has an unknown category" }
            expect(spend.jobId?.let { it in jobIds } ?: true) { "spending ${spend.id} belongs to a missing job" }
            expect(spend.recurringId?.let { it in recurringIds } ?: true) { "spending ${spend.id} belongs to a missing monthly cost" }
            // The name becomes a file path on the phone, so it can't point anywhere but a receipt.
            expect(spend.receipt.isEmpty() || BackupLimits.isReceiptName(spend.receipt)) { "spending ${spend.id} has an invalid receipt name" }
        }
        file.recurringSpends.forEach { recurring ->
            expect(amount(recurring.amount, positive = true)) { "monthly cost ${recurring.id} amount out of range" }
            expect(SpendCategory.entries.any { it.name == recurring.category }) { "monthly cost ${recurring.id} has an unknown category" }
            expect(recurring.dayOfMonth in 1L..31L) { "monthly cost ${recurring.id} has an impossible day" }
            expect(date(recurring.nextDate)) { "monthly cost ${recurring.id} has an impossible date" }
        }
        file.crew.forEach { crew ->
            expect(crew.jobId in jobIds) { "crew contact ${crew.id} belongs to a missing job" }
        }
        file.chaseLog.forEach { chase ->
            expect(chase.jobId in jobIds) { "chase ${chase.id} belongs to a missing job" }
            expect(ChaseKind.entries.any { it.name == chase.kind }) { "chase ${chase.id} has an unknown kind" }
        }
    }

    /** Every piece of free text in the backup. */
    private fun texts(file: BackupFile): Sequence<String> = sequence {
        yield(file.settings.currency)
        with(file.profile) { yieldAll(listOf(name, businessName, address, phone, email, trn, bankDetails, invoicePrefix)) }
        file.clients.forEach { yieldAll(listOf(it.name, it.company, it.phone, it.email, it.notes)) }
        file.jobs.forEach { yieldAll(listOfNotNull(it.title, it.role, it.location, it.notes, it.unitBase, it.parking, it.invoiceNumber)) }
        file.payments.forEach { yield(it.note) }
        file.spends.forEach { yield(it.note); yield(it.receipt) }
        file.recurringSpends.forEach { yield(it.note) }
        file.crew.forEach { yieldAll(listOf(it.name, it.role, it.phone)) }
    }
}
