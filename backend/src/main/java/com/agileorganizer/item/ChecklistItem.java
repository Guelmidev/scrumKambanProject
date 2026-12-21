package com.agileorganizer.item;

import jakarta.persistence.*;

import java.util.UUID;

@Entity
@Table(name = "checklist_items")
public class ChecklistItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false)
    private BacklogItem item;

    @Column(nullable = false, length = 255)
    private String text;

    @Column(name = "is_completed", nullable = false)
    private Boolean isCompleted = false;

    @Column(nullable = false)
    private Integer position = 0;

    public ChecklistItem() {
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

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public Boolean getIsCompleted() {
        return isCompleted;
    }

    public void setIsCompleted(Boolean isCompleted) {
        this.isCompleted = isCompleted;
    }

    public Integer getPosition() {
        return position;
    }

    public void setPosition(Integer position) {
        this.position = position;
    }
}
