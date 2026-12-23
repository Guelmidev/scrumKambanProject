package com.agileorganizer.sprint;

import com.agileorganizer.user.User;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "retrospective_notes",
        indexes = {
                @Index(name = "idx_retro_notes_sprint_created", columnList = "sprint_id, created_at")
        }
)
public class RetrospectiveNote {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sprint_id", nullable = false)
    private Sprint sprint;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RetroCategory category;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private User owner;

    @Column(name = "converted_item_id")
    private UUID convertedItemId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public RetrospectiveNote() {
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

    public Sprint getSprint() {
        return sprint;
    }

    public void setSprint(Sprint sprint) {
        this.sprint = sprint;
    }

    public RetroCategory getCategory() {
        return category;
    }

    public void setCategory(RetroCategory category) {
        this.category = category;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public User getOwner() {
        return owner;
    }

    public void setOwner(User owner) {
        this.owner = owner;
    }

    public UUID getConvertedItemId() {
        return convertedItemId;
    }

    public void setConvertedItemId(UUID convertedItemId) {
        this.convertedItemId = convertedItemId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
