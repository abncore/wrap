package com.abaan.wrap.shared.backup

import com.abaan.wrap.shared.money.MoneyFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class BackupRulesTest {
    private val client = ClientRow(id = 1, name = "Sandstorm Pictures")
    private val job = JobRow(
        id = 10, clientId = 1, title = "Harbour Lights", startDate = 20_500, endDate = 20_505, callTime = 6 * 60,
        rateType = "DAY", rate = 1_500_00, dayLengthHours = 10.0, otMultiplier = 1.5, status = "UPCOMING", vatRate = 0.05,
    )
    private val valid = BackupFile(
        schemaVersion = 10,
        createdAt = 1_700_000_000_000,
        settings = SettingsRow(
            defaultRate = 1_500_00, dayLengthHours = 10.0, otMultiplier = 1.5, paymentTermsDays = 30,
            currency = "AED", remindersEnabled = true,
        ),
        clients = listOf(client),
        jobs = listOf(job),
        timeLogs = listOf(TimeLogRow(id = 1, jobId = 10, clockIn = 1_000, clockOut = 2_000)),
        payments = listOf(PaymentRow(id = 1, jobId = 10, amount = 500_00, dateReceived = 20_510, method = "BANK")),
        spends = listOf(SpendRow(id = 1, amount = 40_00, category = "FUEL", date = 20_501, jobId = 10, recurringId = 1)),
        recurringSpends = listOf(RecurringSpendRow(id = 1, amount = 99_00, category = "PHONE", dayOfMonth = 5, nextDate = 20_520)),
        crew = listOf(CrewRow(id = 1, jobId = 10, name = "Hana")),
        chaseLog = listOf(ChaseLogRow(id = 1, jobId = 10, at = 1_000, kind = "CHASED")),
    )

    private fun problemsWith(file: BackupFile) = BackupRules.problems(file)

    @Test
    fun aNormalBackupPasses() {
        assertEquals(emptyList(), problemsWith(valid))
    }

    @Test
    fun negativeAndZeroAmountsAreRefused() {
        assertTrue(problemsWith(valid.copy(payments = listOf(valid.payments[0].copy(amount = -1)))).isNotEmpty())
        assertTrue(problemsWith(valid.copy(payments = listOf(valid.payments[0].copy(amount = 0)))).isNotEmpty())
        assertTrue(problemsWith(valid.copy(spends = listOf(valid.spends[0].copy(amount = -500_00)))).isNotEmpty())
        assertTrue(problemsWith(valid.copy(jobs = listOf(job.copy(rate = -1)))).isNotEmpty())
        assertTrue(problemsWith(valid.copy(jobs = listOf(job.copy(kitRental = MoneyFormat.MAX_AMOUNT + 1)))).isNotEmpty())
    }

    @Test
    fun impossibleDatesAndTimesAreRefused() {
        assertTrue(problemsWith(valid.copy(jobs = listOf(job.copy(endDate = job.startDate - 1)))).isNotEmpty())
        assertTrue(problemsWith(valid.copy(jobs = listOf(job.copy(startDate = Long.MAX_VALUE, endDate = Long.MAX_VALUE)))).isNotEmpty())
        assertTrue(problemsWith(valid.copy(jobs = listOf(job.copy(callTime = 24 * 60)))).isNotEmpty())
        assertTrue(problemsWith(valid.copy(timeLogs = listOf(TimeLogRow(1, 10, clockIn = 5_000, clockOut = 4_000)))).isNotEmpty())
        assertTrue(problemsWith(valid.copy(recurringSpends = listOf(valid.recurringSpends[0].copy(dayOfMonth = 0)))).isNotEmpty())
    }

    @Test
    fun valuesTheAppCannotReadBackAreRefused() {
        // These used to be restored, then crashed the app on every launch.
        assertTrue(problemsWith(valid.copy(jobs = listOf(job.copy(status = "HACKED")))).isNotEmpty())
        assertTrue(problemsWith(valid.copy(jobs = listOf(job.copy(rateType = "")))).isNotEmpty())
        assertTrue(problemsWith(valid.copy(payments = listOf(valid.payments[0].copy(method = "CRYPTO")))).isNotEmpty())
        assertTrue(problemsWith(valid.copy(spends = listOf(valid.spends[0].copy(category = "fuel")))).isNotEmpty())
        assertTrue(problemsWith(valid.copy(chaseLog = listOf(valid.chaseLog[0].copy(kind = "x")))).isNotEmpty())
    }

    @Test
    fun brokenLinksAreRefused() {
        assertTrue(problemsWith(valid.copy(jobs = listOf(job.copy(clientId = 99)))).isNotEmpty())
        assertTrue(problemsWith(valid.copy(payments = listOf(valid.payments[0].copy(jobId = 99)))).isNotEmpty())
        assertTrue(problemsWith(valid.copy(clients = listOf(client, client))).isNotEmpty())
        assertTrue(
            problemsWith(valid.copy(timeLogs = listOf(TimeLogRow(1, 10, 1_000, null), TimeLogRow(2, 10, 2_000, null)))).isNotEmpty(),
        )
    }

    @Test
    fun settingsOutOfRangeAreRefused() {
        assertTrue(problemsWith(valid.copy(settings = valid.settings.copy(dayLengthHours = 0.0))).isNotEmpty())
        assertTrue(problemsWith(valid.copy(settings = valid.settings.copy(paymentTermsDays = -30))).isNotEmpty())
        assertTrue(problemsWith(valid.copy(settings = valid.settings.copy(currency = "<b>"))).isNotEmpty())
        assertTrue(problemsWith(valid.copy(profile = ProfileRow(nextInvoiceNumber = 0))).isNotEmpty())
    }

    @Test
    fun receiptNamesThatAreFilePathsAreRefused() {
        val spend = valid.spends[0]
        assertEquals(emptyList(), problemsWith(valid.copy(spends = listOf(spend.copy(receipt = "3f2b9c1e.jpg")))))
        // Deleting this spending used to delete the app's database.
        assertTrue(problemsWith(valid.copy(spends = listOf(spend.copy(receipt = "../databases/wrap.db")))).isNotEmpty())
        assertTrue(problemsWith(valid.copy(spends = listOf(spend.copy(receipt = "../shared_prefs/backup.xml")))).isNotEmpty())
    }

    @Test
    fun hugeTextIsRefused() {
        assertTrue(problemsWith(valid.copy(clients = listOf(client.copy(notes = "x".repeat(10_001))))).isNotEmpty())
        assertEquals(emptyList(), problemsWith(valid.copy(clients = listOf(client.copy(notes = "x".repeat(10_000))))))
    }

    @Test
    fun checkThrowsAnInvalidBackupError() {
        val error = assertFailsWith<InvalidBackupException> {
            BackupRules.check(valid.copy(jobs = listOf(job.copy(endDate = job.startDate - 1))))
        }
        assertTrue("ends before it starts" in error.message.orEmpty())
    }
}
