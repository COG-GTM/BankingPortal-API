package com.webapp.bankingportal.site.entity;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "site_credit_modality")
@Getter
@Setter
@NoArgsConstructor
public class CreditModality {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true)
    private String code;

    private String name;
    private int minTerm;
    private int maxTerm;

    @Column(precision = 14, scale = 2)
    private BigDecimal minAmount;

    @Column(precision = 14, scale = 2)
    private BigDecimal maxAmount;

    /** Spread over the reference rate (CDI), monthly, in percent. */
    @Column(precision = 8, scale = 4)
    private BigDecimal monthlySpread;
}
