package com.datingapp.backend.config;

import com.datingapp.backend.dto.manager.ManagerCreateDTO;
import com.datingapp.backend.repository.ManagerRepository;
import com.datingapp.backend.service.ManagerService;

import jakarta.validation.Validation;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FirstManagerRunnerTest {

    private final ManagerRepository managers = mock(ManagerRepository.class);
    private final ManagerService service = mock(ManagerService.class);
    private final FirstManagerRunner runner = new FirstManagerRunner(managers, service,
        Validation.buildDefaultValidatorFactory().getValidator(), null);

    @Test
    void createsTheManagerFromFiveLines() throws Exception {
        runner.create(lines("Ada", "Admin", "ada@soulm.test", "+905550000001", "Test-Password1"));

        ArgumentCaptor<ManagerCreateDTO> created = ArgumentCaptor.forClass(ManagerCreateDTO.class);
        verify(service).hireManager(created.capture(), isNull());
        assertThat(created.getValue().getEmail()).isEqualTo("ada@soulm.test");
    }

    @Test
    void refusesWhenAManagerExists() throws Exception {
        when(managers.count()).thenReturn(1L);
        assertThatThrownBy(() -> runner.create(lines("Ada", "Admin", "ada@soulm.test", "+905550000001", "Test-Password1")))
            .hasMessageContaining("already");
        verify(service, never()).hireManager(any(), any());
    }

    @Test
    void aWeakPasswordIsRefusedWithoutRepeatingIt() throws Exception {
        assertThatThrownBy(() -> runner.create(lines("Ada", "Admin", "ada@soulm.test", "+905550000001", "weakpw")))
            .hasMessageContaining("password").hasMessageNotContaining("weakpw");
        verify(service, never()).hireManager(any(), any());
    }

    private static ByteArrayInputStream lines(String... lines){
        return new ByteArrayInputStream(String.join("\n", lines).getBytes(StandardCharsets.UTF_8));
    }
}
