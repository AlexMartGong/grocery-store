package com.amx.grocerystore.dashboard.application;

import com.amx.grocerystore.core.security.SecurityUtils;
import com.amx.grocerystore.core.web.dto.PageResponse;
import com.amx.grocerystore.dashboard.domain.ProductToRestockView;
import com.amx.grocerystore.dashboard.infrastructure.ProductToRestockViewRepository;
import com.amx.grocerystore.dashboard.infrastructure.SalesTodayViewRepository;
import com.amx.grocerystore.dashboard.web.dto.ProductToRestockResponse;
import com.amx.grocerystore.dashboard.web.dto.SalesMonthlyResponse;
import com.amx.grocerystore.dashboard.web.dto.SalesTodayResponse;
import com.amx.grocerystore.dashboard.web.dto.SalesWeeklyResponse;
import com.amx.grocerystore.sales.infrastructure.DailySalesTotals;
import com.amx.grocerystore.sales.infrastructure.SaleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DashboardService {

    /** Business-day boundary of every store; SaleRepository.findCompletedDailyTotals hardcodes the same zone. */
    private static final ZoneId STORE_ZONE = ZoneId.of("America/Mexico_City");
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

    private final SalesTodayViewRepository salesTodayViewRepository;
    private final ProductToRestockViewRepository productToRestockViewRepository;
    private final SaleRepository saleRepository;

    @Transactional(readOnly = true)
    public SalesTodayResponse getSalesToday() {
        UUID storeId = SecurityUtils.currentStoreId();
        return salesTodayViewRepository.findById(storeId)
                .map(SalesTodayResponse::from)
                .orElseGet(SalesTodayResponse::empty);
    }

    @Transactional(readOnly = true)
    public PageResponse<ProductToRestockResponse> getProductsToRestock(Pageable pageable) {
        UUID storeId = SecurityUtils.currentStoreId();
        Page<ProductToRestockView> products = productToRestockViewRepository.findByStoreId(storeId, pageable);
        return PageResponse.from(products.map(ProductToRestockResponse::from));
    }

    /** Monday–Sunday week containing {@code date} (today in the store zone when null), zero-filled per day. */
    @Transactional(readOnly = true)
    public SalesWeeklyResponse getSalesWeekly(LocalDate date) {
        LocalDate day = (date == null) ? LocalDate.now(STORE_ZONE) : date;
        LocalDate monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate nextMonday = monday.plusWeeks(1);

        Map<LocalDate, DailySalesTotals> byDay = dailyTotals(monday, nextMonday).stream()
                .collect(Collectors.toMap(DailySalesTotals::getDay, Function.identity()));
        List<SalesWeeklyResponse.Day> days = monday.datesUntil(nextMonday)
                .map(d -> toDay(d, byDay.get(d)))
                .toList();

        return new SalesWeeklyResponse(
                monday,
                nextMonday.minusDays(1),
                days.stream().map(SalesWeeklyResponse.Day::collected).reduce(ZERO, BigDecimal::add),
                days.stream().map(SalesWeeklyResponse.Day::onCredit).reduce(ZERO, BigDecimal::add),
                days.stream().mapToLong(SalesWeeklyResponse.Day::tickets).sum(),
                days);
    }

    /** Whole-month totals; a missing {@code year}/{@code month} defaults to the current one in the store zone. */
    @Transactional(readOnly = true)
    public SalesMonthlyResponse getSalesMonthly(Integer year, Integer month) {
        YearMonth now = YearMonth.now(STORE_ZONE);
        YearMonth period = YearMonth.of(
                (year == null) ? now.getYear() : year,
                (month == null) ? now.getMonthValue() : month);

        List<DailySalesTotals> rows = dailyTotals(period.atDay(1), period.plusMonths(1).atDay(1));

        return new SalesMonthlyResponse(
                period.getYear(),
                period.getMonthValue(),
                period.atDay(1),
                period.atEndOfMonth(),
                rows.stream().map(DailySalesTotals::getCollected).reduce(ZERO, BigDecimal::add),
                rows.stream().map(DailySalesTotals::getCredited).reduce(ZERO, BigDecimal::add),
                rows.stream().mapToLong(DailySalesTotals::getTickets).sum());
    }

    /** Half-open {@code [from, toExclusive)} in local days, sent as instants so the created_at index applies. */
    private List<DailySalesTotals> dailyTotals(LocalDate from, LocalDate toExclusive) {
        return saleRepository.findCompletedDailyTotals(
                SecurityUtils.currentStoreId(),
                from.atStartOfDay(STORE_ZONE).toOffsetDateTime(),
                toExclusive.atStartOfDay(STORE_ZONE).toOffsetDateTime());
    }

    private static SalesWeeklyResponse.Day toDay(LocalDate date, DailySalesTotals row) {
        return (row == null)
                ? new SalesWeeklyResponse.Day(date, ZERO, ZERO, 0L)
                : new SalesWeeklyResponse.Day(date, row.getCollected(), row.getCredited(), row.getTickets());
    }
}
