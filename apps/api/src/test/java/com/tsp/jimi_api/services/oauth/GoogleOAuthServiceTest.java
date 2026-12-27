package com.tsp.jimi_api.services.oauth;

import com.tsp.jimi_api.configurations.GoogleOAuthProperties;
import com.tsp.jimi_api.services.CalendarAccountService;
import com.tsp.jimi_api.services.crypto.TokenCipher;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class GoogleOAuthServiceTest {

    private final OAuthStateCodec codec =
            new OAuthStateCodec(new TokenCipher(Base64.getEncoder().encodeToString(new byte[32])));
    private final GoogleTokenClient tokens = mock(GoogleTokenClient.class);
    private final CalendarAccountService accounts = mock(CalendarAccountService.class);
    private final GoogleOAuthService service = new GoogleOAuthService(new GoogleOAuthProperties(), codec,
            tokens, accounts, new OAuthReturnPolicy(new String[] {"https://jimi.julsql.fr"}));

    @Test
    void theCallbackLinksNothing_itOnlyHandsTheAuthorizationBack() {
        String state = codec.issue("u1", "jimi://connected").state();

        String redirect = service.handleCallback("the-code", state);

        assertThat(redirect).startsWith("jimi://connected?status=pending&pending=");
        OAuthStateCodec.PendingLink link = codec.verifyPending(redirect.substring(redirect.lastIndexOf('=') + 1));
        assertThat(link.userId()).isEqualTo("u1");
        assertThat(link.code()).isEqualTo("the-code");
        verifyNoInteractions(tokens, accounts);
    }
}
