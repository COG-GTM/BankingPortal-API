package com.webapp.bankingportal.site.controller;

import java.math.BigDecimal;
import java.util.function.Supplier;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.webapp.bankingportal.site.config.QueryCounter;
import com.webapp.bankingportal.site.dto.HomeResponse;
import com.webapp.bankingportal.site.dto.SimulationResponse;
import com.webapp.bankingportal.site.service.CreditSimulatorService;
import com.webapp.bankingportal.site.service.SiteHomeService;

import lombok.RequiredArgsConstructor;

/** BFF for the public site (home + simulador de crédito). Public, no authentication. */
@RestController
@RequestMapping("/api/site")
@RequiredArgsConstructor
public class SiteController {

    private final SiteHomeService homeService;
    private final CreditSimulatorService simulatorService;

    @GetMapping("/home")
    public ResponseEntity<HomeResponse> home(@RequestParam(defaultValue = "varejo") String segmento) {
        return timed(() -> homeService.getHome(segmento));
    }

    @GetMapping("/simulador")
    public ResponseEntity<SimulationResponse> simulate(
            @RequestParam(defaultValue = "pessoal") String modalidade,
            @RequestParam(defaultValue = "10000") BigDecimal valor,
            @RequestParam(defaultValue = "24") int prazo) {
        return timed(() -> simulatorService.simulate(modalidade, valor, prazo));
    }

    private static <T> ResponseEntity<T> timed(Supplier<T> handler) {
        QueryCounter.reset();
        long start = System.nanoTime();
        T body = handler.get();
        long micros = (System.nanoTime() - start) / 1_000;
        return ResponseEntity.ok()
                .header("X-Db-Queries", String.valueOf(QueryCounter.current()))
                .header("Server-Timing", String.format("app;dur=%.1f", micros / 1000.0))
                .body(body);
    }
}
