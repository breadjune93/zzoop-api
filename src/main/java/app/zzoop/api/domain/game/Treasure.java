package app.zzoop.api.domain.game;

import app.zzoop.api.domain.common.BaseTimeEntity;
import app.zzoop.api.domain.member.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 방에 숨긴 보물(treasures).
 *
 * 좌표·verifyCode·couponCode 는 참가자에게 노출되면 게임이 성립하지 않는다.
 * 저장은 여기서 하되 참가자용 응답 DTO 에는 절대 담지 않는다.
 */
@Entity
@Table(name = "treasures")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Treasure extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** ⚠️ CHAR(36) 컬럼이므로 @JdbcTypeCode(CHAR) 가 필요하다 (User.uuid 참고) */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "uuid", nullable = false, unique = true, updatable = false, length = 36)
    private UUID uuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    private GameRoom room;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "treasure_type", nullable = false, length = 20)
    private TreasureType treasureType = TreasureType.PHYSICAL;

    /** ETICKET 일 때만 채워진다 */
    @Column(name = "coupon_code", length = 100)
    private String couponCode;

    @Column(name = "latitude", nullable = false, precision = 10, scale = 7)
    private BigDecimal latitude;

    @Column(name = "longitude", nullable = false, precision = 11, scale = 7)
    private BigDecimal longitude;

    @Column(name = "hint", length = 255)
    private String hint;

    @Column(name = "treasure_photo_url", length = 500)
    private String treasurePhotoUrl;

    @Column(name = "hint_photo_url", length = 500)
    private String hintPhotoUrl;

    @Column(name = "verify_code", length = 6)
    private String verifyCode;

    /**
     * QR 인증용 토큰. 보물 id 를 QR 에 그대로 넣으면 옆 보물의 QR 값을
     * 추측할 수 있어 서버가 UUID 로 만든다.
     */
    @Column(name = "qr_token", unique = true, length = 36)
    private String qrToken;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "found_by_user_id")
    private User foundBy;

    @Column(name = "found_at")
    private OffsetDateTime foundAt;

    /**
     * 인증 수단. 보물과 생명주기가 완전히 같아 cascade + orphanRemoval 로 함께 다룬다.
     */
    @OneToMany(mappedBy = "treasure", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<TreasureVerifyMethod> verifyMethods = new ArrayList<>();

    @Builder
    private Treasure(GameRoom room, String name, TreasureType treasureType, String couponCode,
                     BigDecimal latitude, BigDecimal longitude, String hint,
                     String treasurePhotoUrl, String hintPhotoUrl,
                     String verifyCode, String qrToken) {
        this.uuid = UUID.randomUUID();
        this.room = room;
        this.name = name;
        this.treasureType = treasureType != null ? treasureType : TreasureType.PHYSICAL;
        this.couponCode = couponCode;
        this.latitude = latitude;
        this.longitude = longitude;
        this.hint = hint;
        this.treasurePhotoUrl = treasurePhotoUrl;
        this.hintPhotoUrl = hintPhotoUrl;
        this.verifyCode = verifyCode;
        this.qrToken = qrToken;
    }

    // ── 도메인 행위 ──────────────────────────────────────────────────

    public void addVerifyMethod(VerifyMethod method) {
        // 같은 수단이 두 번 들어오면 (treasure_id, method) 유일 제약에 걸린다.
        boolean exists = this.verifyMethods.stream().anyMatch(m -> m.getMethod() == method);
        if (exists) return;
        this.verifyMethods.add(new TreasureVerifyMethod(this, method));
    }

    public boolean hasVerifyMethod(VerifyMethod method) {
        return this.verifyMethods.stream().anyMatch(m -> m.getMethod() == method);
    }

    public void markFound(User finder, OffsetDateTime at) {
        this.foundBy = finder;
        this.foundAt = at;
    }

    public boolean isFound() {
        return this.foundAt != null;
    }
}
