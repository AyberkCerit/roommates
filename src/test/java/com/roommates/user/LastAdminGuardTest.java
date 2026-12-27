package com.roommates.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.roommates.common.error.InvalidRequestException;

/** Etkin son yönetici korunur; kilitler sayımdan önce ve artan numarayla alınır. */
class LastAdminGuardTest {
    private final UserRepository kullaniciDeposu = mock(UserRepository.class);
    private final LastAdminGuard koruma = new LastAdminGuard(kullaniciDeposu);

    @Test
    void nonAdmin_passesWithoutLocking() {
        when(kullaniciDeposu.findIdsByRole(Role.ADMIN)).thenReturn(List.of(1L));

        assertThat(koruma.requireAnotherAdmin(9L)).isFalse();
        verify(kullaniciDeposu, never()).findByIdForUpdate(anyLong());
    }

    @Test
    void lastEnabledAdmin_isRefused_evenIfDisabledAdminsExist() {
        when(kullaniciDeposu.findIdsByRole(Role.ADMIN)).thenReturn(List.of(1L, 2L));
        when(kullaniciDeposu.findEnabledIdsByRole(Role.ADMIN)).thenReturn(List.of(1L));

        assertThatThrownBy(() -> koruma.requireAnotherAdmin(1L)).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void anotherEnabledAdmin_passes_afterLockingAllAdminsInOrder() {
        when(kullaniciDeposu.findIdsByRole(Role.ADMIN)).thenReturn(List.of(1L, 2L));
        when(kullaniciDeposu.findEnabledIdsByRole(Role.ADMIN)).thenReturn(List.of(1L, 2L));

        assertThat(koruma.requireAnotherAdmin(2L)).isTrue();

        InOrder sira = inOrder(kullaniciDeposu);
        sira.verify(kullaniciDeposu).findByIdForUpdate(1L);
        sira.verify(kullaniciDeposu).findByIdForUpdate(2L);
        sira.verify(kullaniciDeposu).findEnabledIdsByRole(Role.ADMIN);
    }
}
