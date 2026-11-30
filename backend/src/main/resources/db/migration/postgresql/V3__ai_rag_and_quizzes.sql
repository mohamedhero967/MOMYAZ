-- Phase 3: pgvector Document Chunks for RAG & AI Quizzes

CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE material_chunks (
    id UUID PRIMARY KEY,
    material_id UUID NOT NULL REFERENCES course_materials(id) ON DELETE CASCADE,
    course_id UUID NOT NULL REFERENCES courses(id) ON DELETE CASCADE,
    chunk_index INTEGER NOT NULL,
    page_or_slide_number INTEGER NOT NULL,
    location_label VARCHAR(64) NOT NULL,
    content TEXT NOT NULL,
    embedding_json TEXT,
    embedding vector(768),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_material_chunks_material_idx UNIQUE (material_id, chunk_index)
);

CREATE INDEX idx_material_chunks_course_id ON material_chunks(course_id);
CREATE INDEX idx_material_chunks_material_id ON material_chunks(material_id);

CREATE TABLE quizzes (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL REFERENCES courses(id) ON DELETE CASCADE,
    created_by_id UUID NOT NULL REFERENCES users(id),
    title VARCHAR(255) NOT NULL,
    description TEXT,
    status VARCHAR(32) NOT NULL CHECK (status IN ('DRAFT', 'PUBLISHED', 'CLOSED')),
    source_material_ids TEXT,
    time_limit_minutes INTEGER,
    published_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_quizzes_course_id ON quizzes(course_id);

CREATE TABLE quiz_questions (
    id UUID PRIMARY KEY,
    quiz_id UUID NOT NULL REFERENCES quizzes(id) ON DELETE CASCADE,
    sort_order INTEGER NOT NULL DEFAULT 0,
    question_type VARCHAR(32) NOT NULL CHECK (question_type IN ('MCQ', 'SHORT_ANSWER')),
    prompt TEXT NOT NULL,
    options_json TEXT,
    correct_option_index INTEGER,
    model_answer TEXT,
    points NUMERIC(10, 2) NOT NULL DEFAULT 1.00,
    source_material_id UUID,
    source_page_or_slide INTEGER,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_quiz_questions_quiz_id ON quiz_questions(quiz_id);

CREATE TABLE quiz_attempts (
    id UUID PRIMARY KEY,
    quiz_id UUID NOT NULL REFERENCES quizzes(id) ON DELETE CASCADE,
    student_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    status VARCHAR(32) NOT NULL CHECK (status IN ('IN_PROGRESS', 'SUBMITTED', 'GRADED')),
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    submitted_at TIMESTAMP WITH TIME ZONE,
    auto_score NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
    manual_score NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
    total_score NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
    max_score NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_quiz_attempts_quiz_student ON quiz_attempts(quiz_id, student_id);

CREATE TABLE quiz_answers (
    id UUID PRIMARY KEY,
    attempt_id UUID NOT NULL REFERENCES quiz_attempts(id) ON DELETE CASCADE,
    question_id UUID NOT NULL REFERENCES quiz_questions(id) ON DELETE CASCADE,
    selected_option_index INTEGER,
    short_answer_text TEXT,
    points_awarded NUMERIC(10, 2),
    instructor_feedback TEXT,
    needs_review BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_quiz_answers_attempt_question UNIQUE (attempt_id, question_id)
);

CREATE INDEX idx_quiz_answers_attempt_id ON quiz_answers(attempt_id);
