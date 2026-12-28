package com.amx.grocerystore.finances.web;

import com.amx.grocerystore.core.security.JwtAuthenticationEntryPoint;
import com.amx.grocerystore.core.security.JwtAuthenticationFilter;
import com.amx.grocerystore.core.security.SecurityConfig;
import com.amx.grocerystore.core.web.GlobalExceptionHandler;
import com.amx.grocerystore.core.web.exception.InvalidResourceStateException;
import com.amx.grocerystore.core.web.exception.NotFoundException;
import com.amx.grocerystore.finances.application.FinanceService;
import com.amx.grocerystore.finances.domain.FinancialMovementType;
import com.amx.grocerystore.finances.web.dto.FinancialMovementResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(FinanceController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class FinanceControllerTest {

    private static final String URL = "/api/v1/finances/";
    private static final String BODY = """
            {"type":"EXPENSE","concept":"Luz","amount":150.00}
            """;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private FinanceService financeService;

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
    void create_returns201WithLocation() throws Exception {
        UUID id = UUID.randomUUID();
        given(financeService.create(any())).willReturn(response(id));

        mvc.perform(post(URL + "movements").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/finances/movements/" + id))
                .andExpect(jsonPath("$.movementDate").value("2026-12-20"))
                .andExpect(jsonPath("$.affectsCashShift").value(false))
                .andExpect(jsonPath("$.editable").value(true));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void create_invalidBody_returns400() throws Exception {
        mvc.perform(post(URL + "movements").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"concept":"   ","amount":0}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("validation_failed"))
                .andExpect(jsonPath("$.fields.type").exists())
                .andExpect(jsonPath("$.fields.concept").exists())
                .andExpect(jsonPath("$.fields.amount").exists());
        verifyNoInteractions(financeService);
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void create_noBreakSpaceConcept_returns400() throws Exception {
        mvc.perform(post(URL + "movements").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"EXPENSE\",\"concept\":\"\\u00a0\",\"amount\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.concept").exists());
        verifyNoInteractions(financeService);
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void update_returns200_andClosedShiftReturns409() throws Exception {
        UUID id = UUID.randomUUID();
        UUID closed = UUID.randomUUID();
        given(financeService.update(eq(id), any())).willReturn(response(id));
        given(financeService.update(eq(closed), any())).willThrow(InvalidResourceStateException.shiftAlreadyClosed());

        mvc.perform(put(URL + "movements/" + id).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());
        mvc.perform(put(URL + "movements/" + closed).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("shift_already_closed"));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void delete_returns204_andUnknownReturns404() throws Exception {
        UUID id = UUID.randomUUID();
        UUID unknown = UUID.randomUUID();
        doThrow(NotFoundException.financialMovement(unknown)).when(financeService).delete(unknown);

        mvc.perform(delete(URL + "movements/" + id)).andExpect(status().isNoContent());
        mvc.perform(delete(URL + "movements/" + unknown))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("financial_movement_not_found"));
        verify(financeService).delete(id);
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void reads_bindFilters_andRejectBadParams() throws Exception {
        given(financeService.concepts()).willReturn(List.of("Bimbo"));

        mvc.perform(get(URL + "movements").param("startDate", "2026-12-01").param("type", "RESTOCK")
                .param("search", "bim")).andExpect(status().isOk());
        verify(financeService).list(eq(LocalDate.of(2026, 12, 1)), eq(null), eq(FinancialMovementType.RESTOCK),
                eq("bim"), any());
        mvc.perform(get(URL + "concepts")).andExpect(jsonPath("$[0]").value("Bimbo"));
        mvc.perform(get(URL + "summary")).andExpect(status().isOk());
        verify(financeService).summary(null, null);
        mvc.perform(get(URL + "summary").param("startDate", "ayer"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.startDate").exists());
    }

    @Test
    @WithMockUser(roles = "CASHIER")
    void cashier_isForbidden() throws Exception {
        mvc.perform(get(URL + "summary")).andExpect(status().isForbidden());
        mvc.perform(post(URL + "movements").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(financeService);
    }

    private static FinancialMovementResponse response(UUID id) {
        return new FinancialMovementResponse(id, UUID.randomUUID(), null, FinancialMovementType.EXPENSE, "Luz",
                new BigDecimal("150.00"), LocalDate.of(2026, 12, 20), false, null, null, true);
    }
}
