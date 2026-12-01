package com.momyaz.video.service;

import com.momyaz.audit.service.AuditLogService;
import com.momyaz.auth.domain.User;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.api.PageResponse;
import com.momyaz.common.config.MomyazProperties;
import com.momyaz.common.storage.FileValidationHelper;
import com.momyaz.course.domain.Course;
import com.momyaz.course.domain.Lesson;
import com.momyaz.course.repository.LessonRepository;
import com.momyaz.course.service.CourseAccessService;
import com.momyaz.course.service.LearningProgressService;
import com.momyaz.video.domain.CourseVideo;
import com.momyaz.video.domain.VideoProgress;
import com.momyaz.video.domain.VideoStatus;
import com.momyaz.video.provider.VideoProvider;
import com.momyaz.video.repository.CourseVideoRepository;
import com.momyaz.video.repository.VideoProgressRepository;
import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class VideoService {

    public static final Set<String> VIDEO_EXTENSIONS = Set.of("mp4", "webm", "mov", "m4v");

    private final CourseVideoRepository videoRepo;
    private final VideoProgressRepository progressRepo;
    private final LessonRepository lessonRepo;
    private final UserRepository userRepo;
    private final CourseAccessService accessService;
    private final LearningProgressService lessonProgressService;
    private final VideoProvider videoProvider;
    private final AuditLogService auditLogService;
    private final MomyazProperties properties;

    public VideoService(
            CourseVideoRepository videoRepo,
            VideoProgressRepository progressRepo,
            LessonRepository lessonRepo,
            UserRepository userRepo,
            CourseAccessService accessService,
            LearningProgressService lessonProgressService,
            VideoProvider videoProvider,
            AuditLogService auditLogService,
            MomyazProperties properties) {
        this.videoRepo = videoRepo;
        this.progressRepo = progressRepo;
        this.lessonRepo = lessonRepo;
        this.userRepo = userRepo;
        this.accessService = accessService;
        this.lessonProgressService = lessonProgressService;
        this.videoProvider = videoProvider;
        this.auditLogService = auditLogService;
        this.properties = properties;
    }

    @Transactional
    public VideoResponse uploadVideo(
            UUID courseId,
            String title,
            String description,
            UUID lessonId,
            Integer durationSeconds,
            MultipartFile file,
            UserPrincipal actor) {
        Course course = accessService.requireCanManageCourse(courseId, actor);
        String filename = FileValidationHelper.validateAndExtractFilename(
                file, properties.getVideo().getMaxVideoSizeBytes(), VIDEO_EXTENSIONS);

        Lesson lesson = null;
        if (lessonId != null) {
            lesson = lessonRepo.findById(lessonId)
                    .orElseThrow(() -> ApiException.notFound("Lesson not found"));
            if (!lesson.getModule().getCourse().getId().equals(courseId)) {
                throw ApiException.badRequest("Lesson does not belong to this course");
            }
        }
        User uploader = userRepo.findById(actor.getId())
                .orElseThrow(() -> ApiException.notFound("User not found"));

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw ApiException.badRequest("Could not read uploaded video file");
        }
        String contentType = file.getContentType() != null && !file.getContentType().isBlank()
                ? file.getContentType() : "video/mp4";
        String storageKey = "courses/" + courseId + "/videos/" + UUID.randomUUID() + "-" + filename;

        String providerVideoId = videoProvider.storeUploadedVideo(storageKey, bytes, contentType);

        CourseVideo video = new CourseVideo();
        video.setCourse(course);
        video.setLesson(lesson);
        video.setUploadedBy(uploader);
        video.setTitle(title != null && !title.isBlank() ? title.trim() : filename);
        video.setDescription(description);
        video.setOriginalFilename(filename);
        video.setContentType(contentType);
        video.setFileSizeBytes(bytes.length);
        video.setDurationSeconds(durationSeconds);
        video.setProviderName(videoProvider.getProviderName());
        video.setProviderVideoId(providerVideoId);
        video.setStorageKey(storageKey);
        video.setStatus(VideoStatus.READY);
        video = videoRepo.save(video);

        auditLogService.record(actor, "UPLOAD_COURSE_VIDEO", "VIDEO", video.getId(),
                Map.of("courseId", courseId.toString(), "filename", filename));
        return VideoResponse.from(video);
    }

    @Transactional(readOnly = true)
    public PageResponse<VideoResponse> listCourseVideos(UUID courseId, UserPrincipal actor, Pageable pageable) {
        accessService.requireCanViewCourse(courseId, actor);
        return PageResponse.from(videoRepo.findByCourseId(courseId, pageable).map(VideoResponse::from));
    }

    @Transactional(readOnly = true)
    public VideoResponse getVideo(UUID videoId, UserPrincipal actor) {
        CourseVideo video = getVideoOrThrow(videoId);
        accessService.requireCanViewCourse(video.getCourse().getId(), actor);
        return VideoResponse.from(video);
    }

    @Transactional(readOnly = true)
    public VideoStatusResponse getVideoStatus(UUID videoId, UserPrincipal actor) {
        CourseVideo video = getVideoOrThrow(videoId);
        accessService.requireCanViewCourse(video.getCourse().getId(), actor);
        return new VideoStatusResponse(video.getId(), video.getStatus(), video.getProviderName(), video.getErrorMessage());
    }

    @Transactional
    public VideoResponse updateVideo(UUID videoId, UpdateVideoRequest req, UserPrincipal actor) {
        CourseVideo video = getVideoOrThrow(videoId);
        accessService.requireCanManageCourse(video.getCourse().getId(), actor);
        if (req.title() != null && !req.title().isBlank()) video.setTitle(req.title().trim());
        if (req.description() != null) video.setDescription(req.description());
        if (req.durationSeconds() != null) video.setDurationSeconds(req.durationSeconds());
        if (req.thumbnailUrl() != null) video.setThumbnailUrl(req.thumbnailUrl());
        if (req.lessonId() != null) {
            Lesson lesson = lessonRepo.findById(req.lessonId())
                    .orElseThrow(() -> ApiException.notFound("Lesson not found"));
            if (!lesson.getModule().getCourse().getId().equals(video.getCourse().getId())) {
                throw ApiException.badRequest("Lesson does not belong to the video's course");
            }
            video.setLesson(lesson);
        }
        return VideoResponse.from(videoRepo.save(video));
    }

    @Transactional
    public void deleteVideo(UUID videoId, UserPrincipal actor) {
        CourseVideo video = getVideoOrThrow(videoId);
        accessService.requireCanManageCourse(video.getCourse().getId(), actor);
        String storageKey = video.getStorageKey();
        String providerId = video.getProviderVideoId();
        videoRepo.delete(video);
        videoProvider.deleteVideo(storageKey, providerId);
        auditLogService.record(actor, "DELETE_COURSE_VIDEO", "VIDEO", videoId,
                Map.of("courseId", video.getCourse().getId().toString()));
    }

    @Transactional(readOnly = true)
    public PlaybackResponse requestPlayback(UUID videoId, UserPrincipal actor) {
        CourseVideo video = getVideoOrThrow(videoId);
        accessService.requireCanViewCourse(video.getCourse().getId(), actor);
        if (video.getStatus() != VideoStatus.READY) {
            throw ApiException.conflict("Video is not ready for playback (status=" + video.getStatus() + ")");
        }
        long ttl = properties.getVideo().getPlaybackTokenTtlSeconds();
        VideoProvider.PlaybackGrant grant = videoProvider.createPlaybackGrant(videoId, actor.getId(), ttl);
        return new PlaybackResponse(
                videoId, grant.playbackUrl(), grant.playbackToken(),
                grant.expiresAt(), video.getContentType(), grant.providerName()
        );
    }

    @Transactional(readOnly = true)
    public StreamPayload streamWithSignedToken(UUID videoId, String token) {
        videoProvider.verifyPlaybackToken(videoId, token);
        CourseVideo video = getVideoOrThrow(videoId);
        if (video.getStatus() != VideoStatus.READY) {
            throw ApiException.conflict("Video is not ready");
        }
        return new StreamPayload(video.getContentType(), videoProvider.readVideoBytes(video.getStorageKey()));
    }

    @Transactional
    public VideoProgressResponse updateVideoProgress(UUID videoId, UpdateVideoProgressRequest req, UserPrincipal actor) {
        CourseVideo video = getVideoOrThrow(videoId);
        accessService.requireCanViewCourse(video.getCourse().getId(), actor);
        if (req.positionSeconds() < 0 || (req.watchedDurationSeconds() != null && req.watchedDurationSeconds() < 0)) {
            throw ApiException.badRequest("Video position and watched duration must be >= 0");
        }
        User student = userRepo.findById(actor.getId())
                .orElseThrow(() -> ApiException.notFound("User not found"));
        Instant now = Instant.now();

        VideoProgress vp = progressRepo.findByStudentIdAndVideoId(actor.getId(), videoId)
                .orElseGet(() -> {
                    VideoProgress fresh = new VideoProgress();
                    fresh.setStudent(student);
                    fresh.setVideo(video);
                    fresh.setCourse(video.getCourse());
                    return fresh;
                });

        vp.setPositionSeconds(req.positionSeconds());
        if (req.watchedDurationSeconds() != null) {
            vp.setWatchedDurationSeconds(Math.max(vp.getWatchedDurationSeconds(), req.watchedDurationSeconds()));
        }
        vp.setLastWatchedAt(now);

        boolean autoComplete = video.getDurationSeconds() != null && video.getDurationSeconds() > 0
                && req.positionSeconds() >= (int) (video.getDurationSeconds() * 0.9);
        if (Boolean.TRUE.equals(req.completed()) || autoComplete) {
            vp.setCompleted(true);
            if (vp.getCompletedAt() == null) {
                vp.setCompletedAt(now);
            }
        }
        vp = progressRepo.save(vp);

        // Sync with linked lesson progress if this video belongs to a lesson.
        if (video.getLesson() != null) {
            lessonProgressService.updateLessonProgress(
                    video.getCourse().getId(), video.getLesson().getId(),
                    vp.isCompleted() ? true : null, req.positionSeconds(), actor);
        }
        return VideoProgressResponse.from(vp);
    }

    @Transactional(readOnly = true)
    public VideoProgressResponse getVideoProgress(UUID videoId, UserPrincipal actor) {
        CourseVideo video = getVideoOrThrow(videoId);
        accessService.requireCanViewCourse(video.getCourse().getId(), actor);
        return progressRepo.findByStudentIdAndVideoId(actor.getId(), videoId)
                .map(VideoProgressResponse::from)
                .orElse(new VideoProgressResponse(videoId, 0, 0, false, null, null));
    }

    private CourseVideo getVideoOrThrow(UUID videoId) {
        return videoRepo.findById(videoId).orElseThrow(() -> ApiException.notFound("Course video not found"));
    }

    public record UpdateVideoRequest(String title, String description, UUID lessonId, Integer durationSeconds, String thumbnailUrl) {}
    public record UpdateVideoProgressRequest(int positionSeconds, Integer watchedDurationSeconds, Boolean completed) {}
    public record StreamPayload(String contentType, byte[] bytes) {}

    public record VideoResponse(
            UUID id,
            UUID courseId,
            UUID lessonId,
            String title,
            String description,
            String originalFilename,
            String contentType,
            long fileSizeBytes,
            Integer durationSeconds,
            String providerName,
            String providerVideoId,
            VideoStatus status,
            String thumbnailUrl,
            Instant createdAt
    ) {
        public static VideoResponse from(CourseVideo v) {
            return new VideoResponse(
                    v.getId(), v.getCourse().getId(),
                    v.getLesson() != null ? v.getLesson().getId() : null,
                    v.getTitle(), v.getDescription(), v.getOriginalFilename(),
                    v.getContentType(), v.getFileSizeBytes(), v.getDurationSeconds(),
                    v.getProviderName(), v.getProviderVideoId(), v.getStatus(),
                    v.getThumbnailUrl(), v.getCreatedAt()
            );
        }
    }

    public record VideoStatusResponse(UUID videoId, VideoStatus status, String providerName, String errorMessage) {}

    public record PlaybackResponse(
            UUID videoId,
            String playbackUrl,
            String playbackToken,
            Instant expiresAt,
            String contentType,
            String providerName
    ) {}

    public record VideoProgressResponse(
            UUID videoId,
            int positionSeconds,
            int watchedDurationSeconds,
            boolean completed,
            Instant completedAt,
            Instant lastWatchedAt
    ) {
        public static VideoProgressResponse from(VideoProgress p) {
            return new VideoProgressResponse(
                    p.getVideo().getId(), p.getPositionSeconds(), p.getWatchedDurationSeconds(),
                    p.isCompleted(), p.getCompletedAt(), p.getLastWatchedAt()
            );
        }
    }
}
