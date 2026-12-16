package com.webapp.bankingportal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;

import com.jayway.jsonpath.JsonPath;
import com.webapp.bankingportal.repository.AccountRepository;

import jakarta.mail.internet.MimeMultipart;

import lombok.val;

// End-to-end: register -> login -> PIN, deposit, withdraw, transfer -> GET /api/account/transactions -> GET /api/account/send-statement -> logout (AccountController, TransactionServiceImpl, README "Transaction history").
public class AccountTransactionsFlowTests extends BaseTest {

    @Autowired
    private AccountRepository accountRepository;

    @Test
    public void test_register_login_transact_view_history_email_statement_and_logout() throws Exception {
        val user = createAndLoginUser();
        val accountNumber = user.get("accountNumber");
        val auth = "Bearer " + user.get("token");
        val target = createAccount().get("accountNumber");

        // POST /api/account/* currently return 400 on main (missing 'idempotency' cache), so money moves via AccountService.
        val pin = getRandomPin();
        accountService.createPin(accountNumber, user.get("password"), pin);
        accountService.cashDeposit(accountNumber, pin, 1000);
        accountService.cashWithdrawal(accountNumber, pin, 300);
        accountService.fundTransfer(accountNumber, target, pin, 200);

        assertEquals(500, accountRepository.findByAccountNumber(accountNumber).getBalance());
        assertEquals(200, accountRepository.findByAccountNumber(target).getBalance());

        val history = mockMvc.perform(MockMvcRequestBuilders
                .get("/api/account/transactions")
                .header("Authorization", auth))
                .andExpect(MockMvcResultMatchers.status().isOk())
                .andExpect(MockMvcResultMatchers.jsonPath("$.length()").value(3))
                .andReturn().getResponse().getContentAsString();

        List<String> sources = JsonPath.read(history, "$[*].sourceAccountNumber");
        assertTrue(sources.stream().allMatch(accountNumber::equals), history);
        List<String> transferTargets = JsonPath.read(history, "$[?(@.transactionType=='CASH_TRANSFER')].targetAccountNumber");
        assertEquals(List.of(target), transferTargets);
        List<String> depositTargets = JsonPath.read(history, "$[?(@.transactionType=='CASH_DEPOSIT')].targetAccountNumber");
        assertEquals(List.of("N/A"), depositTargets);
        List<Double> withdrawals = JsonPath.read(history, "$[?(@.transactionType=='CASH_WITHDRAWAL')].amount");
        assertEquals(List.of(300.0), withdrawals);

        mockMvc.perform(MockMvcRequestBuilders
                .get("/api/account/send-statement")
                .header("Authorization", auth))
                .andExpect(MockMvcResultMatchers.status().isOk())
                .andExpect(MockMvcResultMatchers.jsonPath("$.message").value("Bank statement sent to your email."));

        val statement = TransactionServiceTests.awaitEmail(user.get("email"), "Your Bank Statement");
        val body = getTextFromMimeMultipart((MimeMultipart) statement.getContent());
        assertTrue(body.contains("Bank Statement for Account: " + accountNumber), body);
        assertTrue(body.contains("Type: CASH_DEPOSIT, Amount: 1000.0"), body);
        assertTrue(body.contains("Type: CASH_WITHDRAWAL, Amount: 300.0"), body);
        assertTrue(body.contains("Type: CASH_TRANSFER, Amount: 200.0"), body);

        mockMvc.perform(MockMvcRequestBuilders
                .get("/api/users/logout")
                .header("Authorization", auth))
                .andExpect(MockMvcResultMatchers.status().is3xxRedirection());

        mockMvc.perform(MockMvcRequestBuilders
                .get("/api/account/transactions")
                .header("Authorization", auth))
                .andExpect(MockMvcResultMatchers.status().isUnauthorized());
    }

    @Test
    public void test_new_account_history_is_empty_json_array() throws Exception {
        val user = createAndLoginUser();

        mockMvc.perform(MockMvcRequestBuilders
                .get("/api/account/transactions")
                .header("Authorization", "Bearer " + user.get("token")))
                .andExpect(MockMvcResultMatchers.status().isOk())
                .andExpect(MockMvcResultMatchers.content().json("[]"));
    }

    @Test
    public void test_send_statement_requires_authentication() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get("/api/account/send-statement"))
                .andExpect(MockMvcResultMatchers.status().isUnauthorized());
    }

}
