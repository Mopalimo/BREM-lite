package com.brem.lite.data.local

import java.math.BigDecimal
import java.math.RoundingMode

data class LoanAmounts(
    val principal: Long,
    val interest: Long,
    val totalPayable: Long,
    val durationMonths: BigDecimal
)

/**
 * Flat/simple interest using the app's agreed monthly rate.
 * Days and weeks are prorated on a 30-day month; years are 12 months.
 * Amounts use the same whole-TZS storage unit as principalMinor.
 */
object LoanInterestCalculator {
    fun calculate(
        principal: Long,
        monthlyInterestBasisPoints: Int,
        termValue: Int,
        termUnit: LoanTermUnit
    ): LoanAmounts {
        require(principal > 0) { "Principal must be greater than zero." }
        require(monthlyInterestBasisPoints >= 0) { "Interest rate cannot be negative." }
        require(termValue > 0) { "Loan term must be greater than zero." }

        val durationMonths = when (termUnit) {
            LoanTermUnit.DAYS -> BigDecimal.valueOf(termValue.toLong()).divide(BigDecimal("30"), 8, RoundingMode.HALF_UP)
            LoanTermUnit.WEEKS -> BigDecimal.valueOf(termValue.toLong() * 7L).divide(BigDecimal("30"), 8, RoundingMode.HALF_UP)
            LoanTermUnit.MONTHS -> BigDecimal.valueOf(termValue.toLong())
            LoanTermUnit.YEARS -> BigDecimal.valueOf(termValue.toLong() * 12L)
        }
        val rate = BigDecimal.valueOf(monthlyInterestBasisPoints.toLong()).divide(BigDecimal("10000"), 8, RoundingMode.HALF_UP)
        val interest = BigDecimal.valueOf(principal)
            .multiply(rate)
            .multiply(durationMonths)
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
        return LoanAmounts(principal, interest, Math.addExact(principal, interest), durationMonths)
    }
}
