-- Phase 4: Live Classes, Chat, Whiteboard, Attendance, Recordings & Summaries

CREATE TABLE live_sessions (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL REFERENCES courses(id) ON DELETE CASCADE,
    host_id UUID NOT NULL REFERENCES users(id),
    title VARCHAR(255) NOT NULL,
    description TEXT,
    room_name VARCHAR(128) NOT NULL UNIQUE,
    scheduled_start_at TIMESTAMP WITH TIME ZONE NOT NULL,
    scheduled_end_at TIMESTAMP WITH TIME ZONE NOT NULL,
    started_at TIMESTAMP WITH TIME ZONE,
    ended_at TIMESTAMP WITH TIME ZONE,
    status VARCHAR(32) NOT NULL CHECK (status IN ('SCHEDULED', 'LIVE', 'ENDED', 'CANCELLED')),
    allow_student_screen_share BOOLEAN NOT NULL DEFAULT FALSE,
    recording_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_live_sessions_course_id ON live_sessions(course_id);

CREATE TABLE live_chat_messages (
    id UUID PRIMARY KEY,
    session_id UUID NOT NULL REFERENCES live_sessions(id) ON DELETE CASCADE,
    sender_id UUID NOT NULL REFERENCES users(id),
    message TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_live_chat_messages_session_id ON live_chat_messages(session_id);

CREATE TABLE whiteboard_events (
    id UUID PRIMARY KEY,
    session_id UUID NOT NULL REFERENCES live_sessions(id) ON DELETE CASCADE,
    author_id UUID NOT NULL REFERENCES users(id),
    event_type VARCHAR(64) NOT NULL,
    payload_json TEXT NOT NULL,
    sequence_number BIGINT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_whiteboard_events_session_seq ON whiteboard_events(session_id, sequence_number);

CREATE TABLE attendance_events (
    id UUID PRIMARY KEY,
    session_id UUID NOT NULL REFERENCES live_sessions(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    event_id VARCHAR(128) NOT NULL UNIQUE,
    event_type VARCHAR(32) NOT NULL CHECK (event_type IN ('JOINED', 'LEFT')),
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL,
    participant_identity VARCHAR(255) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_attendance_events_session_user ON attendance_events(session_id, user_id, occurred_at);

CREATE TABLE attendance_summaries (
    id UUID PRIMARY KEY,
    session_id UUID NOT NULL REFERENCES live_sessions(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    first_joined_at TIMESTAMP WITH TIME ZONE,
    last_left_at TIMESTAMP WITH TIME ZONE,
    total_duration_seconds BIGINT NOT NULL DEFAULT 0,
    join_count INTEGER NOT NULL DEFAULT 0,
    present BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_attendance_summaries_session_user UNIQUE (session_id, user_id)
);

CREATE INDEX idx_attendance_summaries_session_id ON attendance_summaries(session_id);

CREATE TABLE session_recordings (
    id UUID PRIMARY KEY,
    session_id UUID NOT NULL REFERENCES live_sessions(id) ON DELETE CASCADE,
    started_by_id UUID NOT NULL REFERENCES users(id),
    provider_egress_id VARCHAR(128),
    status VARCHAR(32) NOT NULL CHECK (status IN ('RECORDING', 'PROCESSING', 'COMPLETED', 'FAILED')),
    audio_storage_key VARCHAR(500),
    transcript_text TEXT,
    summary_json TEXT,
    error_message TEXT,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    ended_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_session_recordings_session_id ON session_recordings(session_id);
