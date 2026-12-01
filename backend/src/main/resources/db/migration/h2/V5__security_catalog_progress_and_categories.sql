-- V5: Security token versioning, email verification, session metadata, categories, course metadata, late grading, lesson progress

ALTER TABLE users ADD COLUMN token_version INTEGER NOT NULL DEFAULT 0;
ALTER TABLE users ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN email_verified_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE refresh_tokens ADD COLUMN user_agent VARCHAR(255);
ALTER TABLE refresh_tokens ADD COLUMN ip_address VARCHAR(64);
ALTER TABLE refresh_tokens ADD COLUMN last_used_at TIMESTAMP WITH TIME ZONE;

CREATE TABLE course_categories (
    id UUID PRIMARY KEY,
    slug VARCHAR(64) NOT NULL UNIQUE,
    name VARCHAR(128) NOT NULL,
    description TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

ALTER TABLE courses ADD COLUMN category_id UUID REFERENCES course_categories(id) ON DELETE SET NULL;
ALTER TABLE courses ADD COLUMN thumbnail_url VARCHAR(500);
ALTER TABLE courses ADD COLUMN price_amount NUMERIC(10, 2) NOT NULL DEFAULT 0.00;
ALTER TABLE courses ADD COLUMN currency VARCHAR(8) NOT NULL DEFAULT 'USD';
ALTER TABLE courses ADD COLUMN difficulty VARCHAR(32) NOT NULL DEFAULT 'BEGINNER';
ALTER TABLE courses ADD COLUMN estimated_duration_minutes INTEGER;
ALTER TABLE courses ADD COLUMN learning_objectives TEXT;
ALTER TABLE courses ADD COLUMN prerequisites TEXT;
ALTER TABLE courses ADD COLUMN language VARCHAR(32) NOT NULL DEFAULT 'en';
ALTER TABLE courses ADD COLUMN archived BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE courses ADD COLUMN archived_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE courses ADD COLUMN allow_subscription_access BOOLEAN NOT NULL DEFAULT TRUE;

CREATE INDEX idx_courses_category_id ON courses(category_id);
CREATE INDEX idx_courses_published_archived ON courses(published, archived);

ALTER TABLE enrollments ADD COLUMN source VARCHAR(32) NOT NULL DEFAULT 'MANUAL';
ALTER TABLE enrollments ADD COLUMN payment_id UUID;

ALTER TABLE submissions ADD COLUMN raw_score NUMERIC(10, 2);
ALTER TABLE submissions ADD COLUMN late_penalty_applied_percent INTEGER NOT NULL DEFAULT 0;

CREATE TABLE lesson_progress (
    id UUID PRIMARY KEY,
    student_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    course_id UUID NOT NULL REFERENCES courses(id) ON DELETE CASCADE,
    lesson_id UUID NOT NULL REFERENCES lessons(id) ON DELETE CASCADE,
    completed BOOLEAN NOT NULL DEFAULT FALSE,
    completed_at TIMESTAMP WITH TIME ZONE,
    last_accessed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    video_position_seconds INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_lesson_progress_student_lesson UNIQUE (student_id, lesson_id)
);

CREATE INDEX idx_lesson_progress_student_course ON lesson_progress(student_id, course_id);
CREATE INDEX idx_lesson_progress_course_id ON lesson_progress(course_id);
