package com.webapp.bankingportal.site.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.webapp.bankingportal.site.dto.SimulationResponse;
import com.webapp.bankingportal.site.dto.SimulationResponse.Installment;
import com.webapp.bankingportal.site.entity.CreditModality;
import com.webapp.bankingportal.site.entity.IofRule;

import lombok.RequiredArgsConstructor;
import lombok.val;

/** "Simulador de crédito": Price-table installments plus IOF for the public site. */
@Service
@RequiredArgsConstructor
public class CreditSimulatorService {

    static final BigDecimal IOF_FLAT_RATE = new BigDecimal("0.0038");
    static final int IOF_MAX_DAYS = 365;

    private final SiteCaches caches;

    public SimulationResponse simulate(String modalityCode, BigDecimal amount, int term) {
        val modality = caches.modality(modalityCode.toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Modalidade inválida"));
        val cents = amount.setScale(2, RoundingMode.HALF_EVEN);
        validate(modality, cents, term);
        val key = modality.getCode() + ":" + cents.toPlainString() + ":" + term;
        return caches.simulation(key, k -> compute(modality, cents, term));
    }

    private SimulationResponse compute(CreditModality modality, BigDecimal amount, int term) {
        val rates = caches.referenceRates();
        val iofRules = caches.iofRules();
        double monthlyRate = monthlyRate(rates.cdiAnnual(), modality);
        double principal = amount.doubleValue();
        double installment = principal * monthlyRate / (1 - Math.pow(1 + monthlyRate, -term));

        // Every figure is rounded to cents before it is summed, so the schedule adds up to the totals.
        BigDecimal payment = money(installment);
        List<Installment> schedule = new ArrayList<>(term);
        BigDecimal balance = money(principal);
        BigDecimal paid = BigDecimal.ZERO;
        BigDecimal iofTotal = money(principal * IOF_FLAT_RATE.doubleValue());
        for (int n = 1; n <= term; n++) {
            int days = n * 30;
            BigDecimal interest = money(balance.doubleValue() * monthlyRate);
            BigDecimal amortization = n == term ? balance : payment.subtract(interest).min(balance);
            BigDecimal installmentPaid = interest.add(amortization);
            balance = balance.subtract(amortization);
            val rule = applicableIof(iofRules, days)
                    .orElseThrow(() -> new IllegalStateException("Sem regra de IOF para " + days + " dias"));
            BigDecimal iof = money(amortization.doubleValue() * rule.getDailyRate().doubleValue()
                    * Math.min(days, IOF_MAX_DAYS));
            iofTotal = iofTotal.add(iof);
            paid = paid.add(installmentPaid);
            schedule.add(new Installment(n, days, installmentPaid, interest, amortization, balance, iof));
        }

        return new SimulationResponse(modality.getCode(), modality.getName(), money(principal), term,
                percent(monthlyRate), percent(Math.pow(1 + monthlyRate, 12) - 1), payment,
                iofTotal, paid.add(iofTotal), schedule);
    }

    static double monthlyRate(double cdiAnnualPercent, CreditModality modality) {
        double cdiMonthly = Math.pow(1 + cdiAnnualPercent / 100, 1.0 / 12) - 1;
        return cdiMonthly + modality.getMonthlySpread().doubleValue() / 100;
    }

    private static Optional<IofRule> applicableIof(List<IofRule> rules, int day) {
        return rules.stream().filter(r -> day >= r.getFromDay() && day <= r.getToDay()).findFirst();
    }

    private static void validate(CreditModality modality, BigDecimal amount, int term) {
        if (term < modality.getMinTerm() || term > modality.getMaxTerm()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Prazo deve estar entre " + modality.getMinTerm() + " e " + modality.getMaxTerm() + " meses");
        }
        if (amount.compareTo(modality.getMinAmount()) < 0 || amount.compareTo(modality.getMaxAmount()) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Valor deve estar entre R$ " + modality.getMinAmount() + " e R$ " + modality.getMaxAmount());
        }
    }

    private static BigDecimal money(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_EVEN);
    }

    private static BigDecimal percent(double rate) {
        return BigDecimal.valueOf(rate * 100).setScale(4, RoundingMode.HALF_EVEN);
    }
}
