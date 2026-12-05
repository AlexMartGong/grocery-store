package com.amx.grocerystore.dashboard.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Monday–Sunday week; {@code days} always holds 7 entries in that order, zero-filled. */
public record SalesWeeklyResponse(
        LocalDate startDate,
        LocalDate endDate,
        BigDecimal totalCollected,
        BigDecimal totalOnCredit,
        long totalTickets,
        List<Day> days
) {

    public record Day(
            LocalDate date,
            BigDecimal collected,
            BigDecimal onCredit,
            long tickets
    ) {
    }
}
