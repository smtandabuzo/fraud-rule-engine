package com.fraudengine.persistence.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Entity
@Table(name = "rule_config")
@Getter
@Setter
@NoArgsConstructor
public class RuleConfigEntity {

    @Id
    @Column(name = "rule_name", length = 64)
    private String ruleName;

    @Column(nullable = false)
    private int weight;

    @Column(nullable = false)
    private boolean enabled = true;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "rule_config_parameters",
            joinColumns = @JoinColumn(name = "rule_name"))
    @MapKeyColumn(name = "param_key", length = 64)
    @Column(name = "param_value", length = 255)
    private Map<String, String> parameters = new HashMap<>();

    public RuleConfigEntity(String ruleName, int weight, boolean enabled, Map<String, String> parameters) {
        this.ruleName = ruleName;
        this.weight = weight;
        this.enabled = enabled;
        this.parameters = new HashMap<>(parameters);
    }
}
