package com.momyaz.notification.domain;

import com.momyaz.auth.domain.User;
import com.momyaz.common.domain.BaseEntity;
import jakarta.persistence.*;

@Entity
@Table(name = "notification_preferences")
public class NotificationPreference extends BaseEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(name = "in_app_enabled", nullable = false)
    private boolean inAppEnabled = true;

    @Column(name = "push_enabled", nullable = false)
    private boolean pushEnabled = true;

    @Column(name = "email_enabled", nullable = false)
    private boolean emailEnabled = true;

    @Column(name = "assignment_alerts", nullable = false)
    private boolean assignmentAlerts = true;

    @Column(name = "quiz_alerts", nullable = false)
    private boolean quizAlerts = true;

    @Column(name = "live_session_alerts", nullable = false)
    private boolean liveSessionAlerts = true;

    @Column(name = "marketing_alerts", nullable = false)
    private boolean marketingAlerts = false;

    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }
    public boolean isInAppEnabled() { return inAppEnabled; }
    public void setInAppEnabled(boolean inAppEnabled) { this.inAppEnabled = inAppEnabled; }
    public boolean isPushEnabled() { return pushEnabled; }
    public void setPushEnabled(boolean pushEnabled) { this.pushEnabled = pushEnabled; }
    public boolean isEmailEnabled() { return emailEnabled; }
    public void setEmailEnabled(boolean emailEnabled) { this.emailEnabled = emailEnabled; }
    public boolean isAssignmentAlerts() { return assignmentAlerts; }
    public void setAssignmentAlerts(boolean assignmentAlerts) { this.assignmentAlerts = assignmentAlerts; }
    public boolean isQuizAlerts() { return quizAlerts; }
    public void setQuizAlerts(boolean quizAlerts) { this.quizAlerts = quizAlerts; }
    public boolean isLiveSessionAlerts() { return liveSessionAlerts; }
    public void setLiveSessionAlerts(boolean liveSessionAlerts) { this.liveSessionAlerts = liveSessionAlerts; }
    public boolean isMarketingAlerts() { return marketingAlerts; }
    public void setMarketingAlerts(boolean marketingAlerts) { this.marketingAlerts = marketingAlerts; }
}
