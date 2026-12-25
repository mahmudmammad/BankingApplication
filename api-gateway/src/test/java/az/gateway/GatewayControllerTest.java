package az.gateway;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GatewayControllerTest {
    @ParameterizedTest
    @CsvSource({
            "POST,/auth/register,auth",
            "POST,/customers,customer",
            "POST,/accounts,account",
            "GET,/accounts/1,account",
            "PATCH,/accounts/1/freeze,account",
            "PATCH,/accounts/1/unfreeze,account",
            "POST,/api/transactions/deposit,transaction",
            "POST,/api/transactions/withdraw,transaction",
            "POST,/api/transactions/transfer,transaction",
            "GET,/api/transactions/1,transaction",
            "GET,/api/accounts/1/transactions,transaction"
    })
    void forwardsRequestToExpectedService(String methodName, String requestPath, String serviceHost) throws Exception {
        var restClientBuilder = RestClient.builder();
        var mockRestServer = MockRestServiceServer.bindTo(restClientBuilder).build();
        var gatewayController = new GatewayController(restClientBuilder, "http://auth", "http://customer",
                "http://account", "http://transaction", "http://audit");
        var mockMvc = MockMvcBuilders.standaloneSetup(gatewayController).build();
        HttpMethod requestMethod = HttpMethod.valueOf(methodName);
        mockRestServer.expect(requestTo("http://" + serviceHost + requestPath))
                .andExpect(method(requestMethod)).andRespond(withSuccess());
        mockMvc.perform(request(requestMethod, requestPath)).andExpect(status().isOk());
        mockRestServer.verify();
    }

    @Test
    void routesOnlyPublicPathsAndPreservesAuthorizationAndRequestKey() throws Exception {
        var restClientBuilder = RestClient.builder();
        var mockRestServer = MockRestServiceServer.bindTo(restClientBuilder).build();
        var controller = new GatewayController(restClientBuilder, "http://auth", "http://customer", "http://account",
                "http://transaction", "http://audit");
        var mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
        mockRestServer.expect(requestTo("http://transaction/transfers"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test"))
                .andExpect(header("Idempotency-Key", "retry"))
                .andExpect(content().json("{\"amount\":10}"))
                .andRespond(withSuccess("{}", APPLICATION_JSON));
        mockRestServer.expect(requestTo("http://account/customers/1/accounts")).andRespond(withSuccess());
        mockRestServer.expect(requestTo("http://customer/customers/1")).andRespond(withSuccess());
        mockRestServer.expect(requestTo("http://customer/customers/me")).andRespond(withSuccess());
        mockRestServer.expect(requestTo("http://transaction/accounts/1/transactions")).andRespond(withSuccess());
        mockRestServer.expect(requestTo("http://audit/api/audit?resourceId=1")).andRespond(withSuccess());
        mockRestServer.expect(requestTo("http://auth/auth/login")).andRespond(withUnauthorizedRequest());
        mockMvc.perform(post("/transfers").header(HttpHeaders.AUTHORIZATION, "Bearer test")
                .header("Idempotency-Key", "retry").contentType(APPLICATION_JSON).content("{\"amount\":10}"))
                .andExpect(status().isOk());
        for (String path : new String[]{"/customers/1/accounts", "/customers/1", "/customers/me", "/accounts/1/transactions",
                "/api/audit?resourceId=1"}) {
            mockMvc.perform(get(path)).andExpect(status().isOk());
        }
        mockMvc.perform(post("/auth/login")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/internal/postings/transfer")).andExpect(status().isNotFound());
        mockMvc.perform(get("/internal/jwks")).andExpect(status().isNotFound());
        mockRestServer.verify();
    }
}
