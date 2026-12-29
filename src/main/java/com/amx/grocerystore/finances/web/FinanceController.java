package com.amx.grocerystore.finances.web;

import com.amx.grocerystore.core.web.dto.PageResponse;
import com.amx.grocerystore.finances.application.FinanceService;
import com.amx.grocerystore.finances.domain.FinancialMovementType;
import com.amx.grocerystore.finances.web.dto.FinanceSummaryResponse;
import com.amx.grocerystore.finances.web.dto.FinancialMovementRequest;
import com.amx.grocerystore.finances.web.dto.FinancialMovementResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/finances")
@RequiredArgsConstructor
@PreAuthorize("hasRole('OWNER')")
public class FinanceController {

    private final FinanceService financeService;

    @PostMapping("/movements")
    public ResponseEntity<FinancialMovementResponse> create(@Valid @RequestBody FinancialMovementRequest request) {
        FinancialMovementResponse response = financeService.create(request);
        return ResponseEntity.created(URI.create("/api/v1/finances/movements/" + response.id()))
                .body(response);
    }

    @PutMapping("/movements/{id}")
    public ResponseEntity<FinancialMovementResponse> update(@PathVariable UUID id,
                                                            @Valid @RequestBody FinancialMovementRequest request) {
        return ResponseEntity.ok(financeService.update(id, request));
    }

    @DeleteMapping("/movements/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        financeService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/movements")
    public ResponseEntity<PageResponse<FinancialMovementResponse>> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) FinancialMovementType type,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(financeService.list(startDate, endDate, type, search, pageable));
    }

    @GetMapping("/concepts")
    public ResponseEntity<List<String>> concepts() {
        return ResponseEntity.ok(financeService.concepts());
    }

    @GetMapping("/summary")
    public ResponseEntity<FinanceSummaryResponse> summary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return ResponseEntity.ok(financeService.summary(startDate, endDate));
    }
}
