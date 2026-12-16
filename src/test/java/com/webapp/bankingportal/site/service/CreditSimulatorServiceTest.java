package com.webapp.bankingportal.site.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.webapp.bankingportal.site.downstream.RatesClient;
import com.webapp.bankingportal.site.dto.SimulationResponse;
import com.webapp.bankingportal.site.entity.CreditModality;
import com.webapp.bankingportal.site.entity.IofRule;
import com.webapp.bankingportal.site.repository.CreditModalityRepository;
import com.webapp.bankingportal.site.repository.IofRuleRepository;

// Covers CreditSimulatorService: README "Price-table credit simulation with IOF" (installment, IOF, validation, cache key).
class CreditSimulatorServiceTest {

    private static final double CDI_ANNUAL = 10.65;

    private static CreditModality modality(String code, int minTerm, int maxTerm, String min, String max, String spread) {
        CreditModality m = new CreditModality();
        m.setCode(code);
        m.setName("Modalidade " + code);
        m.setMinTerm(minTerm);
        m.setMaxTerm(maxTerm);
        m.setMinAmount(new BigDecimal(min));
        m.setMaxAmount(new BigDecimal(max));
        m.setMonthlySpread(new BigDecimal(spread));
        return m;
    }

    private static IofRule iof(int from, int to) {
        IofRule r = new IofRule();
        r.setFromDay(from);
        r.setToDay(to);
        r.setDailyRate(new BigDecimal("0.000082"));
        return r;
    }

    private static final List<CreditModality> MODALITIES = List.of(
            modality("pessoal", 6, 72, "500", "100000", "2.95"),
            modality("consignado", 12, 96, "1000", "250000", "0.95"),
            modality("veiculo", 12, 60, "5000", "300000", "0.85"));

    private static final List<IofRule> IOF_RULES = List.of(iof(1, 180), iof(181, 365), iof(366, 3650));

    private static CreditSimulatorService service(boolean responseCache, List<IofRule> iofRules) {
        CreditModalityRepository modalities = mock(CreditModalityRepository.class);
        when(modalities.findAll()).thenReturn(MODALITIES);
        IofRuleRepository iof = mock(IofRuleRepository.class);
        when(iof.findAllByOrderByFromDay()).thenReturn(iofRules);
        return new CreditSimulatorService(new SiteCaches(new RatesClient(0), modalities, iof, responseCache));
    }

    private final CreditSimulatorService simulator = service(true, IOF_RULES);

    @Test
    void monthlyRateIsCompoundedCdiPlusSpread() {
        double cdiMonthly = Math.pow(1.1065, 1.0 / 12) - 1;
        assertEquals(cdiMonthly + 0.0295, CreditSimulatorService.monthlyRate(CDI_ANNUAL, MODALITIES.get(0)), 1e-12);
        assertEquals(cdiMonthly + 0.0085, CreditSimulatorService.monthlyRate(CDI_ANNUAL, MODALITIES.get(2)), 1e-12);
    }

    @Test
    void installmentFollowsPriceTableFormula() {
        SimulationResponse r = simulator.simulate("pessoal", new BigDecimal("10000"), 24);
        double i = CreditSimulatorService.monthlyRate(CDI_ANNUAL, MODALITIES.get(0));
        double pmt = 10000 * i / (1 - Math.pow(1 + i, -24));
        assertEquals(BigDecimal.valueOf(pmt).setScale(2, RoundingMode.HALF_EVEN), r.parcela());
        assertEquals(new BigDecimal("642.30"), r.parcela());
        assertEquals(new BigDecimal("3.7969"), r.taxaMensal());
        assertEquals(BigDecimal.valueOf((Math.pow(1 + i, 12) - 1) * 100).setScale(4, RoundingMode.HALF_EVEN), r.taxaAnual());
        assertEquals("pessoal", r.modalidade());
        assertEquals("Modalidade pessoal", r.modalidadeNome());
        assertEquals(new BigDecimal("10000.00"), r.valor());
        assertEquals(24, r.prazo());
    }

    @Test
    void scheduleAmortizesExactlyThePrincipalAndEndsAtZero() {
        SimulationResponse r = simulator.simulate("consignado", new BigDecimal("12345.67"), 37);
        assertEquals(37, r.cronograma().size());
        BigDecimal amortized = r.cronograma().stream().map(SimulationResponse.Installment::amortizacao)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, amortized.compareTo(new BigDecimal("12345.67")));
        assertEquals(0, r.cronograma().get(36).saldoDevedor().signum());
        for (int n = 0; n < r.cronograma().size(); n++) {
            SimulationResponse.Installment row = r.cronograma().get(n);
            assertEquals(n + 1, row.numero());
            assertEquals((n + 1) * 30, row.diasCorridos());
            assertEquals(0, row.parcela().compareTo(row.juros().add(row.amortizacao())));
        }
    }

    @Test
    void iofIsFlatRateOnPrincipalPlusDailyRateCappedAt365Days() {
        SimulationResponse r = simulator.simulate("veiculo", new BigDecimal("50000"), 24);
        BigDecimal expected = new BigDecimal("50000").multiply(CreditSimulatorService.IOF_FLAT_RATE)
                .setScale(2, RoundingMode.HALF_EVEN);
        for (SimulationResponse.Installment row : r.cronograma()) {
            int days = Math.min(row.diasCorridos(), CreditSimulatorService.IOF_MAX_DAYS);
            BigDecimal rowIof = BigDecimal.valueOf(row.amortizacao().doubleValue() * 0.000082 * days)
                    .setScale(2, RoundingMode.HALF_EVEN);
            assertEquals(rowIof, row.iof(), "IOF of installment " + row.numero());
            expected = expected.add(rowIof);
        }
        assertEquals(expected, r.iofTotal());
        // Installments 13+ (390+ days) are charged as 365 days.
        SimulationResponse.Installment thirteenth = r.cronograma().get(12);
        assertEquals(390, thirteenth.diasCorridos());
        assertEquals(BigDecimal.valueOf(thirteenth.amortizacao().doubleValue() * 0.000082 * 365)
                .setScale(2, RoundingMode.HALF_EVEN), thirteenth.iof());
    }

    @ParameterizedTest
    @CsvSource({ "pessoal,500,6", "pessoal,100000,72", "consignado,1000,96", "veiculo,300000,12", "veiculo,7777.77,59" })
    void totalPaidIsSumOfInstallmentsPlusIof(String code, String amount, int term) {
        SimulationResponse r = simulator.simulate(code, new BigDecimal(amount), term);
        BigDecimal sum = r.cronograma().stream().map(SimulationResponse.Installment::parcela)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, sum.add(r.iofTotal()).compareTo(r.totalPago()));
        assertTrue(r.totalPago().compareTo(new BigDecimal(amount)) > 0);
    }

    @Test
    void modalityCodeIsCaseInsensitive() {
        assertEquals("consignado", simulator.simulate("CoNsIgNaDo", new BigDecimal("5000"), 12).modalidade());
    }

    @Test
    void unknownModalityIsBadRequest() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> simulator.simulate("cheque", new BigDecimal("1000"), 12));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        assertEquals("Modalidade inválida", ex.getReason());
    }

    @ParameterizedTest
    @CsvSource({ "pessoal,5", "pessoal,73", "veiculo,11", "veiculo,61", "consignado,97" })
    void termOutsideModalityRangeIsBadRequest(String code, int term) {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> simulator.simulate(code, new BigDecimal("10000"), term));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        assertTrue(ex.getReason().startsWith("Prazo deve estar entre "), ex.getReason());
    }

    @Test
    void termBoundsAreInclusive() {
        assertEquals(6, simulator.simulate("pessoal", new BigDecimal("1000"), 6).cronograma().size());
        assertEquals(72, simulator.simulate("pessoal", new BigDecimal("1000"), 72).cronograma().size());
    }

    @ParameterizedTest
    @CsvSource({ "pessoal,499.99", "pessoal,100000.01", "veiculo,4999.99", "consignado,250000.01", "pessoal,-10" })
    void amountOutsideModalityRangeIsBadRequest(String code, String amount) {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> simulator.simulate(code, new BigDecimal(amount), 24));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        assertTrue(ex.getReason().startsWith("Valor deve estar entre R$ "), ex.getReason());
    }

    @Test
    void amountBoundsAreInclusiveAfterRoundingToCents() {
        assertEquals(new BigDecimal("500.00"), simulator.simulate("pessoal", new BigDecimal("499.995"), 12).valor());
        assertEquals(new BigDecimal("100000.00"), simulator.simulate("pessoal", new BigDecimal("100000"), 12).valor());
    }

    @Test
    void sameSimulationInCentsHitsTheResponseCache() {
        SimulationResponse first = simulator.simulate("pessoal", new BigDecimal("20000"), 48);
        assertSame(first, simulator.simulate("PESSOAL", new BigDecimal("20000.00"), 48));
        assertNotSame(first, simulator.simulate("pessoal", new BigDecimal("20000.01"), 48));
    }

    @Test
    void responseCacheCanBeDisabled() {
        CreditSimulatorService uncached = service(false, IOF_RULES);
        SimulationResponse first = uncached.simulate("pessoal", new BigDecimal("20000"), 48);
        SimulationResponse second = uncached.simulate("pessoal", new BigDecimal("20000"), 48);
        assertNotSame(first, second);
        assertEquals(first, second);
    }

    @Test
    void missingIofRuleForAnInstallmentFails() {
        CreditSimulatorService partial = service(true, List.of(iof(1, 180)));
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> partial.simulate("pessoal", new BigDecimal("1000"), 7));
        assertEquals("Sem regra de IOF para 210 dias", ex.getMessage());
    }
}
