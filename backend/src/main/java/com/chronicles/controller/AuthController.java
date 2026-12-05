package com.chronicles.controller;

import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.dto.auth.AuthResponse;
import com.chronicles.dto.auth.LoginRequest;
import com.chronicles.dto.auth.RegisterRequest;
import com.chronicles.exception.LoginRateLimitException;
import com.chronicles.repository.UserRepository;
import com.chronicles.security.ClientIpResolver;
import com.chronicles.security.JwtService;
import com.chronicles.exception.RateLimitedActionException;
import com.chronicles.service.LoginRateLimitService;
import com.chronicles.validation.PasswordPolicyValidator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;
import java.util.OptionalLong;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Endpoints para registro e autenticação de usuários via JWT")
public class AuthController {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final LoginRateLimitService loginRateLimitService;
    private final PasswordPolicyValidator passwordPolicyValidator;
    private final ClientIpResolver clientIpResolver;

    /**
     * Hash bcrypt fixo (mesmo custo do encoder) usado para igualar o tempo de resposta quando o usuário não existe
     * ou a conta está inativa, evitando enumeração de contas por timing.
     */
    private String dummyHash;

    @PostConstruct
    void initDummyHash() {
        this.dummyHash = passwordEncoder.encode("chronicles-dummy-password");
    }

    @PostMapping("/register")
    @Operation(summary = "Registrar novo usuário", description = "Cria uma nova conta de usuário e retorna o token JWT.")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest httpRequest) {
        // Toda tentativa de cadastro do IP consome o contador, inclusive as que terminam em 409/400 (regra 39)
        OptionalLong registerRetryAfter = loginRateLimitService.recordRegistrationAttempt(clientIpResolver.resolve(httpRequest));
        if (registerRetryAfter.isPresent()) {
            throw new RateLimitedActionException(LoginRateLimitService.REGISTER_BLOCK_DETAIL, registerRetryAfter.getAsLong());
        }

        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        String trimmedUsername = request.username().trim();

        passwordPolicyValidator.assertValid(request.password(), normalizedEmail, trimmedUsername);

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este e-mail já está em uso.");
        }

        if (userRepository.existsByUsernameLower(trimmedUsername)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este nome de usuário já está em uso.");
        }

        User user = User.builder()
                .username(trimmedUsername)
                .email(normalizedEmail)
                .passwordHash(passwordEncoder.encode(request.password()))
                .role(Role.ROLE_USER)
                .isActive(true)
                .build();

        User savedUser = userRepository.saveAndFlush(user);
        String token = jwtService.generateToken(savedUser);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AuthResponse.of(token, savedUser));
    }

    @PostMapping("/login")
    @Operation(summary = "Autenticar usuário", description = "Autentica com e-mail/username e senha, retornando o token JWT.")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        String ipAddress = clientIpResolver.resolve(httpRequest);
        String identifier = request.email().trim();

        // O rate limit roda antes de qualquer busca por usuário (regra 14 do AGENTS.md)
        loginRateLimitService.checkNotBlocked(ipAddress, identifier);

        User user = userRepository.findByEmail(identifier.toLowerCase(Locale.ROOT))
                .or(() -> userRepository.findByUsernameLower(identifier))
                .orElse(null);
        if (user == null) {
            // Mesmo custo de bcrypt de uma senha errada, para n\u00e3o revelar por timing que a conta n\u00e3o existe
            passwordEncoder.matches(request.password(), dummyHash);
            throw loginFailure(ipAddress, identifier, null);
        }

        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(user.getEmail(), request.password())
            );
        } catch (BadCredentialsException ex) {
            throw loginFailure(ipAddress, identifier, user.getEmail());
        } catch (DisabledException | LockedException ex) {
            // O provider checa a conta antes da senha (sem bcrypt): conta inativa responde igual a senha errada
            passwordEncoder.matches(request.password(), dummyHash);
            throw loginFailure(ipAddress, identifier, user.getEmail());
        }

        loginRateLimitService.recordSuccess(ipAddress, identifier);
        String token = jwtService.generateToken(user);

        AuthResponse response = AuthResponse.of(token, user);
        if (user.getUsernameRenamedAt() != null) {
            // O aviso vai nesta resposta e não se repete nos próximos logins
            userRepository.clearUsernameRenamedAt(user.getId());
        }
        return ResponseEntity.ok(response);
    }

    /**
     * Registra a falha (já commitada quando recordFailure retorna) e só então escolhe a exceção.
     * Lançar o 429 dentro da transação do rate limit desfaria o próprio bloqueio.
     */
    private RuntimeException loginFailure(String ipAddress, String identifier, String canonicalEmail) {
        OptionalLong retryAfterSeconds = loginRateLimitService.recordFailure(ipAddress, identifier, canonicalEmail);
        if (retryAfterSeconds.isPresent()) {
            return new LoginRateLimitException(retryAfterSeconds.getAsLong());
        }
        return new BadCredentialsException("E-mail ou senha inválidos");
    }
}
