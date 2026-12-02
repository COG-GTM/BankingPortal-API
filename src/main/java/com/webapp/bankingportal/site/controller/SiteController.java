package com.webapp.bankingportal.site.controller;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.Supplier;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.webapp.bankingportal.site.config.QueryCounter;
import com.webapp.bankingportal.site.dto.HomeResponse;
import com.webapp.bankingportal.site.dto.SimulationResponse;
import com.webapp.bankingportal.site.service.CreditSimulatorService;
import com.webapp.bankingportal.site.service.SiteHomeService;

import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import lombok.RequiredArgsConstructor;

/** BFF for the public site (home + simulador de crédito). Public, no authentication. */
@RestController
@RequestMapping("/api/site")
@SecurityRequirements
@RequiredArgsConstructor
public class SiteController {

    private static final CacheControl HOME_CACHE = CacheControl.maxAge(Duration.ofSeconds(30)).cachePublic();
    private static final CacheControl SIMULATOR_CACHE = CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic();
    private static final MediaType LEGAL_TYPE = new MediaType(MediaType.TEXT_PLAIN, StandardCharsets.UTF_8);
    private static final CacheControl LEGAL_CACHE = CacheControl.maxAge(Duration.ofHours(1)).cachePublic();

    private final SiteHomeService homeService;
    private final CreditSimulatorService simulatorService;

    @GetMapping("/home")
    public ResponseEntity<HomeResponse> home(@RequestParam(defaultValue = "varejo") String segmento) {
        return timed(HOME_CACHE, MediaType.APPLICATION_JSON, () -> homeService.getHome(segmento));
    }

    @GetMapping("/simulador")
    public ResponseEntity<SimulationResponse> simulate(
            @RequestParam(defaultValue = "pessoal") String modalidade,
            @RequestParam(defaultValue = "10000") BigDecimal valor,
            @RequestParam(defaultValue = "24") int prazo) {
        return timed(SIMULATOR_CACHE, MediaType.APPLICATION_JSON, () -> simulatorService.simulate(modalidade, valor, prazo));
    }

    @GetMapping("/banners/{id}/texto-legal")
    public ResponseEntity<String> legalText(@PathVariable Long id) {
        return timed(LEGAL_CACHE, LEGAL_TYPE, () -> {
            String text = homeService.getLegalText(id);
            if (text == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Banner não encontrado");
            }
            return text;
        });
    }

    private static <T> ResponseEntity<T> timed(CacheControl cacheControl, MediaType type, Supplier<T> handler) {
        QueryCounter.reset();
        long start = System.nanoTime();
        T body = handler.get();
        long micros = (System.nanoTime() - start) / 1_000;
        return ResponseEntity.ok()
                .cacheControl(cacheControl)
                .contentType(type)
                .header("X-Db-Queries", String.valueOf(QueryCounter.current()))
                .header("Server-Timing", String.format("app;dur=%.1f", micros / 1000.0))
                .body(body);
    }
}
