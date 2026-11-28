package com.pi.estoquemadeireira.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.List;

// Configuracao do Spring Security com JWT (PIC-14), no modelo do repositorio da aula.
@Configuration
public class SecurityConfig {

    // Tamanho minimo da chave para o HS256 (256 bits = 32 bytes)
    static final int TAMANHO_MINIMO_SEGREDO = 32;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   JwtAuthenticationConverter jwtAuthenticationConverter)
            throws Exception {
        http
                // API REST stateless com token no header -> CSRF nao se aplica
                .csrf(AbstractHttpConfigurer::disable)
                // Liga o CORS usando o bean corsConfigurationSource (definido abaixo)
                .cors(Customizer.withDefaults())
                // Sem sessao no servidor: cada requisicao se identifica pelo proprio token
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // As regras sao lidas de cima para baixo: vale a PRIMEIRA que combinar com a requisicao.
                // Sem token -> 401 (Unauthorized). Com token, mas sem o perfil exigido -> 403 (Forbidden).
                .authorizeHttpRequests(auth -> auth
                        // ---- publicas (PIC-16) ----
                        .requestMatchers(HttpMethod.POST, "/auth/login").permitAll() // ainda nao ha token
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll() // preflight do navegador
                        // Documentacao Swagger: pagina, arquivos dela e o JSON da API
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        // Para onde o Spring encaminha os erros; fechado, todo erro viraria 401
                        .requestMatchers("/error").permitAll()
                        // Health check: monitoramento/deploy consulta sem token (so GET)
                        .requestMatchers(HttpMethod.GET, "/health").permitAll()

                        // ---- so ADMIN: cadastrar, editar e excluir produtos e clientes (PIC-15) ----
                        .requestMatchers(HttpMethod.POST, "/produtos/**", "/clientes/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/produtos/**", "/clientes/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/produtos/**", "/clientes/**").hasRole("ADMIN")

                        // ---- qualquer usuario logado (ADMIN ou USER) ----
                        // Consultas de produtos, clientes, vendas e CEP, POST /vendas e GET /auth/me
                        .anyRequest().authenticated()
                )
                // Valida o "Authorization: Bearer <token>" em toda requisicao que o enviar
                .oauth2ResourceServer(oauth -> oauth
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)));

        return http.build();
    }

    // Quais front-ends o navegador deixa chamar a API (origens vem de CORS_ORIGINS)
    @Bean
    public CorsConfigurationSource corsConfigurationSource(@Value("${app.cors.origins}") List<String> origens) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(origens);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*")); // inclui o Authorization com o token

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config); // vale para todas as rotas
        return source;
    }

    // Chave secreta usada para assinar e validar o token (vem de JWT_SECRET)
    @Bean
    public SecretKey jwtSecretKey(@Value("${app.jwt.secret}") String segredo) {
        byte[] bytes = segredo.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < TAMANHO_MINIMO_SEGREDO) {
            throw new IllegalStateException(
                    "app.jwt.secret (JWT_SECRET) precisa ter pelo menos 32 caracteres.");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    // Gera (assina) o token no login
    @Bean
    public JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey));
    }

    // Confere a assinatura e a validade do token que chega no header Authorization
    @Bean
    public JwtDecoder jwtDecoder(SecretKey jwtSecretKey) {
        return NimbusJwtDecoder.withSecretKey(jwtSecretKey).macAlgorithm(MacAlgorithm.HS256).build();
    }

    // Transforma a claim "roles" do token em ROLE_ADMIN / ROLE_USER
    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("roles");
        authorities.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    // Senhas sempre comparadas com o hash BCrypt guardado no banco (migration V5)
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    // Quem confere usuario e senha no login (usado pelo AuthService).
    // O DaoAuthenticationProvider busca o usuario pelo UsuarioDetailsService e compara a senha com BCrypt.
    // Bonus: ele tambem roda o BCrypt quando o usuario NAO existe, entao a resposta demora o mesmo tempo
    // nos dois casos e ninguem descobre quais usernames existem medindo o tempo (timing attack).
    @Bean
    public AuthenticationManager authenticationManager(UserDetailsService userDetailsService,
                                                       PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }
}
