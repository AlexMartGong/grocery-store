package com.amx.grocerystore.dashboard.web;

import com.amx.grocerystore.core.security.JwtAuthenticationEntryPoint;
import com.amx.grocerystore.core.security.JwtAuthenticationFilter;
import com.amx.grocerystore.core.security.SecurityConfig;
import com.amx.grocerystore.core.web.GlobalExceptionHandler;
import com.amx.grocerystore.dashboard.application.DashboardService;
import com.amx.grocerystore.dashboard.web.dto.SalesMonthlyResponse;
import com.amx.grocerystore.dashboard.web.dto.SalesWeeklyResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DashboardController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class DashboardControllerTest {

    private static final String URL = "/api/v1/dashboard/";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private DashboardService dashboardService;

    @MockitoBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockitoBean
    private JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;

    @BeforeEach
    void passThroughFilter() throws Exception {
        doAnswer(inv -> {
            ((FilterChain) inv.getArgument(2)).doFilter(
                    inv.getArgument(0, HttpServletRequest.class),
                    inv.getArgument(1, HttpServletResponse.class));
            return null;
        }).when(jwtAuthenticationFilter).doFilter(any(), any(), any());

        doAnswer(inv -> {
            ((HttpServletResponse) inv.getArgument(1)).sendError(401);
            return null;
        }).when(jwtAuthenticationEntryPoint).commence(any(), any(), any());
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void weekly_owner_returns200WithWeek() throws Exception {
        LocalDate monday = LocalDate.of(2026, 11, 30);
        List<SalesWeeklyResponse.Day> days = monday.datesUntil(monday.plusDays(7))
                .map(d -> new SalesWeeklyResponse.Day(d, new BigDecimal("10.00"), BigDecimal.ZERO, 1))
                .toList();
        given(dashboardService.getSalesWeekly(LocalDate.of(2026, 12, 2))).willReturn(new SalesWeeklyResponse(
                monday, monday.plusDays(6), new BigDecimal("70.00"), BigDecimal.ZERO, 7, days));

        mvc.perform(get(URL + "sales-weekly").param("date", "2026-12-02"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startDate").value("2026-11-30"))
                .andExpect(jsonPath("$.endDate").value("2026-12-06"))
                .andExpect(jsonPath("$.totalCollected").value(70.00))
                .andExpect(jsonPath("$.totalOnCredit").value(0))
                .andExpect(jsonPath("$.totalTickets").value(7))
                .andExpect(jsonPath("$.days.length()").value(7))
                .andExpect(jsonPath("$.days[0].date").value("2026-11-30"))
                .andExpect(jsonPath("$.days[0].collected").value(10.00))
                .andExpect(jsonPath("$.days[0].onCredit").value(0))
                .andExpect(jsonPath("$.days[0].tickets").value(1));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void weekly_withoutDate_passesNull() throws Exception {
        mvc.perform(get(URL + "sales-weekly"))
                .andExpect(status().isOk());

        verify(dashboardService).getSalesWeekly(null);
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void monthly_owner_returns200WithMonth() throws Exception {
        given(dashboardService.getSalesMonthly(2026, 12)).willReturn(new SalesMonthlyResponse(
                2026, 12, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
                new BigDecimal("18250.00"), new BigDecimal("1210.50"), 233));

        mvc.perform(get(URL + "sales-monthly").param("year", "2026").param("month", "12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.year").value(2026))
                .andExpect(jsonPath("$.month").value(12))
                .andExpect(jsonPath("$.startDate").value("2026-12-01"))
                .andExpect(jsonPath("$.endDate").value("2026-12-31"))
                .andExpect(jsonPath("$.totalCollected").value(18250.00))
                .andExpect(jsonPath("$.totalOnCredit").value(1210.50))
                .andExpect(jsonPath("$.totalTickets").value(233));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void monthly_withoutParams_passesNulls() throws Exception {
        mvc.perform(get(URL + "sales-monthly"))
                .andExpect(status().isOk());

        verify(dashboardService).getSalesMonthly(null, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"sales-weekly", "sales-monthly"})
    @WithMockUser(roles = "CASHIER")
    void cashier_returns403(String endpoint) throws Exception {
        mvc.perform(get(URL + endpoint))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("forbidden"));

        verifyNoInteractions(dashboardService);
    }

    @ParameterizedTest
    @CsvSource({
            "sales-monthly, month, 13",
            "sales-monthly, month, 0",
            "sales-monthly, month, abc",
            "sales-monthly, year, 1999",
            "sales-monthly, year, 2101",
            "sales-weekly, date, 2026-13-01",
            "sales-weekly, date, abc"
    })
    @WithMockUser(roles = "OWNER")
    void invalidParam_returns400ValidationFailed(String endpoint, String param, String value) throws Exception {
        mvc.perform(get(URL + endpoint).param(param, value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("validation_failed"))
                .andExpect(jsonPath("$.fields." + param).exists());

        verifyNoInteractions(dashboardService);
    }
}
