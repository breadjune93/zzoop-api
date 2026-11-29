package app.zzoop.api.auth.dto;

import app.zzoop.api.domain.member.Role;
import app.zzoop.api.domain.member.SocialProvider;
import app.zzoop.api.domain.member.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

import java.time.OffsetDateTime;

/**
 * 인증 API 요청/응답 DTO 모음.
 * 파일이 흩어지면 흐름을 따라가기 어려워 한 곳에 모았다.
 */
public final class AuthDtos {

    private AuthDtos() {}

    // ── 휴대폰 인증 ─────────────────────────────────────────────────

    @Schema(description = "인증번호 발송 요청")
    public record SendCodeRequest(
            @Schema(example = "010-1234-5678")
            @NotBlank(message = "휴대폰 번호를 입력해 주세요.")
            @Pattern(regexp = "^01[0-9][- ]?\\d{3,4}[- ]?\\d{4}$", message = "휴대폰 번호 형식을 확인해 주세요.")
            String phone,

            @Schema(description = "SIGNUP / FIND_ID / RESET_PASSWORD", example = "SIGNUP")
            String purpose
    ) {}

    @Schema(description = "인증번호 발송 결과")
    public record SendCodeResponse(
            @Schema(description = "인증번호 만료 시각") OffsetDateTime expiresAt,
            @Schema(description = "남은 유효 시간(초)") long expiresInSeconds,
            @Schema(description = "⚠️ SMS 미연동 단계에서만 내려오는 인증번호. 운영에서는 null.")
            String devCode
    ) {}

    @Schema(description = "인증번호 확인 요청")
    public record VerifyCodeRequest(
            @NotBlank(message = "휴대폰 번호를 입력해 주세요.") String phone,
            @NotBlank(message = "인증번호를 입력해 주세요.")
            @Pattern(regexp = "^\\d{6}$", message = "인증번호 6자리를 입력해 주세요.") String code,
            String purpose
    ) {}

    @Schema(description = "인증번호 확인 결과")
    public record VerifyCodeResponse(
            @Schema(description = "가입·재설정 API에 그대로 전달할 1회용 증명 토큰")
            String verificationToken,
            OffsetDateTime expiresAt
    ) {}

    // ── 가입 ────────────────────────────────────────────────────────

    @Schema(description = "이메일 회원가입 요청")
    public record EmailSignupRequest(
            @NotBlank(message = "아이디를 입력해 주세요.")
            @Pattern(regexp = "^[a-z0-9_]{3,20}$", message = "아이디는 영문 소문자·숫자·밑줄 3~20자입니다.")
            String handle,

            @NotBlank(message = "이름을 입력해 주세요.")
            @Size(max = 50, message = "이름이 너무 깁니다.")
            String name,

            @NotBlank(message = "이메일을 입력해 주세요.")
            @Email(message = "이메일 형식을 확인해 주세요.")
            String email,

            @NotBlank(message = "비밀번호를 입력해 주세요.")
            @Size(min = 8, max = 72, message = "비밀번호는 8자 이상이어야 합니다.")
            String password,

            @Schema(description = "휴대폰 인증에서 받은 증명 토큰")
            @NotBlank(message = "휴대폰 인증이 필요합니다.")
            String verificationToken
    ) {}

    @Schema(description = "소셜 회원가입 요청 (휴대폰 인증 완료 후)")
    public record SocialSignupRequest(
            @Schema(description = "소셜 인증 결과로 받은 가입 토큰")
            @NotBlank(message = "가입 절차 정보가 없습니다.")
            String registrationToken,

            @NotBlank(message = "휴대폰 인증이 필요합니다.")
            String verificationToken,

            @Pattern(regexp = "^[a-z0-9_]{3,20}$", message = "아이디는 영문 소문자·숫자·밑줄 3~20자입니다.")
            String handle,

            @Size(max = 50, message = "이름이 너무 깁니다.")
            String name
    ) {}

    // ── 로그인 ──────────────────────────────────────────────────────

    @Schema(description = "이메일 로그인 요청")
    public record LoginRequest(
            @NotBlank(message = "이메일을 입력해 주세요.")
            @Email(message = "이메일 형식을 확인해 주세요.")
            String email,

            @NotBlank(message = "비밀번호를 입력해 주세요.")
            String password
    ) {}

    @Schema(description = "소셜 로그인 요청")
    public record SocialLoginRequest(
            @Schema(description = "GOOGLE / FACEBOOK", example = "GOOGLE")
            @NotNull(message = "소셜 제공자를 지정해 주세요.")
            SocialProvider provider,

            @Schema(description = "Google 은 ID 토큰, Facebook 은 액세스 토큰")
            @NotBlank(message = "소셜 토큰이 필요합니다.")
            String token
    ) {}

    /**
     * 로그인·가입 성공 응답.
     * 리프레시 토큰은 본문에 넣지 않고 httpOnly 쿠키로만 내려간다.
     */
    @Schema(description = "인증 결과")
    public record AuthResponse(
            @Schema(description = "액세스 토큰 (Authorization: Bearer)") String accessToken,
            @Schema(description = "액세스 토큰 만료까지 남은 초", example = "1800") long expiresIn,
            UserResponse user
    ) {}

    /**
     * 소셜 인증은 통과했지만 휴대폰 인증이 남은 상태.
     * 프런트는 이 응답을 받으면 /verify-phone 으로 이동한다.
     */
    @Schema(description = "휴대폰 인증 필요 응답")
    public record PhoneVerificationRequiredResponse(
            @Schema(description = "항상 true") boolean phoneVerificationRequired,
            @Schema(description = "휴대폰 인증 후 가입 API에 전달할 토큰") String registrationToken,
            @Schema(description = "소셜에서 받아온 이메일 (없을 수 있음)") String email,
            @Schema(description = "소셜에서 받아온 이름 (없을 수 있음)") String name,
            @Schema(description = "추천 아이디 (중복 시 뒤에 숫자가 붙는다)") String suggestedHandle
    ) {
        public static PhoneVerificationRequiredResponse of(String registrationToken, String email,
                                                           String name, String suggestedHandle) {
            return new PhoneVerificationRequiredResponse(true, registrationToken, email, name, suggestedHandle);
        }
    }

    // ── 계정 찾기 / 비밀번호 재설정 ──────────────────────────────────

    @Schema(description = "아이디 찾기 요청 (FIND_ID 용도로 휴대폰 인증을 마친 뒤 호출)")
    public record FindIdRequest(
            @NotBlank(message = "휴대폰 인증이 필요합니다.") String verificationToken
    ) {}

    @Schema(description = "찾은 계정")
    public record FoundAccount(
            @Schema(description = "@handle") String handle,
            @Schema(description = "마스킹된 이메일") String maskedEmail,
            @Schema(description = "소셜 전용 계정이면 비밀번호 로그인이 불가하다") boolean hasPassword,
            OffsetDateTime joinedAt
    ) {}

    @Schema(description = "비밀번호 재설정 요청 (RESET_PASSWORD 용도로 휴대폰 인증을 마친 뒤 호출)")
    public record ResetPasswordRequest(
            @NotBlank(message = "휴대폰 인증이 필요합니다.") String verificationToken,

            @NotBlank(message = "새 비밀번호를 입력해 주세요.")
            @Size(min = 8, max = 72, message = "비밀번호는 8자 이상이어야 합니다.")
            String newPassword
    ) {}

    // ── 사용자 ──────────────────────────────────────────────────────

    @Schema(description = "로그인 사용자 정보")
    public record UserResponse(
            String uuid,
            String handle,
            String name,
            String email,
            @Schema(description = "마스킹된 휴대폰 번호") String phone,
            boolean phoneVerified,
            Role role,
            String title,
            int level,
            long pointBalance
    ) {
        public static UserResponse from(User user) {
            return new UserResponse(
                    user.getUuid().toString(),
                    "@" + user.getHandle(),
                    user.getName(),
                    user.getEmail(),
                    maskPhone(user.getPhone()),
                    user.isPhoneVerified(),
                    user.getRole(),
                    user.getTitle(),
                    user.getLevel(),
                    user.getPointBalance());
        }

        /** 01012345678 → 010-****-5678 */
        private static String maskPhone(String phone) {
            if (phone == null) return null;
            String digits = phone.replaceAll("\\D", "");
            if (digits.length() < 10) return phone;
            return digits.substring(0, 3) + "-****-" + digits.substring(digits.length() - 4);
        }
    }
}
