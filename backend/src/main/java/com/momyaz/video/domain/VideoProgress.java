package com.momyaz.video.domain;

import com.momyaz.auth.domain.User;
import com.momyaz.common.domain.BaseEntity;
import com.momyaz.course.domain.Course;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "video_progress")
public class VideoProgress extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private User student;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "video_id", nullable = false)
    private CourseVideo video;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @Column(name = "position_seconds", nullable = false)
    private int positionSeconds = 0;

    @Column(name = "watched_duration_seconds", nullable = false)
    private int watchedDurationSeconds = 0;

    @Column(name = "completed", nullable = false)
    private boolean completed = false;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "last_watched_at", nullable = false)
    private Instant lastWatchedAt;

    public User getStudent() { return student; }
    public void setStudent(User student) { this.student = student; }
    public CourseVideo getVideo() { return video; }
    public void setVideo(CourseVideo video) { this.video = video; }
    public Course getCourse() { return course; }
    public void setCourse(Course course) { this.course = course; }
    public int getPositionSeconds() { return positionSeconds; }
    public void setPositionSeconds(int positionSeconds) { this.positionSeconds = positionSeconds; }
    public int getWatchedDurationSeconds() { return watchedDurationSeconds; }
    public void setWatchedDurationSeconds(int watchedDurationSeconds) { this.watchedDurationSeconds = watchedDurationSeconds; }
    public boolean isCompleted() { return completed; }
    public void setCompleted(boolean completed) { this.completed = completed; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
    public Instant getLastWatchedAt() { return lastWatchedAt; }
    public void setLastWatchedAt(Instant lastWatchedAt) { this.lastWatchedAt = lastWatchedAt; }
}
