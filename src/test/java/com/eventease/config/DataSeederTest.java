package com.eventease.config;

import com.eventease.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class DataSeederTest {

    @ParameterizedTest
    @ValueSource(strings = {"", "short"})
    void refusesToSeedAnAdminWithAnUnsetOrShortPassword(String password) {
        UserRepository userRepository = mock(UserRepository.class);
        DataSeeder dataSeeder = new DataSeeder(userRepository, mock(PasswordEncoder.class));
        ReflectionTestUtils.setField(dataSeeder, "adminPassword", password);

        assertThatThrownBy(dataSeeder::run)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("ADMIN_PASSWORD must contain at least 16 characters");
        verifyNoInteractions(userRepository);
    }
}
