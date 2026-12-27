package com.tsp.jimi_api.services.auth;

import com.tsp.jimi_api.entities.ChatContext;
import com.tsp.jimi_api.services.CalendarAccountService;
import com.tsp.jimi_api.support.InMemoryAppUserRepository;
import com.tsp.jimi_api.support.InMemoryChatContextRepository;
import com.tsp.jimi_api.support.InMemoryConversationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserAuthServiceTest {

    private static final String OWNER = "a".repeat(64);
    private static final String OTHER = "b".repeat(64);

    private InMemoryAppUserRepository users;
    private InMemoryChatContextRepository contexts;
    private CalendarAccountService accounts;
    private UserAuthService auth;

    @BeforeEach
    void setUp() {
        users = new InMemoryAppUserRepository();
        contexts = new InMemoryChatContextRepository();
        accounts = mock(CalendarAccountService.class);
        auth = new UserAuthService(users, contexts, new InMemoryConversationRepository(), accounts);
    }

    @Test
    void firstKeyClaimsTheUser_andOnlyItsHashIsStored() {
        auth.require("u1", OWNER);
        auth.require("u1", OWNER);

        assertThat(users.findById("u1").orElseThrow().getSecretHash()).hasSize(64).isNotEqualTo(OWNER);
        verify(accounts, times(1)).unlinkAll("u1");
    }

    @Test
    void claimedUser_rejectsAnyOtherCaller() {
        auth.require("u1", OWNER);

        assertThatThrownBy(() -> auth.require("u1", OTHER)).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> auth.require("u1", null)).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> auth.allowsLegacy("u1", OTHER)).isInstanceOf(UnauthorizedException.class);
        assertThat(auth.allowsLegacy("u1", null)).isFalse();
    }

    @Test
    void weakKeyNeverClaims() {
        assertThatThrownBy(() -> auth.require("u1", "short")).isInstanceOf(UnauthorizedException.class);

        assertThat(users.findById("u1")).isEmpty();
        verify(accounts, never()).unlinkAll("u1");
    }

    @Test
    void claimingDropsTheConversationMemory() {
        contexts.save(new ChatContext("u1"));

        auth.require("u1", OWNER);

        assertThat(contexts.findById("u1")).isEmpty();
    }

    @Test
    void keylessLegacyAccess_onlyForUnclaimedUsersWithoutCalendar() {
        when(accounts.connectedProviders("linked")).thenReturn(List.of("google"));

        assertThat(auth.allowsLegacy("old", null)).isTrue();
        assertThat(auth.allowsLegacy("linked", null)).isFalse();
    }

    @Test
    void healthcheckIdIsNeverClaimed() {
        assertThat(auth.allowsLegacy("__healthcheck__", OWNER)).isTrue();
        assertThatThrownBy(() -> auth.require("__healthcheck__", OWNER))
                .isInstanceOf(UnauthorizedException.class);
        assertThat(users.findById("__healthcheck__")).isEmpty();
    }
}
