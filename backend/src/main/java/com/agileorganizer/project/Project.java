package com.agileorganizer.project;

import com.agileorganizer.team.Team;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "projects")
public class Project {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "team_id", nullable = false)
    private Team team;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "project_key", nullable = false, length = 10)
    private String projectKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Methodology methodology = Methodology.SCRUM;

    @Column(name = "wip_in_progress_limit", nullable = false)
    private Integer wipInProgressLimit = 3;

    @Column(name = "wip_review_limit", nullable = false)
    private Integer wipReviewLimit = 3;

    @Column(name = "auto_move_to_review_on_push", nullable = false)
    private Boolean autoMoveToReviewOnPush = true;

    @Column(name = "simple_use_in_review", nullable = false)
    private Boolean simpleUseInReview = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_mode", nullable = false, length = 20)
    private ApprovalMode approvalMode = ApprovalMode.PO_SM;

    @Column(name = "github_repo_url", length = 255)
    private String githubRepoUrl;

    @Column(name = "github_webhook_secret", length = 255)
    private String githubWebhookSecret;

    @Column(name = "chat_webhook_url", columnDefinition = "TEXT")
    private String chatWebhookUrl;

    @Column(name = "logo_url", columnDefinition = "TEXT")
    private String logoUrl;

    @Column(name = "banner_url", columnDefinition = "TEXT")
    private String bannerUrl;

    @Column(name = "item_sequence", nullable = false)
    private Integer itemSequence = 0;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public Project() {
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
        if (this.methodology == null) {
            this.methodology = Methodology.SCRUM;
        }
        if (this.wipInProgressLimit == null) {
            this.wipInProgressLimit = 3;
        }
        if (this.wipReviewLimit == null) {
            this.wipReviewLimit = 3;
        }
        if (this.autoMoveToReviewOnPush == null) {
            this.autoMoveToReviewOnPush = true;
        }
        if (this.simpleUseInReview == null) {
            this.simpleUseInReview = false;
        }
        if (this.approvalMode == null) {
            this.approvalMode = ApprovalMode.PO_SM;
        }
        if (this.itemSequence == null) {
            this.itemSequence = 0;
        }
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public Team getTeam() {
        return team;
    }

    public void setTeam(Team team) {
        this.team = team;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getProjectKey() {
        return projectKey;
    }

    public void setProjectKey(String projectKey) {
        this.projectKey = projectKey;
    }

    public Methodology getMethodology() {
        return methodology;
    }

    public void setMethodology(Methodology methodology) {
        this.methodology = methodology;
    }

    public Integer getWipInProgressLimit() {
        return wipInProgressLimit;
    }

    public void setWipInProgressLimit(Integer wipInProgressLimit) {
        this.wipInProgressLimit = wipInProgressLimit;
    }

    public Integer getWipReviewLimit() {
        return wipReviewLimit;
    }

    public void setWipReviewLimit(Integer wipReviewLimit) {
        this.wipReviewLimit = wipReviewLimit;
    }

    public Boolean getAutoMoveToReviewOnPush() {
        return autoMoveToReviewOnPush;
    }

    public void setAutoMoveToReviewOnPush(Boolean autoMoveToReviewOnPush) {
        this.autoMoveToReviewOnPush = autoMoveToReviewOnPush;
    }

    public Boolean getSimpleUseInReview() {
        return simpleUseInReview;
    }

    public void setSimpleUseInReview(Boolean simpleUseInReview) {
        this.simpleUseInReview = simpleUseInReview;
    }

    public ApprovalMode getApprovalMode() {
        return approvalMode;
    }

    public void setApprovalMode(ApprovalMode approvalMode) {
        this.approvalMode = approvalMode;
    }

    public String getGithubRepoUrl() {
        return githubRepoUrl;
    }

    public void setGithubRepoUrl(String githubRepoUrl) {
        this.githubRepoUrl = githubRepoUrl;
    }

    public String getGithubWebhookSecret() {
        return githubWebhookSecret;
    }

    public void setGithubWebhookSecret(String githubWebhookSecret) {
        this.githubWebhookSecret = githubWebhookSecret;
    }

    public String getChatWebhookUrl() {
        return chatWebhookUrl;
    }

    public void setChatWebhookUrl(String chatWebhookUrl) {
        this.chatWebhookUrl = chatWebhookUrl;
    }

    public String getLogoUrl() {
        return logoUrl;
    }

    public void setLogoUrl(String logoUrl) {
        this.logoUrl = logoUrl;
    }

    public String getBannerUrl() {
        return bannerUrl;
    }

    public void setBannerUrl(String bannerUrl) {
        this.bannerUrl = bannerUrl;
    }

    public Integer getItemSequence() {
        return itemSequence;
    }

    public void setItemSequence(Integer itemSequence) {
        this.itemSequence = itemSequence;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
