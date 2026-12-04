package com.maplecfo.planning;

import com.maplecfo.domain.Money;
import com.maplecfo.domain.Transaction;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Bank interest is categorized as INCOME but is not earned income, so it must not raise the RRSP estimate. */
class RrspInterestTest {

    @Test
    void interestIsNotEarnedIncome() {
        assertTrue(RrspRoomEstimator.isInterest(tx("INTEREST PAID")));
        assertFalse(RrspRoomEstimator.isInterest(tx("PAYROLL DEPOSIT ACME CORP")));
    }

    private static Transaction tx(String d) {
        return new Transaction("t1", LocalDate.of(2025, 5, 1), d, d, Money.of("12.00"), "chq");
    }
}
