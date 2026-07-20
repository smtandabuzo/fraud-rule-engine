package com.fraudengine.persistence.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@Entity
@Table(name = "rule_results", indexes = {
        @Index(name = "idx_rr_evaluation_id", columnList = "evaluation_id")
})
public class RuleResultEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(columnDefinition = "uuid")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "evaluation_id", nullable = false)
    private FraudEvaluationEntity evaluation;

    @Column(name = "rule_name", nullable = false, length = 100)
    private String ruleName;

    @Column(nullable = false)
    private boolean triggered;

    @Column(nullable = false)
    private int score;

    @Column(columnDefinition = "TEXT")
    private String reason;

    @Column(name = "evaluated_at", nullable = false)
    private Instant evaluatedAt;
}
