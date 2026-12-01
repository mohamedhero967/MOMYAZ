package com.momyaz.video.controller;

import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.PageRequestFactory;
import com.momyaz.common.api.PageResponse;
import com.momyaz.video.service.VideoService;
import com.momyaz.video.service.VideoService.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Recorded Course Videos", description = "Lesson video upload, processing status, authorized short-lived playback, and student watch progress (separate from LiveKit recordings)")
public class VideoController {

    private final VideoService videoService;

    public VideoController(VideoService videoService) {
        this.videoService = videoService;
    }

    @PostMapping(value = "/courses/{courseId}/videos/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Upload a recorded lesson video (.mp4, .webm, .mov, .m4v)")
    public ResponseEntity<VideoResponse> uploadVideo(
            @PathVariable UUID courseId,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String description,
            @RequestParam(required = false) UUID lessonId,
            @RequestParam(required = false) Integer durationSeconds,
            @RequestPart("file") MultipartFile file,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(videoService.uploadVideo(courseId, title, description, lessonId, durationSeconds, file, principal));
    }

    @GetMapping("/courses/{courseId}/videos")
    @Operation(summary = "List recorded videos in a course")
    public ResponseEntity<PageResponse<VideoResponse>> listCourseVideos(
            @PathVariable UUID courseId,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(videoService.listCourseVideos(
                courseId, principal, PageRequestFactory.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))));
    }

    @GetMapping("/videos/{videoId}")
    @Operation(summary = "Get video metadata")
    public ResponseEntity<VideoResponse> getVideo(
            @PathVariable UUID videoId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(videoService.getVideo(videoId, principal));
    }

    @PatchMapping("/videos/{videoId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Update video metadata or lesson association")
    public ResponseEntity<VideoResponse> updateVideo(
            @PathVariable UUID videoId,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody UpdateVideoRequest request) {
        return ResponseEntity.ok(videoService.updateVideo(videoId, request, principal));
    }

    @DeleteMapping("/videos/{videoId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'INSTRUCTOR')")
    @Operation(summary = "Delete a course video")
    public ResponseEntity<Void> deleteVideo(
            @PathVariable UUID videoId,
            @AuthenticationPrincipal UserPrincipal principal) {
        videoService.deleteVideo(videoId, principal);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/videos/{videoId}/status")
    @Operation(summary = "Get video processing status")
    public ResponseEntity<VideoStatusResponse> getStatus(
            @PathVariable UUID videoId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(videoService.getVideoStatus(videoId, principal));
    }

    @PostMapping("/videos/{videoId}/playback")
    @Operation(summary = "Authorize playback and issue a short-lived signed playback URL/token",
            description = "Verifies active course enrollment or subscription entitlement on every call.")
    public ResponseEntity<PlaybackResponse> authorizePlayback(
            @PathVariable UUID videoId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(videoService.requestPlayback(videoId, principal));
    }

    @GetMapping("/videos/stream/{videoId}")
    @SecurityRequirements
    @Operation(summary = "Stream video bytes using a short-lived signed playback token",
            description = "Authenticated strictly by the short-lived HMAC token issued by POST /api/v1/videos/{videoId}/playback.")
    public ResponseEntity<byte[]> streamVideo(
            @PathVariable UUID videoId,
            @RequestParam("token") String token) {
        StreamPayload payload = videoService.streamWithSignedToken(videoId, token);
        return ResponseEntity.ok()
                .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=60")
                .contentType(MediaType.parseMediaType(payload.contentType()))
                .body(payload.bytes());
    }

    @PatchMapping("/me/videos/{videoId}/progress")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Update student video playback position, watched duration, and completion")
    public ResponseEntity<VideoProgressResponse> updateProgress(
            @PathVariable UUID videoId,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody UpdateVideoProgressRequest request) {
        return ResponseEntity.ok(videoService.updateVideoProgress(videoId, request, principal));
    }

    @GetMapping("/me/videos/{videoId}/progress")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "Get student video resume position and completion status")
    public ResponseEntity<VideoProgressResponse> getProgress(
            @PathVariable UUID videoId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(videoService.getVideoProgress(videoId, principal));
    }
}
