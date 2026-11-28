package com.pi.estoquemadeireira.security;

import com.pi.estoquemadeireira.entity.Role;
import com.pi.estoquemadeireira.entity.Usuario;
import com.pi.estoquemadeireira.repository.UsuarioRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UsuarioDetailsServiceTest {

    @Mock
    private UsuarioRepository usuarioRepository;

    @InjectMocks
    private UsuarioDetailsService usuarioDetailsService;

    @Test
    @DisplayName("Converte o Usuario do banco em UserDetails com o hash e ROLE_ do perfil")
    void carregaUsuarioExistente() {
        when(usuarioRepository.findByUsername("admin"))
                .thenReturn(Optional.of(new Usuario("admin", "Administrador", "hash-bcrypt", Role.ADMIN)));

        UserDetails detalhes = usuarioDetailsService.loadUserByUsername("admin");

        assertThat(detalhes.getUsername()).isEqualTo("admin");
        assertThat(detalhes.getPassword()).isEqualTo("hash-bcrypt");
        assertThat(detalhes.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_ADMIN");
    }

    @Test
    @DisplayName("Usuario inexistente gera UsernameNotFoundException")
    void usuarioInexistente() {
        when(usuarioRepository.findByUsername("fantasma")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> usuarioDetailsService.loadUserByUsername("fantasma"))
                .isInstanceOf(UsernameNotFoundException.class);
    }
}
