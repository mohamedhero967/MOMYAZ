package com.momyaz.assignment.domain;

import com.momyaz.auth.domain.User;
import com.momyaz.common.domain.BaseEntity;
import com.momyaz.course.domain.Course;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "assignments")
public class Assignment extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by_id", nullable = false)
    private User createdBy;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "due_at", nullable = false)
    private Instant dueAt;

    @Column(name = "max_score", nullable = false, precision = 10, scale = 2)
    private BigDecimal maxScore = BigDecimal.valueOf(100);

    @Column(name = "published", nullable = false)
    private boolean published = false;

    @Column(name = "allow_late_submissions", nullable = false)
    private boolean allowLateSubmissions = true;

    @Column(name = "late_penalty_percent", nullable = false)
    private int latePenaltyPercent = 10;

    @Column(name = "allow_revisions", nullable = false)
    private boolean allowRevisions = true;

    @Column(name = "max_revisions", nullable = false)
    private int maxRevisions = 5;

    public Course getCourse() { return course; }
    public void setCourse(Course course) { this.course = course; }
    public User getCreatedBy() { return createdBy; }
    public void setCreatedBy(User createdBy) { this.createdBy = createdBy; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Instant getDueAt() { return dueAt; }
    public void setDueAt(Instant dueAt) { this.dueAt = dueAt; }
    public BigDecimal getMaxScore() { return maxScore; }
    public void setMaxScore(BigDecimal maxScore) { this.maxScore = maxScore; }
    public boolean isPublished() { return published; }
    public void setPublished(boolean published) { this.published = published; }
    public boolean isAllowLateSubmissions() { return allowLateSubmissions; }
    public void setAllowLateSubmissions(boolean allowLateSubmissions) { this.allowLateSubmissions = allowLateSubmissions; }
    public int getLatePenaltyPercent() { return latePenaltyPercent; }
    public void setLatePenaltyPercent(int latePenaltyPercent) { this.latePenaltyPercent = latePenaltyPercent; }
    public boolean isAllowRevisions() { return allowRevisions; }
    public void setAllowRevisions(boolean allowRevisions) { this.allowRevisions = allowRevisions; }
    public int getMaxRevisions() { return maxRevisions; }
    public void setMaxRevisions(int maxRevisions) { this.maxRevisions = maxRevisions; }
}
