package az.company.authservice.service;

import az.company.authservice.config.RabbitConfig;
import az.company.authservice.dao.entity.UserEntity;
import az.company.authservice.dao.repository.UserRepository;
import az.company.authservice.model.request.LoginRequest;
import az.company.authservice.model.request.OtpVerifyRequest;
import az.company.authservice.model.request.RegisterRequest;
import az.company.authservice.model.response.AuthResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final OtpService otpService;
    private final RabbitTemplate rabbitTemplate;

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (userRepository.existsByUsername(request.getUsername())) {
            throw new IllegalArgumentException("Username already exists");
        }
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new IllegalArgumentException("Email already exists");
        }
        if (userRepository.existsByPhoneNumber(request.getPhoneNumber())) {
            throw new IllegalArgumentException("Phone number already exists");
        }

        UserEntity user = UserEntity.builder()
                .username(request.getUsername())
                .email(request.getEmail())
                .password(passwordEncoder.encode(request.getPassword()))
                .phoneNumber(request.getPhoneNumber())
                .fullName(request.getFullName())
                .build();

        userRepository.save(user);

        otpService.sendOtp(request.getPhoneNumber());

        rabbitTemplate.convertAndSend(
                RabbitConfig.USER_EXCHANGE,
                RabbitConfig.USER_REGISTERED_ROUTING_KEY,
                Map.of(
                        "userId", user.getId(),
                        "username", user.getUsername(),
                        "email", user.getEmail()
                )
        );

        log.info("User registered: {}", user.getUsername());

        return AuthResponse.builder()
                .message("User registered successfully. Please verify your phone number with OTP")
                .username(user.getUsername())
                .build();
    }

    public AuthResponse login(LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                        request.getUsername(), request.getPassword()
                )
        );

        String accessToken = jwtService.generateAccessToken(authentication);
        String refreshToken = jwtService.generateRefreshToken(authentication);

        log.info("User logged in: {}", request.getUsername());

        return AuthResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .tokenType("Bearer")
                .expiresIn(jwtService.getAccessTokenExpirationMs() / 1000)
                .username(request.getUsername())
                .build();
    }

    @Transactional
    public AuthResponse verifyOtpAndGenerateToken(OtpVerifyRequest request) {
        boolean verified = otpService.veriftOtp(request.getPhoneNumber(), request.getCode());
        if (!verified) {
            throw new IllegalArgumentException("Invalid or expired OTP");
        }

        UserEntity user = userRepository.findByPhoneNumber(request.getPhoneNumber())
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        user.setPhoneVerified(true);
        userRepository.save(user);

        String accessToken = jwtService.generateAccessToken(user.getUsername(), user.getRole().name());
        String refreshToken = jwtService.generateRefreshToken(user.getUsername(), user.getRole().name());

        return AuthResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .tokenType("Bearer")
                .expiresIn(jwtService.getAccessTokenExpirationMs() / 1000)
                .username(user.getUsername())
                .message("Phone number verified successfully")
                .build();
    }

    public AuthResponse refreshToken(String refreshToken) {
        if (!jwtService.validateToken(refreshToken)) {
            throw new IllegalArgumentException("Invalid refresh token");
        }

        String username = jwtService.getUsernameFromToken(refreshToken);
        List<String> roles = jwtService.getRolesFromToken(refreshToken);
        String role = roles.isEmpty() ? "USER" : roles.get(0).replace("ROLE_", "");
        String newAccessToken = jwtService.generateAccessToken(username, role);
        String newRefreshToken = jwtService.generateRefreshToken(username, role);

        return AuthResponse.builder()
                .accessToken(newAccessToken)
                .refreshToken(newRefreshToken)
                .tokenType("Bearer")
                .expiresIn(jwtService.getAccessTokenExpirationMs() / 1000)
                .username(username)
                .build();
    }

}
