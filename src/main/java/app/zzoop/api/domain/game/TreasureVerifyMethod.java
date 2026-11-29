package app.zzoop.api.domain.game;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * 보물 인증 수단(treasure_verify_methods).
 *
 * 플래그 컬럼 세 개 대신 행으로 정규화했다. 수단이 늘어도 ALTER 없이
 * 값만 추가하면 되고, "어떤 수단이 걸려 있나"를 조인 한 번으로 읽는다.
 * 수정되지 않는 행이라 updated_at 이 없고 BaseTimeEntity 를 쓰지 않는다.
 */
@Entity
@Table(name = "treasure_verify_methods")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TreasureVerifyMethod {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "treasure_id", nullable = false)
    private Treasure treasure;

    @Enumerated(EnumType.STRING)
    @Column(name = "method", nullable = false, length = 20)
    private VerifyMethod method;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    TreasureVerifyMethod(Treasure treasure, VerifyMethod method) {
        this.treasure = treasure;
        this.method = method;
        this.createdAt = OffsetDateTime.now();
    }
}
