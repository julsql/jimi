package com.tsp.jimi_api.controllers;

import com.tsp.jimi_api.services.CalendarAccountService;
import com.tsp.jimi_api.services.CalendarProviderAvailability;
import com.tsp.jimi_api.services.ChatService;
import com.tsp.jimi_api.services.UserService;
import com.tsp.jimi_api.services.auth.UnauthorizedException;
import com.tsp.jimi_api.services.auth.UserAuthService;
import com.tsp.jimi_api.services.calendar.caldav.CalDavAccountService;
import com.tsp.jimi_api.services.calendar.caldav.CalDavClient;
import com.tsp.jimi_api.services.calendar.local.LocalDbCalendarProvider;
import com.tsp.jimi_api.services.oauth.GoogleOAuthService;
import com.tsp.jimi_api.services.oauth.MicrosoftOAuthService;
import com.tsp.jimi_api.services.oauth.OAuthStateCodec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Every user-scoped endpoint refuses a caller that only knows the userId. */
@WebMvcTest({ChatController.class, AgendaController.class, UserController.class,
        ConnectController.class, MicrosoftConnectController.class})
class UserScopedEndpointsAuthTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserAuthService auth;
    @MockitoBean
    private ChatService chatService;
    @MockitoBean
    private UserService userService;
    @MockitoBean
    private LocalDbCalendarProvider localProvider;
    @MockitoBean
    private CalendarAccountService accounts;
    @MockitoBean
    private CalDavAccountService calDavAccounts;
    @MockitoBean
    private CalDavClient calDavClient;
    @MockitoBean
    private CalendarProviderAvailability availability;
    @MockitoBean
    private GoogleOAuthService googleOAuth;
    @MockitoBean
    private MicrosoftOAuthService microsoftOAuth;
    @MockitoBean
    private OAuthStateCodec stateCodec;

    @Test
    void withoutTheKey_nothingIsReadOrChanged() throws Exception {
        doThrow(new UnauthorizedException()).when(auth).require(anyString(), any());

        List<MockHttpServletRequestBuilder> requests = List.of(
                get("/agenda?userId=u1"),
                get("/connections?userId=u1"),
                delete("/user?userId=u1"),
                delete("/connect/google?userId=u1"),
                delete("/connect/microsoft?userId=u1"),
                delete("/connect/caldav?userId=u1"),
                json("/connect/complete", "{\"userId\":\"u1\",\"pending\":\"x\"}"),
                json("/connect/ticket", "{\"userId\":\"u1\"}"),
                json("/connect/caldav", "{\"userId\":\"u1\"}"),
                json("/chat/confirm", "{\"userId\":\"u1\",\"conversationId\":\"c\",\"confirmed\":true}"));
        for (MockHttpServletRequestBuilder request : requests) {
            mockMvc.perform(request).andExpect(status().isUnauthorized());
        }

        verifyNoInteractions(chatService, userService, localProvider, accounts, calDavAccounts);
    }

    @Test
    void keylessChat_tellsTheOldAppToUpdate_withoutReachingTheService() throws Exception {
        for (String calendarMode : List.of("true", "false")) {
            mockMvc.perform(json("/chat",
                            "{\"userId\":\"u1\",\"message\":\"hi\",\"calendarMode\":" + calendarMode + "}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("COMPLETED"))
                    .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("update")));
        }

        verifyNoInteractions(chatService);
    }

    @Test
    void oauthStart_requiresAValidTicket_notAUserId() throws Exception {
        when(stateCodec.verifyConnectTicket(any())).thenThrow(new IllegalStateException());

        for (String provider : List.of("google", "microsoft")) {
            mockMvc.perform(get("/connect/" + provider + "?userId=u1")).andExpect(status().isBadRequest());
        }

        verifyNoInteractions(googleOAuth, microsoftOAuth);
    }

    @Test
    void aConnectionStartedBySomeoneElse_isNotLinked() throws Exception {
        when(stateCodec.verifyPending("blob"))
                .thenReturn(new OAuthStateCodec.PendingLink("google", "attacker", "code", "cv"));

        mockMvc.perform(json("/connect/complete", "{\"userId\":\"victim\",\"pending\":\"blob\"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(googleOAuth, microsoftOAuth);
    }

    @Test
    void cors_allowsOnlyTheWebOrigin() throws Exception {
        mockMvc.perform(options("/user")
                        .header(HttpHeaders.ORIGIN, "https://evil.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "DELETE"))
                .andExpect(status().isForbidden());
        mockMvc.perform(options("/user")
                        .header(HttpHeaders.ORIGIN, "https://jimi.julsql.fr")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "DELETE")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "X-Jimi-Key"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://jimi.julsql.fr"));
    }

    private static MockHttpServletRequestBuilder json(final String url, final String body) {
        return post(url).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
