package com.cauc.campus.data

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

data class CampusCard(
    val account: String,
    val name: String,
    val cardType: String,
    val balanceFen: Long?,
    val lost: Boolean?,
)

data class CardStatistics(val incomeFen: Long?, val expensesFen: Long?)

data class CardTransaction(
    val title: String,
    val date: String,
    val amountFen: Long?,
    val income: Boolean,
)

data class CardTransactionsPage(val records: List<CardTransaction>, val hasMore: Boolean)

internal fun cardMonthRange(now: Long): Pair<String, String> {
    val date = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai")).apply { timeInMillis = now }
    val year = date.get(Calendar.YEAR)
    val month = date.get(Calendar.MONTH) + 1
    val last = date.getActualMaximum(Calendar.DAY_OF_MONTH)
    fun format(day: Int) = String.format(Locale.ROOT, "%04d-%02d-%02d", year, month, day)
    return format(1) to format(last)
}
