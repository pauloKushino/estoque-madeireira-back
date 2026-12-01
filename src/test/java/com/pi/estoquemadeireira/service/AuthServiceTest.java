package com.pi.estoquemadeireira.service;

import com.pi.estoquemadeireira.dto.LoginRequestDTO;
import com.pi.estoquemadeireira.dto.LoginResponseDTO;
import com.pi.estoquemadeireira.dto.UsuarioLogadoResponseDTO;
import com.pi.estoquemadeireira.entity.Role;
import com.pi.estoquemadeireira.entity.Usuario;
import com.pi.estoquemadeireira.repository.UsuarioRepository;
import com.pi.estoquemadeireira.security.TokenService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private TokenService tokenService;

    @InjectMocks
    private AuthService authService;

    private final Usuario admin = new Usuario("admin", "Administrador", "hash-bcrypt", Role.ADMIN);

    @Test
    @DisplayName("Login aceito pelo AuthenticationManager devolve token e dados do usuario")
    void loginValido() {
        when(usuarioRepository.findByUsername("admin")).thenReturn(Optional.of(admin));
        when(tokenService.gerarToken(admin)).thenReturn("token-gerado");
        when(tokenService.getExpiracaoSegundos()).thenReturn(7200L);

        LoginResponseDTO resposta = authService.login(new LoginRequestDTO("admin", "admin123"));

        assertThat(resposta).isEqualTo(
                new LoginResponseDTO("token-gerado", 7200L, "admin", "Administrador", "ADMIN"));
    }

    @Test
    @DisplayName("Username e normalizado e enviado com a senha ao AuthenticationManager")
    void loginNormalizaEDelegaAoSpringSecurity() {
        when(usuarioRepository.findByUsername("admin")).thenReturn(Optional.of(admin));

        authService.login(new LoginRequestDTO("  ADMIN ", "admin123"));

        ArgumentCaptor<Authentication> captor = ArgumentCaptor.forClass(Authentication.class);
        verify(authenticationManager).authenticate(captor.capture());
        assertThat(captor.getValue()).isInstanceOf(UsernamePasswordAuthenticationToken.class);
        assertThat(captor.getValue().getName()).isEqualTo("admin");
        assertThat(captor.getValue().getCredentials()).isEqualTo("admin123");
    }

    @Test
    @DisplayName("Credenciais recusadas viram 'Usuario ou senha invalidos' e nao geram token")
    void loginRecusado() {
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("Bad credentials"));

        assertThatThrownBy(() -> authService.login(new LoginRequestDTO("admin", "errada")))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage(AuthService.CREDENCIAIS_INVALIDAS);
        verify(tokenService, never()).gerarToken(any());
    }

    @Test
    @DisplayName("me devolve username, nome e role, sem a senha")
    void meDevolveUsuarioLogado() {
        when(usuarioRepository.findByUsername("admin")).thenReturn(Optional.of(admin));

        assertThat(authService.me("admin"))
                .isEqualTo(new UsuarioLogadoResponseDTO("admin", "Administrador", "ADMIN"));
    }

    @Test
    @DisplayName("me com usuario que nao existe mais gera BadCredentialsException")
    void meUsuarioRemovido() {
        when(usuarioRepository.findByUsername("removido")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.me("removido")).isInstanceOf(BadCredentialsException.class);
    }
}
