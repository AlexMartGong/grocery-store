package com.amx.grocerystore.dashboard.web;

import com.amx.grocerystore.core.web.dto.PageResponse;
import com.amx.grocerystore.dashboard.application.DashboardService;
import com.amx.grocerystore.dashboard.web.dto.ProductToRestockResponse;
import com.amx.grocerystore.dashboard.web.dto.SalesMonthlyResponse;
import com.amx.grocerystore.dashboard.web.dto.SalesTodayResponse;
import com.amx.grocerystore.dashboard.web.dto.SalesWeeklyResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

// No class-level @Validated: it would switch @Min/@Max to AOP validation (ConstraintViolationException → 500)
// instead of Spring MVC's built-in HandlerMethodValidationException (→ 400 validation_failed).
@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping("/sales-today")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<SalesTodayResponse> salesToday() {
        return ResponseEntity.ok(dashboardService.getSalesToday());
    }

    @GetMapping("/products-to-restock")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<PageResponse<ProductToRestockResponse>> productsToRestock(
            @PageableDefault() Pageable pageable) {
        return ResponseEntity.ok(dashboardService.getProductsToRestock(pageable));
    }

    @GetMapping("/sales-weekly")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<SalesWeeklyResponse> salesWeekly(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(dashboardService.getSalesWeekly(date));
    }

    @GetMapping("/sales-monthly")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<SalesMonthlyResponse> salesMonthly(
            @RequestParam(required = false) @Min(2000) @Max(2100) Integer year,
            @RequestParam(required = false) @Min(1) @Max(12) Integer month) {
        return ResponseEntity.ok(dashboardService.getSalesMonthly(year, month));
    }
}
