package com.mofid.payment.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mofid.payment.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@AutoConfigureMockMvc
class BalanceControllerTest extends IntegrationTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void creditDebitAndTransferAreAppliedOverHttp() throws Exception {
        mockMvc.perform(post("/api/v1/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"A\",\"initialBalance\":1000}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.balance").value(1000));

        mockMvc.perform(post("/api/v1/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"B\",\"initialBalance\":500}"))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/balances/credit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"A\",\"amount\":500,\"transactionId\":\"TX-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(1500));

        mockMvc.perform(post("/api/v1/balances/debit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"A\",\"amount\":200,\"transactionId\":\"TX-2\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(1300));

        mockMvc.perform(post("/api/v1/balances/transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceAccountId\":\"A\",\"destinationAccountId\":\"B\",\"amount\":300,\"transactionId\":\"TX-3\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value("A"))
                .andExpect(jsonPath("$.balance").value(1000));

        mockMvc.perform(get("/api/v1/accounts/A/balance"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(1000));
        mockMvc.perform(get("/api/v1/accounts/B/balance"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(800));
    }

    @Test
    void aRepeatedRequestIsAppliedOnceOverHttp() throws Exception {
        mockMvc.perform(post("/api/v1/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"A\",\"initialBalance\":0}"))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/balances/credit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"A\",\"amount\":100,\"transactionId\":\"TX-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(100));
        mockMvc.perform(post("/api/v1/balances/credit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"A\",\"amount\":100,\"transactionId\":\"TX-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(100));

        mockMvc.perform(get("/api/v1/accounts/A/balance"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(100));
    }

    @Test
    void anUnknownAccountIsReportedAsNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/accounts/missing/balance"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("account_not_found"));
    }

    @Test
    void aDebitWithoutEnoughMoneyIsReportedAsAConflict() throws Exception {
        mockMvc.perform(post("/api/v1/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"A\",\"initialBalance\":100}"))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/balances/debit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"A\",\"amount\":500,\"transactionId\":\"TX-1\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("insufficient_funds"));
    }

    @Test
    void aRequestWithoutATransactionIdIsRejected() throws Exception {
        mockMvc.perform(post("/api/v1/balances/credit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"A\",\"amount\":100}"))
                .andExpect(status().isBadRequest());
    }
}
