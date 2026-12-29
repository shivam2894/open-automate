-- Platform-wide SMTP configuration managed by Administrators via the UI.
-- Singleton row (id = 1). Passwords are encrypted at rest using AES-256-GCM.

CREATE TABLE IF NOT EXISTS public.platform_smtp_configuration (
    id INTEGER PRIMARY KEY DEFAULT 1,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    host VARCHAR(255) NOT NULL DEFAULT '',
    port INTEGER NOT NULL DEFAULT 587,
    username VARCHAR(255),
    encrypted_password TEXT,
    smtp_auth BOOLEAN NOT NULL DEFAULT TRUE,
    starttls_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    from_address VARCHAR(255) NOT NULL DEFAULT 'noreply@openautomate.local',
    app_base_url VARCHAR(512) NOT NULL DEFAULT 'https://egov-oam.pune.cdac.in',
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_by VARCHAR(255),
    CONSTRAINT ck_platform_smtp_singleton CHECK (id = 1),
    CONSTRAINT ck_platform_smtp_port CHECK (port >= 1 AND port <= 65535)
);
