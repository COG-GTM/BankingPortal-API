package com.webapp.bankingportal.dto;

public record UpdateUserRequest(
        String name,
        String password,
        String email,
        String countryCode,
        String phoneNumber,
        String address) {
}
