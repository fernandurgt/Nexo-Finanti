package com.nexofinanti.core.account;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexofinanti.core.SecurityConfiguration;
import com.nexofinanti.core.account.application.AccountService;
import com.nexofinanti.core.account.presentation.AccountController;
import com.nexofinanti.core.identity.ActorId;
import com.nexofinanti.core.identity.CurrentActor;
import com.nexofinanti.core.shared.api.ApiExceptionHandler;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(
    controllers = AccountController.class,
    properties =
        "spring.autoconfigure.exclude=org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration")
@Import({SecurityConfiguration.class, ApiExceptionHandler.class})
class AccountControllerSecurityTest {
  @Autowired MockMvc mvc;
  @MockitoBean AccountService accounts;
  @MockitoBean CurrentActor currentActor;

  @Test
  void unauthenticatedRequestIsRejected() throws Exception {
    mvc.perform(get("/api/v1/accounts")).andExpect(status().isUnauthorized());
  }

  @Test
  @WithMockUser(username = "trusted-subject")
  void accountListIsBuiltForAuthenticatedActorNotClientUserHeader() throws Exception {
    when(currentActor.requireActor()).thenReturn(new ActorId("trusted-subject"));
    when(accounts.list(new ActorId("trusted-subject"))).thenReturn(List.of());

    mvc.perform(get("/api/v1/accounts").header("X-User-Id", "attacker-selected-user"))
        .andExpect(status().isOk());

    verify(accounts).list(new ActorId("trusted-subject"));
  }
}
