package com.webapp.bankingportal;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.webapp.bankingportal.dto.TransactionDTO;
import com.webapp.bankingportal.entity.Account;
import com.webapp.bankingportal.entity.Transaction;
import com.webapp.bankingportal.entity.TransactionType;
import com.webapp.bankingportal.repository.AccountRepository;
import com.webapp.bankingportal.repository.TransactionRepository;
import com.webapp.bankingportal.service.TransactionService;

import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;

import lombok.val;

// Covers TransactionServiceImpl: account history (both sides of a transfer, newest first) and the emailed bank statement (README "Transaction history").
public class TransactionServiceTests extends BaseTest {

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private AccountRepository accountRepository;

    private Transaction saveTransaction(Account source, Account target, TransactionType type, double amount,
            long epochMillis) {
        val transaction = new Transaction();
        transaction.setSourceAccount(source);
        transaction.setTargetAccount(target);
        transaction.setTransactionType(type);
        transaction.setAmount(amount);
        transaction.setTransactionDate(new Date(epochMillis));
        return transactionRepository.save(transaction);
    }

    @Test
    public void test_history_includes_both_sides_of_transfer_newest_first() {
        val owner = accountRepository.findByAccountNumber(createAccount().get("accountNumber"));
        val other = accountRepository.findByAccountNumber(createAccount().get("accountNumber"));

        saveTransaction(owner, null, TransactionType.CASH_DEPOSIT, 1000, 1_000_000L);
        saveTransaction(owner, other, TransactionType.CASH_TRANSFER, 200, 3_000_000L);
        saveTransaction(other, owner, TransactionType.CASH_TRANSFER, 300, 2_000_000L);
        saveTransaction(owner, null, TransactionType.CASH_WITHDRAWAL, 100, 4_000_000L);
        saveTransaction(other, null, TransactionType.CASH_DEPOSIT, 500, 5_000_000L);

        val history = transactionService.getAllTransactionsByAccountNumber(owner.getAccountNumber());

        assertEquals(List.of(4_000_000L, 3_000_000L, 2_000_000L, 1_000_000L),
                history.stream().map(t -> t.getTransactionDate().getTime()).toList());
        assertEquals(List.of(TransactionType.CASH_WITHDRAWAL, TransactionType.CASH_TRANSFER,
                TransactionType.CASH_TRANSFER, TransactionType.CASH_DEPOSIT),
                history.stream().map(TransactionDTO::getTransactionType).toList());

        val incoming = history.get(2);
        assertEquals(other.getAccountNumber(), incoming.getSourceAccountNumber());
        assertEquals(owner.getAccountNumber(), incoming.getTargetAccountNumber());
        assertEquals(300, incoming.getAmount());
        assertEquals("N/A", history.get(3).getTargetAccountNumber());
    }

    @Test
    public void test_history_for_account_without_transactions_is_empty() {
        val accountNumber = createAccount().get("accountNumber");
        assertTrue(transactionService.getAllTransactionsByAccountNumber(accountNumber).isEmpty());
        assertTrue(transactionService.getAllTransactionsByAccountNumber(getRandomAccountNumber()).isEmpty());
    }

    @Test
    public void test_send_statement_rejects_null_or_blank_account_number() {
        for (val accountNumber : Arrays.asList(null, "", "   ")) {
            val ex = assertThrows(IllegalArgumentException.class,
                    () -> transactionService.sendBankStatementByEmail(accountNumber));
            assertEquals("Account number must not be null or empty", ex.getMessage());
        }
    }

    @Test
    public void test_send_statement_for_unknown_account_is_a_no_op() {
        assertDoesNotThrow(() -> transactionService.sendBankStatementByEmail(getRandomAccountNumber()));
    }

    @Test
    public void test_send_statement_emails_account_owner_with_every_transaction() throws Exception {
        val owner = accountRepository.findByAccountNumber(createAccount().get("accountNumber"));
        val other = accountRepository.findByAccountNumber(createAccount().get("accountNumber"));
        saveTransaction(owner, null, TransactionType.CASH_DEPOSIT, 1500, 1_000_000L);
        saveTransaction(owner, other, TransactionType.CASH_TRANSFER, 700, 2_000_000L);

        transactionService.sendBankStatementByEmail(owner.getAccountNumber());

        val email = owner.getUser().getEmail();
        val statement = awaitEmail(email, "Your Bank Statement");
        val body = getTextFromMimeMultipart((MimeMultipart) statement.getContent());

        assertTrue(body.startsWith("Bank Statement for Account: " + owner.getAccountNumber()), body);
        val transferLine = body.indexOf("Type: CASH_TRANSFER, Amount: 700.0");
        val depositLine = body.indexOf("Type: CASH_DEPOSIT, Amount: 1500.0");
        assertTrue(transferLine > 0 && depositLine > transferLine, body);
    }

    static MimeMessage awaitEmail(String to, String subject) throws Exception {
        val deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            for (val message : GreenMailJavaMailSender.getReceivedMessagesForDomain(to)) {
                if (subject.equals(message.getSubject())) {
                    return message;
                }
            }
            Thread.sleep(100);
        }
        throw new AssertionError("No '" + subject + "' email received for " + to);
    }

}
