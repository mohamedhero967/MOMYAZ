package com.momyaz.seed;

import com.momyaz.ai.ingestion.MaterialIngestionService;
import com.momyaz.assignment.domain.Assignment;
import com.momyaz.assignment.repository.AssignmentRepository;
import com.momyaz.auth.domain.Role;
import com.momyaz.auth.domain.User;
import com.momyaz.auth.repository.UserRepository;
import com.momyaz.billing.domain.SubscriptionPlan;
import com.momyaz.billing.repository.SubscriptionPlanRepository;
import com.momyaz.common.storage.StorageService;
import com.momyaz.course.domain.*;
import com.momyaz.course.repository.*;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Local development data seeder (enabled only in dev / local-h2 profiles via momyaz.seed.enabled=true).
 */
@Component
@ConditionalOnProperty(name = "momyaz.seed.enabled", havingValue = "true")
public class DevDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevDataSeeder.class);

    private final UserRepository userRepo;
    private final CourseRepository courseRepo;
    private final CourseCategoryRepository categoryRepo;
    private final CourseModuleRepository moduleRepo;
    private final LessonRepository lessonRepo;
    private final EnrollmentRepository enrollmentRepo;
    private final CourseMaterialRepository materialRepo;
    private final AssignmentRepository assignmentRepo;
    private final SubscriptionPlanRepository planRepo;
    private final StorageService storageService;
    private final MaterialIngestionService ingestionService;
    private final PasswordEncoder passwordEncoder;

    public DevDataSeeder(
            UserRepository userRepo,
            CourseRepository courseRepo,
            CourseCategoryRepository categoryRepo,
            CourseModuleRepository moduleRepo,
            LessonRepository lessonRepo,
            EnrollmentRepository enrollmentRepo,
            CourseMaterialRepository materialRepo,
            AssignmentRepository assignmentRepo,
            SubscriptionPlanRepository planRepo,
            StorageService storageService,
            MaterialIngestionService ingestionService,
            PasswordEncoder passwordEncoder) {
        this.userRepo = userRepo;
        this.courseRepo = courseRepo;
        this.categoryRepo = categoryRepo;
        this.moduleRepo = moduleRepo;
        this.lessonRepo = lessonRepo;
        this.enrollmentRepo = enrollmentRepo;
        this.materialRepo = materialRepo;
        this.assignmentRepo = assignmentRepo;
        this.planRepo = planRepo;
        this.storageService = storageService;
        this.ingestionService = ingestionService;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (userRepo.existsByEmailIgnoreCase("admin@momyaz.local")) {
            return;
        }
        log.info("Seeding MOMYAZ local development data...");

        User admin = createUser("admin@momyaz.local", "Admin123!", "MOMYAZ Platform Admin", Role.ADMIN);
        User instructor = createUser("instructor@momyaz.local", "Instructor123!", "Dr. Ahmed Hassan", Role.INSTRUCTOR);
        User student1 = createUser("student1@momyaz.local", "Student123!", "Diaa Eldeen", Role.STUDENT);
        User student2 = createUser("student2@momyaz.local", "Student123!", "Moaz Hassan", Role.STUDENT);

        CourseCategory csCategory = createCategory("computer-science", "Computer Science", "Systems, architecture, and software engineering");
        CourseCategory aiCategory = createCategory("artificial-intelligence", "Artificial Intelligence", "Machine learning, LLMs, and vector retrieval");

        Course cs401 = createCourse("CS401", "Distributed Systems",
                "Fault tolerance, consensus algorithms (Raft, Paxos), and distributed storage.", instructor, csCategory, BigDecimal.ZERO);
        Course ai302 = createCourse("AI302", "Applied Machine Learning",
                "Embeddings, vector retrieval, transformers, and evaluation metrics.", instructor, aiCategory, BigDecimal.ZERO);
        Course cs501 = createCourse("CS501", "Cloud Architecture & Kubernetes",
                "Production cloud-native systems, observability, and scaling.", instructor, csCategory, new BigDecimal("49.99"));

        CourseModule cs501Mod = createModule(cs501, "Module 1: Cloud Foundations", "Containers and orchestration", 1);
        createLesson(cs501Mod, "Lecture 1: Kubernetes Control Plane", "API server, etcd, scheduler, and controllers.", 1);

        createPlan("PRO_MONTHLY", "MOMYAZ Pro Monthly", "Unlimited access to all subscription-eligible courses", new BigDecimal("19.99"), "MONTHLY");
        createPlan("PRO_YEARLY", "MOMYAZ Pro Yearly", "Annual all-access pass with 2 months free", new BigDecimal("199.00"), "YEARLY");

        CourseModule csMod1 = createModule(cs401, "Module 1: Consensus & Replication", "Leader election and log replication", 1);
        Lesson csLesson1 = createLesson(csMod1, "Lecture 1: Raft Consensus Algorithm",
                "Understanding leader election, heartbeats, term numbers, and quorum replication.", 1);

        CourseModule aiMod1 = createModule(ai302, "Module 1: Retrieval-Augmented Generation", "Dense vectors and grounding", 1);
        Lesson aiLesson1 = createLesson(aiMod1, "Lecture 1: Vector Embeddings & Cosine Similarity",
                "Chunking PDFs and slides while preserving citation metadata.", 1);

        enroll(cs401, student1);
        enroll(ai302, student2);

        CourseMaterial csPdf = seedPdfMaterial(cs401, csMod1, csLesson1, instructor,
                "Lecture 1: Raft Consensus Slides", "lecture-01-raft.pdf",
                List.of(
                        "Raft Consensus Algorithm Overview. Raft decomposes consensus into leader election, log replication, and safety. Every server is in one of three states: leader, follower, or candidate.",
                        "Leader Election in Raft. Followers start an election after an election timeout without receiving a heartbeat from the leader. A candidate increments its current term, votes for itself, and requests votes from a majority quorum."
                ));

        CourseMaterial aiPdf = seedPdfMaterial(ai302, aiMod1, aiLesson1, instructor,
                "Lecture 1: RAG Architecture", "lecture-01-rag.pdf",
                List.of(
                        "Retrieval-Augmented Generation grounds language model answers in verified course documents using vector embeddings and cosine similarity search.",
                        "Citation Grounding prevents hallucinations by returning the exact filename and page or slide number for each retrieved chunk."
                ));

        Assignment csAssignment = new Assignment();
        csAssignment.setCourse(cs401);
        csAssignment.setCreatedBy(instructor);
        csAssignment.setTitle("Lab 1: Raft Leader Election Simulator");
        csAssignment.setDescription("Implement election timeouts, RequestVote RPC handling, and majority quorum leader election.");
        csAssignment.setDueAt(Instant.now().plus(14, ChronoUnit.DAYS));
        csAssignment.setMaxScore(BigDecimal.valueOf(100));
        csAssignment.setPublished(true);
        csAssignment.setAllowLateSubmissions(true);
        csAssignment.setLatePenaltyPercent(10);
        csAssignment.setAllowRevisions(true);
        csAssignment.setMaxRevisions(5);
        assignmentRepo.save(csAssignment);

        // Index seeded PDFs so RAG & Quiz generation work immediately.
        ingestionService.indexMaterialNow(csPdf.getId());
        ingestionService.indexMaterialNow(aiPdf.getId());

        log.info("MOMYAZ dev seed completed (admin={}, instructor={}, students=2, courses=2)",
                admin.getEmail(), instructor.getEmail());
    }

    private User createUser(String email, String rawPassword, String fullName, Role role) {
        User u = new User();
        u.setEmail(email);
        u.setPasswordHash(passwordEncoder.encode(rawPassword));
        u.setFullName(fullName);
        u.setRole(role);
        u.setActive(true);
        u.setEmailVerified(true);
        u.setEmailVerifiedAt(Instant.now());
        return userRepo.save(u);
    }

    private CourseCategory createCategory(String slug, String name, String desc) {
        CourseCategory cat = new CourseCategory();
        cat.setSlug(slug);
        cat.setName(name);
        cat.setDescription(desc);
        return categoryRepo.save(cat);
    }

    private SubscriptionPlan createPlan(String code, String name, String desc, BigDecimal price, String interval) {
        SubscriptionPlan p = new SubscriptionPlan();
        p.setCode(code);
        p.setName(name);
        p.setDescription(desc);
        p.setPriceAmount(price);
        p.setCurrency("USD");
        p.setBillingInterval(interval);
        p.setActive(true);
        return planRepo.save(p);
    }

    private Course createCourse(String code, String title, String desc, User instructor, CourseCategory category, BigDecimal price) {
        Course c = new Course();
        c.setCode(code);
        c.setTitle(title);
        c.setDescription(desc);
        c.setInstructor(instructor);
        c.setCategory(category);
        c.setPriceAmount(price);
        c.setCurrency("USD");
        c.setPublished(true);
        return courseRepo.save(c);
    }

    private CourseModule createModule(Course course, String title, String desc, int order) {
        CourseModule m = new CourseModule();
        m.setCourse(course);
        m.setTitle(title);
        m.setDescription(desc);
        m.setSortOrder(order);
        return moduleRepo.save(m);
    }

    private Lesson createLesson(CourseModule module, String title, String content, int order) {
        Lesson l = new Lesson();
        l.setModule(module);
        l.setTitle(title);
        l.setContent(content);
        l.setSortOrder(order);
        return lessonRepo.save(l);
    }

    private void enroll(Course course, User student) {
        Enrollment e = new Enrollment();
        e.setCourse(course);
        e.setStudent(student);
        e.setEnrolledAt(Instant.now());
        enrollmentRepo.save(e);
    }

    private CourseMaterial seedPdfMaterial(
            Course course,
            CourseModule module,
            Lesson lesson,
            User uploader,
            String title,
            String filename,
            List<String> pages) throws IOException {
        byte[] pdfBytes = buildSamplePdf(pages);
        String key = "courses/" + course.getId() + "/materials/" + UUID.randomUUID() + "-" + filename;
        storageService.putObject(key, pdfBytes, "application/pdf");

        CourseMaterial m = new CourseMaterial();
        m.setCourse(course);
        m.setModule(module);
        m.setLesson(lesson);
        m.setUploadedBy(uploader);
        m.setTitle(title);
        m.setOriginalFilename(filename);
        m.setContentType("application/pdf");
        m.setFileSizeBytes(pdfBytes.length);
        m.setStorageKey(key);
        m.setIndexingStatus(IndexingStatus.PENDING);
        return materialRepo.saveAndFlush(m);
    }

    public static byte[] buildSamplePdf(List<String> pages) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (String pageText : pages) {
                PDPage page = new PDPage();
                doc.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.beginText();
                    cs.setFont(font, 12);
                    cs.newLineAtOffset(50, 720);
                    for (String line : wrap(pageText, 75)) {
                        cs.showText(line);
                        cs.newLineAtOffset(0, -18);
                    }
                    cs.endText();
                }
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    private static List<String> wrap(String text, int width) {
        List<String> lines = new java.util.ArrayList<>();
        String[] words = text.split("\\s+");
        StringBuilder current = new StringBuilder();
        for (String w : words) {
            if (current.length() + w.length() + 1 > width && !current.isEmpty()) {
                lines.add(current.toString());
                current.setLength(0);
            }
            if (!current.isEmpty()) current.append(' ');
            current.append(w);
        }
        if (!current.isEmpty()) {
            lines.add(current.toString());
        }
        return lines;
    }
}
