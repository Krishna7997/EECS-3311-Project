package com.maplecfo.categorization;

import com.maplecfo.domain.Category;
import com.maplecfo.domain.CategorySource;
import com.maplecfo.domain.Money;
import com.maplecfo.domain.Transaction;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The demo merchants that used to stay UNCATEGORIZED are now categorized by the built-in rules, not the model. */
class DefaultRulesTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "SQ *KENSINGTON BAKERY, DINING",
            "HAKKA LEGEND, DINING",
            "LCBO/RAO #217, GROCERIES",
            "QUICK MART 0091, GROCERIES",
            "TD AUTO FINANCE PMT, TRANSFER",
            "NSLSC STUDENT LOAN PMT, TRANSFER",
            "INTEREST PAID, INCOME",
            "CINEPLEX ODEON YONGE, OTHER"
    })
    void demoMerchantsAreCategorizedByRules(String merchant, Category expected) {
        Transaction t = tx(merchant);
        CategorizationService.rulesOnly().categorizeAll(List.of(t));
        assertEquals(expected, t.getCategory());
        assertEquals(CategorySource.RULE, t.getCategorySource());
    }

    private static Transaction tx(String merchant) {
        return new Transaction("t1", LocalDate.of(2026, 11, 1), merchant, merchant, Money.of("-10.00"), "chq");
    }
}
