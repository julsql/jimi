package com.tsp.jimi_api.services.oauth;

import com.tsp.jimi_api.services.crypto.TokenCipher;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OAuthStateCodecTest {

    private final TokenCipher cipher =
            new TokenCipher(Base64.getEncoder().encodeToString(new byte[32]));
    private final OAuthStateCodec codec = new OAuthStateCodec(cipher);

    @Test
    void roundTripsUserIdReturnUrlAndCarriesThePkceVerifierStatelessly() {
        OAuthStateCodec.IssuedState issued = codec.issue("user-42", "https://jimi.julsql.fr/connected");

        OAuthStateCodec.StatePayload payload = codec.verify(issued.state());

        assertThat(payload.userId()).isEqualTo("user-42");
        assertThat(payload.codeVerifier()).isNotBlank();
        assertThat(payload.returnUrl()).isEqualTo("https://jimi.julsql.fr/connected");
        // PKCE challenge must be URL-safe base64 (no +, /, =).
        assertThat(issued.codeChallenge()).doesNotContain("+", "/", "=");
    }

    @Test
    void returnUrlIsOptional() {
        OAuthStateCodec.StatePayload payload = codec.verify(codec.issue("user-42", null).state());

        assertThat(payload.userId()).isEqualTo("user-42");
        assertThat(payload.returnUrl()).isNull();
    }

    @Test
    void aTamperedStateIsRejected() {
        OAuthStateCodec.IssuedState issued = codec.issue("user-42", null);
        String tampered = issued.state().substring(1) + "A";

        assertThatThrownBy(() -> codec.verify(tampered)).isInstanceOf(RuntimeException.class);
    }

    @Test
    void connectTicketAndStateAreNotInterchangeable() {
        String ticket = codec.issueConnectTicket("user-42");

        assertThat(codec.verifyConnectTicket(ticket)).isEqualTo("user-42");
        assertThatThrownBy(() -> codec.verify(ticket)).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> codec.verifyConnectTicket(codec.issue("user-42", null).state()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aPendingLinkRoundTrips_andIsNotAState() {
        OAuthStateCodec.PendingLink link = new OAuthStateCodec.PendingLink("google", "u", "code", "cv");
        String pending = codec.issuePending(link);

        assertThat(codec.verifyPending(pending)).isEqualTo(link);
        assertThatThrownBy(() -> codec.verify(pending)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> codec.verifyPending(codec.issue("u", null).state()))
                .isInstanceOf(IllegalStateException.class);
    }
}
