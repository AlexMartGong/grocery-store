package com.amx.grocerystore.dashboard.application;

import com.amx.grocerystore.core.security.SecurityUtils;
import com.amx.grocerystore.dashboard.infrastructure.ProductToRestockViewRepository;
import com.amx.grocerystore.dashboard.infrastructure.SalesTodayViewRepository;
import com.amx.grocerystore.dashboard.web.dto.SalesMonthlyResponse;
import com.amx.grocerystore.dashboard.web.dto.SalesWeeklyResponse;
import com.amx.grocerystore.sales.infrastructure.DailySalesTotals;
import com.amx.grocerystore.sales.infrastructure.SaleRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {

    private static final UUID STORE_ID = UUID.randomUUID();
    private static final ZoneId ZONE = ZoneId.of("America/Mexico_City");

    @Mock
    private SalesTodayViewRepository salesTodayViewRepository;

    @Mock
    private ProductToRestockViewRepository productToRestockViewRepository;

    @Mock
    private SaleRepository saleRepository;

    @InjectMocks
    private DashboardService dashboardService;

    private MockedStatic<SecurityUtils> securityUtils;

    @BeforeEach
    void mockStore() {
        securityUtils = mockStatic(SecurityUtils.class);
        securityUtils.when(SecurityUtils::currentStoreId).thenReturn(STORE_ID);
    }

    @AfterEach
    void closeStatic() {
        securityUtils.close();
    }

    @Test
    void weekly_queriesMondayToNextMondayInStoreZone_andZeroFillsSevenDays() {
        given(saleRepository.findCompletedDailyTotals(eq(STORE_ID), any(), any())).willReturn(List.of(
                row("2026-11-30", "100.50", "20.00", 3),
                row("2026-12-03", "50.00", "0.00", 1)));

        SalesWeeklyResponse response = dashboardService.getSalesWeekly(LocalDate.of(2026, 12, 2));

        assertThat(captureBounds()).containsExactly(
                startOfDay(LocalDate.of(2026, 11, 30)), startOfDay(LocalDate.of(2026, 12, 7)));
        assertThat(response.startDate()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(response.endDate()).isEqualTo(LocalDate.of(2026, 12, 6));
        assertThat(response.days()).extracting(SalesWeeklyResponse.Day::date)
                .containsExactlyElementsOf(LocalDate.of(2026, 11, 30).datesUntil(LocalDate.of(2026, 12, 7)).toList());

        SalesWeeklyResponse.Day monday = response.days().get(0);
        assertThat(monday.collected()).isEqualByComparingTo("100.50");
        assertThat(monday.onCredit()).isEqualByComparingTo("20.00");
        assertThat(monday.tickets()).isEqualTo(3);

        SalesWeeklyResponse.Day tuesday = response.days().get(1);
        assertThat(tuesday.collected().toPlainString()).isEqualTo("0.00");
        assertThat(tuesday.onCredit().toPlainString()).isEqualTo("0.00");
        assertThat(tuesday.tickets()).isZero();

        assertThat(response.days().get(3).collected()).isEqualByComparingTo("50.00");
        assertThat(response.totalCollected()).isEqualByComparingTo("150.50");
        assertThat(response.totalOnCredit()).isEqualByComparingTo("20.00");
        assertThat(response.totalTickets()).isEqualTo(4);
    }

    @Test
    void weekly_boundsAreMexicoCityMidnights_notSystemZone() {
        given(saleRepository.findCompletedDailyTotals(eq(STORE_ID), any(), any())).willReturn(List.of());

        dashboardService.getSalesWeekly(LocalDate.of(2026, 12, 2));

        // Mexico City has been fixed at UTC-6 since 2022.
        assertThat(captureBounds()).extracting(OffsetDateTime::toInstant).containsExactly(
                Instant.parse("2026-11-30T06:00:00Z"), Instant.parse("2026-12-07T06:00:00Z"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-11-30", "2026-12-06"})
    void weekly_mondayAndSundayBelongToTheSameWeek(String date) {
        given(saleRepository.findCompletedDailyTotals(eq(STORE_ID), any(), any())).willReturn(List.of());

        SalesWeeklyResponse response = dashboardService.getSalesWeekly(LocalDate.parse(date));

        assertThat(response.startDate()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(response.endDate()).isEqualTo(LocalDate.of(2026, 12, 6));
    }

    @Test
    void weekly_noSales_returnsSevenZeroDaysAndZeroTotals() {
        given(saleRepository.findCompletedDailyTotals(eq(STORE_ID), any(), any())).willReturn(List.of());

        SalesWeeklyResponse response = dashboardService.getSalesWeekly(LocalDate.of(2026, 12, 2));

        assertThat(response.days()).hasSize(7).allSatisfy(day -> {
            assertThat(day.collected()).isEqualByComparingTo(BigDecimal.ZERO);
            assertThat(day.onCredit()).isEqualByComparingTo(BigDecimal.ZERO);
            assertThat(day.tickets()).isZero();
        });
        assertThat(response.totalCollected().toPlainString()).isEqualTo("0.00");
        assertThat(response.totalOnCredit().toPlainString()).isEqualTo("0.00");
        assertThat(response.totalTickets()).isZero();
    }

    @Test
    void weekly_nullDate_usesCurrentWeekInStoreZone() {
        given(saleRepository.findCompletedDailyTotals(eq(STORE_ID), any(), any())).willReturn(List.of());

        SalesWeeklyResponse response = dashboardService.getSalesWeekly(null);

        assertThat(response.startDate()).isEqualTo(
                LocalDate.now(ZONE).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)));
    }

    @Test
    void monthly_leapFebruary_sumsRowsOverWholeMonth() {
        given(saleRepository.findCompletedDailyTotals(eq(STORE_ID), any(), any())).willReturn(List.of(
                row("2024-02-01", "10.00", "5.00", 2),
                row("2024-02-29", "30.25", "0.00", 1)));

        SalesMonthlyResponse response = dashboardService.getSalesMonthly(2024, 2);

        assertThat(captureBounds()).containsExactly(
                startOfDay(LocalDate.of(2024, 2, 1)), startOfDay(LocalDate.of(2024, 3, 1)));
        assertThat(response.year()).isEqualTo(2024);
        assertThat(response.month()).isEqualTo(2);
        assertThat(response.startDate()).isEqualTo(LocalDate.of(2024, 2, 1));
        assertThat(response.endDate()).isEqualTo(LocalDate.of(2024, 2, 29));
        assertThat(response.totalCollected()).isEqualByComparingTo("40.25");
        assertThat(response.totalOnCredit()).isEqualByComparingTo("5.00");
        assertThat(response.totalTickets()).isEqualTo(3);
    }

    @Test
    void monthly_december_endsAtFirstOfJanuary() {
        given(saleRepository.findCompletedDailyTotals(eq(STORE_ID), any(), any())).willReturn(List.of());

        SalesMonthlyResponse response = dashboardService.getSalesMonthly(2026, 12);

        assertThat(captureBounds()).containsExactly(
                startOfDay(LocalDate.of(2026, 12, 1)), startOfDay(LocalDate.of(2027, 1, 1)));
        assertThat(response.endDate()).isEqualTo(LocalDate.of(2026, 12, 31));
    }

    @Test
    void monthly_noSales_returnsZeros() {
        given(saleRepository.findCompletedDailyTotals(eq(STORE_ID), any(), any())).willReturn(List.of());

        SalesMonthlyResponse response = dashboardService.getSalesMonthly(2026, 12);

        assertThat(response.totalCollected().toPlainString()).isEqualTo("0.00");
        assertThat(response.totalOnCredit().toPlainString()).isEqualTo("0.00");
        assertThat(response.totalTickets()).isZero();
    }

    @Test
    void monthly_nullParams_useCurrentMonthInStoreZone() {
        given(saleRepository.findCompletedDailyTotals(eq(STORE_ID), any(), any())).willReturn(List.of());

        SalesMonthlyResponse response = dashboardService.getSalesMonthly(null, null);

        YearMonth now = YearMonth.now(ZONE);
        assertThat(response.year()).isEqualTo(now.getYear());
        assertThat(response.month()).isEqualTo(now.getMonthValue());
    }

    private List<OffsetDateTime> captureBounds() {
        ArgumentCaptor<OffsetDateTime> from = ArgumentCaptor.forClass(OffsetDateTime.class);
        ArgumentCaptor<OffsetDateTime> to = ArgumentCaptor.forClass(OffsetDateTime.class);
        verify(saleRepository).findCompletedDailyTotals(eq(STORE_ID), from.capture(), to.capture());
        return List.of(from.getValue(), to.getValue());
    }

    private static OffsetDateTime startOfDay(LocalDate date) {
        return date.atStartOfDay(ZONE).toOffsetDateTime();
    }

    private static DailySalesTotals row(String day, String collected, String credited, long tickets) {
        return new DailySalesTotals() {
            @Override
            public LocalDate getDay() {
                return LocalDate.parse(day);
            }

            @Override
            public Long getTickets() {
                return tickets;
            }

            @Override
            public BigDecimal getCollected() {
                return new BigDecimal(collected);
            }

            @Override
            public BigDecimal getCredited() {
                return new BigDecimal(credited);
            }
        };
    }
}
