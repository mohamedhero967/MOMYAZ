package com.momyaz.notification.service;

import com.momyaz.auth.domain.User;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.api.PageResponse;
import com.momyaz.course.domain.Enrollment;
import com.momyaz.course.repository.EnrollmentRepository;
import com.momyaz.notification.domain.Notification;
import com.momyaz.notification.domain.NotificationPreference;
import com.momyaz.notification.domain.NotificationType;
import com.momyaz.notification.domain.UserDevice;
import com.momyaz.notification.provider.PushNotificationProvider;
import com.momyaz.notification.repository.NotificationPreferenceRepository;
import com.momyaz.notification.repository.NotificationRepository;
import com.momyaz.notification.repository.UserDeviceRepository;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final UserDeviceRepository deviceRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final PushNotificationProvider pushProvider;

    public NotificationService(
            NotificationRepository notificationRepository,
            NotificationPreferenceRepository preferenceRepository,
            UserDeviceRepository deviceRepository,
            EnrollmentRepository enrollmentRepository,
            PushNotificationProvider pushProvider) {
        this.notificationRepository = notificationRepository;
        this.preferenceRepository = preferenceRepository;
        this.deviceRepository = deviceRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.pushProvider = pushProvider;
    }

    @Transactional
    public Notification notifyUser(
            User user,
            NotificationType type,
            String title,
            String body,
            String referenceType,
            UUID referenceId) {
        Notification notification = new Notification();
        notification.setUser(user);
        notification.setType(type);
        notification.setTitle(title);
        notification.setBody(body);
        notification.setReferenceType(referenceType);
        notification.setReferenceId(referenceId);
        notification.setRead(false);
        notification = notificationRepository.save(notification);

        boolean pushEnabled = preferenceRepository.findByUserId(user.getId())
                .map(NotificationPreference::isPushEnabled)
                .orElse(true);

        if (pushEnabled) {
            Set<String> tokens = new HashSet<>();
            if (user.getPushDeviceToken() != null && !user.getPushDeviceToken().isBlank()) {
                tokens.add(user.getPushDeviceToken());
            }
            for (UserDevice device : deviceRepository.findByUserIdOrderByLastActiveAtDesc(user.getId())) {
                tokens.add(device.getDeviceToken());
            }
            Map<String, String> payload = Map.of(
                    "notificationId", notification.getId().toString(),
                    "type", type.name(),
                    "referenceType", referenceType != null ? referenceType : "",
                    "referenceId", referenceId != null ? referenceId.toString() : ""
            );
            for (String token : tokens) {
                pushProvider.sendPush(token, title, body, payload);
            }
        }
        return notification;
    }

    @Transactional
    public void notifyCourseStudents(
            UUID courseId,
            NotificationType type,
            String title,
            String body,
            String referenceType,
            UUID referenceId) {
        List<Enrollment> enrollments = enrollmentRepository.findByCourseId(courseId);
        for (Enrollment enrollment : enrollments) {
            notifyUser(enrollment.getStudent(), type, title, body, referenceType, referenceId);
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> listNotifications(UUID userId, boolean unreadOnly, Pageable pageable) {
        Page<Notification> page = unreadOnly
                ? notificationRepository.findByUserIdAndReadFalse(userId, pageable)
                : notificationRepository.findByUserId(userId, pageable);
        return PageResponse.from(page.map(NotificationResponse::from));
    }

    @Transactional(readOnly = true)
    public long unreadCount(UUID userId) {
        return notificationRepository.countByUserIdAndReadFalse(userId);
    }

    @Transactional
    public NotificationResponse markRead(UUID userId, UUID notificationId) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> ApiException.notFound("Notification not found"));
        if (!notification.getUser().getId().equals(userId)) {
            throw ApiException.forbidden("Cannot modify another user's notification");
        }
        if (!notification.isRead()) {
            notification.setRead(true);
            notification.setReadAt(Instant.now());
            notification = notificationRepository.save(notification);
        }
        return NotificationResponse.from(notification);
    }

    @Transactional
    public int markAllRead(UUID userId) {
        List<Notification> unread = notificationRepository.findByUserIdAndReadFalse(userId);
        Instant now = Instant.now();
        unread.forEach(n -> {
            n.setRead(true);
            n.setReadAt(now);
        });
        notificationRepository.saveAll(unread);
        return unread.size();
    }

    @Transactional
    public void deleteNotification(UUID userId, UUID notificationId) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> ApiException.notFound("Notification not found"));
        if (!notification.getUser().getId().equals(userId)) {
            throw ApiException.forbidden("Cannot delete another user's notification");
        }
        notificationRepository.delete(notification);
    }

    public record NotificationResponse(
            UUID id,
            NotificationType type,
            String title,
            String body,
            String referenceType,
            UUID referenceId,
            boolean read,
            Instant readAt,
            Instant createdAt
    ) {
        public static NotificationResponse from(Notification n) {
            return new NotificationResponse(
                    n.getId(), n.getType(), n.getTitle(), n.getBody(),
                    n.getReferenceType(), n.getReferenceId(), n.isRead(), n.getReadAt(), n.getCreatedAt()
            );
        }
    }
}
