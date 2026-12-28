package com.nexofinanti.core.account;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexofinanti.core.SecurityConfiguration;
import com.nexofinanti.core.TestJwtFactory;
import com.nexofinanti.core.TestOidcSecurityConfiguration;
import com.nexofinanti.core.account.application.AccountService;
import com.nexofinanti.core.account.presentation.AccountController;
import com.nexofinanti.core.identity.ActorId;
import com.nexofinanti.core.identity.CurrentActor;
import com.nexofinanti.core.shared.api.ApiExceptionHandler;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(
    controllers = AccountController.class,
    properties =
        "spring.autoconfigure.exclude=org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration")
@Import({
  SecurityConfiguration.class,
  ApiExceptionHandler.class,
  TestOidcSecurityConfiguration.class
})
class AccountControllerSecurityTest {
  @Autowired MockMvc mvc;
  @MockitoBean AccountService accounts;
  @MockitoBean CurrentActor currentActor;

  @Test
  void unauthenticatedRequestIsRejected() throws Exception {
    mvc.perform(get("/api/v1/accounts"))
        .andExpect(status().isUnauthorized())
        .andExpect(header().string("WWW-Authenticate", Matchers.startsWith("Bearer")));
  }

  @Test
  void accountListIsBuiltForAuthenticatedActorNotClientUserHeader() throws Exception {
    when(currentActor.requireActor()).thenReturn(new ActorId("trusted-subject"));
    when(accounts.list(new ActorId("trusted-subject"))).thenReturn(List.of());

    mvc.perform(
            get("/api/v1/accounts")
                .header("Authorization", TestJwtFactory.authorization("trusted-subject"))
                .header("X-User-Id", "attacker-selected-user"))
        .andExpect(status().isOk());

    verify(accounts).list(new ActorId("trusted-subject"));
  }

  @Test
  void validSignedApiAccessTokenReachesTheAuthenticatedEndpoint() throws Exception {
    when(currentActor.requireActor()).thenReturn(new ActorId("trusted-subject"));
    when(accounts.list(new ActorId("trusted-subject"))).thenReturn(List.of());

    mvc.perform(
            get("/api/v1/accounts")
                .header("Authorization", TestJwtFactory.authorization("trusted-subject")))
        .andExpect(status().isOk());
  }

  @Test
  void bearerTokensWithInvalidSecurityClaimsAreRejected() throws Exception {
    var now = Instant.now();
    assertUnauthorized(TestJwtFactory.unsignedToken(TestJwtFactory.ISSUER, "subject"));
    assertUnauthorized(TestJwtFactory.disallowedAlgorithmToken());
    assertUnauthorized(
        TestJwtFactory.token(
            TestJwtFactory.ISSUER,
            "subject",
            List.of(TestJwtFactory.AUDIENCE),
            now.minusSeconds(1),
            now.plusSeconds(300),
            TestJwtFactory.otherKeyPair()));
    assertUnauthorized(
        TestJwtFactory.token(
            "https://wrong-issuer.example.test",
            "subject",
            List.of(TestJwtFactory.AUDIENCE),
            now.minusSeconds(1),
            now.plusSeconds(300),
            null));
    assertUnauthorized(
        TestJwtFactory.token(
            TestJwtFactory.ISSUER,
            "subject",
            List.of("wrong-api"),
            now.minusSeconds(1),
            now.plusSeconds(300),
            null));
    assertUnauthorized(
        TestJwtFactory.token(
            TestJwtFactory.ISSUER,
            "subject",
            List.of("frontend-client-id"),
            now.minusSeconds(1),
            now.plusSeconds(300),
            null));
    assertUnauthorized(
        TestJwtFactory.token(
            TestJwtFactory.ISSUER,
            "subject",
            List.of(TestJwtFactory.AUDIENCE),
            now.minusSeconds(600),
            now.minusSeconds(300),
            null));
    assertUnauthorized(
        TestJwtFactory.token(
            TestJwtFactory.ISSUER,
            "subject",
            List.of(TestJwtFactory.AUDIENCE),
            now.plusSeconds(300),
            now.plusSeconds(600),
            null));
    assertUnauthorized(
        TestJwtFactory.token(
            TestJwtFactory.ISSUER,
            null,
            List.of(TestJwtFactory.AUDIENCE),
            now.minusSeconds(1),
            now.plusSeconds(300),
            null));
    assertUnauthorized(
        TestJwtFactory.token(
            TestJwtFactory.ISSUER,
            "   ",
            List.of(TestJwtFactory.AUDIENCE),
            now.minusSeconds(1),
            now.plusSeconds(300),
            null));
  }

  @Test
  void onlyTheConfiguredOidcClientMayCallTheApi() throws Exception {
    when(currentActor.requireActor()).thenReturn(new ActorId("trusted-subject"));
    when(accounts.list(new ActorId("trusted-subject"))).thenReturn(List.of());

    assertAuthorizedClientClaims(Map.of("client_id", TestJwtFactory.ALLOWED_CLIENT_ID));
    assertAuthorizedClientClaims(Map.of("azp", TestJwtFactory.ALLOWED_CLIENT_ID));
    assertAuthorizedClientClaims(
        Map.of(
            "client_id", TestJwtFactory.ALLOWED_CLIENT_ID,
            "azp", TestJwtFactory.ALLOWED_CLIENT_ID));

    assertUnauthorizedClientClaims(Map.of());
    assertUnauthorizedClientClaims(Map.of("client_id", "another-application"));
    assertUnauthorizedClientClaims(Map.of("azp", "another-application"));
    assertUnauthorizedClientClaims(
        Map.of("client_id", TestJwtFactory.ALLOWED_CLIENT_ID, "azp", "another-application"));
    assertUnauthorizedClientClaims(Map.of("client_id", " "));
    assertUnauthorizedClientClaims(Map.of("azp", " "));
    assertUnauthorizedClientClaims(Map.<String, Object>of("client_id", 123));
    assertUnauthorizedClientClaims(
        Map.<String, Object>of("azp", List.of(TestJwtFactory.ALLOWED_CLIENT_ID)));
    assertUnauthorizedClientClaims(
        Map.<String, Object>of("client_id", TestJwtFactory.ALLOWED_CLIENT_ID, "azp", Boolean.TRUE));
  }

  private void assertAuthorizedClientClaims(Map<String, Object> clientClaims) throws Exception {
    mvc.perform(
            get("/api/v1/accounts")
                .header(
                    "Authorization", TestJwtFactory.authorization("trusted-subject", clientClaims)))
        .andExpect(status().isOk());
  }

  private void assertUnauthorizedClientClaims(Map<String, Object> clientClaims) throws Exception {
    assertUnauthorized(TestJwtFactory.authorization("trusted-subject", clientClaims).substring(7));
  }

  private void assertUnauthorized(String token) throws Exception {
    mvc.perform(get("/api/v1/accounts").header("Authorization", "Bearer " + token))
        .andExpect(status().isUnauthorized())
        .andExpect(header().string("WWW-Authenticate", Matchers.startsWith("Bearer")));
  }
}
