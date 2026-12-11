package com.webapp.bankingportal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;

public record RegisterUserRequest(
        @Schema(requiredMode = RequiredMode.REQUIRED) String name,
        @Schema(requiredMode = RequiredMode.REQUIRED) String password,
        @Schema(requiredMode = RequiredMode.REQUIRED) String email,
        @Schema(requiredMode = RequiredMode.REQUIRED) String countryCode,
        @Schema(requiredMode = RequiredMode.REQUIRED) String phoneNumber,
        @Schema(requiredMode = RequiredMode.REQUIRED) String address) {
}
