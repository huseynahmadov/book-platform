package az.company.authservice.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;

@Service
@RequiredArgsConstructor
@Slf4j
public class OtpService {
    private static final String OTP_PREFIX = "otp:";
    private static final Duration OTP_TTL = Duration.ofMinutes(5);
    private static final int OTP_LENGTH = 6;

    private final StringRedisTemplate redisTemplate;
    private final SmsService smsService;
    private final SecureRandom secureRandom = new SecureRandom();

    public void sendOtp(String phoneNumber) {
        String code = generateOtp();
        String key = OTP_PREFIX + phoneNumber;

        redisTemplate.opsForValue().set(key, code, OTP_TTL);
        String message = String.format("Book Platform - Sizin OTP kodunuz: %s (5 deqiqe etibarlidir)", code);
        boolean sent = smsService.sendSms(phoneNumber, message);
        if (!sent) {
            log.warn("SMS could not be sent to {}. OTP is still stored in Redis for testing.", phoneNumber);
            return;
        }

        log.info("OTP generated for phone: {}", phoneNumber);
    }

    public boolean veriftOtp(String phoneNumber, String code) {
        String key = OTP_PREFIX + phoneNumber;
        String storedCode = redisTemplate.opsForValue().get(key);
        if (storedCode != null && storedCode.equals(code)) {
            redisTemplate.delete(key);
            log.info("OTP verified successfully for phone: {}", phoneNumber);
            return true;
        }
        log.warn("OTP verification failed for phone: {}", phoneNumber);
        return false;
    }

    private String generateOtp() {
        int otp = secureRandom.nextInt((int) Math.pow(10, OTP_LENGTH));
        return String.format("%0" + OTP_LENGTH + "d", otp);
    }
}
