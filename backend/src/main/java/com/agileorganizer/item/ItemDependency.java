package com.agileorganizer.item;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "item_dependencies",
        uniqueConstraints = @UniqueConstraint(name = "uq_item_dependency", columnNames = {"item_id", "depends_on_item_id"}),
        indexes = {
                @Index(name = "idx_item_dependencies_item", columnList = "item_id"),
                @Index(name = "idx_item_dependencies_depends_on", columnList = "depends_on_item_id")
        }
)
public class ItemDependency {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false)
    private BacklogItem item;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "depends_on_item_id", nullable = false)
    private BacklogItem dependsOn;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public ItemDependency() {
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public BacklogItem getItem() {
        return item;
    }

    public void setItem(BacklogItem item) {
        this.item = item;
    }

    public BacklogItem getDependsOn() {
        return dependsOn;
    }

    public void setDependsOn(BacklogItem dependsOn) {
        this.dependsOn = dependsOn;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
