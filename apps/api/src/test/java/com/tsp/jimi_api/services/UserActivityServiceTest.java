package com.tsp.jimi_api.services;

import com.tsp.jimi_api.repositories.AppUserRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

class UserActivityServiceTest {

    private final AppUserRepository repository = mock(AppUserRepository.class);
    private final UserActivityService service = new UserActivityService(repository);

    @Test
    void recordsActivityInASingleWrite_withoutReadingFirst() {
        service.touch("u1");

        verify(repository).recordActivity(eq("u1"), any(Instant.class));
        verifyNoMoreInteractions(repository);
    }

    @Test
    void ignoresAMissingUserId() {
        service.touch(null);
        service.touch(" ");

        verifyNoInteractions(repository);
    }
}
