package com.webapp.bankingportal.site.downstream;

import java.time.Instant;

/** Annual reference rates in percent, as published by the core banking rates service. */
public record ReferenceRates(double selicAnnual, double cdiAnnual, double ipcaTwelveMonths, Instant updatedAt) {
}
