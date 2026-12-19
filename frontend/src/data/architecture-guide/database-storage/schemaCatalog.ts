import type { DatabaseTable, ForeignKeyRelationship } from './databaseStorageTypes';

export const DATABASE_TABLES: readonly DatabaseTable[] = [
  {
    "id": "tbl-users",
    "name": "users",
    "domain": "Identity & Security",
    "owningModule": "backend",
    "purpose": "PostgreSQL table users in Identity & Security domain (mapped to UserEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 31,
      "end": 46
    },
    "entityClass": "UserEntity",
    "repositoryInterface": "UserJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "id",
        "dataType": "UUID",
        "nullable": false,
        "defaultValue": "gen_random_uuid()",
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "email",
        "dataType": "VARCHAR(255)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "full_name",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "password_hash",
        "dataType": "VARCHAR(255)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'ACTIVE'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "session_revocation_epoch",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "failed_login_attempts",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "locked_until",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "must_change_password",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "FALSE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "last_login_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "updated_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "last_failed_login_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT uk_users_email UNIQUE (email)",
      "CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE', 'SUSPENDED', 'DEACTIVATED'))"
    ],
    "indexes": [],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-user_platform_roles",
    "name": "user_platform_roles",
    "domain": "Identity & Security",
    "owningModule": "backend",
    "purpose": "PostgreSQL table user_platform_roles in Identity & Security domain (mapped to UserPlatformRoleEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 48,
      "end": 54
    },
    "entityClass": "UserPlatformRoleEntity",
    "repositoryInterface": "UserPlatformRoleJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "user_id",
        "dataType": "UUID",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "role",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "assigned_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "PRIMARY KEY (user_id, role)",
      "CONSTRAINT ck_user_platform_roles_role CHECK (role IN ('ROLE_DEV_ADMIN', 'ROLE_ADMIN', 'ROLE_USER'))"
    ],
    "indexes": [
      {
        "name": "uk_single_active_dev_admin",
        "columns": "role",
        "unique": true,
        "method": "btree",
        "partialCondition": "role = 'ROLE_DEV_ADMIN'"
      }
    ],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-platform_bootstrap_state",
    "name": "platform_bootstrap_state",
    "domain": "Identity & Security",
    "owningModule": "backend",
    "purpose": "PostgreSQL table platform_bootstrap_state in Identity & Security domain (mapped to PlatformBootstrapStateEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 60,
      "end": 73
    },
    "entityClass": "PlatformBootstrapStateEntity",
    "repositoryInterface": "PlatformBootstrapStateJpaRepository",
    "jdbcServices": [
      "PlatformBootstrapStateService"
    ],
    "columns": [
      {
        "name": "id",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'GLOBAL_PLATFORM_STATE'",
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "is_bootstrapped",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "FALSE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "dev_admin_user_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "bootstrap_token_hash",
        "dataType": "VARCHAR(255)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "token_status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'UNPROVISIONED'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "token_issued_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "bootstrapped_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "client_ip",
        "dataType": "VARCHAR(45)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "user_agent",
        "dataType": "VARCHAR(512)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT ck_platform_bootstrap_singleton CHECK (id = 'GLOBAL_PLATFORM_STATE')",
      "CONSTRAINT ck_platform_bootstrap_token_status CHECK (token_status IN ('UNPROVISIONED', 'ISSUED', 'CONSUMED', 'REVOKED'))"
    ],
    "indexes": [],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-dev_admin_transfer_history",
    "name": "dev_admin_transfer_history",
    "domain": "Identity & Security",
    "owningModule": "backend",
    "purpose": "PostgreSQL table dev_admin_transfer_history in Identity & Security domain (mapped to DevAdminTransferHistoryEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 79,
      "end": 94
    },
    "entityClass": "DevAdminTransferHistoryEntity",
    "repositoryInterface": "DevAdminTransferHistoryJpaRepository",
    "jdbcServices": [
      "DevAdminTransferService"
    ],
    "columns": [
      {
        "name": "id",
        "dataType": "UUID",
        "nullable": false,
        "defaultValue": "gen_random_uuid()",
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "prior_dev_admin_id",
        "dataType": "UUID",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "new_dev_admin_id",
        "dataType": "UUID",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "initiated_by",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "operator_id",
        "dataType": "VARCHAR(128)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "transfer_type",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'USER_INITIATED'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "reason",
        "dataType": "TEXT",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "client_ip",
        "dataType": "VARCHAR(45)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT ck_dev_admin_transfer_type CHECK (transfer_type IN ('USER_INITIATED', 'EMERGENCY_CLI_RECOVERY'))",
      "CONSTRAINT ck_dev_admin_transfer_initiator CHECK ( (transfer_type = 'USER_INITIATED' AND initiated_by IS NOT NULL) OR (transfer_type = 'EMERGENCY_CLI_RECOVERY' AND operator_id IS NOT NULL) )"
    ],
    "indexes": [],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-projects",
    "name": "projects",
    "domain": "Projects, Suites & Datasets",
    "owningModule": "backend",
    "purpose": "PostgreSQL table projects in Projects, Suites & Datasets domain (mapped to ProjectEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 329,
      "end": 341
    },
    "entityClass": "ProjectEntity",
    "repositoryInterface": "ProjectJpaRepository",
    "jdbcServices": [
      "ProjectRegistryService"
    ],
    "columns": [
      {
        "name": "id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "name",
        "dataType": "VARCHAR(255)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "description",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "owner_id",
        "dataType": "UUID",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "default_branch",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": "'main'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "project_type",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'WEB'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "filesystem_path",
        "dataType": "VARCHAR(1024)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_by",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "updated_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT uk_projects_name UNIQUE (name)"
    ],
    "indexes": [],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-project_memberships",
    "name": "project_memberships",
    "domain": "Projects, Suites & Datasets",
    "owningModule": "backend",
    "purpose": "PostgreSQL table project_memberships in Projects, Suites & Datasets domain (mapped to ProjectMembershipEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 343,
      "end": 353
    },
    "entityClass": "ProjectMembershipEntity",
    "repositoryInterface": "ProjectMembershipJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "id",
        "dataType": "UUID",
        "nullable": false,
        "defaultValue": "gen_random_uuid()",
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "project_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "projects(id)",
        "isUnique": false
      },
      {
        "name": "user_id",
        "dataType": "UUID",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "role",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'VIEWER'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "assigned_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "updated_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT uq_project_user_membership UNIQUE (project_id, user_id)",
      "CONSTRAINT ck_project_memberships_role CHECK (role IN ('OWNER', 'MAINTAINER', 'VIEWER'))"
    ],
    "indexes": [
      {
        "name": "uq_project_single_owner",
        "columns": "project_id",
        "unique": true,
        "method": "btree",
        "partialCondition": "role = 'OWNER'"
      }
    ],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-project_git_credentials",
    "name": "project_git_credentials",
    "domain": "Projects, Suites & Datasets",
    "owningModule": "backend",
    "purpose": "PostgreSQL table project_git_credentials in Projects, Suites & Datasets domain (mapped to ProjectGitCredentialEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 355,
      "end": 370
    },
    "entityClass": "ProjectGitCredentialEntity",
    "repositoryInterface": "ProjectGitCredentialJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "project_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": true,
        "foreignKeyTarget": "projects(id)",
        "isUnique": false
      },
      {
        "name": "id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": "gen_random_uuid()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "remote_name",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": "'origin'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "remote_url",
        "dataType": "VARCHAR(1024)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "auth_type",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'TOKEN'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "encrypted_username",
        "dataType": "VARCHAR(1024)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "encrypted_token",
        "dataType": "TEXT",
        "nullable": false,
        "defaultValue": "''",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "encrypted_token_or_key",
        "dataType": "BYTEA",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "iv",
        "dataType": "BYTEA",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "username_preview",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "token_preview",
        "dataType": "VARCHAR(32)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "updated_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT ck_project_git_auth_type CHECK (auth_type IN ('TOKEN', 'BASIC', 'SSH_KEY'))"
    ],
    "indexes": [],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-service_accounts",
    "name": "service_accounts",
    "domain": "Identity & Security",
    "owningModule": "backend",
    "purpose": "PostgreSQL table service_accounts in Identity & Security domain (mapped to ServiceAccountEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 372,
      "end": 384
    },
    "entityClass": "ServiceAccountEntity",
    "repositoryInterface": "ServiceAccountJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "id",
        "dataType": "UUID",
        "nullable": false,
        "defaultValue": "gen_random_uuid()",
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "project_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "projects(id)",
        "isUnique": false
      },
      {
        "name": "name",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "description",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "client_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": "''",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "role",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'MAINTAINER'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'ACTIVE'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_by_user_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "updated_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT ck_service_accounts_status CHECK (status IN ('ACTIVE', 'REVOKED'))"
    ],
    "indexes": [],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-api_tokens",
    "name": "api_tokens",
    "domain": "Identity & Security",
    "owningModule": "backend",
    "purpose": "PostgreSQL table api_tokens in Identity & Security domain (mapped to ApiTokenEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 386,
      "end": 407
    },
    "entityClass": "ApiTokenEntity",
    "repositoryInterface": "ApiTokenJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "id",
        "dataType": "UUID",
        "nullable": false,
        "defaultValue": "gen_random_uuid()",
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "user_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "service_account_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "service_accounts(id)",
        "isUnique": false
      },
      {
        "name": "name",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "token_hash",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "prefix",
        "dataType": "VARCHAR(16)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "token_type",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'PERSONAL_ACCESS'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "scopes",
        "dataType": "VARCHAR(512)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "expires_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "last_used_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "revoked_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "revoked_by_user_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "rotation_successor_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "api_tokens(id)",
        "isUnique": false
      },
      {
        "name": "created_by_user_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT uk_api_tokens_hash UNIQUE (token_hash)",
      "CONSTRAINT ck_api_tokens_owner CHECK ( (user_id IS NOT NULL AND service_account_id IS NULL) OR (user_id IS NULL AND service_account_id IS NOT NULL) )"
    ],
    "indexes": [],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-security_audit_events",
    "name": "security_audit_events",
    "domain": "Identity & Security",
    "owningModule": "backend",
    "purpose": "PostgreSQL table security_audit_events in Identity & Security domain (mapped to SecurityAuditEventEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 409,
      "end": 424
    },
    "entityClass": "SecurityAuditEventEntity",
    "repositoryInterface": "SecurityAuditEventJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "id",
        "dataType": "UUID",
        "nullable": false,
        "defaultValue": "gen_random_uuid()",
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "event_type",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "actor_user_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "actor_username",
        "dataType": "VARCHAR(255)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "target_resource",
        "dataType": "VARCHAR(255)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "target_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "client_ip",
        "dataType": "VARCHAR(45)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "user_agent",
        "dataType": "VARCHAR(512)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "description",
        "dataType": "TEXT",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "metadata",
        "dataType": "JSONB",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT ck_security_audit_client_ip CHECK ( actor_username LIKE 'system:%' OR client_ip IS NOT NULL )"
    ],
    "indexes": [
      {
        "name": "idx_security_audit_events_created",
        "columns": "created_at DESC",
        "unique": false,
        "method": "btree"
      },
      {
        "name": "idx_security_audit_events_actor",
        "columns": "actor_user_id, created_at DESC",
        "unique": false,
        "method": "btree"
      }
    ],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-project_concurrency_quotas",
    "name": "project_concurrency_quotas",
    "domain": "Projects, Suites & Datasets",
    "owningModule": "backend",
    "purpose": "PostgreSQL table project_concurrency_quotas in Projects, Suites & Datasets domain (mapped to ProjectConcurrencyQuotaEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 453,
      "end": 459
    },
    "entityClass": "ProjectConcurrencyQuotaEntity",
    "repositoryInterface": "ProjectConcurrencyQuotaJpaRepository",
    "jdbcServices": [
      "ConcurrencyReservationService"
    ],
    "columns": [
      {
        "name": "project_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": true,
        "foreignKeyTarget": "projects(id)",
        "isUnique": false
      },
      {
        "name": "max_concurrent_executions",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "4",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "allocated_executions",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "updated_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT ck_quota_allocation_limit CHECK (allocated_executions <= max_concurrent_executions)"
    ],
    "indexes": [],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-suite_executions",
    "name": "suite_executions",
    "domain": "Projects, Suites & Datasets",
    "owningModule": "backend",
    "purpose": "PostgreSQL table suite_executions in Projects, Suites & Datasets domain (mapped to SuiteExecutionEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 465,
      "end": 519
    },
    "entityClass": "SuiteExecutionEntity",
    "repositoryInterface": "SuiteExecutionJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "project_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "projects(id)",
        "isUnique": false
      },
      {
        "name": "suite_id",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "suite_name",
        "dataType": "VARCHAR(255)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "execution_mode",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'ISOLATED'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "browser_mode",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'ISOLATED'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "failure_policy",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'CONTINUE_ON_FAILURE'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "parallel_workers",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "git_commit_sha",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'QUEUED'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "total_test_cases",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "passed_test_cases",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "passed_count",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "failed_test_cases",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "failed_count",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "error_test_cases",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "skipped_test_cases",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "not_run_count",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "current_test_case_index",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "current_test_case_name",
        "dataType": "VARCHAR(255)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "current_test_case_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "stop_reason",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "failure_summary",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "screenshot_on_failure",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "TRUE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "screenshot_before_step",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "FALSE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "screenshot_after_step",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "FALSE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "full_page_screenshot",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "FALSE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "trace_mode",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'ON_FAILURE'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "record_video",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "FALSE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "capture_console_logs",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "FALSE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "start_time",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "end_time",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "duration_ms",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "triggered_by",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "triggered_by_user_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "cancellation_requested_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "cancelled_by_user_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "cancellation_reason",
        "dataType": "VARCHAR(255)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "cleanup_status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'CLEAN'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "dataset_path",
        "dataType": "VARCHAR(1024)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "dataset_sha256",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "schedule_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "trigger_idempotency_key",
        "dataType": "VARCHAR(128)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": true
      },
      {
        "name": "claimed_by_worker",
        "dataType": "VARCHAR(128)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "claim_expires_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "claim_generation",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "last_heartbeat_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT uq_suite_executions_id_project UNIQUE (id, project_id)",
      "CONSTRAINT ck_suite_executions_status CHECK ( status IN ('QUEUED', 'RUNNING', 'PASSED', 'FAILED', 'ERROR', 'CANCEL_PENDING', 'CANCELLED') )",
      "CONSTRAINT ck_suite_executions_policy CHECK (failure_policy IN ('CONTINUE_ON_FAILURE', 'STOP_ON_FAILURE'))"
    ],
    "indexes": [
      {
        "name": "idx_suite_executions_project_time",
        "columns": "project_id, created_at DESC",
        "unique": false,
        "method": "btree"
      }
    ],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-suite_schedules",
    "name": "suite_schedules",
    "domain": "Projects, Suites & Datasets",
    "owningModule": "backend",
    "purpose": "PostgreSQL table suite_schedules in Projects, Suites & Datasets domain (mapped to SuiteScheduleEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 523,
      "end": 551
    },
    "entityClass": "SuiteScheduleEntity",
    "repositoryInterface": "SuiteScheduleJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "project_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "projects(id)",
        "isUnique": false
      },
      {
        "name": "suite_id",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "name",
        "dataType": "VARCHAR(255)",
        "nullable": false,
        "defaultValue": "'Default Schedule'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "description",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "cron_expression",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "time_zone",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": "'UTC'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "timezone",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": "'UTC'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "enabled",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "TRUE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "parallel_workers",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "headless",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "TRUE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "browser_mode",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'ISOLATED'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "failure_policy",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'CONTINUE_ON_FAILURE'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "git_revision",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "misfire_policy",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'FIRE_ONCE'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "trigger_lock_until",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "target_browser",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'CHROMIUM'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_by_user_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "service_account_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "service_accounts(id)",
        "isUnique": false
      },
      {
        "name": "last_run_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "last_run_status",
        "dataType": "VARCHAR(32)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "next_run_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "next_fire_time",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "last_fired_time",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "updated_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT uk_suite_schedules_suite UNIQUE (project_id, suite_id)"
    ],
    "indexes": [],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-executions",
    "name": "executions",
    "domain": "Execution, Grid & Telemetry",
    "owningModule": "backend (shared with worker via API)",
    "purpose": "PostgreSQL table executions in Execution, Grid & Telemetry domain (mapped to ExecutionEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 553,
      "end": 606
    },
    "entityClass": "ExecutionEntity",
    "repositoryInterface": "ExecutionJpaRepository",
    "jdbcServices": [
      "ExecutionService"
    ],
    "columns": [
      {
        "name": "id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "project_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "projects(id)",
        "isUnique": false
      },
      {
        "name": "test_case_id",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "test_case_name",
        "dataType": "VARCHAR(255)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "suite_execution_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "parent_execution_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "executions(id)",
        "isUnique": false
      },
      {
        "name": "git_commit_sha",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'QUEUED'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "start_time",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "end_time",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "duration_ms",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "total_steps",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "failed_step_index",
        "dataType": "INT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "failed_invocation_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "error_message",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "failure_category",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "failure_target_object_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "failure_target_object_name",
        "dataType": "VARCHAR(255)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "screenshot_on_failure",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "TRUE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "screenshot_before_step",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "FALSE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "screenshot_after_step",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "FALSE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "full_page_screenshot",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "FALSE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "trace_mode",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'ON_FAILURE'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "record_video",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "FALSE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "capture_console_logs",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "FALSE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "trace_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "json_report_path",
        "dataType": "VARCHAR(512)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "html_report_path",
        "dataType": "VARCHAR(512)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "triggered_by",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "triggered_by_user_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "cancellation_requested_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "cancelled_by_user_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "cancellation_reason",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "claimed_by_worker",
        "dataType": "VARCHAR(128)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "worker_incarnation_id",
        "dataType": "VARCHAR(36)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "claim_generation",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "claim_expires_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "last_heartbeat_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "current_assignment_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "data_iteration_index",
        "dataType": "INT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "total_iterations",
        "dataType": "INT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "iteration_data_summary",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "dataset_path",
        "dataType": "VARCHAR(512)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "dataset_sha256",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "cleanup_status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'CLEAN'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "pause_instruction",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "pause_variable_name",
        "dataType": "VARCHAR(128)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "pause_expires_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "pause_step_index",
        "dataType": "INTEGER",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "resume_artifact_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "resumed_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT uq_executions_id_project UNIQUE (id, project_id)",
      "CONSTRAINT fk_executions_suite_project FOREIGN KEY (suite_execution_id, project_id) REFERENCES suite_executions (id, project_id) ON DELETE SET NULL (suite_execution_id)",
      "CONSTRAINT ck_executions_status CHECK ( status IN ('QUEUED', 'DISPATCHED', 'RUNNING', 'WAITING_FOR_USER', 'PASSED', 'FAILED', 'ERROR', 'CANCEL_PENDING', 'CANCELLED', 'SKIPPED') )"
    ],
    "indexes": [
      {
        "name": "idx_executions_project_time",
        "columns": "project_id, created_at DESC",
        "unique": false,
        "method": "btree"
      },
      {
        "name": "idx_executions_suite",
        "columns": "suite_execution_id",
        "unique": false,
        "method": "btree",
        "partialCondition": "suite_execution_id IS NOT NULL"
      },
      {
        "name": "idx_executions_status",
        "columns": "status",
        "unique": false,
        "method": "btree",
        "partialCondition": "status IN ('QUEUED', 'DISPATCHED', 'RUNNING', 'CANCEL_PENDING')"
      },
      {
        "name": "idx_executions_parent_iteration",
        "columns": "suite_execution_id, data_iteration_index",
        "unique": false,
        "method": "btree"
      },
      {
        "name": "idx_executions_parent_id",
        "columns": "parent_execution_id",
        "unique": false,
        "method": "btree",
        "partialCondition": "parent_execution_id IS NOT NULL"
      },
      {
        "name": "idx_executions_parent_iteration",
        "columns": "suite_execution_id, data_iteration_index",
        "unique": false,
        "method": "btree"
      },
      {
        "name": "idx_executions_parent_id",
        "columns": "parent_execution_id",
        "unique": false,
        "method": "btree"
      }
    ],
    "relatedStage4Sub": "database",
    "relatedStage4ItemId": "db-execution-creation",
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-suite_test_case_executions",
    "name": "suite_test_case_executions",
    "domain": "Projects, Suites & Datasets",
    "owningModule": "backend",
    "purpose": "PostgreSQL table suite_test_case_executions in Projects, Suites & Datasets domain (mapped to SuiteTestCaseExecutionEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 614,
      "end": 639
    },
    "entityClass": "SuiteTestCaseExecutionEntity",
    "repositoryInterface": "SuiteTestCaseExecutionJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "suite_execution_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "project_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "projects(id)",
        "isUnique": false
      },
      {
        "name": "run_order",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "test_case_id",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "test_case_name",
        "dataType": "VARCHAR(255)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "execution_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'QUEUED'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "duration_ms",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "error_message",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "iteration_index",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "total_iterations",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "iteration_data_summary",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "dataset_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "dataset_snapshot_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "mapping_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "resolved_mapping",
        "dataType": "JSONB",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT fk_suite_cases_suite_project FOREIGN KEY (suite_execution_id, project_id) REFERENCES suite_executions (id, project_id) ON DELETE CASCADE",
      "CONSTRAINT fk_suite_cases_execution_project FOREIGN KEY (execution_id, project_id) REFERENCES executions (id, project_id) ON DELETE SET NULL (execution_id)",
      "CONSTRAINT ck_suite_test_case_executions_status CHECK ( status IN ('QUEUED', 'RUNNING', 'PASSED', 'FAILED', 'ERROR', 'NOT_RUN', 'CANCEL_PENDING', 'CANCELLED') )"
    ],
    "indexes": [
      {
        "name": "idx_suite_test_case_executions_suite",
        "columns": "suite_execution_id, run_order ASC",
        "unique": false,
        "method": "btree"
      }
    ],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-execution_workers",
    "name": "execution_workers",
    "domain": "Execution, Grid & Telemetry",
    "owningModule": "backend (shared with worker via API)",
    "purpose": "PostgreSQL table execution_workers in Execution, Grid & Telemetry domain (mapped to ExecutionWorkerEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 647,
      "end": 674
    },
    "entityClass": "ExecutionWorkerEntity",
    "repositoryInterface": "ExecutionWorkerJpaRepository",
    "jdbcServices": [
      "StaleDrainingWorkerSweeperTask"
    ],
    "columns": [
      {
        "name": "worker_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "worker_incarnation_id",
        "dataType": "VARCHAR(36)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "hostname",
        "dataType": "VARCHAR(255)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "ip_address",
        "dataType": "VARCHAR(45)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "os",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "os_version",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "architecture",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "cpu_cores",
        "dataType": "INTEGER",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "memory_mb",
        "dataType": "INTEGER",
        "nullable": false,
        "defaultValue": "1024",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "max_concurrency",
        "dataType": "INTEGER",
        "nullable": false,
        "defaultValue": "2",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "active_concurrency",
        "dataType": "INTEGER",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "session_token_hash",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "session_token_expires_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "labels",
        "dataType": "JSONB",
        "nullable": false,
        "defaultValue": "'[]'::jsonb",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "is_fenced",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "FALSE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "registered_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "last_heartbeat_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "drained_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "terminated_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "metadata",
        "dataType": "JSONB",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "updated_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "drain_started_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "PRIMARY KEY (worker_id, worker_incarnation_id)",
      "CONSTRAINT ck_execution_workers_status CHECK ( status IN ('REGISTERED', 'ONLINE', 'BUSY', 'DRAINING', 'OFFLINE', 'TERMINATED') )",
      "CONSTRAINT ck_workers_concurrency CHECK (active_concurrency >= 0 AND active_concurrency <= max_concurrency)"
    ],
    "indexes": [
      {
        "name": "idx_execution_workers_status",
        "columns": "status, last_heartbeat_at",
        "unique": false,
        "method": "btree"
      },
      {
        "name": "idx_execution_workers_draining_deadline",
        "columns": "status, drain_started_at",
        "unique": false,
        "method": "btree",
        "partialCondition": "status = 'DRAINING'"
      }
    ],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-execution_worker_capabilities",
    "name": "execution_worker_capabilities",
    "domain": "Execution, Grid & Telemetry",
    "owningModule": "backend (shared with worker via API)",
    "purpose": "PostgreSQL table execution_worker_capabilities in Execution, Grid & Telemetry domain (mapped to WorkerCapabilityEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 678,
      "end": 693
    },
    "entityClass": "WorkerCapabilityEntity",
    "repositoryInterface": "WorkerCapabilityJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "worker_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "worker_incarnation_id",
        "dataType": "VARCHAR(36)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "browser_engine",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "browser_channel",
        "dataType": "VARCHAR(32)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "browser_version",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "playwright_revision",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "supports_headless",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "TRUE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "supports_headed",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "FALSE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "executable_path",
        "dataType": "VARCHAR(512)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "detected_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT fk_worker_capabilities_worker FOREIGN KEY (worker_id, worker_incarnation_id) REFERENCES execution_workers (worker_id, worker_incarnation_id) ON DELETE CASCADE",
      "CONSTRAINT uq_worker_capability UNIQUE (worker_id, worker_incarnation_id, browser_engine, browser_channel)"
    ],
    "indexes": [
      {
        "name": "idx_worker_capabilities_engine",
        "columns": "browser_engine, browser_channel",
        "unique": false,
        "method": "btree"
      }
    ],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-execution_worker_assignments",
    "name": "execution_worker_assignments",
    "domain": "Execution, Grid & Telemetry",
    "owningModule": "backend (shared with worker via API)",
    "purpose": "PostgreSQL table execution_worker_assignments in Execution, Grid & Telemetry domain (mapped to ExecutionWorkerAssignmentEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 697,
      "end": 721
    },
    "entityClass": "ExecutionWorkerAssignmentEntity",
    "repositoryInterface": "ExecutionWorkerAssignmentJpaRepository",
    "jdbcServices": [
      "StaleExecutionAssignmentSweeperTask"
    ],
    "columns": [
      {
        "name": "assignment_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "execution_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "executions(id)",
        "isUnique": false
      },
      {
        "name": "worker_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "worker_incarnation_id",
        "dataType": "VARCHAR(36)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "claim_generation",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "attempt_number",
        "dataType": "INTEGER",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'ASSIGNED'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "assigned_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "acknowledged_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "started_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "completed_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "last_heartbeat_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "upload_token_hash",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "upload_token_expires_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "upload_token_revoked",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "FALSE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "error_summary",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT fk_worker_assignments_worker FOREIGN KEY (worker_id, worker_incarnation_id) REFERENCES execution_workers (worker_id, worker_incarnation_id) ON DELETE RESTRICT",
      "CONSTRAINT ck_execution_worker_assignments_status CHECK ( status IN ('ASSIGNED', 'RUNNING', 'COMPLETED', 'FAILED', 'FENCED', 'CANCELLED') )",
      "CONSTRAINT uq_worker_assignments_fencing UNIQUE (assignment_id, execution_id, worker_id, worker_incarnation_id, claim_generation)",
      "CONSTRAINT uq_worker_assignments_triple UNIQUE (assignment_id, execution_id, worker_incarnation_id, claim_generation)"
    ],
    "indexes": [
      {
        "name": "idx_worker_assignments_worker",
        "columns": "worker_id, status",
        "unique": false,
        "method": "btree"
      },
      {
        "name": "idx_worker_assignments_exec",
        "columns": "execution_id, claim_generation",
        "unique": false,
        "method": "btree"
      },
      {
        "name": "idx_worker_assignments_exec_status",
        "columns": "execution_id, status",
        "unique": false,
        "method": "btree"
      },
      {
        "name": "idx_worker_assignments_status_heartbeat",
        "columns": "status, last_heartbeat_at",
        "unique": false,
        "method": "btree"
      }
    ],
    "relatedStage4Sub": "database",
    "relatedStage4ItemId": "db-lease-fencing",
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-execution_dispatch_queue",
    "name": "execution_dispatch_queue",
    "domain": "Execution, Grid & Telemetry",
    "owningModule": "backend (shared with worker via API)",
    "purpose": "PostgreSQL table execution_dispatch_queue in Execution, Grid & Telemetry domain (mapped to ExecutionDispatchQueueEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 723,
      "end": 743
    },
    "entityClass": "ExecutionDispatchQueueEntity",
    "repositoryInterface": "ExecutionDispatchQueueJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "queue_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "execution_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "executions(id)",
        "isUnique": false
      },
      {
        "name": "suite_execution_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "project_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "projects(id)",
        "isUnique": false
      },
      {
        "name": "priority",
        "dataType": "INTEGER",
        "nullable": false,
        "defaultValue": "100",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "required_browser_engine",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'CHROMIUM'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "required_browser_channel",
        "dataType": "VARCHAR(32)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "required_browser_version",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "required_labels",
        "dataType": "JSONB",
        "nullable": true,
        "defaultValue": "'[]'::jsonb",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "payload",
        "dataType": "JSONB",
        "nullable": false,
        "defaultValue": "'{}'::jsonb",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'QUEUED'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "attempts",
        "dataType": "INTEGER",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "max_attempts",
        "dataType": "INTEGER",
        "nullable": false,
        "defaultValue": "3",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "enqueued_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "next_visible_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "assigned_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "assigned_worker_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "assigned_worker_incarnation_id",
        "dataType": "VARCHAR(36)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT uq_dispatch_queue_execution UNIQUE (execution_id)"
    ],
    "indexes": [
      {
        "name": "idx_dispatch_queue_pending",
        "columns": "priority ASC, next_visible_at ASC",
        "unique": false,
        "method": "btree",
        "partialCondition": "status = 'QUEUED'"
      },
      {
        "name": "idx_dispatch_queue_status_worker",
        "columns": "status, assigned_worker_id",
        "unique": false,
        "method": "btree"
      },
      {
        "name": "idx_dispatch_queue_pending_retry",
        "columns": "priority ASC, next_visible_at ASC",
        "unique": false,
        "method": "btree",
        "partialCondition": "status IN ('QUEUED', 'RETRY_PENDING')"
      }
    ],
    "relatedStage4Sub": "database",
    "relatedStage4ItemId": "db-grid-claim",
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-concurrency_reservations",
    "name": "concurrency_reservations",
    "domain": "Execution, Grid & Telemetry",
    "owningModule": "backend (shared with worker via API)",
    "purpose": "PostgreSQL table concurrency_reservations in Execution, Grid & Telemetry domain (mapped to ConcurrencyReservationEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 759,
      "end": 791
    },
    "entityClass": "ConcurrencyReservationEntity",
    "repositoryInterface": "ConcurrencyReservationJpaRepository",
    "jdbcServices": [
      "ConcurrencyReservationService"
    ],
    "columns": [
      {
        "name": "id",
        "dataType": "UUID",
        "nullable": false,
        "defaultValue": "gen_random_uuid()",
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "project_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "projects(id)",
        "isUnique": false
      },
      {
        "name": "suite_execution_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "execution_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "worker_assignment_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'ACTIVE'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "claim_generation",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "worker_incarnation_id",
        "dataType": "VARCHAR(36)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "release_reason",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "allocated_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "released_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT fk_reservations_suite_project FOREIGN KEY (suite_execution_id, project_id) REFERENCES suite_executions (id, project_id) ON DELETE SET NULL (suite_execution_id)",
      "CONSTRAINT fk_reservations_execution_project FOREIGN KEY (execution_id, project_id) REFERENCES executions (id, project_id) ON DELETE CASCADE",
      "CONSTRAINT fk_reservations_assignment_tuple FOREIGN KEY (worker_assignment_id, execution_id, worker_incarnation_id, claim_generation) REFERENCES execution_worker_assignments (assignment_id, execution_id, worker_incarnation_id, claim_generation) ON DELETE SET NULL (worker_assignment_id, worker_incarnation_id)",
      "CONSTRAINT uq_concurrency_reservations_execution UNIQUE (execution_id)",
      "CONSTRAINT ck_concurrency_reservations_status CHECK (status IN ('ACTIVE', 'RELEASED'))",
      "CONSTRAINT ck_concurrency_reservations_reason CHECK ( release_reason IS NULL OR release_reason IN ( 'EXECUTION_PASSED', 'EXECUTION_FAILED', 'EXECUTION_ERROR', 'EXECUTION_CANCELLED', 'WORKER_CRASHED', 'LEASE_TIMEOUT', 'OPERATOR_RELEASE' ) )"
    ],
    "indexes": [
      {
        "name": "idx_concurrency_reservations_project_status",
        "columns": "project_id, status",
        "unique": false,
        "method": "btree"
      },
      {
        "name": "idx_concurrency_reservations_suite_status",
        "columns": "suite_execution_id, status",
        "unique": false,
        "method": "btree"
      }
    ],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-worker_session_leases",
    "name": "worker_session_leases",
    "domain": "Execution, Grid & Telemetry",
    "owningModule": "backend (shared with worker via API)",
    "purpose": "PostgreSQL table worker_session_leases in Execution, Grid & Telemetry domain (mapped to WorkerSessionLeaseEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 796,
      "end": 812
    },
    "entityClass": "WorkerSessionLeaseEntity",
    "repositoryInterface": "WorkerSessionLeaseJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "session_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "worker_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "worker_incarnation_id",
        "dataType": "VARCHAR(36)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "project_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "projects(id)",
        "isUnique": false
      },
      {
        "name": "suite_execution_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "browser_engine",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'ACQUIRED'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "acquired_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "expires_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "released_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT fk_worker_session_leases_worker FOREIGN KEY (worker_id, worker_incarnation_id) REFERENCES execution_workers (worker_id, worker_incarnation_id) ON DELETE CASCADE",
      "CONSTRAINT fk_worker_session_leases_suite FOREIGN KEY (suite_execution_id, project_id) REFERENCES suite_executions (id, project_id) ON DELETE CASCADE",
      "CONSTRAINT ck_worker_session_leases_status CHECK (status IN ('ACQUIRED', 'ACTIVE', 'RELEASED', 'EXPIRED'))"
    ],
    "indexes": [],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-step_execution_results",
    "name": "step_execution_results",
    "domain": "Execution, Grid & Telemetry",
    "owningModule": "backend (shared with worker via API)",
    "purpose": "PostgreSQL table step_execution_results in Execution, Grid & Telemetry domain (mapped to StepExecutionResultEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 818,
      "end": 867
    },
    "entityClass": "StepExecutionResultEntity",
    "repositoryInterface": "StepExecutionResultJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "invocation_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "execution_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "executions(id)",
        "isUnique": false
      },
      {
        "name": "authored_node_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "parent_invocation_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "step_execution_results(invocation_id)",
        "isUnique": false
      },
      {
        "name": "component_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "execution_path",
        "dataType": "VARCHAR(512)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "depth",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "node_type",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'ACTION'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "branch_key",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "loop_iteration",
        "dataType": "INT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "attempt_number",
        "dataType": "INT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "execution_seq",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "step_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "step_index",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "step_name",
        "dataType": "VARCHAR(255)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "action",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "skip_reason",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "condition_outcome",
        "dataType": "BOOLEAN",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "condition_summary",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "claim_generation",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "data_iteration_index",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "invocation_revision",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "last_event_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "resolved_object_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "resolved_object_name",
        "dataType": "VARCHAR(255)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "matched_locator_strategy",
        "dataType": "VARCHAR(32)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "matched_locator_value",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "duration_ms",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "error_code",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "error_message",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "diagnostic",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "error_category",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "diagnostic_code",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "expected_value",
        "dataType": "VARCHAR(4000)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "actual_value",
        "dataType": "VARCHAR(4000)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "comparison_mode",
        "dataType": "VARCHAR(32)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "updated_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT ck_parent_not_self CHECK (parent_invocation_id IS NULL OR parent_invocation_id <> invocation_id)",
      "CONSTRAINT ck_invocation_revision_positive CHECK (invocation_revision >= 1)",
      "CONSTRAINT uq_invocation_exec_seq UNIQUE (execution_id, claim_generation, data_iteration_index, execution_seq)",
      "CONSTRAINT ck_step_execution_results_status CHECK ( status IN ('QUEUED', 'PENDING', 'STARTED', 'RUNNING', 'COMPLETED', 'PASSED', 'FAILED', 'SKIPPED', 'CANCELLED', 'ERROR', 'OUTCOME_UNKNOWN') )",
      "CONSTRAINT ck_step_execution_results_node_type CHECK ( node_type IN ('ACTION', 'CONDITIONAL', 'VARIABLE', 'WAIT', 'RETRY', 'TRY_CATCH', 'LOOP', 'LOOP_CONTROL', 'CALL_COMPONENT') )"
    ],
    "indexes": [
      {
        "name": "idx_step_results_execution",
        "columns": "execution_id, execution_seq ASC",
        "unique": false,
        "method": "btree"
      },
      {
        "name": "idx_step_results_parent_invocation",
        "columns": "parent_invocation_id",
        "unique": false,
        "method": "btree",
        "partialCondition": "parent_invocation_id IS NOT NULL"
      },
      {
        "name": "idx_step_results_diagnostic_code",
        "columns": "diagnostic_code",
        "unique": false,
        "method": "btree",
        "partialCondition": "diagnostic_code IS NOT NULL"
      }
    ],
    "relatedStage4Sub": "database",
    "relatedStage4ItemId": "db-step-results",
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-step_locator_attempts",
    "name": "step_locator_attempts",
    "domain": "Execution, Grid & Telemetry",
    "owningModule": "backend (shared with worker via API)",
    "purpose": "PostgreSQL table step_locator_attempts in Execution, Grid & Telemetry domain (mapped to StepLocatorAttemptEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 873,
      "end": 887
    },
    "entityClass": "StepLocatorAttemptEntity",
    "repositoryInterface": "StepLocatorAttemptJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "invocation_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "step_execution_results(invocation_id)",
        "isUnique": false
      },
      {
        "name": "priority",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "strategy",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "locator_value",
        "dataType": "TEXT",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'FAILED'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "message",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "matched",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "FALSE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "evaluation_duration_ms",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "error_message",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "frame_level",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "frame_path",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [],
    "indexes": [
      {
        "name": "idx_locator_attempts_invocation",
        "columns": "invocation_id",
        "unique": false,
        "method": "btree"
      },
      {
        "name": "idx_locator_attempts_frame_path",
        "columns": "invocation_id, frame_level",
        "unique": false,
        "method": "btree"
      }
    ],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-execution_artifacts",
    "name": "execution_artifacts",
    "domain": "Artifacts & Traces",
    "owningModule": "backend (shared with worker via API)",
    "purpose": "PostgreSQL table execution_artifacts in Artifacts & Traces domain (mapped to ExecutionArtifactEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 892,
      "end": 923
    },
    "entityClass": "ExecutionArtifactEntity",
    "repositoryInterface": "ExecutionArtifactJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "execution_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "executions(id)",
        "isUnique": false
      },
      {
        "name": "invocation_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "step_execution_results(invocation_id)",
        "isUnique": false
      },
      {
        "name": "artifact_type",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "filename",
        "dataType": "VARCHAR(255)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "storage_key",
        "dataType": "VARCHAR(1024)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "content_type",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "file_size_bytes",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "sha256_hash",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "step_index",
        "dataType": "INT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "screenshot_phase",
        "dataType": "VARCHAR(32)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "trace_capture_status",
        "dataType": "VARCHAR(32)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "error_message",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "captured_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "claim_generation",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "assignment_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "execution_worker_assignments(assignment_id)",
        "isUnique": false
      },
      {
        "name": "worker_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "worker_incarnation_id",
        "dataType": "VARCHAR(36)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "data_iteration_index",
        "dataType": "INT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "idempotency_key",
        "dataType": "VARCHAR(128)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "upload_status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'COMPLETED'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "uploaded_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "local_reference_path",
        "dataType": "VARCHAR(1024)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "deleted_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "deletion_reason",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT ck_execution_artifacts_type CHECK ( artifact_type IN ( 'SCREENSHOT', 'STEP_FAILURE', 'STEP_SCREENSHOT', 'STEP_BEFORE', 'STEP_AFTER', 'FULL_PAGE', 'TRACE', 'VIDEO', 'LOG', 'CONSOLE_LOG', 'REPORT_JSON', 'REPORT_HTML', 'OTHER', 'DOWNLOAD', 'RESUME_UPLOAD' ) )"
    ],
    "indexes": [
      {
        "name": "idx_execution_artifacts_exec",
        "columns": "execution_id, artifact_type",
        "unique": false,
        "method": "btree"
      },
      {
        "name": "idx_execution_artifacts_invocation",
        "columns": "invocation_id",
        "unique": false,
        "method": "btree",
        "partialCondition": "invocation_id IS NOT NULL"
      },
      {
        "name": "idx_execution_artifacts_video_retention",
        "columns": "artifact_type, captured_at",
        "unique": false,
        "method": "btree",
        "partialCondition": "artifact_type = 'VIDEO' AND deleted_at IS NULL"
      }
    ],
    "relatedStage4Sub": "database",
    "relatedStage4ItemId": "db-artifact-metadata",
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-imported_traces",
    "name": "imported_traces",
    "domain": "Artifacts & Traces",
    "owningModule": "backend (shared with worker via API)",
    "purpose": "PostgreSQL table imported_traces in Artifacts & Traces domain (mapped to ImportedTraceEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 928,
      "end": 950
    },
    "entityClass": "ImportedTraceEntity",
    "repositoryInterface": "ImportedTraceJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "project_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "projects(id)",
        "isUnique": false
      },
      {
        "name": "name",
        "dataType": "VARCHAR(255)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "original_filename",
        "dataType": "VARCHAR(255)",
        "nullable": false,
        "defaultValue": "''",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "filename",
        "dataType": "VARCHAR(255)",
        "nullable": false,
        "defaultValue": "''",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "storage_path",
        "dataType": "VARCHAR(1024)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "storage_key",
        "dataType": "VARCHAR(1024)",
        "nullable": false,
        "defaultValue": "''",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "size_bytes",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "file_size_bytes",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "sha256_hash",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "validation_status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'READY'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "error_message",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "browser_name",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "browser_version",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "trace_duration_ms",
        "dataType": "BIGINT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "metadata",
        "dataType": "JSONB",
        "nullable": false,
        "defaultValue": "'{}'::jsonb",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "uploaded_by",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": "'system'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "updated_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_by_user_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "updated_by_user_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      }
    ],
    "constraints": [],
    "indexes": [],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-datasets",
    "name": "datasets",
    "domain": "Projects, Suites & Datasets",
    "owningModule": "backend",
    "purpose": "PostgreSQL table datasets in Projects, Suites & Datasets domain (mapped to DatasetEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 956,
      "end": 981
    },
    "entityClass": "DatasetEntity",
    "repositoryInterface": "DatasetJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "project_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "projects(id)",
        "isUnique": false
      },
      {
        "name": "name",
        "dataType": "VARCHAR(255)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "description",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "original_filename",
        "dataType": "VARCHAR(255)",
        "nullable": false,
        "defaultValue": "''",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "file_type",
        "dataType": "VARCHAR(16)",
        "nullable": false,
        "defaultValue": "'CSV'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "format",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'CSV'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "storage_path",
        "dataType": "VARCHAR(1024)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "file_size_bytes",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "size_bytes",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "sha256_hash",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "row_count",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "column_count",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "columns",
        "dataType": "JSONB",
        "nullable": false,
        "defaultValue": "'[]'::jsonb",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "validation_status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'VALID'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "error_message",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "version",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "format_metadata",
        "dataType": "JSONB",
        "nullable": true,
        "defaultValue": "'{}'::jsonb",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_by_user_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "updated_by_user_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "updated_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT uq_datasets_id_project UNIQUE (id, project_id)",
      "CONSTRAINT uk_datasets_project_name UNIQUE (project_id, name)"
    ],
    "indexes": [],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-dataset_variable_mappings",
    "name": "dataset_variable_mappings",
    "domain": "Projects, Suites & Datasets",
    "owningModule": "backend",
    "purpose": "PostgreSQL table dataset_variable_mappings in Projects, Suites & Datasets domain (mapped to DatasetVariableMappingEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 983,
      "end": 999
    },
    "entityClass": "DatasetVariableMappingEntity",
    "repositoryInterface": "DatasetVariableMappingJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "project_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "projects(id)",
        "isUnique": false
      },
      {
        "name": "dataset_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "test_case_id",
        "dataType": "VARCHAR(128)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "variable_name",
        "dataType": "VARCHAR(128)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "column_name",
        "dataType": "VARCHAR(128)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "name",
        "dataType": "VARCHAR(255)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "description",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "is_default",
        "dataType": "BOOLEAN",
        "nullable": false,
        "defaultValue": "FALSE",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "mapping_rules",
        "dataType": "JSONB",
        "nullable": false,
        "defaultValue": "'{}'::jsonb",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_by_user_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "updated_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT fk_mappings_dataset_project FOREIGN KEY (dataset_id, project_id) REFERENCES datasets (id, project_id) ON DELETE RESTRICT"
    ],
    "indexes": [],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-dataset_execution_snapshots",
    "name": "dataset_execution_snapshots",
    "domain": "Projects, Suites & Datasets",
    "owningModule": "backend",
    "purpose": "PostgreSQL table dataset_execution_snapshots in Projects, Suites & Datasets domain (mapped to DatasetExecutionSnapshotEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 1001,
      "end": 1009
    },
    "entityClass": "DatasetExecutionSnapshotEntity",
    "repositoryInterface": "DatasetExecutionSnapshotJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "execution_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "executions(id)",
        "isUnique": false
      },
      {
        "name": "dataset_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "datasets(id)",
        "isUnique": false
      },
      {
        "name": "iteration_index",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "row_data_json",
        "dataType": "JSONB",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "suite_execution_id",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "isUnique": false,
        "foreignKeyTarget": "suite_executions.id"
      },
      {
        "name": "dataset_name",
        "dataType": "VARCHAR(255)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "dataset_version",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "dataset_sha256",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "format",
        "dataType": "VARCHAR(32)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "row_count",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "columns",
        "dataType": "JSONB",
        "nullable": false,
        "defaultValue": "'[]'::jsonb",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "normalized_rows",
        "dataType": "JSONB",
        "nullable": false,
        "defaultValue": "'[]'::jsonb",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "captured_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT uq_dataset_snapshots_iteration UNIQUE (execution_id, iteration_index)"
    ],
    "indexes": [
      {
        "name": "idx_dataset_snapshots_suite_exec",
        "columns": "suite_execution_id",
        "unique": false,
        "method": "btree"
      },
      {
        "name": "idx_dataset_snapshots_sha",
        "columns": "dataset_sha256",
        "unique": false,
        "method": "btree"
      },
      {
        "name": "uq_snapshot_suite_dataset",
        "columns": "suite_execution_id, dataset_id",
        "unique": true,
        "method": "btree",
        "partialCondition": "suite_execution_id IS NOT NULL"
      },
      {
        "name": "uq_snapshot_execution_dataset",
        "columns": "execution_id, dataset_id",
        "unique": true,
        "method": "btree",
        "partialCondition": "execution_id IS NOT NULL"
      },
      {
        "name": "idx_dataset_snapshots_exec",
        "columns": "execution_id",
        "unique": false,
        "method": "btree",
        "partialCondition": "execution_id IS NOT NULL"
      }
    ],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-cluster_nodes",
    "name": "cluster_nodes",
    "domain": "Cluster, Messaging & Operations",
    "owningModule": "backend",
    "purpose": "PostgreSQL table cluster_nodes in Cluster, Messaging & Operations domain (mapped to ClusterNodeEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 1015,
      "end": 1029
    },
    "entityClass": "ClusterNodeEntity",
    "repositoryInterface": "ClusterNodeJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "node_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "incarnation_id",
        "dataType": "VARCHAR(36)",
        "nullable": false,
        "defaultValue": "'00000000-0000-0000-0000-000000000000'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "hostname",
        "dataType": "VARCHAR(255)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "ip_address",
        "dataType": "VARCHAR(45)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "http_port",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "8080",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "port",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "8080",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'ACTIVE'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "started_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "startup_time",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "last_heartbeat_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "drained_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "metadata",
        "dataType": "JSONB",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT ck_cluster_nodes_status CHECK (status IN ('ACTIVE', 'DRAINING', 'SHUTDOWN', 'TERMINATED', 'DEAD'))"
    ],
    "indexes": [],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-scheduler_leases",
    "name": "scheduler_leases",
    "domain": "Cluster, Messaging & Operations",
    "owningModule": "backend",
    "purpose": "PostgreSQL table scheduler_leases in Cluster, Messaging & Operations domain (mapped to SchedulerLeaseEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 1031,
      "end": 1037
    },
    "entityClass": "SchedulerLeaseEntity",
    "repositoryInterface": "SchedulerLeaseJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "name",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "owner_node_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "cluster_nodes(node_id)",
        "isUnique": false
      },
      {
        "name": "acquired_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "renewed_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "expires_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [],
    "indexes": [],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-dlq_archive_records",
    "name": "dlq_archive_records",
    "domain": "Cluster, Messaging & Operations",
    "owningModule": "backend",
    "purpose": "PostgreSQL table dlq_archive_records in Cluster, Messaging & Operations domain (mapped to DlqArchiveRecordEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 1039,
      "end": 1058
    },
    "entityClass": "DlqArchiveRecordEntity",
    "repositoryInterface": "DlqArchiveRecordJpaRepository",
    "jdbcServices": [
      "OutboxInboxPersistenceService"
    ],
    "columns": [
      {
        "name": "id",
        "dataType": "UUID",
        "nullable": false,
        "defaultValue": "gen_random_uuid()",
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "original_message_id",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "exchange_name",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "routing_key",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "failure_reason",
        "dataType": "TEXT",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "encrypted_payload_storage_path",
        "dataType": "VARCHAR(1024)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "payload_sha256",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'ARCHIVED'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "replayed_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "replayed_as_message_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "replayed_by",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "replay_reason",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "discarded_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "discarded_by",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "discard_reason",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT uq_dlq_archive_original_message UNIQUE (original_message_id)",
      "CONSTRAINT ck_dlq_archive_records_status CHECK (status IN ('ARCHIVED', 'REPLAY_QUEUED', 'REPLAYED', 'DISCARDED'))"
    ],
    "indexes": [],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-transactional_outbox",
    "name": "transactional_outbox",
    "domain": "Cluster, Messaging & Operations",
    "owningModule": "backend",
    "purpose": "PostgreSQL table transactional_outbox in Cluster, Messaging & Operations domain (mapped to TransactionalOutboxEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 1100,
      "end": 1123
    },
    "entityClass": "TransactionalOutboxEntity",
    "repositoryInterface": "TransactionalOutboxJpaRepository",
    "jdbcServices": [
      "OutboxInboxPersistenceService"
    ],
    "columns": [
      {
        "name": "id",
        "dataType": "UUID",
        "nullable": false,
        "defaultValue": "gen_random_uuid()",
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "aggregate_type",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "aggregate_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "event_type",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "payload",
        "dataType": "JSONB",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "exchange_name",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "routing_key",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'PENDING'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "retry_count",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "attempt_count",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "claim_owner",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "claim_token",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "claim_expires_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "next_retry_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "replayed_from_dlq_record_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "dlq_archive_records(id)",
        "isUnique": false
      },
      {
        "name": "event_timestamp",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "published_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "last_error",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT ck_outbox_status CHECK ( status IN ('PENDING', 'IN_FLIGHT', 'PUBLISHED', 'FAILED', 'DEAD_LETTER') )"
    ],
    "indexes": [
      {
        "name": "idx_outbox_dispatch",
        "columns": "status, next_retry_at, created_at ASC",
        "unique": false,
        "method": "btree",
        "partialCondition": "status IN ('PENDING', 'IN_FLIGHT', 'FAILED')"
      },
      {
        "name": "idx_outbox_expired_claims",
        "columns": "status, claim_expires_at, attempt_count",
        "unique": false,
        "method": "btree",
        "partialCondition": "status = 'IN_FLIGHT'"
      },
      {
        "name": "idx_outbox_replayed_from",
        "columns": "replayed_from_dlq_record_id",
        "unique": false,
        "method": "btree",
        "partialCondition": "replayed_from_dlq_record_id IS NOT NULL"
      }
    ],
    "relatedStage4Sub": "messaging",
    "relatedStage4ItemId": "evt-outbox-relay",
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-inbox_consumed_events",
    "name": "inbox_consumed_events",
    "domain": "Cluster, Messaging & Operations",
    "owningModule": "backend",
    "purpose": "PostgreSQL table inbox_consumed_events in Cluster, Messaging & Operations domain (mapped to InboxConsumedEventEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 1139,
      "end": 1147
    },
    "entityClass": "InboxConsumedEventEntity",
    "repositoryInterface": "InboxConsumedEventJpaRepository",
    "jdbcServices": [
      "OutboxInboxPersistenceService"
    ],
    "columns": [
      {
        "name": "message_id",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "consumer_name",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "event_type",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "payload_hash",
        "dataType": "VARCHAR(64)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "event_timestamp",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "consumed_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "PRIMARY KEY (message_id, consumer_name)"
    ],
    "indexes": [
      {
        "name": "idx_inbox_consumed_at",
        "columns": "consumed_at ASC",
        "unique": false,
        "method": "btree"
      }
    ],
    "relatedStage4Sub": "messaging",
    "relatedStage4ItemId": "evt-execution-claim-start-terminal",
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-infrastructure_incidents",
    "name": "infrastructure_incidents",
    "domain": "Cluster, Messaging & Operations",
    "owningModule": "backend",
    "purpose": "PostgreSQL table infrastructure_incidents in Cluster, Messaging & Operations domain (mapped to InfrastructureIncidentEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 1151,
      "end": 1174
    },
    "entityClass": "InfrastructureIncidentEntity",
    "repositoryInterface": "InfrastructureIncidentJpaRepository",
    "jdbcServices": [
      "OutboxInboxPersistenceService"
    ],
    "columns": [
      {
        "name": "id",
        "dataType": "UUID",
        "nullable": false,
        "defaultValue": "gen_random_uuid()",
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "fingerprint",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "incident_type",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "severity",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "source_service",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "title",
        "dataType": "VARCHAR(255)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "description",
        "dataType": "TEXT",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'OPEN'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "acknowledged_by",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "acknowledged_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "resolved_by",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "users(id)",
        "isUnique": false
      },
      {
        "name": "resolved_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "resolution_notes",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "updated_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "labels",
        "dataType": "JSONB",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "first_seen_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "last_seen_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "alertmanager_resolved_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "closed_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "closed_by",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "isUnique": false,
        "foreignKeyTarget": "users.id"
      },
      {
        "name": "post_mortem_notes",
        "dataType": "TEXT",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "superseded_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "superseded_by_incident_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "isUnique": false,
        "foreignKeyTarget": "infrastructure_incidents.id"
      }
    ],
    "constraints": [
      "CONSTRAINT uk_infrastructure_incidents_fingerprint UNIQUE (fingerprint)",
      "CONSTRAINT ck_infrastructure_incidents_status CHECK ( status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING', 'RESOLVED', 'CLOSED') )",
      "CONSTRAINT ck_infrastructure_incidents_severity CHECK ( severity IN ('INFO', 'WARNING', 'CRITICAL', 'FATAL') )"
    ],
    "indexes": [
      {
        "name": "idx_infrastructure_incidents_status",
        "columns": "status, severity, created_at DESC",
        "unique": false,
        "method": "btree"
      },
      {
        "name": "idx_infrastructure_incidents_active_fingerprint",
        "columns": "fingerprint",
        "unique": true,
        "method": "btree",
        "partialCondition": "status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING')"
      },
      {
        "name": "idx_infrastructure_incidents_chronology",
        "columns": "fingerprint, first_seen_at DESC, created_at DESC",
        "unique": false,
        "method": "btree"
      },
      {
        "name": "idx_infrastructure_incidents_superseded",
        "columns": "superseded_by_incident_id",
        "unique": false,
        "method": "btree"
      }
    ],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-ip_lockout_records",
    "name": "ip_lockout_records",
    "domain": "Identity & Security",
    "owningModule": "backend",
    "purpose": "PostgreSQL table ip_lockout_records in Identity & Security domain (mapped to IpLockoutRecordEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 1357,
      "end": 1363
    },
    "entityClass": "IpLockoutRecordEntity",
    "repositoryInterface": "IpLockoutRecordJpaRepository",
    "jdbcServices": [
      "DurableAccountLockoutService"
    ],
    "columns": [
      {
        "name": "ip_address",
        "dataType": "INET",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "failed_attempts",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "locked_until",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "first_failed_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "last_failed_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [],
    "indexes": [
      {
        "name": "idx_ip_lockout_locked_until",
        "columns": "locked_until",
        "unique": false,
        "method": "btree",
        "partialCondition": "locked_until IS NOT NULL"
      }
    ],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-artifact_storage_authority_leadership",
    "name": "artifact_storage_authority_leadership",
    "domain": "Artifacts & Traces",
    "owningModule": "backend (shared with worker via API)",
    "purpose": "PostgreSQL table artifact_storage_authority_leadership in Artifacts & Traces domain (mapped to ArtifactStorageAuthorityLeadershipEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 1394,
      "end": 1403
    },
    "entityClass": "ArtifactStorageAuthorityLeadershipEntity",
    "repositoryInterface": "ArtifactStorageAuthorityLeadershipJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "singleton_id",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "current_leader_instance_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "current_leadership_epoch",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "lease_expires_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "last_heartbeat_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "fencing_token_sequence",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "1000",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT ck_singleton_row CHECK (singleton_id = 1)",
      "CONSTRAINT ck_epoch_positive CHECK (current_leadership_epoch > 0)"
    ],
    "indexes": [],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-artifact_storage_coordination",
    "name": "artifact_storage_coordination",
    "domain": "Artifacts & Traces",
    "owningModule": "backend (shared with worker via API)",
    "purpose": "PostgreSQL table artifact_storage_coordination in Artifacts & Traces domain (mapped to ArtifactStorageCoordinationEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 1406,
      "end": 1415
    },
    "entityClass": "ArtifactStorageCoordinationEntity",
    "repositoryInterface": "ArtifactStorageCoordinationJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "storage_key",
        "dataType": "VARCHAR(1024)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "fencing_generation",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "active_owner_type",
        "dataType": "VARCHAR(32)",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "active_owner_id",
        "dataType": "UUID",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "leadership_epoch",
        "dataType": "BIGINT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "updated_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT ck_fencing_generation_positive CHECK (fencing_generation > 0)"
    ],
    "indexes": [],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-artifact_upload_leases",
    "name": "artifact_upload_leases",
    "domain": "Artifacts & Traces",
    "owningModule": "backend (shared with worker via API)",
    "purpose": "PostgreSQL table artifact_upload_leases in Artifacts & Traces domain (mapped to ArtifactUploadLeaseEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 1418,
      "end": 1432
    },
    "entityClass": "ArtifactUploadLeaseEntity",
    "repositoryInterface": "ArtifactUploadLeaseJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "lease_id",
        "dataType": "UUID",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "execution_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": true,
        "foreignKeyTarget": "executions(id)",
        "isUnique": false
      },
      {
        "name": "artifact_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "storage_key",
        "dataType": "VARCHAR(1024)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "sha256_hash",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "worker_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "worker_incarnation_id",
        "dataType": "VARCHAR(36)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'ACTIVE'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "created_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "last_renewed_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "expires_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "completed_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT ck_upload_lease_status CHECK (status IN ('ACTIVE', 'COMPLETED', 'ABORTED', 'EXPIRED'))"
    ],
    "indexes": [
      {
        "name": "idx_upload_leases_reconcile",
        "columns": "storage_key, status, expires_at",
        "unique": false,
        "method": "btree"
      }
    ],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-artifact_reconciliation_claims",
    "name": "artifact_reconciliation_claims",
    "domain": "Artifacts & Traces",
    "owningModule": "backend (shared with worker via API)",
    "purpose": "PostgreSQL table artifact_reconciliation_claims in Artifacts & Traces domain (mapped to ArtifactReconciliationClaimEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 1438,
      "end": 1447
    },
    "entityClass": "ArtifactReconciliationClaimEntity",
    "repositoryInterface": "ArtifactReconciliationClaimJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "storage_key",
        "dataType": "VARCHAR(1024)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "claim_id",
        "dataType": "UUID",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "reconciler_node_id",
        "dataType": "VARCHAR(64)",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "status",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'CLAIMED'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "claimed_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "expires_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "completed_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": true,
        "defaultValue": null,
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT ck_reconciliation_claim_status CHECK (status IN ('CLAIMED', 'COMPLETED', 'ABORTED'))"
    ],
    "indexes": [
      {
        "name": "idx_reconciliation_claims_active",
        "columns": "storage_key, status, expires_at",
        "unique": false,
        "method": "btree"
      }
    ],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-system_deployment_configuration",
    "name": "system_deployment_configuration",
    "domain": "Cluster, Messaging & Operations",
    "owningModule": "backend",
    "purpose": "PostgreSQL table system_deployment_configuration in Cluster, Messaging & Operations domain (mapped to SystemDeploymentConfigurationEntity).",
    "migrationFile": "backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql",
    "lineRange": {
      "start": 1828,
      "end": 1841
    },
    "entityClass": "SystemDeploymentConfigurationEntity",
    "repositoryInterface": "SystemDeploymentConfigurationJpaRepository",
    "jdbcServices": [],
    "columns": [
      {
        "name": "id",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "1",
        "isPrimaryKey": true,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "lifecycle_state",
        "dataType": "VARCHAR(32)",
        "nullable": false,
        "defaultValue": "'UNPROVISIONED'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "desired_workers",
        "dataType": "INT",
        "nullable": false,
        "defaultValue": "0",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "updated_at",
        "dataType": "TIMESTAMPTZ",
        "nullable": false,
        "defaultValue": "clock_timestamp()",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      },
      {
        "name": "updated_by",
        "dataType": "VARCHAR(128)",
        "nullable": false,
        "defaultValue": "'SYSTEM'",
        "isPrimaryKey": false,
        "isForeignKey": false,
        "isUnique": false
      }
    ],
    "constraints": [
      "CONSTRAINT ck_system_deployment_configuration_single_row CHECK (id = 1)",
      "CONSTRAINT ck_system_deployment_configuration_lifecycle_state CHECK ( lifecycle_state IN ('UNPROVISIONED', 'ACTIVE', 'DRAINING', 'DECOMMISSIONED') )",
      "CONSTRAINT ck_system_deployment_configuration_desired_workers CHECK ( desired_workers >= 0 )"
    ],
    "indexes": [],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-element-fingerprints",
    "name": "element_fingerprints",
    "domain": "Projects, Suites & Datasets",
    "owningModule": "backend",
    "purpose": "Stores privacy-filtered, size-capped (<=4KB) ElementFingerprint 1.0 JSONB snapshots for TestObjects to support Self-Healing rediscovery.",
    "migrationFile": "backend/src/main/resources/db/migration/V7__self_healing_persistence.sql",
    "lineRange": {
      "start": 1,
      "end": 22
    },
    "entityClass": "ElementFingerprintEntity",
    "repositoryInterface": "ElementFingerprintJpaRepository",
    "jdbcServices": [],
    "columns": [
      { "name": "id", "dataType": "UUID", "nullable": false, "defaultValue": null, "isPrimaryKey": true, "isForeignKey": false, "isUnique": false },
      { "name": "project_id", "dataType": "VARCHAR(64)", "nullable": false, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": true, "foreignKeyTarget": "projects(id)", "isUnique": false },
      { "name": "object_id", "dataType": "VARCHAR(128)", "nullable": false, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "test_case_id", "dataType": "VARCHAR(128)", "nullable": true, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "step_id", "dataType": "VARCHAR(128)", "nullable": true, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "fingerprint_version", "dataType": "VARCHAR(16)", "nullable": false, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "fingerprint_json", "dataType": "JSONB", "nullable": false, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "status", "dataType": "VARCHAR(24)", "nullable": false, "defaultValue": "'ACTIVE'", "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "captured_at", "dataType": "TIMESTAMPTZ", "nullable": false, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "created_by", "dataType": "UUID", "nullable": true, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "created_at", "dataType": "TIMESTAMPTZ", "nullable": false, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "updated_at", "dataType": "TIMESTAMPTZ", "nullable": false, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false }
    ],
    "constraints": [
      "FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE"
    ],
    "indexes": [
      { "name": "uq_element_fingerprints_active", "columns": "project_id, object_id", "unique": true, "method": "btree", "partialCondition": "status = 'ACTIVE'" },
      { "name": "idx_element_fingerprints_project_object", "columns": "project_id, object_id, created_at DESC", "unique": false, "method": "btree" }
    ],
    "evidenceStatus": "verified"
  },
  {
    "id": "tbl-locator-healing-proposals",
    "name": "locator_healing_proposals",
    "domain": "Execution, Grid & Telemetry",
    "owningModule": "backend",
    "purpose": "Manages Self-Healing locator proposals, Healenium confidence evidence, optimistic locking (@Version), GIT_APPLIED recovery, and approval/rejection audit history.",
    "migrationFile": "backend/src/main/resources/db/migration/V7__self_healing_persistence.sql",
    "lineRange": {
      "start": 23,
      "end": 69
    },
    "entityClass": "LocatorHealingProposalEntity",
    "repositoryInterface": "LocatorHealingProposalJpaRepository",
    "jdbcServices": [],
    "columns": [
      { "name": "id", "dataType": "UUID", "nullable": false, "defaultValue": null, "isPrimaryKey": true, "isForeignKey": false, "isUnique": false },
      { "name": "project_id", "dataType": "VARCHAR(64)", "nullable": false, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": true, "foreignKeyTarget": "projects(id)", "isUnique": false },
      { "name": "object_id", "dataType": "VARCHAR(128)", "nullable": false, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "test_case_id", "dataType": "VARCHAR(128)", "nullable": true, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "step_id", "dataType": "VARCHAR(128)", "nullable": true, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "execution_id", "dataType": "VARCHAR(128)", "nullable": true, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "original_strategy", "dataType": "VARCHAR(32)", "nullable": false, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "original_value", "dataType": "VARCHAR(1024)", "nullable": false, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "proposed_strategy", "dataType": "VARCHAR(32)", "nullable": false, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "proposed_value", "dataType": "VARCHAR(1024)", "nullable": false, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "reference_fingerprint_id", "dataType": "UUID", "nullable": true, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": true, "foreignKeyTarget": "element_fingerprints(id)", "isUnique": false },
      { "name": "candidate_fingerprint_json", "dataType": "JSONB", "nullable": true, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "confidence_score", "dataType": "NUMERIC(5,4)", "nullable": true, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "confidence_evidence_json", "dataType": "JSONB", "nullable": false, "defaultValue": "'{}'::jsonb", "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "action_risk", "dataType": "VARCHAR(32)", "nullable": true, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "status", "dataType": "VARCHAR(24)", "nullable": false, "defaultValue": "'PENDING_APPROVAL'", "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "idempotency_key", "dataType": "VARCHAR(128)", "nullable": true, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "object_revision", "dataType": "VARCHAR(128)", "nullable": true, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "resolved_revision", "dataType": "VARCHAR(128)", "nullable": true, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "rejection_reason", "dataType": "VARCHAR(512)", "nullable": true, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "supersession_reason", "dataType": "VARCHAR(512)", "nullable": true, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "created_by", "dataType": "UUID", "nullable": true, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "resolved_by", "dataType": "UUID", "nullable": true, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "created_at", "dataType": "TIMESTAMPTZ", "nullable": false, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "updated_at", "dataType": "TIMESTAMPTZ", "nullable": false, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "expires_at", "dataType": "TIMESTAMPTZ", "nullable": false, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "resolved_at", "dataType": "TIMESTAMPTZ", "nullable": true, "defaultValue": null, "isPrimaryKey": false, "isForeignKey": false, "isUnique": false },
      { "name": "version", "dataType": "BIGINT", "nullable": false, "defaultValue": "0", "isPrimaryKey": false, "isForeignKey": false, "isUnique": false }
    ],
    "constraints": [
      "FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE",
      "FOREIGN KEY (reference_fingerprint_id) REFERENCES element_fingerprints(id) ON DELETE SET NULL"
    ],
    "indexes": [
      { "name": "uq_healing_proposals_active", "columns": "project_id, object_id, original_strategy, original_value, proposed_strategy, proposed_value", "unique": true, "method": "btree", "partialCondition": "status IN ('PENDING_APPROVAL', 'GIT_APPLIED')" },
      { "name": "uq_healing_proposals_idempotency", "columns": "project_id, idempotency_key", "unique": true, "method": "btree", "partialCondition": "idempotency_key IS NOT NULL" },
      { "name": "idx_healing_proposals_project_status", "columns": "project_id, status, created_at DESC", "unique": false, "method": "btree" },
      { "name": "idx_healing_proposals_object", "columns": "project_id, object_id, created_at DESC", "unique": false, "method": "btree" },
      { "name": "idx_healing_proposals_expiry", "columns": "status, expires_at", "unique": false, "method": "btree" }
    ],
    "evidenceStatus": "verified"
  }
];

export const FOREIGN_KEY_RELATIONSHIPS: readonly ForeignKeyRelationship[] = [
  {
    "id": "fk-1",
    "fromTable": "user_platform_roles",
    "fromColumn": "user_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "one-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "user_platform_roles.user_id -> users(id)"
  },
  {
    "id": "fk-2",
    "fromTable": "platform_bootstrap_state",
    "fromColumn": "dev_admin_user_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "platform_bootstrap_state.dev_admin_user_id -> users(id)"
  },
  {
    "id": "fk-3",
    "fromTable": "dev_admin_transfer_history",
    "fromColumn": "prior_dev_admin_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "dev_admin_transfer_history.prior_dev_admin_id -> users(id)"
  },
  {
    "id": "fk-4",
    "fromTable": "dev_admin_transfer_history",
    "fromColumn": "new_dev_admin_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "dev_admin_transfer_history.new_dev_admin_id -> users(id)"
  },
  {
    "id": "fk-5",
    "fromTable": "dev_admin_transfer_history",
    "fromColumn": "initiated_by",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "dev_admin_transfer_history.initiated_by -> users(id)"
  },
  {
    "id": "fk-6",
    "fromTable": "projects",
    "fromColumn": "owner_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "projects.owner_id -> users(id)"
  },
  {
    "id": "fk-7",
    "fromTable": "project_memberships",
    "fromColumn": "project_id",
    "toTable": "projects",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "project_memberships.project_id -> projects(id)"
  },
  {
    "id": "fk-8",
    "fromTable": "project_memberships",
    "fromColumn": "user_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "project_memberships.user_id -> users(id)"
  },
  {
    "id": "fk-9",
    "fromTable": "project_git_credentials",
    "fromColumn": "project_id",
    "toTable": "projects",
    "toColumn": "id",
    "cardinality": "one-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "project_git_credentials.project_id -> projects(id)"
  },
  {
    "id": "fk-10",
    "fromTable": "service_accounts",
    "fromColumn": "project_id",
    "toTable": "projects",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "service_accounts.project_id -> projects(id)"
  },
  {
    "id": "fk-11",
    "fromTable": "service_accounts",
    "fromColumn": "created_by_user_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "service_accounts.created_by_user_id -> users(id)"
  },
  {
    "id": "fk-12",
    "fromTable": "api_tokens",
    "fromColumn": "user_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "api_tokens.user_id -> users(id)"
  },
  {
    "id": "fk-13",
    "fromTable": "api_tokens",
    "fromColumn": "service_account_id",
    "toTable": "service_accounts",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "api_tokens.service_account_id -> service_accounts(id)"
  },
  {
    "id": "fk-14",
    "fromTable": "api_tokens",
    "fromColumn": "revoked_by_user_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "api_tokens.revoked_by_user_id -> users(id)"
  },
  {
    "id": "fk-15",
    "fromTable": "api_tokens",
    "fromColumn": "rotation_successor_id",
    "toTable": "api_tokens",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "api_tokens.rotation_successor_id -> api_tokens(id)"
  },
  {
    "id": "fk-16",
    "fromTable": "api_tokens",
    "fromColumn": "created_by_user_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "api_tokens.created_by_user_id -> users(id)"
  },
  {
    "id": "fk-17",
    "fromTable": "security_audit_events",
    "fromColumn": "actor_user_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "security_audit_events.actor_user_id -> users(id)"
  },
  {
    "id": "fk-18",
    "fromTable": "project_concurrency_quotas",
    "fromColumn": "project_id",
    "toTable": "projects",
    "toColumn": "id",
    "cardinality": "one-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "project_concurrency_quotas.project_id -> projects(id)"
  },
  {
    "id": "fk-19",
    "fromTable": "suite_executions",
    "fromColumn": "project_id",
    "toTable": "projects",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "suite_executions.project_id -> projects(id)"
  },
  {
    "id": "fk-20",
    "fromTable": "suite_executions",
    "fromColumn": "triggered_by_user_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "suite_executions.triggered_by_user_id -> users(id)"
  },
  {
    "id": "fk-21",
    "fromTable": "suite_executions",
    "fromColumn": "cancelled_by_user_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "suite_executions.cancelled_by_user_id -> users(id)"
  },
  {
    "id": "fk-22",
    "fromTable": "suite_schedules",
    "fromColumn": "project_id",
    "toTable": "projects",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "suite_schedules.project_id -> projects(id)"
  },
  {
    "id": "fk-23",
    "fromTable": "suite_schedules",
    "fromColumn": "created_by_user_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "suite_schedules.created_by_user_id -> users(id)"
  },
  {
    "id": "fk-24",
    "fromTable": "suite_schedules",
    "fromColumn": "service_account_id",
    "toTable": "service_accounts",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "suite_schedules.service_account_id -> service_accounts(id)"
  },
  {
    "id": "fk-25",
    "fromTable": "executions",
    "fromColumn": "suite_execution_id, project_id",
    "toTable": "suite_executions",
    "toColumn": "id, project_id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "CONSTRAINT fk_executions_suite_project FOREIGN KEY (suite_execution_id, project_id) REFERENCES suite_executions (id, project_id) ON DELETE SET NULL (suite_execu"
  },
  {
    "id": "fk-26",
    "fromTable": "executions",
    "fromColumn": "project_id",
    "toTable": "projects",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "executions.project_id -> projects(id)"
  },
  {
    "id": "fk-27",
    "fromTable": "executions",
    "fromColumn": "parent_execution_id",
    "toTable": "executions",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "executions.parent_execution_id -> executions(id)"
  },
  {
    "id": "fk-28",
    "fromTable": "executions",
    "fromColumn": "triggered_by_user_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "executions.triggered_by_user_id -> users(id)"
  },
  {
    "id": "fk-29",
    "fromTable": "executions",
    "fromColumn": "cancelled_by_user_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "executions.cancelled_by_user_id -> users(id)"
  },
  {
    "id": "fk-30",
    "fromTable": "suite_test_case_executions",
    "fromColumn": "suite_execution_id, project_id",
    "toTable": "suite_executions",
    "toColumn": "id, project_id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "CONSTRAINT fk_suite_cases_suite_project FOREIGN KEY (suite_execution_id, project_id) REFERENCES suite_executions (id, project_id) ON DELETE CASCADE"
  },
  {
    "id": "fk-31",
    "fromTable": "suite_test_case_executions",
    "fromColumn": "execution_id, project_id",
    "toTable": "executions",
    "toColumn": "id, project_id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "CONSTRAINT fk_suite_cases_execution_project FOREIGN KEY (execution_id, project_id) REFERENCES executions (id, project_id) ON DELETE SET NULL (execution_id)"
  },
  {
    "id": "fk-32",
    "fromTable": "suite_test_case_executions",
    "fromColumn": "project_id",
    "toTable": "projects",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "suite_test_case_executions.project_id -> projects(id)"
  },
  {
    "id": "fk-33",
    "fromTable": "execution_worker_capabilities",
    "fromColumn": "worker_id, worker_incarnation_id",
    "toTable": "execution_workers",
    "toColumn": "worker_id, worker_incarnation_id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "CONSTRAINT fk_worker_capabilities_worker FOREIGN KEY (worker_id, worker_incarnation_id) REFERENCES execution_workers (worker_id, worker_incarnation_id) ON DELET"
  },
  {
    "id": "fk-34",
    "fromTable": "execution_worker_assignments",
    "fromColumn": "worker_id, worker_incarnation_id",
    "toTable": "execution_workers",
    "toColumn": "worker_id, worker_incarnation_id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "CONSTRAINT fk_worker_assignments_worker FOREIGN KEY (worker_id, worker_incarnation_id) REFERENCES execution_workers (worker_id, worker_incarnation_id) ON DELETE"
  },
  {
    "id": "fk-35",
    "fromTable": "execution_worker_assignments",
    "fromColumn": "execution_id",
    "toTable": "executions",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "execution_worker_assignments.execution_id -> executions(id)"
  },
  {
    "id": "fk-36",
    "fromTable": "execution_dispatch_queue",
    "fromColumn": "execution_id",
    "toTable": "executions",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "execution_dispatch_queue.execution_id -> executions(id)"
  },
  {
    "id": "fk-37",
    "fromTable": "execution_dispatch_queue",
    "fromColumn": "project_id",
    "toTable": "projects",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "execution_dispatch_queue.project_id -> projects(id)"
  },
  {
    "id": "fk-38",
    "fromTable": "concurrency_reservations",
    "fromColumn": "suite_execution_id, project_id",
    "toTable": "suite_executions",
    "toColumn": "id, project_id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "CONSTRAINT fk_reservations_suite_project FOREIGN KEY (suite_execution_id, project_id) REFERENCES suite_executions (id, project_id) ON DELETE SET NULL (suite_exe"
  },
  {
    "id": "fk-39",
    "fromTable": "concurrency_reservations",
    "fromColumn": "execution_id, project_id",
    "toTable": "executions",
    "toColumn": "id, project_id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "CONSTRAINT fk_reservations_execution_project FOREIGN KEY (execution_id, project_id) REFERENCES executions (id, project_id) ON DELETE CASCADE"
  },
  {
    "id": "fk-40",
    "fromTable": "concurrency_reservations",
    "fromColumn": "worker_assignment_id, execution_id, worker_incarnation_id, claim_generation",
    "toTable": "execution_worker_assignments",
    "toColumn": "assignment_id, execution_id, worker_incarnation_id, claim_generation",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "CONSTRAINT fk_reservations_assignment_tuple FOREIGN KEY (worker_assignment_id, execution_id, worker_incarnation_id, claim_generation) REFERENCES execution_worke"
  },
  {
    "id": "fk-41",
    "fromTable": "concurrency_reservations",
    "fromColumn": "project_id",
    "toTable": "projects",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "concurrency_reservations.project_id -> projects(id)"
  },
  {
    "id": "fk-42",
    "fromTable": "worker_session_leases",
    "fromColumn": "worker_id, worker_incarnation_id",
    "toTable": "execution_workers",
    "toColumn": "worker_id, worker_incarnation_id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "CONSTRAINT fk_worker_session_leases_worker FOREIGN KEY (worker_id, worker_incarnation_id) REFERENCES execution_workers (worker_id, worker_incarnation_id) ON DEL"
  },
  {
    "id": "fk-43",
    "fromTable": "worker_session_leases",
    "fromColumn": "suite_execution_id, project_id",
    "toTable": "suite_executions",
    "toColumn": "id, project_id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "CONSTRAINT fk_worker_session_leases_suite FOREIGN KEY (suite_execution_id, project_id) REFERENCES suite_executions (id, project_id) ON DELETE CASCADE"
  },
  {
    "id": "fk-44",
    "fromTable": "worker_session_leases",
    "fromColumn": "project_id",
    "toTable": "projects",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "worker_session_leases.project_id -> projects(id)"
  },
  {
    "id": "fk-45",
    "fromTable": "step_execution_results",
    "fromColumn": "execution_id",
    "toTable": "executions",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "step_execution_results.execution_id -> executions(id)"
  },
  {
    "id": "fk-46",
    "fromTable": "step_execution_results",
    "fromColumn": "parent_invocation_id",
    "toTable": "step_execution_results",
    "toColumn": "invocation_id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "step_execution_results.parent_invocation_id -> step_execution_results(invocation_id)"
  },
  {
    "id": "fk-47",
    "fromTable": "step_locator_attempts",
    "fromColumn": "invocation_id",
    "toTable": "step_execution_results",
    "toColumn": "invocation_id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "step_locator_attempts.invocation_id -> step_execution_results(invocation_id)"
  },
  {
    "id": "fk-48",
    "fromTable": "execution_artifacts",
    "fromColumn": "execution_id",
    "toTable": "executions",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "execution_artifacts.execution_id -> executions(id)"
  },
  {
    "id": "fk-49",
    "fromTable": "execution_artifacts",
    "fromColumn": "invocation_id",
    "toTable": "step_execution_results",
    "toColumn": "invocation_id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "execution_artifacts.invocation_id -> step_execution_results(invocation_id)"
  },
  {
    "id": "fk-50",
    "fromTable": "execution_artifacts",
    "fromColumn": "assignment_id",
    "toTable": "execution_worker_assignments",
    "toColumn": "assignment_id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "execution_artifacts.assignment_id -> execution_worker_assignments(assignment_id)"
  },
  {
    "id": "fk-51",
    "fromTable": "imported_traces",
    "fromColumn": "project_id",
    "toTable": "projects",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "imported_traces.project_id -> projects(id)"
  },
  {
    "id": "fk-52",
    "fromTable": "imported_traces",
    "fromColumn": "created_by_user_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "imported_traces.created_by_user_id -> users(id)"
  },
  {
    "id": "fk-53",
    "fromTable": "imported_traces",
    "fromColumn": "updated_by_user_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "imported_traces.updated_by_user_id -> users(id)"
  },
  {
    "id": "fk-54",
    "fromTable": "datasets",
    "fromColumn": "project_id",
    "toTable": "projects",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "datasets.project_id -> projects(id)"
  },
  {
    "id": "fk-55",
    "fromTable": "datasets",
    "fromColumn": "created_by_user_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "datasets.created_by_user_id -> users(id)"
  },
  {
    "id": "fk-56",
    "fromTable": "datasets",
    "fromColumn": "updated_by_user_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "datasets.updated_by_user_id -> users(id)"
  },
  {
    "id": "fk-57",
    "fromTable": "dataset_variable_mappings",
    "fromColumn": "dataset_id, project_id",
    "toTable": "datasets",
    "toColumn": "id, project_id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "CONSTRAINT fk_mappings_dataset_project FOREIGN KEY (dataset_id, project_id) REFERENCES datasets (id, project_id) ON DELETE RESTRICT"
  },
  {
    "id": "fk-58",
    "fromTable": "dataset_variable_mappings",
    "fromColumn": "project_id",
    "toTable": "projects",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "dataset_variable_mappings.project_id -> projects(id)"
  },
  {
    "id": "fk-59",
    "fromTable": "dataset_variable_mappings",
    "fromColumn": "created_by_user_id",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "dataset_variable_mappings.created_by_user_id -> users(id)"
  },
  {
    "id": "fk-60",
    "fromTable": "dataset_execution_snapshots",
    "fromColumn": "execution_id",
    "toTable": "executions",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "dataset_execution_snapshots.execution_id -> executions(id)"
  },
  {
    "id": "fk-61",
    "fromTable": "dataset_execution_snapshots",
    "fromColumn": "dataset_id",
    "toTable": "datasets",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "dataset_execution_snapshots.dataset_id -> datasets(id)"
  },
  {
    "id": "fk-62",
    "fromTable": "scheduler_leases",
    "fromColumn": "owner_node_id",
    "toTable": "cluster_nodes",
    "toColumn": "node_id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "scheduler_leases.owner_node_id -> cluster_nodes(node_id)"
  },
  {
    "id": "fk-63",
    "fromTable": "dlq_archive_records",
    "fromColumn": "replayed_by",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "dlq_archive_records.replayed_by -> users(id)"
  },
  {
    "id": "fk-64",
    "fromTable": "dlq_archive_records",
    "fromColumn": "discarded_by",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "dlq_archive_records.discarded_by -> users(id)"
  },
  {
    "id": "fk-65",
    "fromTable": "transactional_outbox",
    "fromColumn": "replayed_from_dlq_record_id",
    "toTable": "dlq_archive_records",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "transactional_outbox.replayed_from_dlq_record_id -> dlq_archive_records(id)"
  },
  {
    "id": "fk-66",
    "fromTable": "infrastructure_incidents",
    "fromColumn": "acknowledged_by",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "infrastructure_incidents.acknowledged_by -> users(id)"
  },
  {
    "id": "fk-67",
    "fromTable": "infrastructure_incidents",
    "fromColumn": "resolved_by",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "infrastructure_incidents.resolved_by -> users(id)"
  },
  {
    "id": "fk-68",
    "fromTable": "artifact_upload_leases",
    "fromColumn": "execution_id",
    "toTable": "executions",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "artifact_upload_leases.execution_id -> executions(id)"
  },
  {
    "id": "fk-69",
    "fromTable": "executions",
    "fromColumn": "current_assignment_id, id, claimed_by_worker, worker_incarnation_id, claim_generation",
    "toTable": "execution_worker_assignments",
    "toColumn": "assignment_id, execution_id, worker_id, worker_incarnation_id, claim_generation",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "fk_executions_current_assignment -> execution_worker_assignments"
  },
  {
    "id": "fk-70",
    "fromTable": "transactional_outbox",
    "fromColumn": "replayed_from_dlq_record_id",
    "toTable": "transactional_outbox",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "transactional_outbox.replayed_from_dlq_record_id -> transactional_outbox(id)"
  },
  {
    "id": "fk-71",
    "fromTable": "infrastructure_incidents",
    "fromColumn": "closed_by",
    "toTable": "users",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "infrastructure_incidents.closed_by -> users(id)"
  },
  {
    "id": "fk-72",
    "fromTable": "infrastructure_incidents",
    "fromColumn": "superseded_by_incident_id",
    "toTable": "infrastructure_incidents",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "infrastructure_incidents.superseded_by_incident_id -> infrastructure_incidents(id)"
  },
  {
    "id": "fk-73",
    "fromTable": "dataset_execution_snapshots",
    "fromColumn": "suite_execution_id",
    "toTable": "suite_executions",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "dataset_execution_snapshots.suite_execution_id -> suite_executions(id)"
  },
  {
    "id": "fk-74",
    "fromTable": "projects",
    "fromColumn": "id, owner_id",
    "toTable": "project_memberships",
    "toColumn": "project_id, user_id",
    "cardinality": "one-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "fk_projects_owner_membership: projects(id, owner_id) -> project_memberships(project_id, user_id)"
  },
  {
    "id": "fk-75",
    "fromTable": "executions",
    "fromColumn": "parent_execution_id",
    "toTable": "executions",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "executions.parent_execution_id -> executions(id)"
  },
  {
    "id": "fk-76",
    "fromTable": "element_fingerprints",
    "fromColumn": "project_id",
    "toTable": "projects",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "element_fingerprints.project_id -> projects(id) ON DELETE CASCADE"
  },
  {
    "id": "fk-77",
    "fromTable": "locator_healing_proposals",
    "fromColumn": "project_id",
    "toTable": "projects",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "locator_healing_proposals.project_id -> projects(id) ON DELETE CASCADE"
  },
  {
    "id": "fk-78",
    "fromTable": "locator_healing_proposals",
    "fromColumn": "reference_fingerprint_id",
    "toTable": "element_fingerprints",
    "toColumn": "id",
    "cardinality": "many-to-one",
    "enforcement": "database-enforced",
    "constraintSummary": "locator_healing_proposals.reference_fingerprint_id -> element_fingerprints(id) ON DELETE SET NULL"
  }
];
