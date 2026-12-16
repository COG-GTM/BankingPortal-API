package com.webapp.bankingportal;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.BiConsumer;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.webapp.bankingportal.entity.User;
import com.webapp.bankingportal.exception.UserInvalidException;
import com.webapp.bankingportal.util.ApiMessages;
import com.webapp.bankingportal.util.ValidationUtil;

import lombok.val;

// Covers ValidationUtil static rules: account number, email, phone, password messages (ApiMessages) and required user fields.
public class ValidationUtilTests {

    private static User validUser() {
        val util = PhoneNumberUtil.getInstance();
        val user = new User();
        user.setName("Test User");
        user.setEmail("test.user@example.com");
        user.setAddress("1 Test Street");
        user.setCountryCode("US");
        user.setPhoneNumber(util.format(util.getExampleNumber("US"), PhoneNumberUtil.PhoneNumberFormat.E164));
        user.setPassword("Valid#Pass1");
        return user;
    }

    @Test
    public void test_account_number_must_be_exactly_six_characters() {
        assertTrue(ValidationUtil.isValidAccountNumber("a1b2c3"));
        assertFalse(ValidationUtil.isValidAccountNumber(null));
        assertFalse(ValidationUtil.isValidAccountNumber("a1b2c"));
        assertFalse(ValidationUtil.isValidAccountNumber("a1b2c3d"));
    }

    @Test
    public void test_email_validation() {
        assertTrue(ValidationUtil.isValidEmail("test.user@example.com"));
        assertFalse(ValidationUtil.isValidEmail("test.user@"));
        assertFalse(ValidationUtil.isValidEmail("not an email"));
    }

    @Test
    public void test_unparseable_phone_number_throws_with_number_and_country() {
        val ex = assertThrows(UserInvalidException.class, () -> ValidationUtil.isValidPhoneNumber("abc", "US"));
        assertEquals("Invalid phone number: abc for country code: US", ex.getMessage());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "abcdefgh  | Password must contain at least one uppercase letter, one digit and one special character",
            "ABCDEFGH  | Password must contain at least one lowercase letter, one digit and one special character",
            "Abcdefgh  | Password must contain at least one digit and one special character",
            "Abcdefg1  | Password must contain at least one special character",
            "abcdefg1! | Password must contain at least one uppercase letter",
            "12345678  | Password must contain at least one uppercase letter, one lowercase letter and one special character",
            "!!!!!!!!  | Password must contain at least one uppercase letter, one lowercase letter and one digit",
            "Abc def1! | Password cannot contain any whitespace characters",
            "Ab1!      | Password must be at least 8 characters long",
    })
    public void test_password_rules_report_every_missing_requirement(String password, String message) {
        val ex = assertThrows(UserInvalidException.class, () -> ValidationUtil.validatePassword(password));
        assertEquals(message, ex.getMessage());
    }

    @Test
    public void test_password_length_bounds() {
        assertDoesNotThrow(() -> ValidationUtil.validatePassword("Ab1!" + "x".repeat(123)));
        val ex = assertThrows(UserInvalidException.class,
                () -> ValidationUtil.validatePassword("Ab1!" + "x".repeat(124)));
        assertEquals(ApiMessages.PASSWORD_TOO_LONG_ERROR.getMessage(), ex.getMessage());
    }

    static Stream<Arguments> requiredFields() {
        return Stream.of(
                Arguments.of("name", (BiConsumer<User, String>) User::setName, ApiMessages.USER_NAME_EMPTY_ERROR),
                Arguments.of("address", (BiConsumer<User, String>) User::setAddress, ApiMessages.USER_ADDRESS_EMPTY_ERROR),
                Arguments.of("email", (BiConsumer<User, String>) User::setEmail, ApiMessages.USER_EMAIL_EMPTY_ERROR),
                Arguments.of("countryCode", (BiConsumer<User, String>) User::setCountryCode, ApiMessages.USER_COUNTRY_CODE_EMPTY_ERROR),
                Arguments.of("phoneNumber", (BiConsumer<User, String>) User::setPhoneNumber, ApiMessages.USER_PHONE_NUMBER_EMPTY_ERROR),
                Arguments.of("password", (BiConsumer<User, String>) User::setPassword, ApiMessages.PASSWORD_EMPTY_ERROR));
    }

    @ParameterizedTest(name = "{0} null or empty")
    @MethodSource("requiredFields")
    public void test_each_required_user_field_null_or_empty(String field, BiConsumer<User, String> setter,
            ApiMessages expected) {
        for (val value : new String[] { null, "" }) {
            val user = validUser();
            setter.accept(user, value);
            val ex = assertThrows(UserInvalidException.class, () -> ValidationUtil.validateUserDetailsNotEmpty(user));
            assertEquals(expected.getMessage(), ex.getMessage());
        }
    }

    @Test
    public void test_null_user_details() {
        val ex = assertThrows(UserInvalidException.class, () -> ValidationUtil.validateUserDetailsNotEmpty(null));
        assertEquals(ApiMessages.USER_DETAILS_EMPTY_ERROR.getMessage(), ex.getMessage());
    }

    @Test
    public void test_validate_user_details_checks_format_after_presence() {
        assertDoesNotThrow(() -> ValidationUtil.validateUserDetails(validUser()));

        val badEmail = validUser();
        badEmail.setEmail("not-an-email");
        assertEquals("Invalid email: not-an-email", assertThrows(UserInvalidException.class,
                () -> ValidationUtil.validateUserDetails(badEmail)).getMessage());

        val badCountry = validUser();
        badCountry.setCountryCode("ZZ");
        assertEquals("Invalid country code: ZZ", assertThrows(UserInvalidException.class,
                () -> ValidationUtil.validateUserDetails(badCountry)).getMessage());

        val badPhone = validUser();
        badPhone.setPhoneNumber("+11234");
        assertEquals("Invalid phone number: +11234 for country code: US", assertThrows(UserInvalidException.class,
                () -> ValidationUtil.validateUserDetails(badPhone)).getMessage());

        val weakPassword = validUser();
        weakPassword.setPassword("short");
        assertEquals(ApiMessages.PASSWORD_TOO_SHORT_ERROR.getMessage(), assertThrows(UserInvalidException.class,
                () -> ValidationUtil.validateUserDetails(weakPassword)).getMessage());
    }

}
