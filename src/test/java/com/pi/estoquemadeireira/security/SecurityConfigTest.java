package com.pi.estoquemadeireira.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;

import javax.crypto.SecretKey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecurityConfigTest {

    private final SecurityConfig config = new SecurityConfig();

    @Test
    @DisplayName("Segredo com menos de 32 caracteres impede a aplicacao de subir")
    void segredoCurtoDeveFalhar() {
        assertThatThrownBy(() -> config.jwtSecretKey("curto-demais"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 caracteres");
    }

    @Test
    @DisplayName("Segredo com 32 caracteres ou mais gera uma chave HmacSHA256")
    void segredoValidoGeraChave() {
        SecretKey chave = config.jwtSecretKey("a".repeat(32));

        assertThat(chave.getAlgorithm()).isEqualTo("HmacSHA256");
    }

    @Test
    @DisplayName("PasswordEncoder reconhece a senha certa e recusa a errada")
    void passwordEncoderUsaBcrypt() {
        var encoder = config.passwordEncoder();
        String hash = encoder.encode("admin123");

        assertThat(encoder.matches("admin123", hash)).isTrue();
        assertThat(encoder.matches("outra", hash)).isFalse();
    }

    // AuthenticationManager com BCrypt real e um usuario em memoria (admin / admin123)
    private AuthenticationManager managerComAdmin() {
        var encoder = config.passwordEncoder();
        var usuarios = new InMemoryUserDetailsManager(
                User.withUsername("admin").password(encoder.encode("admin123")).roles("ADMIN").build());
        return config.authenticationManager(usuarios, encoder);
    }

    @Test
    @DisplayName("AuthenticationManager autentica usuario e senha certos com o perfil ROLE_ADMIN")
    void authenticationManagerAceitaSenhaCerta() {
        Authentication auth = managerComAdmin()
                .authenticate(UsernamePasswordAuthenticationToken.unauthenticated("admin", "admin123"));

        assertThat(auth.isAuthenticated()).isTrue();
        // O Spring Security 7 tambem acrescenta FACTOR_PASSWORD (registra que o login foi por senha)
        assertThat(auth.getAuthorities()).extracting(GrantedAuthority::getAuthority).contains("ROLE_ADMIN");
    }

    @Test
    @DisplayName("AuthenticationManager recusa senha errada com BadCredentialsException")
    void authenticationManagerRecusaSenhaErrada() {
        assertThatThrownBy(() -> managerComAdmin()
                .authenticate(UsernamePasswordAuthenticationToken.unauthenticated("admin", "errada")))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    @DisplayName("Usuario inexistente gera o MESMO erro da senha errada (nao revela quem existe)")
    void authenticationManagerEscondeUsuarioInexistente() {
        assertThatThrownBy(() -> managerComAdmin()
                .authenticate(UsernamePasswordAuthenticationToken.unauthenticated("fantasma", "qualquer")))
                .isInstanceOf(BadCredentialsException.class);
    }
}
