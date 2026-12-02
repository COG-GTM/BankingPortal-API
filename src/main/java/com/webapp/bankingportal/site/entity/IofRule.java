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

/** IOF (tax on credit operations) daily rate applied by installment day range. */
@Entity
@Table(name = "site_iof_rule")
@Getter
@Setter
@NoArgsConstructor
public class IofRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private int fromDay;
    private int toDay;

    @Column(precision = 10, scale = 6)
    private BigDecimal dailyRate;
}
