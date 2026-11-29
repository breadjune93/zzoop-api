package app.zzoop.api.common;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * API 오류 코드. 프런트가 code 문자열로 분기할 수 있게 HTTP 상태와 함께 정의한다.
 */
@Getter
public enum ErrorCode {

    // ── 공통 ────────────────────────────────────────────────────────
    INVALID_REQUEST(HttpStatus.BAD_REQUEST, "요청이 올바르지 않습니다."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "권한이 없습니다."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "대상을 찾을 수 없습니다."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "일시적인 오류가 발생했습니다."),

    // ── 로그인 ──────────────────────────────────────────────────────
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 올바르지 않습니다."),
    ACCOUNT_BLOCKED(HttpStatus.FORBIDDEN, "이용이 제한된 계정입니다."),
    SOCIAL_ONLY_ACCOUNT(HttpStatus.CONFLICT, "소셜 로그인으로 가입된 계정입니다."),

    // ── 토큰 ────────────────────────────────────────────────────────
    REFRESH_TOKEN_MISSING(HttpStatus.UNAUTHORIZED, "로그인 정보가 없습니다. 다시 로그인해 주세요."),
    REFRESH_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "로그인이 만료되었습니다. 다시 로그인해 주세요."),
    /** 이미 폐기된 토큰이 다시 들어온 경우 — 탈취 가능성이 있어 전체 세션을 끊는다 */
    REFRESH_TOKEN_REUSED(HttpStatus.UNAUTHORIZED, "보안을 위해 모든 기기에서 로그아웃되었습니다. 다시 로그인해 주세요."),

    // ── 가입 ────────────────────────────────────────────────────────
    EMAIL_ALREADY_USED(HttpStatus.CONFLICT, "이미 사용 중인 이메일입니다."),
    HANDLE_ALREADY_USED(HttpStatus.CONFLICT, "이미 사용 중인 아이디입니다."),
    PHONE_ALREADY_USED(HttpStatus.CONFLICT, "이미 가입된 휴대폰 번호입니다."),
    SOCIAL_ALREADY_LINKED(HttpStatus.CONFLICT, "이미 연동된 소셜 계정입니다."),

    // ── 휴대폰 인증 ─────────────────────────────────────────────────
    VERIFICATION_NOT_FOUND(HttpStatus.BAD_REQUEST, "인증번호를 먼저 요청해 주세요."),
    VERIFICATION_EXPIRED(HttpStatus.BAD_REQUEST, "인증번호가 만료되었습니다. 다시 요청해 주세요."),
    VERIFICATION_CODE_MISMATCH(HttpStatus.BAD_REQUEST, "인증번호가 일치하지 않습니다."),
    VERIFICATION_ATTEMPTS_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "인증 시도 횟수를 초과했습니다. 인증번호를 다시 요청해 주세요."),
    VERIFICATION_TOO_FREQUENT(HttpStatus.TOO_MANY_REQUESTS, "인증번호를 너무 자주 요청했습니다. 잠시 후 다시 시도해 주세요."),
    PHONE_VERIFICATION_REQUIRED(HttpStatus.FORBIDDEN, "휴대폰 인증이 필요합니다."),
    VERIFICATION_TOKEN_INVALID(HttpStatus.BAD_REQUEST, "휴대폰 인증 정보가 유효하지 않습니다. 다시 인증해 주세요."),

    // ── 소셜 ────────────────────────────────────────────────────────
    SOCIAL_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "소셜 로그인 인증에 실패했습니다."),
    SOCIAL_PROVIDER_NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE, "해당 소셜 로그인이 아직 설정되지 않았습니다."),
    REGISTRATION_TOKEN_INVALID(HttpStatus.BAD_REQUEST, "가입 절차가 만료되었습니다. 처음부터 다시 진행해 주세요."),

    // ── 게임 방 ─────────────────────────────────────────────────────
    ROOM_NOT_FOUND(HttpStatus.NOT_FOUND, "방을 찾을 수 없습니다."),
    ROOM_INVALID_SETTING(HttpStatus.BAD_REQUEST, "방 설정이 올바르지 않습니다."),
    /** DRAFT/WAITING 이 아닌 방은 설정을 바꾸면 진행 중인 게임이 흔들린다 */
    ROOM_NOT_EDITABLE(HttpStatus.BAD_REQUEST, "지금은 방 설정을 변경할 수 없습니다."),
    ROOM_NOT_JOINABLE(HttpStatus.BAD_REQUEST, "지금은 참가할 수 없는 방입니다."),
    ROOM_INVITE_DISABLED(HttpStatus.BAD_REQUEST, "초대코드로 입장할 수 없는 방입니다."),
    ROOM_FULL(HttpStatus.CONFLICT, "참가 인원이 가득 찼습니다."),
    /** 주최자는 보물 위치를 알고 있어 참가자가 될 수 없다 */
    ROOM_HOST_CANNOT_JOIN(HttpStatus.BAD_REQUEST, "주최자는 게임에 참가할 수 없습니다."),
    ROOM_NOT_QUEST(HttpStatus.BAD_REQUEST, "퀘스트런 방에서만 사용할 수 있습니다."),
    COHOST_NOT_FOUND(HttpStatus.BAD_REQUEST, "공동 주최자로 지정한 사용자를 찾을 수 없습니다."),
    INVITE_CODE_GENERATION_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "초대코드 생성에 실패했습니다. 잠시 후 다시 시도해 주세요."),

    // ── 보물 ────────────────────────────────────────────────────────
    TREASURE_NOT_FOUND(HttpStatus.NOT_FOUND, "보물을 찾을 수 없습니다."),
    TREASURE_INVALID_SETTING(HttpStatus.BAD_REQUEST, "보물 정보가 올바르지 않습니다."),
    TREASURE_ALREADY_FOUND(HttpStatus.CONFLICT, "이미 발견된 보물은 삭제할 수 없습니다."),

    // ── 개발 전용 ───────────────────────────────────────────────────
    DEV_ENDPOINT_DISABLED(HttpStatus.NOT_FOUND, "사용할 수 없는 기능입니다.");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }
}
