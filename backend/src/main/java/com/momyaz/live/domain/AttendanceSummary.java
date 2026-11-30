package com.momyaz.live.domain;

import com.momyaz.auth.domain.User;
import com.momyaz.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "attendance_summaries")
public class AttendanceSummary extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false)
    private LiveSession session;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "first_joined_at")
    private Instant firstJoinedAt;

    @Column(name = "last_left_at")
    private Instant lastLeftAt;

    @Column(name = "total_duration_seconds", nullable = false)
    private long totalDurationSeconds = 0;

    @Column(name = "join_count", nullable = false)
    private int joinCount = 0;

    @Column(name = "present", nullable = false)
    private boolean present = false;

    public LiveSession getSession() { return session; }
    public void setSession(LiveSession session) { this.session = session; }
    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }
    public Instant getFirstJoinedAt() { return firstJoinedAt; }
    public void setFirstJoinedAt(Instant firstJoinedAt) { this.firstJoinedAt = firstJoinedAt; }
    public Instant getLastLeftAt() { return lastLeftAt; }
    public void setLastLeftAt(Instant lastLeftAt) { this.lastLeftAt = lastLeftAt; }
    public long getTotalDurationSeconds() { return totalDurationSeconds; }
    public void setTotalDurationSeconds(long totalDurationSeconds) { this.totalDurationSeconds = totalDurationSeconds; }
    public int getJoinCount() { return joinCount; }
    public void setJoinCount(int joinCount) { this.joinCount = joinCount; }
    public boolean isPresent() { return present; }
    public void setPresent(boolean present) { this.present = present; }
}
