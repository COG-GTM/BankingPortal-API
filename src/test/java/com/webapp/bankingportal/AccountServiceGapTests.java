package com.webapp.bankingportal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.webapp.bankingportal.exception.FundTransferException;
import com.webapp.bankingportal.exception.InvalidAmountException;
import com.webapp.bankingportal.exception.InvalidPinException;
import com.webapp.bankingportal.exception.NotFoundException;
import com.webapp.bankingportal.repository.AccountRepository;
import com.webapp.bankingportal.util.ApiMessages;

import lombok.val;

// Covers AccountServiceImpl branches not hit by AccountServiceTests: isPinCreated, new-PIN format, 100,000 deposit cap, self-transfer.
public class AccountServiceGapTests extends BaseTest {

    @Autowired
    private AccountRepository accountRepository;

    @Test
    public void test_is_pin_created_reflects_pin_state() {
        val account = createAccount();
        val accountNumber = account.get("accountNumber");
        assertFalse(accountService.isPinCreated(accountNumber));

        accountService.createPin(accountNumber, account.get("password"), getRandomPin());
        assertTrue(accountService.isPinCreated(accountNumber));
    }

    @Test
    public void test_is_pin_created_for_unknown_account() {
        val ex = assertThrows(NotFoundException.class,
                () -> accountService.isPinCreated(getRandomAccountNumber()));
        assertEquals(ApiMessages.ACCOUNT_NOT_FOUND.getMessage(), ex.getMessage());
    }

    @Test
    public void test_update_pin_rejects_non_four_digit_new_pin() {
        val account = createAccountWithPin(passwordEncoder, userRepository, accountService);
        for (val newPin : new String[] { "123", "12345", "12a4" }) {
            val ex = assertThrows(InvalidPinException.class, () -> accountService.updatePin(
                    account.get("accountNumber"), account.get("pin"), account.get("password"), newPin));
            assertEquals(ApiMessages.PIN_FORMAT_INVALID_ERROR.getMessage(), ex.getMessage());
        }
    }

    @Test
    public void test_deposit_above_100000_is_rejected_and_balance_unchanged() {
        val account = createAccountWithPin(passwordEncoder, userRepository, accountService);
        val ex = assertThrows(InvalidAmountException.class,
                () -> accountService.cashDeposit(account.get("accountNumber"), account.get("pin"), 100_100));
        assertEquals(ApiMessages.AMOUNT_EXCEED_100_000_ERROR.getMessage(), ex.getMessage());
        assertEquals(0, accountRepository.findByAccountNumber(account.get("accountNumber")).getBalance());
    }

    @Test
    public void test_deposit_of_exactly_100000_is_accepted() {
        val account = createAccountWithPin(passwordEncoder, userRepository, accountService);
        accountService.cashDeposit(account.get("accountNumber"), account.get("pin"), 100_000);
        assertEquals(100_000, accountRepository.findByAccountNumber(account.get("accountNumber")).getBalance());
    }

    @Test
    public void test_transfer_to_same_account_is_rejected_and_balance_unchanged() {
        val account = createAccountWithInitialBalance(1000);
        val accountNumber = account.get("accountNumber");
        val ex = assertThrows(FundTransferException.class,
                () -> accountService.fundTransfer(accountNumber, accountNumber, account.get("pin"), 500));
        assertEquals(ApiMessages.CASH_TRANSFER_SAME_ACCOUNT_ERROR.getMessage(), ex.getMessage());
        assertEquals(1000, accountRepository.findByAccountNumber(accountNumber).getBalance());
    }

}
