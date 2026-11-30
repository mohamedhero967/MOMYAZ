package com.momyaz.course.service;

import com.momyaz.auth.domain.User;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.auth.security.UserPrincipal;
import com.momyaz.common.api.ApiException;
import com.momyaz.common.api.PageResponse;
import com.momyaz.common.config.MomyazProperties;
import com.momyaz.common.storage.FileValidationHelper;
import com.momyaz.common.storage.StorageService;
import com.momyaz.course.domain.Course;
import com.momyaz.course.domain.CourseMaterial;
import com.momyaz.course.domain.CourseModule;
import com.momyaz.course.domain.IndexingStatus;
import com.momyaz.course.domain.Lesson;
import com.momyaz.course.dto.CourseDtos.MaterialResponse;
import com.momyaz.course.repository.CourseMaterialRepository;
import com.momyaz.course.repository.CourseModuleRepository;
import com.momyaz.course.repository.LessonRepository;
import java.io.IOException;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class MaterialService {

    private final CourseMaterialRepository materialRepository;
    private final CourseModuleRepository moduleRepository;
    private final LessonRepository lessonRepository;
    private final UserRepository userRepository;
    private final CourseAccessService accessService;
    private final StorageService storageService;
    private final MomyazProperties properties;
    private final ApplicationEventPublisher eventPublisher;

    public MaterialService(
            CourseMaterialRepository materialRepository,
            CourseModuleRepository moduleRepository,
            LessonRepository lessonRepository,
            UserRepository userRepository,
            CourseAccessService accessService,
            StorageService storageService,
            MomyazProperties properties,
            ApplicationEventPublisher eventPublisher) {
        this.materialRepository = materialRepository;
        this.moduleRepository = moduleRepository;
        this.lessonRepository = lessonRepository;
        this.userRepository = userRepository;
        this.accessService = accessService;
        this.storageService = storageService;
        this.properties = properties;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(readOnly = true)
    public PageResponse<MaterialResponse> listMaterials(UUID courseId, UserPrincipal principal, Pageable pageable) {
        accessService.requireCanViewCourse(courseId, principal);
        return PageResponse.from(materialRepository.findByCourseId(courseId, pageable).map(MaterialResponse::from));
    }

    @Transactional(readOnly = true)
    public MaterialResponse getMaterial(UUID courseId, UUID materialId, UserPrincipal principal) {
        accessService.requireCanViewCourse(courseId, principal);
        return MaterialResponse.from(findMaterialInCourse(courseId, materialId));
    }

    @Transactional
    public MaterialResponse uploadMaterial(
            UUID courseId,
            String title,
            UUID moduleId,
            UUID lessonId,
            MultipartFile file,
            UserPrincipal principal) {
        Course course = accessService.requireCanManageCourse(courseId, principal);
        String filename = FileValidationHelper.validateAndExtractFilename(
                file, properties.getStorage().getMaxMaterialSizeBytes(), FileValidationHelper.MATERIAL_EXTENSIONS);

        CourseModule module = null;
        if (moduleId != null) {
            module = moduleRepository.findById(moduleId)
                    .orElseThrow(() -> ApiException.notFound("Module not found"));
            if (!module.getCourse().getId().equals(courseId)) {
                throw ApiException.badRequest("Module does not belong to this course");
            }
        }
        Lesson lesson = null;
        if (lessonId != null) {
            lesson = lessonRepository.findById(lessonId)
                    .orElseThrow(() -> ApiException.notFound("Lesson not found"));
            if (!lesson.getModule().getCourse().getId().equals(courseId)) {
                throw ApiException.badRequest("Lesson does not belong to this course");
            }
        }

        User uploader = userRepository.findById(principal.getId())
                .orElseThrow(() -> ApiException.notFound("Uploader not found"));

        byte[] bytes = readBytes(file);
        String contentType = resolveContentType(file, filename);
        String storageKey = "courses/" + courseId + "/materials/" + UUID.randomUUID() + "-" + filename;
        storageService.putObject(storageKey, bytes, contentType);

        CourseMaterial material = new CourseMaterial();
        material.setCourse(course);
        material.setModule(module);
        material.setLesson(lesson);
        material.setUploadedBy(uploader);
        material.setTitle(title != null && !title.isBlank() ? title.trim() : filename);
        material.setOriginalFilename(filename);
        material.setContentType(contentType);
        material.setFileSizeBytes(bytes.length);
        material.setStorageKey(storageKey);
        material.setIndexingStatus(isIndexable(filename) ? IndexingStatus.PENDING : IndexingStatus.UNSUPPORTED);
        material = materialRepository.save(material);

        if (material.getIndexingStatus() == IndexingStatus.PENDING) {
            eventPublisher.publishEvent(new MaterialChangedEvent(material.getId()));
        }
        return MaterialResponse.from(material);
    }

    @Transactional
    public MaterialResponse replaceMaterial(
            UUID courseId,
            UUID materialId,
            String title,
            MultipartFile file,
            UserPrincipal principal) {
        accessService.requireCanManageCourse(courseId, principal);
        CourseMaterial material = findMaterialInCourse(courseId, materialId);
        String filename = FileValidationHelper.validateAndExtractFilename(
                file, properties.getStorage().getMaxMaterialSizeBytes(), FileValidationHelper.MATERIAL_EXTENSIONS);

        byte[] bytes = readBytes(file);
        String contentType = resolveContentType(file, filename);
        String oldKey = material.getStorageKey();
        String newKey = "courses/" + courseId + "/materials/" + UUID.randomUUID() + "-" + filename;
        storageService.putObject(newKey, bytes, contentType);

        if (title != null && !title.isBlank()) {
            material.setTitle(title.trim());
        }
        material.setOriginalFilename(filename);
        material.setContentType(contentType);
        material.setFileSizeBytes(bytes.length);
        material.setStorageKey(newKey);
        material.setIndexingStatus(isIndexable(filename) ? IndexingStatus.PENDING : IndexingStatus.UNSUPPORTED);
        material.setIndexingError(null);
        material.setIndexedAt(null);
        material.setChunkCount(0);
        material = materialRepository.save(material);

        storageService.deleteObject(oldKey);
        eventPublisher.publishEvent(new MaterialChangedEvent(material.getId()));
        return MaterialResponse.from(material);
    }

    @Transactional
    public void deleteMaterial(UUID courseId, UUID materialId, UserPrincipal principal) {
        accessService.requireCanManageCourse(courseId, principal);
        CourseMaterial material = findMaterialInCourse(courseId, materialId);
        String storageKey = material.getStorageKey();
        materialRepository.delete(material);
        storageService.deleteObject(storageKey);
    }

    @Transactional(readOnly = true)
    public DownloadedMaterial downloadMaterial(UUID courseId, UUID materialId, UserPrincipal principal) {
        accessService.requireCanViewCourse(courseId, principal);
        CourseMaterial material = findMaterialInCourse(courseId, materialId);
        byte[] content = storageService.getObject(material.getStorageKey());
        return new DownloadedMaterial(material.getOriginalFilename(), material.getContentType(), content);
    }

    public CourseMaterial findMaterialInCourse(UUID courseId, UUID materialId) {
        CourseMaterial material = materialRepository.findById(materialId)
                .orElseThrow(() -> ApiException.notFound("Course material not found"));
        if (!material.getCourse().getId().equals(courseId)) {
            throw ApiException.notFound("Course material not found in this course");
        }
        return material;
    }

    public static boolean isIndexable(String filename) {
        String ext = FileValidationHelper.extractExtension(filename);
        return "pdf".equals(ext) || "pptx".equals(ext) || "txt".equals(ext) || "md".equals(ext);
    }

    private byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw ApiException.badRequest("Could not read uploaded file");
        }
    }

    private String resolveContentType(MultipartFile file, String filename) {
        if (file.getContentType() != null && !file.getContentType().isBlank()) {
            return file.getContentType();
        }
        return switch (FileValidationHelper.extractExtension(filename)) {
            case "pdf" -> "application/pdf";
            case "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation";
            case "txt", "md" -> "text/plain";
            default -> "application/octet-stream";
        };
    }

    public record DownloadedMaterial(String filename, String contentType, byte[] content) {}
}
