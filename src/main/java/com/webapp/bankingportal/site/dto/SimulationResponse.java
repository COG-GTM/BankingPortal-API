package com.webapp.bankingportal.site.dto;

import java.math.BigDecimal;
import java.util.List;

public record SimulationResponse(
        String modalidade,
        String modalidadeNome,
        BigDecimal valor,
        int prazo,
        BigDecimal taxaMensal,
        BigDecimal taxaAnual,
        BigDecimal parcela,
        BigDecimal iofTotal,
        BigDecimal totalPago,
        List<Installment> cronograma) {

    public record Installment(int numero, int diasCorridos, BigDecimal parcela, BigDecimal juros,
            BigDecimal amortizacao, BigDecimal saldoDevedor, BigDecimal iof) {
    }
}
