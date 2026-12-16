package com.webapp.bankingportal;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Date;

import org.junit.jupiter.api.Test;

import com.webapp.bankingportal.entity.Account;
import com.webapp.bankingportal.entity.Transaction;
import com.webapp.bankingportal.entity.TransactionType;
import com.webapp.bankingportal.mapper.TransactionMapper;

import lombok.val;

// Covers TransactionMapper.toDto / TransactionDTO(Transaction): field mapping and "N/A" target for deposits and withdrawals.
public class TransactionMapperTests {

    private final TransactionMapper mapper = new TransactionMapper();

    private static Transaction transaction(TransactionType type, String source, String target) {
        val transaction = new Transaction();
        transaction.setId(42L);
        transaction.setAmount(2500);
        transaction.setTransactionType(type);
        transaction.setTransactionDate(new Date(1_700_000_000_000L));
        val sourceAccount = new Account();
        sourceAccount.setAccountNumber(source);
        transaction.setSourceAccount(sourceAccount);
        if (target != null) {
            val targetAccount = new Account();
            targetAccount.setAccountNumber(target);
            transaction.setTargetAccount(targetAccount);
        }
        return transaction;
    }

    @Test
    public void test_transfer_maps_all_fields_and_target_account() {
        val dto = mapper.toDto(transaction(TransactionType.CASH_TRANSFER, "a1b2c3", "d4e5f6"));

        assertEquals(42L, dto.getId());
        assertEquals(2500, dto.getAmount());
        assertEquals(TransactionType.CASH_TRANSFER, dto.getTransactionType());
        assertEquals(new Date(1_700_000_000_000L), dto.getTransactionDate());
        assertEquals("a1b2c3", dto.getSourceAccountNumber());
        assertEquals("d4e5f6", dto.getTargetAccountNumber());
    }

    @Test
    public void test_deposit_and_withdrawal_have_na_target() {
        assertEquals("N/A", mapper.toDto(transaction(TransactionType.CASH_DEPOSIT, "a1b2c3", null))
                .getTargetAccountNumber());
        assertEquals("N/A", mapper.toDto(transaction(TransactionType.CASH_WITHDRAWAL, "a1b2c3", null))
                .getTargetAccountNumber());
    }

}
