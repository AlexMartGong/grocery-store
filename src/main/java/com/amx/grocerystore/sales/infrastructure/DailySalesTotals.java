package com.amx.grocerystore.sales.infrastructure;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One row per local day of {@link SaleRepository#findCompletedDailyTotals}. */
public interface DailySalesTotals {

    LocalDate getDay();

    Long getTickets();

    BigDecimal getCollected();

    BigDecimal getCredited();
}
