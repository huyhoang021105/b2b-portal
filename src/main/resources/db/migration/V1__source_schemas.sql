-- V1__source_schemas.sql: Baseline migration for B2B Portal 5 source schemas
-- Sets up extensions, roles, schemas, types, stub functions, and all 5 source schemas.

CREATE EXTENSION IF NOT EXISTS ltree;

-- Application roles required by source schemas
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'portal_app') THEN
        CREATE ROLE portal_app;
    END IF;
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'portal_authz_reader') THEN
        CREATE ROLE portal_authz_reader;
    END IF;
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'portal_casbin_writer') THEN
        CREATE ROLE portal_casbin_writer;
    END IF;
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'portal_casbin_loader') THEN
        CREATE ROLE portal_casbin_loader;
    END IF;
END $$;

-- Enum types referenced in authz.sql and ops.sql
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_type WHERE typname = 'role_tier_enum') THEN
        CREATE TYPE role_tier_enum AS ENUM ('SYSTEM', 'BIZ_TYPE', 'BIZ_INSTANCE');
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_type WHERE typname = 'policy_engine_enum') THEN
        CREATE TYPE policy_engine_enum AS ENUM ('LOCAL');
    END IF;
END $$;

-- Schemas
CREATE SCHEMA IF NOT EXISTS identity;
CREATE SCHEMA IF NOT EXISTS authz;
CREATE SCHEMA IF NOT EXISTS biz;
CREATE SCHEMA IF NOT EXISTS ops;
CREATE SCHEMA IF NOT EXISTS telemetry;
CREATE SCHEMA IF NOT EXISTS rpt;

-- Trigger function ops.touch_updated_at() required by identity.sql table triggers
CREATE OR REPLACE FUNCTION ops.touch_updated_at() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    NEW.updated_at := NOW();
    RETURN NEW;
END;
$$;

-- Sequences required by telemetry.sql default nextval expressions
CREATE SEQUENCE IF NOT EXISTS telemetry.battery_attachment_event_id_seq;
CREATE SEQUENCE IF NOT EXISTS telemetry.battery_firmware_event_id_seq;


-- ============================================================================
-- 1. IDENTITY SCHEMA
-- ============================================================================
SET search_path = identity, public;

create table user_account
(
    id             bigint                                             not null
        primary key,
    country_code   text                                               not null
        constraint user_account_country_check
            check (length(country_code) = 2)
        constraint user_account_country_code_lower_ck
            check (country_code = lower(country_code)),
    keycloak_sub   text                                               not null,
    keycloak_realm text                     default 'vn-portal'::text not null,
    email          text,
    display_name   text,
    active         boolean                  default true              not null,
    created_at     timestamp with time zone default now()             not null,
    updated_at     timestamp with time zone default now()             not null,
    first_login_at timestamp with time zone,
    first_name     text,
    last_name      text,
    username       text                                               not null
        constraint user_account_username_lower_ck
            check ((username = lower(username)) AND ((char_length(username) >= 1) AND (char_length(username) <= 254))),
    phone          text
        constraint user_account_phone_length
            check ((phone IS NULL) OR ((char_length(phone) >= 4) AND (char_length(phone) <= 32))),
    constraint user_account_keycloak_sub_unique
        unique (keycloak_realm, keycloak_sub),
    constraint user_account_email_or_phone
        check ((email IS NOT NULL) OR (phone IS NOT NULL))
);

comment on column user_account.keycloak_realm is 'Keycloak realm that owns this account (e.g. vn-portal, global). With keycloak_sub it forms the JIT identity key — a sub is unique only within its realm.';

comment on column user_account.first_name is 'User given name ("Tên") — mirrors Keycloak firstName. Nullable supplement to display_name.';

comment on column user_account.last_name is 'User family name ("Họ và tên đệm") — mirrors Keycloak lastName. Nullable supplement to display_name.';

comment on column user_account.username is 'Định danh đăng nhập chính, bất biến. Sinh từ tên: tên gọi + initials của họ+đệm, trùng thì thêm hậu tố số (tungnd, tungnd1...). Hàng có trước migration-066 mang giá trị lower(email) vì Keycloak khi đó dùng email làm username.';

comment on column user_account.phone is 'Số điện thoại dạng E.164. Không bắt buộc, nhưng đã có thì không được trùng: một số = một người. Là một trong ba định danh duy nhất (username/email/phone) để nhận ra tài khoản.';

alter table user_account
    owner to b2b_portal;

create table organization
(
    id                 bigint                                 not null
        primary key,
    country_code       text                                   not null
        constraint organization_country_check
            check (length(country_code) = 2)
        constraint organization_country_code_lower_ck
            check (country_code = lower(country_code)),
    slug               text                                   not null
        constraint organization_slug_format
            check (slug ~ '^[a-z0-9][a-z0-9_-]{1,62}$'::text),
    display_name       text                                   not null,
    domain             text
        constraint organization_domain_format
            check ((domain IS NULL) OR
                   (domain ~ '^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+$'::text)),
    keycloak_org_id    uuid,
    keycloak_org_alias text
        constraint organization_keycloak_org_alias_format
            check ((keycloak_org_alias IS NULL) OR (keycloak_org_alias ~ '^[a-z0-9][a-z0-9\-_]{1,62}$'::text)),
    active             boolean                  default true  not null,
    created_at         timestamp with time zone default now() not null,
    updated_at         timestamp with time zone default now() not null,
    legal_name         text,
    tax_code           text,
    logo_object_key    text,
    address            jsonb
        constraint organization_address_shape_check
            check ((address IS NULL) OR (jsonb_typeof(address) = 'object'::text)),
    website            text
        constraint organization_website_format
            check ((website IS NULL) OR (website ~* '^https?://'::text)),
    industry           text,
    created_by_user_id bigint
        references user_account,
    updated_by_user_id bigint
        references user_account,
    oneid              text,
    entity_id          text,
    sap_id             text,
    source             text,
    is_b2b             boolean                  default false not null
);

comment on column organization.logo_object_key is 'Organization logo — MinIO object key in the b2b-public bucket. Resolved to a public URL on read. Nullable.';

alter table organization
    owner to b2b_portal;

create index idx_organization_address_gin
    on organization using gin (address)
    where (address IS NOT NULL);

create unique index idx_organization_domain
    on organization (domain)
    where (domain IS NOT NULL);

create unique index idx_organization_keycloak_org_alias
    on organization (keycloak_org_alias)
    where (keycloak_org_alias IS NOT NULL);

create unique index idx_organization_keycloak_org_id
    on organization (keycloak_org_id)
    where (keycloak_org_id IS NOT NULL);

create unique index idx_organization_slug_per_country
    on organization (country_code, slug);

create unique index idx_organization_tax_code_per_country
    on organization (country_code, tax_code)
    where (tax_code IS NOT NULL);

create unique index idx_organization_oneid_per_country
    on organization (country_code, oneid)
    where (oneid IS NOT NULL);

create unique index idx_organization_entity_id_per_country
    on organization (country_code, entity_id)
    where (entity_id IS NOT NULL);

create unique index idx_organization_sap_id_per_country
    on organization (country_code, sap_id)
    where (sap_id IS NOT NULL);

create trigger trg_organization_touch
    before update
    on organization
    for each row
execute procedure ops.touch_updated_at();

create policy organization_modify_policy on organization
    as permissive
    for all
    using (country_code = current_setting('app.country_code'::text, true))
    with check (country_code = current_setting('app.country_code'::text, true));

create policy organization_select_policy on organization
    as permissive
    for select
    using (country_code = current_setting('app.country_code'::text, true));

grant delete, insert, select, update on organization to portal_app;

create table organization_lock
(
    organization_id bigint                                 not null
        primary key
        references organization
            on delete cascade,
    lock_origin     text                                   not null
        constraint organization_lock_origin_check
            check (lock_origin = ANY (ARRAY ['DIRECT'::text, 'CASCADE'::text])),
    lock_reason     text,
    locked_by       bigint,
    locked_at       timestamp with time zone default now() not null
);

comment on table organization_lock is '1:0..1 lock-metadata satellite of identity.organization. A row exists only while the organization is locked; lock_origin DIRECT = admin-locked on this row, CASCADE = locked because an ancestor was locked.';

comment on column organization_lock.lock_origin is 'DIRECT = locked by an admin on this row; CASCADE = locked because an ancestor was locked.';

alter table organization_lock
    owner to b2b_portal;

create policy organization_lock_modify_policy on organization_lock
    as permissive
    for all
    using (EXISTS (SELECT 1
                   FROM organization o
                   WHERE (o.id = organization_lock.organization_id)))
    with check (EXISTS (SELECT 1
                        FROM organization o
                        WHERE (o.id = organization_lock.organization_id)));

create policy organization_lock_select_policy on organization_lock
    as permissive
    for select
    using (EXISTS (SELECT 1
                   FROM organization o
                   WHERE (o.id = organization_lock.organization_id)));

grant delete, insert, select, update on organization_lock to portal_app;

create table organization_contract
(
    organization_id     bigint not null
        primary key
        references organization
            on delete cascade,
    contract_start_date date,
    contract_end_date   date,
    constraint organization_contract_dates_order
        check ((contract_end_date IS NULL) OR (contract_start_date IS NULL) OR
               (contract_end_date >= contract_start_date))
);

comment on table organization_contract is '1:0..1 contract-window satellite of identity.organization. A row exists only while the org has a contract start/end set — legal-entity attributes stay on organization.';

alter table organization_contract
    owner to b2b_portal;

create policy organization_contract_modify_policy on organization_contract
    as permissive
    for all
    using (EXISTS (SELECT 1
                   FROM organization o
                   WHERE (o.id = organization_contract.organization_id)))
    with check (EXISTS (SELECT 1
                        FROM organization o
                        WHERE (o.id = organization_contract.organization_id)));

create policy organization_contract_select_policy on organization_contract
    as permissive
    for select
    using (EXISTS (SELECT 1
                   FROM organization o
                   WHERE (o.id = organization_contract.organization_id)));

grant delete, insert, select, update on organization_contract to portal_app;

create table organization_legal_document
(
    id              bigint                                 not null
        primary key,
    organization_id bigint                                 not null
        references organization
            on delete cascade,
    country_code    text                                   not null
        constraint organization_legal_document_country_check
            check (length(country_code) = 2)
        constraint organization_legal_document_country_code_lower_ck
            check (country_code = lower(country_code)),
    doc_type        text                                   not null
        constraint organization_legal_document_doc_type_check
            check (doc_type = ANY (ARRAY ['BUSINESS_LICENSE'::text, 'TAX_CERTIFICATE'::text, 'OTHER'::text])),
    object_key      text                                   not null
        constraint organization_legal_document_object_key_unique
            unique,
    file_name       text                                   not null,
    content_type    text                                   not null
        constraint organization_legal_document_content_type_check
            check (content_type = ANY (ARRAY ['application/pdf'::text, 'image/png'::text, 'image/jpeg'::text])),
    size_bytes      bigint                                 not null
        constraint organization_legal_document_size_check
            check ((size_bytes > 0) AND (size_bytes <= 10485760)),
    uploaded_by     bigint
                                                           references user_account
                                                               on delete set null,
    uploaded_at     timestamp with time zone default now() not null
);

comment on table organization_legal_document is 'Legal documents attached to an organization (Hồ sơ pháp lý). BRD-001 US5: max 5 files/org enforced app-side; max 10MB/file enforced both app-side and via CHECK.';

comment on column organization_legal_document.doc_type is 'BUSINESS_LICENSE = Giấy phép kinh doanh; TAX_CERTIFICATE = Chứng nhận thuế; OTHER = Tài liệu khác.';

comment on column organization_legal_document.object_key is 'MinIO object key in the b2b-private bucket. Resolved to a short-lived presigned URL on download.';

alter table organization_legal_document
    owner to b2b_portal;

create index idx_organization_legal_document_per_org
    on organization_legal_document (organization_id asc, uploaded_at desc);

create policy old_modify_policy on organization_legal_document
    as permissive
    for all
    using (country_code = current_setting('app.country_code'::text, true))
    with check (country_code = current_setting('app.country_code'::text, true));

create policy old_select_policy on organization_legal_document
    as permissive
    for select
    using (country_code = current_setting('app.country_code'::text, true));

grant delete, insert, select, update on organization_legal_document to portal_app;

create unique index user_account_email_lower_unique
    on user_account (country_code, lower(email));

create unique index user_account_username_lower_unique
    on user_account (country_code, lower(username));

create unique index user_account_phone_unique
    on user_account (phone)
    where (phone IS NOT NULL);

comment on index user_account_phone_unique is 'Partial index nên nhiều tài khoản cùng để phone NULL vẫn hợp lệ. E.164 là duy nhất toàn cầu nên không cần khoá thêm theo country_code.';

create trigger trg_user_account_touch
    before update
    on user_account
    for each row
execute procedure ops.touch_updated_at();

create policy user_account_modify_policy on user_account
    as permissive
    for all
    using (country_code = current_setting('app.country_code'::text, true))
    with check (country_code = current_setting('app.country_code'::text, true));

create policy user_account_select_policy on user_account
    as permissive
    for select
    using (country_code = current_setting('app.country_code'::text, true));

grant delete, insert, select, update on user_account to portal_app;

grant select on user_account to portal_authz_reader;

create table user_account_lock
(
    user_account_id bigint                                 not null
        primary key
        references user_account
            on delete cascade,
    lock_origin     text                                   not null
        constraint user_account_lock_origin_check
            check (lock_origin = ANY (ARRAY ['DIRECT'::text, 'CASCADE'::text])),
    lock_reason     text,
    locked_by       bigint,
    locked_at       timestamp with time zone default now() not null
);

comment on table user_account_lock is '1:0..1 lock-metadata satellite of identity.user_account. A row exists only while the account is locked; lock_origin DIRECT = admin-locked on this row, CASCADE = locked because an ancestor tenant was locked.';

comment on column user_account_lock.lock_origin is 'DIRECT = disabled by an admin on this row; CASCADE = locked because an ancestor was locked.';

alter table user_account_lock
    owner to b2b_portal;

create policy user_account_lock_modify_policy on user_account_lock
    as permissive
    for all
    using (EXISTS (SELECT 1
                   FROM user_account ua
                   WHERE (ua.id = user_account_lock.user_account_id)))
    with check (EXISTS (SELECT 1
                        FROM user_account ua
                        WHERE (ua.id = user_account_lock.user_account_id)));

create policy user_account_lock_select_policy on user_account_lock
    as permissive
    for select
    using (EXISTS (SELECT 1
                   FROM user_account ua
                   WHERE (ua.id = user_account_lock.user_account_id)));

grant delete, insert, select, update on user_account_lock to portal_app;

create table user_profile
(
    user_account_id   bigint                                 not null
        primary key
        references user_account
            on delete cascade,
    avatar_object_key text
        constraint user_profile_avatar_object_key_length
            check ((avatar_object_key IS NULL) OR (char_length(avatar_object_key) <= 1024)),
    dob               date
        constraint user_profile_dob_past
            check ((dob IS NULL) OR (dob <= CURRENT_DATE)),
    address           text
        constraint user_profile_address_length
            check ((address IS NULL) OR (char_length(address) <= 500)),
    locale            text
        constraint user_profile_locale_format
            check ((locale IS NULL) OR (locale ~ '^[a-z]{2}(-[A-Z]{2})?$'::text)),
    timezone          text
        constraint user_profile_timezone_length
            check ((timezone IS NULL) OR (char_length(timezone) <= 64)),
    updated_at        timestamp with time zone default now() not null,
    job_title         text
        constraint user_profile_job_title_length
            check ((job_title IS NULL) OR (char_length(job_title) <= 150)),
    note              text
        constraint user_profile_note_length
            check ((note IS NULL) OR (char_length(note) <= 1000))
);

comment on table user_profile is '1:1 satellite of identity.user_account holding self-service editable profile fields. Lazy-created on first update.';

comment on column user_profile.avatar_object_key is 'User avatar — MinIO object key in the b2b-public bucket. Resolved to a public URL on read. Nullable, max 1024 chars.';

comment on column user_profile.job_title is 'Chức danh — admin-managed job title, set at invite and editable later. Nullable, max 150 chars.';

comment on column user_profile.note is 'Ghi chú — admin-managed free-text note about the user. Nullable, max 1000 chars.';

alter table user_profile
    owner to b2b_portal;

create trigger trg_user_profile_touch
    before update
    on user_profile
    for each row
execute procedure ops.touch_updated_at();

create policy user_profile_modify_policy on user_profile
    as permissive
    for all
    using (EXISTS (SELECT 1
                   FROM user_account ua
                   WHERE (ua.id = user_profile.user_account_id)))
    with check (EXISTS (SELECT 1
                        FROM user_account ua
                        WHERE (ua.id = user_profile.user_account_id)));

create policy user_profile_select_policy on user_profile
    as permissive
    for select
    using (EXISTS (SELECT 1
                   FROM user_account ua
                   WHERE (ua.id = user_profile.user_account_id)));

grant delete, insert, select, update on user_profile to portal_app;

create table biz_type
(
    id                      text                                              not null
        primary key,
    tier                    text                                              not null
        constraint biz_type_tier_check
            check (tier = ANY (ARRAY ['SYSTEM'::text, 'BUSINESS'::text])),
    display_name            text                                              not null,
    allowed_child_biz_types text[]                   default ARRAY []::text[] not null,
    created_at              timestamp with time zone default now()            not null
);

comment on table biz_type is 'Global catalog of valid business kinds for identity.tenant.biz_type_id. Country-agnostic, NOT RLS-protected. tier=SYSTEM (apex, seed-only e.g. HQ) vs BUSINESS (a customer vertical e.g. FLEET). allowed_child_biz_types is the parent->child hierarchy allow-list. Adding a vertical = a new row here plus its module artifacts.';

alter table biz_type
    owner to b2b_portal;

create table tenant
(
    id                      bigint                                                    not null
        primary key,
    country_code            text                                                      not null
        constraint tenant_country_check
            check (length(country_code) = 2)
        constraint tenant_country_code_lower_ck
            check (country_code = lower(country_code)),
    tenant_path             ltree                                                     not null
        unique
        constraint tenant_depth_check
            check (nlevel(tenant_path) <= 8),
    parent_tenant_id        bigint
        references tenant,
    biz_type_id             text                                                      not null
        constraint tenant_biz_type_fk
            references biz_type,
    org_unit_type           text
        constraint tenant_org_unit_type_enum_check
            check ((org_unit_type IS NULL) OR
                   (org_unit_type = ANY (ARRAY ['REGION'::text, 'BRANCH'::text, 'DEPARTMENT'::text]))),
    display_name            text                                                      not null,
    active                  boolean                  default true                     not null,
    created_at              timestamp with time zone default now()                    not null,
    updated_at              timestamp with time zone default now()                    not null,
    organization_id         bigint
        references organization,
    keycloak_org_group_id   uuid,
    short_code              text
        constraint tenant_short_code_format
            check ((short_code IS NULL) OR (short_code ~ '^[a-z0-9][a-z0-9_-]{1,62}$'::text)),
    description             text,
    logo_url                text,
    address                 jsonb
        constraint tenant_address_shape_check
            check ((address IS NULL) OR (jsonb_typeof(address) = 'object'::text)),
    timezone                text                     default 'Asia/Ho_Chi_Minh'::text not null,
    contact_person_name     text,
    contact_phone_encrypted bytea,
    contact_email           text
        constraint tenant_contact_email_format
            check ((contact_email IS NULL) OR (contact_email ~* '^[a-z0-9._%+-]+@[a-z0-9.-]+\.[a-z]{2,}$'::text)),
    status                  text                     default 'ACTIVE'::text           not null
        constraint tenant_status_check
            check (status = ANY (ARRAY ['ACTIVE'::text, 'SUSPENDED'::text, 'TERMINATED'::text])),
    created_by_user_id      bigint
        references user_account,
    updated_by_user_id      bigint
        references user_account,
    oneid                   text,
    sap_id                  text,
    constraint tenant_org_unit_type_consistency
        check ((org_unit_type IS NULL) OR (biz_type_id <> 'HQ'::text))
);

comment on column tenant.biz_type_id is 'The business kind of the organization, FK to identity.biz_type. Seeded with HQ (platform apex, seed-only) and FLEET (a fleet-operating customer org). Adding a vertical is a catalog row, not a code/CHECK edit. Internal structure (region/branch/department) is carried by org_unit_type, not biz_type.';

comment on column tenant.org_unit_type is 'Organizational-unit kind within an organization tree: REGION (Vùng), BRANCH (Chi nhánh), DEPARTMENT (Bộ phận). Descriptive only — NOT a biz_type. Allowed on any non-HQ biz_type (every business vertical), not an enumerated allow-list, so a new vertical never needs its own migration to unlock this.';

comment on column tenant.oneid is 'OneProfile oneID for this tenant node (nullable). Nearest-wins up the ltree; falls back to organization.oneid.';

comment on column tenant.sap_id is 'OneProfile/SAP id for this tenant node (nullable). Mirrors organization.sap_id at the tenant level.';

alter table tenant
    owner to b2b_portal;

create index idx_tenant_address_gin
    on tenant using gin (address)
    where (address IS NOT NULL);

create index idx_tenant_biz_type
    on tenant (biz_type_id);

create index idx_tenant_org_unit_type
    on tenant (org_unit_type)
    where (org_unit_type IS NOT NULL);

create unique index idx_tenant_keycloak_org_group_id
    on tenant (keycloak_org_group_id)
    where (keycloak_org_group_id IS NOT NULL);

create index idx_tenant_organization
    on tenant (organization_id)
    where (organization_id IS NOT NULL);

create index idx_tenant_parent
    on tenant (parent_tenant_id);

create index idx_tenant_path_gist
    on tenant using gist (tenant_path);

create unique index idx_tenant_short_code_per_org
    on tenant (organization_id, short_code)
    where ((short_code IS NOT NULL) AND (organization_id IS NOT NULL));

create index idx_tenant_status_non_active
    on tenant (status)
    where (status <> 'ACTIVE'::text);

create trigger trg_tenant_touch
    before update
    on tenant
    for each row
execute procedure ops.touch_updated_at();

create policy tenant_modify_policy on tenant
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND
                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                  (tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
                  (tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy tenant_select_policy on tenant
    as permissive
    for select
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

grant delete, insert, select, update on tenant to portal_app;

grant select on tenant to portal_authz_reader;

create table tenant_lock
(
    tenant_id   bigint                                 not null
        primary key
        references tenant
            on delete cascade,
    lock_origin text                                   not null
        constraint tenant_lock_origin_check
            check (lock_origin = ANY (ARRAY ['DIRECT'::text, 'CASCADE'::text])),
    lock_reason text,
    locked_by   bigint,
    locked_at   timestamp with time zone default now() not null
);

comment on table tenant_lock is '1:0..1 lock-metadata satellite of identity.tenant. A row exists only while the tenant is non-ACTIVE (SUSPENDED/TERMINATED); lock_origin DIRECT = suspended by an admin on this row, CASCADE = suspended because an ancestor was locked.';

comment on column tenant_lock.lock_origin is 'DIRECT = suspended/terminated by an admin on this row; CASCADE = suspended because an ancestor was locked.';

alter table tenant_lock
    owner to b2b_portal;

create policy tenant_lock_modify_policy on tenant_lock
    as permissive
    for all
    using (EXISTS (SELECT 1
                   FROM tenant t
                   WHERE (t.id = tenant_lock.tenant_id)))
    with check (EXISTS (SELECT 1
                        FROM tenant t
                        WHERE (t.id = tenant_lock.tenant_id)));

create policy tenant_lock_select_policy on tenant_lock
    as permissive
    for select
    using (EXISTS (SELECT 1
                   FROM tenant t
                   WHERE (t.id = tenant_lock.tenant_id)));

grant delete, insert, select, update on tenant_lock to portal_app;

create table user_membership
(
    id                bigint                                          not null
        primary key,
    country_code      text                                            not null
        constraint user_membership_country_check
            check (length(country_code) = 2)
        constraint user_membership_country_code_lower_ck
            check (country_code = lower(country_code)),
    user_account_id   bigint                                          not null
        references user_account,
    primary_tenant_id bigint                                          not null
        references tenant,
    is_primary        boolean                  default false          not null,
    status            text                     default 'ACTIVE'::text not null
        constraint user_membership_status_check
            check (status = ANY (ARRAY ['ACTIVE'::text, 'SUSPENDED'::text, 'EXPIRED'::text])),
    active_from       timestamp with time zone,
    active_until      timestamp with time zone,
    created_at        timestamp with time zone default now()          not null,
    constraint user_membership_user_org_unique
        unique (user_account_id, primary_tenant_id)
);

alter table user_membership
    owner to b2b_portal;

create index idx_user_membership_primary
    on user_membership (user_account_id)
    where (is_primary = true);

create index idx_user_membership_primary_tenant
    on user_membership (primary_tenant_id);

create index idx_user_membership_user
    on user_membership (user_account_id);

create unique index uq_user_membership_single_active_primary
    on user_membership (user_account_id)
    where (is_primary AND (status = 'ACTIVE'::text));

comment on index uq_user_membership_single_active_primary is 'Mỗi user chỉ được có một membership neo (is_primary) đang ACTIVE. Neo quyết định primary_tenant_path/active_tenant_path đẩy sang Keycloak và miền HQ hay ORG của tài khoản, nên hai neo là dữ liệu hỏng chứ không phải trạng thái hợp lệ.';

create policy user_membership_modify_policy on user_membership
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND (EXISTS (SELECT 1
                                                                                         FROM tenant t
                                                                                         WHERE ((t.id = user_membership.primary_tenant_id) AND
                                                                                                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                                                                                                  (t.tenant_path =
                                                                                                   (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                                                                                                 ((current_setting('app.scope_mode'::text, true) =
                                                                                                   'SELF_AND_CHILDREN'::text) AND
                                                                                                  (t.tenant_path <@
                                                                                                   (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                                                                                                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text))))))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND (EXISTS (SELECT 1
                                                                                              FROM tenant t
                                                                                              WHERE ((t.id = user_membership.primary_tenant_id) AND
                                                                                                     (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                                                                                                       (t.tenant_path =
                                                                                                        (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                                                                                                      ((current_setting('app.scope_mode'::text, true) =
                                                                                                        'SELF_AND_CHILDREN'::text) AND
                                                                                                       (t.tenant_path <@
                                                                                                        (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                                                                                                      (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text))))));

create policy user_membership_select_policy on user_membership
    as permissive
    for select
    using ((country_code = current_setting('app.country_code'::text, true)) AND (EXISTS (SELECT 1
                                                                                         FROM tenant t
                                                                                         WHERE ((t.id = user_membership.primary_tenant_id) AND
                                                                                                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                                                                                                  (t.tenant_path =
                                                                                                   (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                                                                                                 ((current_setting('app.scope_mode'::text, true) =
                                                                                                   'SELF_AND_CHILDREN'::text) AND
                                                                                                  (t.tenant_path <@
                                                                                                   (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                                                                                                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text))))));

grant delete, insert, select, update on user_membership to portal_app;

grant select on user_membership to portal_authz_reader;

grant select on biz_type to portal_app;

grant select on biz_type to portal_authz_reader;

create table feature_flag_override
(
    id              bigint                                 not null
        primary key,
    country_code    text                                   not null
        constraint feature_flag_override_country_code_lower_ck
            check (country_code = lower(country_code)),
    flag_code       text                                   not null
        constraint feature_flag_override_code_format
            check (flag_code ~ '^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$'::text),
    organization_id bigint
        references organization
            on delete cascade,
    enabled         boolean                                not null,
    updated_by      bigint,
    created_at      timestamp with time zone default now() not null,
    updated_at      timestamp with time zone default now() not null
);

comment on table feature_flag_override is 'Boolean overrides of code-defined feature flags (FeatureFlag enum is the catalog). organization_id NULL = country-wide override set by HQ; non-NULL = per-organization override. Resolution: org override > global override > code default. Rows exist only for flags an HQ admin has toggled.';

comment on column feature_flag_override.organization_id is 'NULL = country-wide (global) override; non-NULL = override scoped to one organization.';

alter table feature_flag_override
    owner to b2b_portal;

create unique index feature_flag_override_global_uq
    on feature_flag_override (country_code, flag_code)
    where (organization_id IS NULL);

create unique index feature_flag_override_org_uq
    on feature_flag_override (country_code, flag_code, organization_id)
    where (organization_id IS NOT NULL);

create policy feature_flag_override_modify_policy on feature_flag_override
    as permissive
    for all
    using (country_code = current_setting('app.country_code'::text, true))
    with check (country_code = current_setting('app.country_code'::text, true));

create policy feature_flag_override_select_policy on feature_flag_override
    as permissive
    for select
    using (country_code = current_setting('app.country_code'::text, true));

grant delete, insert, select, update on feature_flag_override to portal_app;

create table organization_info
(
    organization_id              bigint                                 not null
        primary key
        constraint organization_info_organization_fk
            references organization
            on delete cascade,
    representative_name          text,
    representative_id_number     text,
    representative_id_issue_by   text,
    representative_id_issue_date text,
    address                      text,
    ward                         text,
    district                     text,
    city                         text,
    region                       text,
    country                      text,
    op_id                        text,
    id_type                      integer,
    id_issue_date                text,
    id_issue_by                  text,
    customer_type                integer,
    customer_group               text,
    job_level                    text,
    gender                       integer,
    dob                          text,
    referral_code                text,
    account                      text,
    vin_club_id                  text,
    budget_rel_code              text,
    account_escooter             text,
    op_created_at                text,
    op_updated_at                text,
    email_verified               boolean,
    tel_verified                 boolean,
    synced_at                    timestamp with time zone default now() not null,
    created_at                   timestamp with time zone default now() not null,
    updated_at                   timestamp with time zone default now() not null,
    email                        text,
    tel                          text
);

comment on table organization_info is 'Extended organization information (1:1 with organization). Source-agnostic; today populated from a OneProfile MST lookup. The representative is reference data, never a user_account.';

alter table organization_info
    owner to b2b_portal;

create policy organization_info_modify_policy on organization_info
    as permissive
    for all
    using (EXISTS (SELECT 1
                   FROM organization o
                   WHERE (o.id = organization_info.organization_id)))
    with check (EXISTS (SELECT 1
                        FROM organization o
                        WHERE (o.id = organization_info.organization_id)));

create policy organization_info_select_policy on organization_info
    as permissive
    for select
    using (EXISTS (SELECT 1
                   FROM organization o
                   WHERE (o.id = organization_info.organization_id)));

grant delete, insert, select, update on organization_info to portal_app;

create table user_consent
(
    id               bigint                                 not null
        primary key,
    country_code     text                                   not null
        constraint user_consent_country_check
            check (length(country_code) = 2),
    user_account_id  bigint                                 not null
        constraint user_consent_user_account_fk
            references user_account,
    document_type    text                                   not null
        constraint user_consent_document_type_check
            check (document_type = ANY (ARRAY ['TERMS'::text, 'PRIVACY_NOTICE'::text])),
    document_version text                                   not null,
    locale           text                                   not null,
    accepted_at      timestamp with time zone               not null,
    kc_event_id      text                                   not null,
    created_at       timestamp with time zone default now() not null
);

comment on table user_consent is 'Sổ cái consent: user đồng ý tài liệu pháp lý (TERMS / PRIVACY_NOTICE) version nào, locale nào, lúc nào. Ghi từ event Keycloak qua webhook nội bộ. document_version ràng nội dung qua manifest hash + file bất biến (git). Immutable ledger — mỗi (user, doc, version) đúng 1 dòng.';

alter table user_consent
    owner to b2b_portal;

create unique index uq_user_consent
    on user_consent (user_account_id, document_type, document_version);

create policy user_consent_select_policy on user_consent
    as permissive
    for select
    using (country_code = current_setting('app.country_code'::text, true));

create policy user_consent_modify_policy on user_consent
    as permissive
    for all
    using (country_code = current_setting('app.country_code'::text, true))
    with check (country_code = current_setting('app.country_code'::text, true));

grant delete, insert, select, update on user_consent to portal_app;

create function backfill_tenant_organization_id() returns trigger
    language plpgsql
as
$$
BEGIN
    IF NEW.organization_id IS NULL AND NEW.parent_tenant_id IS NOT NULL THEN
        SELECT organization_id INTO NEW.organization_id
        FROM identity.tenant
        WHERE id = NEW.parent_tenant_id;
    END IF;
    RETURN NEW;
END;
$$;

alter function backfill_tenant_organization_id() owner to b2b_portal;

create trigger trg_tenant_backfill_organization_id
    before insert
    on tenant
    for each row
execute procedure backfill_tenant_organization_id();

create function cascade_tenant_path() returns trigger
    language plpgsql
as
$$
BEGIN
    -- authz
    UPDATE authz.user_role_assignment SET scope_node = NEW.tenant_path
      WHERE scope_node = OLD.tenant_path;
    -- biz: owning_tenant_path
    UPDATE biz.vehicle             SET owning_tenant_path = NEW.tenant_path WHERE owning_tenant_path = OLD.tenant_path;
    UPDATE biz.driver              SET owning_tenant_path = NEW.tenant_path WHERE owning_tenant_path = OLD.tenant_path;
    UPDATE biz.trip                SET owning_tenant_path = NEW.tenant_path WHERE owning_tenant_path = OLD.tenant_path;
    UPDATE biz.odometer_reading    SET owning_tenant_path = NEW.tenant_path WHERE owning_tenant_path = OLD.tenant_path;
    UPDATE biz.vehicle_command     SET owning_tenant_path = NEW.tenant_path WHERE owning_tenant_path = OLD.tenant_path;
    UPDATE biz.asset_assignment    SET owning_tenant_path = NEW.tenant_path WHERE owning_tenant_path = OLD.tenant_path;
    UPDATE biz.vehicle_assignment  SET owning_tenant_path = NEW.tenant_path WHERE owning_tenant_path = OLD.tenant_path;
    UPDATE biz.contract            SET owning_tenant_path = NEW.tenant_path WHERE owning_tenant_path = OLD.tenant_path;
    UPDATE biz.vehicle_ownership   SET owning_tenant_path = NEW.tenant_path WHERE owning_tenant_path = OLD.tenant_path;
    UPDATE biz.vehicle_delegation  SET owning_tenant_path = NEW.tenant_path WHERE owning_tenant_path = OLD.tenant_path;
    -- biz: holder/requester path variants
    UPDATE biz.trip            SET holder_tenant_path   = NEW.tenant_path WHERE holder_tenant_path   = OLD.tenant_path;
    UPDATE biz.active_trip     SET holder_tenant_path   = NEW.tenant_path WHERE holder_tenant_path   = OLD.tenant_path;
    UPDATE biz.odometer_daily  SET holder_tenant_path   = NEW.tenant_path WHERE holder_tenant_path   = OLD.tenant_path;
    UPDATE biz.export_job      SET requester_tenant_path = NEW.tenant_path WHERE requester_tenant_path = OLD.tenant_path;
    RETURN NULL;
END;
$$;

alter function cascade_tenant_path() owner to b2b_portal;

create trigger trg_tenant_path_cascade
    after update
        of tenant_path
    on tenant
    for each row
    when (old.tenant_path IS DISTINCT FROM new.tenant_path)
execute procedure cascade_tenant_path();




-- ============================================================================
-- 2. AUTHZ SCHEMA
-- ============================================================================
SET search_path = authz, identity, public;

create table app_role
(
    role_code         text                                   not null
        primary key,
    name              text                                   not null,
    description       text                                   not null,
    tier              role_tier_enum                         not null,
    biz_type_id       text
        constraint app_role_biz_type_fk
            references identity.biz_type,
    deprecated        boolean                  default false not null,
    created_at        timestamp with time zone default now() not null,
    owner_tenant_path ltree,
    constraint app_role_biz_type_consistency
        check (((tier = 'SYSTEM'::role_tier_enum) AND (biz_type_id IS NULL)) OR
               ((tier = ANY (ARRAY ['BIZ_TYPE'::role_tier_enum, 'BIZ_INSTANCE'::role_tier_enum])) AND
                (biz_type_id IS NOT NULL)))
);

alter table app_role
    owner to b2b_portal;

create index idx_app_role_biz_type
    on app_role (biz_type_id);

create index idx_app_role_tier
    on app_role (tier);

grant delete, insert, select, update on app_role to portal_app;

grant select on app_role to portal_authz_reader;

create table casbin_abac_rule
(
    id    bigserial
        primary key,
    ptype varchar(10) not null,
    v0    varchar(255),
    v1    varchar(255),
    v2    varchar(255),
    v3    varchar(255),
    v4    varchar(255),
    v5    varchar(255),
    constraint casbin_abac_rule_action_required
        check (((ptype)::text <> 'p'::text) OR ((v0 IS NOT NULL) AND ((v0)::text <> '*'::text)))
);

comment on table casbin_abac_rule is 'Canonical Casbin ABAC policy table (p = act). RLS intentionally disabled: policies are globally readable; writes go through portal_casbin_writer plus audit trigger.';

alter table casbin_abac_rule
    owner to b2b_portal;

grant select, usage on sequence casbin_abac_rule_id_seq to portal_casbin_writer;

create index idx_casbin_abac_rule_ptype
    on casbin_abac_rule (ptype);

create index idx_casbin_abac_rule_v0
    on casbin_abac_rule (v0);

create unique index uq_casbin_abac_rule_policy
    on casbin_abac_rule (ptype, v0, v1, v2, v3, v4, v5)
    nulls not distinct;

grant select on casbin_abac_rule to portal_app;

grant select on casbin_abac_rule to portal_authz_reader;

grant delete, insert, select, update on casbin_abac_rule to portal_casbin_writer;

create table casbin_rule
(
    id    bigserial
        primary key,
    ptype varchar(10) not null,
    v0    varchar(255),
    v1    varchar(255),
    v2    varchar(255),
    v3    varchar(255),
    v4    varchar(255),
    v5    varchar(255),
    constraint casbin_rule_no_wildcard_perm
        check (((ptype)::text <> 'p'::text) OR
               ((v2 IS NOT NULL) AND (v3 IS NOT NULL) AND ((v2)::text <> '*'::text) AND ((v3)::text <> '*'::text)))
);

comment on table casbin_rule is 'Canonical Casbin policy table. RLS intentionally disabled: policies are globally readable; writes go through portal_casbin_writer plus audit trigger.';

alter table casbin_rule
    owner to b2b_portal;

grant select, usage on sequence casbin_rule_id_seq to portal_app;

grant select, usage on sequence casbin_rule_id_seq to portal_casbin_writer;

create index idx_casbin_rule_ptype
    on casbin_rule (ptype);

create index idx_casbin_rule_v0
    on casbin_rule (v0);

create index idx_casbin_rule_v1
    on casbin_rule (v1);

create index idx_casbin_rule_v2
    on casbin_rule (v2);

create unique index uq_casbin_rule_policy
    on casbin_rule (ptype, v0, v1, v2, v3, v4, v5)
    nulls not distinct;

grant delete, insert, select, update on casbin_rule to portal_app;

grant select on casbin_rule to portal_authz_reader;

grant delete, insert, select, update on casbin_rule to portal_casbin_writer;

create table permission
(
    permission_code text                                   not null
        primary key
        constraint permission_code_format
            check (permission_code ~ '^[a-z]+(:[a-z\-_]+){2}$'::text),
    namespace       text                                   not null,
    resource        text                                   not null,
    action          text                                   not null,
    description     text                                   not null,
    deprecated      boolean                  default false not null,
    created_at      timestamp with time zone default now() not null,
    name            text                                   not null
);

alter table permission
    owner to b2b_portal;

grant delete, insert, select, update on permission to portal_app;

grant select on permission to portal_authz_reader;

grant select on permission to portal_casbin_writer;

create table role_biz_type_visibility
(
    role_code   text                                   not null
        constraint role_biz_type_visibility_role_fk
            references app_role
            on delete cascade,
    biz_type_id text
        constraint role_biz_type_visibility_biz_type_fk
            references identity.biz_type,
    created_at  timestamp with time zone default now() not null
);

comment on table role_biz_type_visibility is 'Grantor visibility catalog: which catalog biz types (or SYSTEM tier, biz_type_id IS NULL) a realm role may see/grant. Global, NOT RLS-protected. Adding a vertical = seed rows here.';

alter table role_biz_type_visibility
    owner to b2b_portal;

create unique index uq_role_biz_type_visibility
    on role_biz_type_visibility (role_code, COALESCE(biz_type_id, '*'::text));

grant select on role_biz_type_visibility to portal_app;

grant select on role_biz_type_visibility to portal_authz_reader;

create table hq_country_grant
(
    user_account_id bigint                                 not null
        constraint hq_country_grant_user_fk
            references identity.user_account
            on delete cascade,
    country_code    text                                   not null
        constraint hq_country_grant_country_lowercase
            check (country_code = lower(country_code)),
    created_at      timestamp with time zone default now() not null
);

comment on table hq_country_grant is 'HQ cross-country governance grants: a row (user_account_id, country_code) authorizes an HQ user to read/govern that country. Global, NOT RLS-protected, resolved server-side (NEVER from a JWT claim). Empty by default. Cross-country reads iterate per granted country.';

alter table hq_country_grant
    owner to b2b_portal;

create unique index uq_hq_country_grant
    on hq_country_grant (user_account_id, country_code);

grant insert, select on hq_country_grant to portal_app;

grant select on hq_country_grant to portal_authz_reader;

create table user_authz_version
(
    user_account_id bigint                                 not null
        primary key
        constraint fk_uav_user
            references identity.user_account,
    version         bigint                   default 1     not null,
    updated_at      timestamp with time zone default now() not null,
    revoked_at      timestamp with time zone default now() not null
);

comment on column user_authz_version.revoked_at is 'Mốc thu hồi authz gần nhất của user. Token có iat < revoked_at bị từ chối (401) để buộc refresh.';

alter table user_authz_version
    owner to b2b_portal;

grant delete, insert, select, update on user_authz_version to portal_app;

grant select on user_authz_version to portal_authz_reader;

create table user_role_assignment
(
    id              bigint                                                     not null
        primary key,
    country_code    text                                                       not null
        constraint ura_country_check
            check (length(country_code) = 2)
        constraint ura_country_code_lower_ck
            check (country_code = lower(country_code)),
    user_account_id bigint                                                     not null
        references identity.user_account,
    role_code       text                                                       not null
        references app_role,
    scope_node      ltree                                                      not null,
    scope_tenant_id bigint
        references identity.tenant,
    active          boolean                  default true                      not null,
    effective_from  timestamp with time zone default now()                     not null,
    effective_until timestamp with time zone,
    assigned_by     bigint
        references identity.user_account,
    revoked_by      bigint
        references identity.user_account,
    revoked_at      timestamp with time zone,
    scope_mode      text                     default 'SELF_AND_CHILDREN'::text not null
        constraint user_role_assignment_scope_mode_chk
            check (scope_mode = ANY (ARRAY ['SELF_ONLY'::text, 'SELF_AND_CHILDREN'::text, 'GLOBAL'::text])),
    constraint ura_revoke_consistency
        check (((active = true) AND (revoked_at IS NULL) AND (revoked_by IS NULL)) OR
               ((active = false) AND (revoked_at IS NOT NULL)))
);

alter table user_role_assignment
    owner to b2b_portal;

create index idx_ura_scope_tenant
    on user_role_assignment (scope_tenant_id);

create index idx_ura_role
    on user_role_assignment (role_code);

create index idx_ura_scope_gist
    on user_role_assignment using gist (scope_node);

create index idx_ura_user_active
    on user_role_assignment (user_account_id)
    where (active = true);

create unique index idx_ura_active_role_node
    on user_role_assignment (user_account_id, role_code, scope_node)
    where (active = true);

create policy ura_modify_policy on user_role_assignment
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (scope_node = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (scope_node <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND
                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                  (scope_node = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
                  (scope_node <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy ura_select_policy on user_role_assignment
    as permissive
    for select
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (scope_node = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (scope_node <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy ura_casbin_loader_select_policy on user_role_assignment
    as permissive
    for select
    to portal_casbin_loader
    using (true);

grant delete, insert, select, update on user_role_assignment to portal_app;

grant select on user_role_assignment to portal_authz_reader;

grant select on user_role_assignment to portal_casbin_loader;

create table user_permission_grant
(
    id                bigint                                 not null
        primary key,
    country_code      text                                   not null
        constraint upg_country_check
            check (length(country_code) = 2)
        constraint upg_country_code_lower_ck
            check (country_code = lower(country_code)),
    user_account_id   bigint                                 not null
        constraint upg_user_account_fk
            references identity.user_account,
    permission_code   text                                   not null
        constraint upg_permission_fk
            references permission,
    effect            text                                   not null
        constraint upg_effect_check
            check (effect = ANY (ARRAY ['ALLOW'::text, 'DENY'::text])),
    scope_tenant_path ltree                                  not null,
    granted_by        bigint                                 not null
        constraint upg_granted_by_fk
            references identity.user_account,
    granted_at        timestamp with time zone default now() not null,
    revoked_at        timestamp with time zone,
    active            boolean                  default true  not null,
    constraint upg_revoke_consistency
        check (((active = true) AND (revoked_at IS NULL)) OR ((active = false) AND (revoked_at IS NOT NULL)))
);

comment on table user_permission_grant is 'Cấp quyền trực tiếp cho 1 user (ngoài role) với hiệu lực ALLOW/DENY, giới hạn theo subtree scope_tenant_path. effective = (roleDerived ∪ allow) − deny; DENY thắng. Soft-revoke. Mutate bump user_authz_version (buộc refresh token).';

alter table user_permission_grant
    owner to b2b_portal;

create index idx_upg_user
    on user_permission_grant (user_account_id);

create index idx_upg_scope_path
    on user_permission_grant using gist (scope_tenant_path);

create unique index uq_upg_active
    on user_permission_grant (country_code, user_account_id, permission_code, scope_tenant_path, effect)
    where (active = true);

create policy upg_select_policy on user_permission_grant
    as permissive
    for select
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (scope_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (scope_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy upg_modify_policy on user_permission_grant
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (scope_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (scope_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND
                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                  (scope_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
                  (scope_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

grant delete, insert, select, update on user_permission_grant to portal_app;

grant select on user_permission_grant to portal_authz_reader;

create function bump_user_authz_version() returns trigger
    language plpgsql
as
$$
BEGIN
    INSERT INTO authz.user_authz_version (user_account_id, version, revoked_at)
    VALUES (COALESCE(NEW.user_account_id, OLD.user_account_id), 1, NOW())
    ON CONFLICT (user_account_id)
    DO UPDATE SET
        version = authz.user_authz_version.version + 1,
        updated_at = NOW(),
        revoked_at = NOW();
    RETURN COALESCE(NEW, OLD);
END;
$$;

alter function bump_user_authz_version() owner to b2b_portal;

create trigger trg_ura_bump_authz_version
    after insert or update or delete
    on user_role_assignment
    for each row
execute procedure bump_user_authz_version();

create trigger trg_upg_bump_authz_version
    after insert or update or delete
    on user_permission_grant
    for each row
execute procedure bump_user_authz_version();

create function fn_casbin_abac_rule_notify() returns trigger
    language plpgsql
as
$$
DECLARE
    payload_ptype TEXT;
    payload_id BIGINT;
BEGIN
    IF TG_OP = 'DELETE' THEN
        payload_ptype := OLD.ptype;
        payload_id := OLD.id;
    ELSE
        payload_ptype := NEW.ptype;
        payload_id := NEW.id;
    END IF;
    PERFORM pg_notify(
        'casbin_abac_change',
        json_build_object(
            'ptype', payload_ptype,
            'action', lower(TG_OP),
            'id', payload_id
        )::text
    );
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

alter function fn_casbin_abac_rule_notify() owner to b2b_portal;

create trigger trg_casbin_abac_rule_notify
    after insert or update or delete
    on casbin_abac_rule
    for each row
execute procedure fn_casbin_abac_rule_notify();

create function fn_casbin_rule_notify() returns trigger
    language plpgsql
as
$$
DECLARE
    payload_ptype TEXT;
    payload_id BIGINT;
BEGIN
    IF TG_OP = 'DELETE' THEN
        payload_ptype := OLD.ptype;
        payload_id := OLD.id;
    ELSE
        payload_ptype := NEW.ptype;
        payload_id := NEW.id;
    END IF;
    PERFORM pg_notify(
        'casbin_rule_change',
        json_build_object(
            'ptype', payload_ptype,
            'action', lower(TG_OP),
            'id', payload_id
        )::text
    );
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

alter function fn_casbin_rule_notify() owner to b2b_portal;

create trigger trg_casbin_rule_notify
    after insert or update or delete
    on casbin_rule
    for each row
execute procedure fn_casbin_rule_notify();

create function fn_casbin_rule_validate_permission_code() returns trigger
    language plpgsql
as
$$
DECLARE
    v_permission_code TEXT;
    v_permission_exists BOOLEAN;
BEGIN
    IF NEW.ptype != 'p' THEN
        RETURN NEW;
    END IF;
    v_permission_code := NEW.v2 || ':' || NEW.v3;
    SELECT EXISTS (
        SELECT 1
        FROM authz.permission p
        WHERE p.permission_code = v_permission_code
          AND p.deprecated = FALSE
    )
    INTO v_permission_exists;
    IF NOT v_permission_exists THEN
        RAISE EXCEPTION 'permission code "%" not found', v_permission_code
            USING ERRCODE = '23503';
    END IF;
    RETURN NEW;
END;
$$;

alter function fn_casbin_rule_validate_permission_code() owner to b2b_portal;

create trigger trg_casbin_rule_validate_permission_code
    before insert or update
    on casbin_rule
    for each row
execute procedure fn_casbin_rule_validate_permission_code();




-- ============================================================================
-- 3. BIZ SCHEMA
-- ============================================================================
SET search_path = biz, identity, ops, public;

create type export_status as enum ('REQUESTED', 'RUNNING', 'READY', 'FAILED', 'EXPIRED');

alter type export_status owner to b2b_portal;

create type odometer_data_status as enum ('COMPLETE', 'MISSING_START', 'MISSING_END', 'NO_DATA', 'INVALID_READING', 'PARTIAL', 'HOLDER_CHANGED');

alter type odometer_data_status owner to b2b_portal;

create type trip_data_quality as enum ('COMPLETE', 'PARTIAL', 'MISSING_DRIVER_MAPPING', 'MISSING_LOCATION');

alter type trip_data_quality owner to b2b_portal;

create type trip_status as enum ('COMPLETED', 'ACTIVE', 'INCOMPLETE', 'UNKNOWN');

alter type trip_status owner to b2b_portal;

create table contract
(
    id                      bigint                                          not null
        primary key,
    country_code            text                                            not null
        constraint contract_country_check
            check (length(country_code) = 2),
    owning_tenant_id        bigint                                          not null
        references identity.tenant,
    owning_tenant_path      ltree                                           not null,
    organization_id         bigint,
    contract_no             text                                            not null,
    contract_type           text                                            not null
        constraint contract_type_check
            check (contract_type = ANY (ARRAY ['SALE'::text, 'LEASE'::text, 'DELEGATION'::text, 'SERVICE'::text])),
    description             text,
    party_a_organization_id bigint                                          not null
        constraint contract_party_a_fkey
            references identity.organization,
    party_b_organization_id bigint
        constraint contract_party_b_fkey
            references identity.organization,
    valid_from              timestamp with time zone                        not null,
    valid_to                timestamp with time zone,
    status                  text                     default 'ACTIVE'::text not null
        constraint contract_status_check
            check (status = ANY (ARRAY ['ACTIVE'::text, 'EXPIRED'::text, 'TERMINATED'::text])),
    created_at              timestamp with time zone default now()          not null,
    updated_at              timestamp with time zone default now()          not null,
    created_by              bigint,
    updated_by              bigint,
    version                 bigint                   default 0              not null,
    constraint contract_dates_order
        check ((valid_to IS NULL) OR (valid_to >= valid_from))
);

comment on table contract is 'Legal contract between organizations. Referenced by vehicle_ownership and vehicle_delegation. Party = identity.organization (legal entity).';

alter table contract
    owner to b2b_portal;

create index idx_contract_party_a
    on contract (party_a_organization_id);

create index idx_contract_party_b
    on contract (party_b_organization_id)
    where (party_b_organization_id IS NOT NULL);

create index idx_contract_path_gist
    on contract using gist (owning_tenant_path);

create index idx_contract_status_active
    on contract (status, valid_from)
    where (status = 'ACTIVE'::text);

create unique index uq_contract_no_per_country
    on contract (country_code, contract_no);

create trigger trg_contract_touch
    before update
    on contract
    for each row
execute procedure ops.touch_updated_at();

create policy contract_modify_policy on contract
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND
                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                  (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
                  (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy contract_select_policy on contract
    as permissive
    for select
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

grant delete, insert, select, update on contract to portal_app;

create table vehicle
(
    id                       bigint                                               not null
        primary key,
    country_code             text                                                 not null
        constraint vehicle_country_check
            check (length(country_code) = 2),
    owning_tenant_id         bigint                                               not null
        references identity.tenant,
    owning_tenant_path       ltree                                                not null,
    organization_id          bigint
        references identity.organization,
    vin                      text                                                 not null,
    license_plate            text,
    status                   text                     default 'OPERATIONAL'::text not null
        constraint vehicle_status_check
            check (status = ANY (ARRAY ['OPERATIONAL'::text, 'MAINTENANCE'::text, 'RETIRED'::text])),
    created_at               timestamp with time zone default now()               not null,
    updated_at               timestamp with time zone default now()               not null,
    model_code               text,
    model_year               smallint
        constraint vehicle_model_year_check
            check ((model_year IS NULL) OR ((model_year >= 2010) AND (model_year <= 2035))),
    color                    text,
    lock_state               text                     default 'UNKNOWN'::text     not null
        constraint vehicle_lock_state_check
            check (lock_state = ANY (ARRAY ['LOCKED'::text, 'UNLOCKED'::text, 'UNKNOWN'::text])),
    note                     text
        constraint vehicle_note_length
            check ((note IS NULL) OR (char_length(note) <= 1000)),
    product_name             text,
    product_version          text,
    product_version_code     text,
    product_type             text,
    exterior_color_code      text,
    interior_color           text,
    interior_color_code      text,
    owner                    text,
    owner_sap_id             text,
    holder_id                text,
    holder_type              integer,
    manager_id               text,
    manager_sap_id           text,
    vf_division              text,
    showroom                 text,
    showroom_id              text,
    contract_number          text,
    invoice_number           text,
    delivery_date            text,
    years_of_warranty        text,
    warranty_start_date      text,
    warranty_expiration_date text,
    warranty_mileage         text,
    battery_serial           text,
    org_oneid                text,
    sync_status              text
        constraint vehicle_sync_status_check
            check ((sync_status IS NULL) OR (sync_status = ANY
                                             (ARRAY ['LINKED'::text, 'RELATED_ONLY'::text, 'CONFLICT'::text, 'DETACHED'::text]))),
    last_synced_at           timestamp with time zone,
    status_reason            text
);

comment on column vehicle.lock_state is 'Phase 1 fleet-remote-command: LOCKED|UNLOCKED|UNKNOWN. Updated only by a SUCCESS lock/unlock command (REQ-fleet-vehicle-6). No historical reconstruction (LU-BR-009).';

comment on column vehicle.note is 'Ghi chú — admin free-text note about the vehicle. Nullable, max 1000 chars.';

comment on column vehicle.status_reason is 'Lý do của lần chuyển trạng thái gần nhất (MAINTENANCE/RETIRED) — BRD-024. NULL khi OPERATIONAL. Khác cột note (ghi chú tự do).';

alter table vehicle
    owner to b2b_portal;

create index idx_vehicle_org
    on vehicle (organization_id);

create index idx_vehicle_country_owning_path
    on vehicle (country_code, owning_tenant_path);

create index idx_vehicle_owning_path_gist
    on vehicle using gist (owning_tenant_path);

create index idx_vehicle_owning_tenant
    on vehicle (owning_tenant_id);

create index idx_vehicle_status
    on vehicle (status)
    where (status <> 'RETIRED'::text);

create unique index vehicle_license_plate_unique
    on vehicle (country_code, license_plate)
    where (license_plate IS NOT NULL);

create index idx_vehicle_org_oneid
    on vehicle (country_code, org_oneid)
    where (org_oneid IS NOT NULL);

create unique index vehicle_vin_unique
    on vehicle (owning_tenant_id, vin)
    where (sync_status IS DISTINCT FROM 'DETACHED'::text);

create index idx_vehicle_created_at
    on vehicle (created_at desc, id asc);

create trigger trg_vehicle_touch
    before update
    on vehicle
    for each row
execute procedure ops.touch_updated_at();

create policy vehicle_modify_policy on vehicle
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND
                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                  (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
                  (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy vehicle_select_policy on vehicle
    as permissive
    for select
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

grant delete, insert, select, update on vehicle to portal_app;

create table vehicle_assignment
(
    id                 bigint                                          not null
        constraint holder_assignment_pkey
            primary key,
    country_code       text                                            not null
        constraint ha_country_check
            check (length(country_code) = 2),
    owning_tenant_id   bigint                                          not null
        constraint holder_assignment_owning_tenant_id_fkey
            references identity.tenant,
    owning_tenant_path ltree                                           not null,
    organization_id    bigint
        constraint holder_assignment_organization_id_fkey
            references identity.organization,
    vehicle_id         bigint                                          not null
        constraint holder_assignment_vehicle_id_fkey
            references vehicle,
    assignee_tenant_id bigint                                          not null
        constraint holder_assignment_holder_tenant_id_fkey
            references identity.tenant,
    active             boolean                  default true           not null,
    effective_from     timestamp with time zone default now()          not null,
    effective_until    timestamp with time zone,
    reason             text,
    created_by         bigint                                          not null
        constraint holder_assignment_created_by_fkey
            references identity.user_account,
    closed_by          bigint
        constraint holder_assignment_closed_by_fkey
            references identity.user_account,
    created_at         timestamp with time zone default now()          not null,
    updated_at         timestamp with time zone default now()          not null,
    assignment_type    text                     default 'HOLDER'::text not null
        constraint va_assignment_type_check
            check (assignment_type = ANY (ARRAY ['HOLDER'::text, 'MANAGEMENT_UNIT'::text, 'OPERATOR_UNIT'::text])),
    constraint ha_active_window
        check ((effective_until IS NULL) OR (effective_until >= effective_from)),
    constraint ha_closed_when_inactive
        check (((active = true) AND (closed_by IS NULL) AND (effective_until IS NULL)) OR
               ((active = false) AND (closed_by IS NOT NULL) AND (effective_until IS NOT NULL)))
);

comment on table vehicle_assignment is 'Operational assignment of a vehicle to a tenant/biz_instance. assignment_type discriminator: HOLDER (current physical holder), MANAGEMENT_UNIT (admin/oversight), OPERATOR_UNIT (day-to-day dispatch). Renamed from holder_assignment.';

comment on column vehicle_assignment.assignee_tenant_id is 'Tenant (LTREE node) currently assigned. Renamed from holder_tenant_id.';

alter table vehicle_assignment
    owner to b2b_portal;

create index idx_ha_created_at
    on vehicle_assignment (created_at);

create index idx_ha_holder
    on vehicle_assignment (assignee_tenant_id)
    where (active = true);

create index idx_ha_path_gist
    on vehicle_assignment using gist (owning_tenant_path);

create index idx_ha_vehicle
    on vehicle_assignment (vehicle_id);

create index idx_va_org
    on vehicle_assignment (organization_id);

create index idx_va_owning_tenant
    on vehicle_assignment (owning_tenant_id);

create unique index uq_va_vehicle_assignee_type_active
    on vehicle_assignment (vehicle_id, assignee_tenant_id, assignment_type)
    where (active = true);

create trigger trg_ha_touch
    before update
    on vehicle_assignment
    for each row
execute procedure ops.touch_updated_at();

create policy ha_modify_policy on vehicle_assignment
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND
                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                  (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
                  (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy ha_select_policy on vehicle_assignment
    as permissive
    for select
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text) OR (EXISTS (SELECT 1
                                                                                         FROM tenant ht
                                                                                         WHERE ((ht.id = vehicle_assignment.assignee_tenant_id) AND
                                                                                                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                                                                                                  (ht.tenant_path =
                                                                                                   (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                                                                                                 ((current_setting('app.scope_mode'::text, true) =
                                                                                                   'SELF_AND_CHILDREN'::text) AND
                                                                                                  (ht.tenant_path <@
                                                                                                   (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree))))))));

grant delete, insert, select, update on vehicle_assignment to portal_app;

create table vehicle_command
(
    id                 bigint                                             not null
        primary key,
    country_code       text                                               not null
        constraint vc_country_check
            check (length(country_code) = 2),
    owning_tenant_id   bigint                                             not null
        references identity.tenant,
    owning_tenant_path ltree                                              not null,
    organization_id    bigint
        references identity.organization,
    vehicle_id         bigint                                             not null
        references vehicle,
    command_type       text                                               not null
        constraint vc_command_type_check
            check (command_type = ANY (ARRAY ['LOCK'::text, 'UNLOCK'::text])),
    status             text                     default 'REQUESTED'::text not null
        constraint vc_status_check
            check (status = ANY
                   (ARRAY ['REQUESTED'::text, 'SENT'::text, 'SUCCESS'::text, 'FAILED'::text, 'TIMEOUT'::text])),
    idempotency_key    uuid                                               not null,
    actor_user_id      bigint                                             not null
        references identity.user_account,
    actor_jti          text,
    correlation_id     uuid,
    reason             text,
    vin                text,
    requested_at       timestamp with time zone default now()             not null,
    sent_at            timestamp with time zone,
    completed_at       timestamp with time zone,
    failure_reason     text,
    callback_payload   jsonb,
    created_at         timestamp with time zone default now()             not null,
    updated_at         timestamp with time zone default now()             not null,
    constraint vc_failure_when_failed
        check (((status <> 'FAILED'::text) AND (status <> 'TIMEOUT'::text)) OR (failure_reason IS NOT NULL)),
    constraint vc_terminal_when_complete
        check (((status = ANY (ARRAY ['REQUESTED'::text, 'SENT'::text])) AND (completed_at IS NULL)) OR
               ((status = ANY (ARRAY ['SUCCESS'::text, 'FAILED'::text, 'TIMEOUT'::text])) AND
                (completed_at IS NOT NULL)))
);

alter table vehicle_command
    owner to b2b_portal;

create index idx_vc_actor_user
    on vehicle_command (actor_user_id);

create index idx_vc_org
    on vehicle_command (organization_id);

create index idx_vc_created_at
    on vehicle_command (created_at);

create index idx_vc_inflight_age
    on vehicle_command (status, requested_at)
    where (status = ANY (ARRAY ['REQUESTED'::text, 'SENT'::text]));

create index idx_vc_owning_tenant
    on vehicle_command (owning_tenant_id);

create index idx_vc_path_gist
    on vehicle_command using gist (owning_tenant_path);

create index idx_vc_vehicle_status
    on vehicle_command (vehicle_id, status);

create unique index uq_vc_vehicle_idempotency
    on vehicle_command (vehicle_id, idempotency_key);

create unique index uq_vc_vehicle_inflight
    on vehicle_command (vehicle_id)
    where (status = ANY (ARRAY ['REQUESTED'::text, 'SENT'::text]));

create trigger trg_vc_touch
    before update
    on vehicle_command
    for each row
execute procedure ops.touch_updated_at();

create policy vc_modify_policy on vehicle_command
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND
                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                  (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
                  (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy vc_select_policy on vehicle_command
    as permissive
    for select
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

grant insert, select, update on vehicle_command to portal_app;

create table vehicle_delegation
(
    id                        bigint                                          not null
        primary key,
    country_code              text                                            not null
        constraint vd_country_check
            check (length(country_code) = 2),
    owning_tenant_id          bigint                                          not null
        constraint vd_owning_tenant_id_fkey
            references identity.tenant,
    owning_tenant_path        ltree                                           not null,
    organization_id           bigint,
    vehicle_id                bigint                                          not null
        constraint vd_vehicle_fkey
            references vehicle
            on delete restrict,
    delegator_organization_id bigint                                          not null
        constraint vd_delegator_fkey
            references identity.organization,
    delegatee_organization_id bigint                                          not null
        constraint vd_delegatee_org_fkey
            references identity.organization,
    delegatee_tenant_id       bigint
        constraint vd_delegatee_tenant_fkey
            references identity.tenant,
    valid_from                timestamp with time zone                        not null,
    valid_to                  timestamp with time zone,
    status                    text                     default 'ACTIVE'::text not null
        constraint vd_status_check
            check (status = ANY (ARRAY ['ACTIVE'::text, 'REVOKED'::text, 'EXPIRED'::text])),
    reason                    text,
    contract_id               bigint
        constraint vd_contract_fkey
            references contract,
    created_at                timestamp with time zone default now()          not null,
    updated_at                timestamp with time zone default now()          not null,
    created_by                bigint,
    revoked_by                bigint,
    version                   bigint                   default 0              not null,
    constraint vd_dates_order
        check ((valid_to IS NULL) OR (valid_to >= valid_from)),
    constraint vd_revoked_consistency
        check (((status = 'REVOKED'::text) AND (revoked_by IS NOT NULL) AND (valid_to IS NOT NULL)) OR
               ((status <> 'REVOKED'::text) AND (revoked_by IS NULL))),
    constraint vd_self_delegation_check
        check (delegator_organization_id <> delegatee_organization_id)
);

comment on table vehicle_delegation is 'Legal proxy grant: delegator_organization -> delegatee_organization (optional specific delegatee_tenant). Permissions stored in vehicle_delegation_permission.';

alter table vehicle_delegation
    owner to b2b_portal;

create index idx_vd_delegatee
    on vehicle_delegation (delegatee_organization_id);

create index idx_vd_delegator
    on vehicle_delegation (delegator_organization_id);

create index idx_vd_path_gist
    on vehicle_delegation using gist (owning_tenant_path);

create index idx_vd_status_active
    on vehicle_delegation (status, valid_from)
    where (status = 'ACTIVE'::text);

create index idx_vd_vehicle
    on vehicle_delegation (vehicle_id);

create unique index uq_vd_vehicle_delegatee_active
    on vehicle_delegation (vehicle_id, delegatee_organization_id)
    where (status = 'ACTIVE'::text);

create trigger trg_vd_touch
    before update
    on vehicle_delegation
    for each row
execute procedure ops.touch_updated_at();

create policy vd_modify_policy on vehicle_delegation
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND
                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                  (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
                  (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy vd_select_policy on vehicle_delegation
    as permissive
    for select
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text) OR
            ((delegatee_tenant_id IS NOT NULL) AND (EXISTS (SELECT 1
                                                            FROM tenant t
                                                            WHERE ((t.id = vehicle_delegation.delegatee_tenant_id) AND
                                                                   (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                                                                     (t.tenant_path =
                                                                      (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                                                                    ((current_setting('app.scope_mode'::text, true) =
                                                                      'SELF_AND_CHILDREN'::text) AND (t.tenant_path <@
                                                                                                      (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)))))))));

grant delete, insert, select, update on vehicle_delegation to portal_app;

create table vehicle_delegation_permission
(
    id              bigint                                 not null
        primary key,
    delegation_id   bigint                                 not null
        constraint vdp_delegation_fkey
            references vehicle_delegation
            on delete cascade,
    permission_code text                                   not null
        constraint vdp_permission_format
            check (permission_code ~ '^[a-z_]+:[a-z_]+(:[a-z_]+)?$'::text),
    created_at      timestamp with time zone default now() not null
);

comment on table vehicle_delegation_permission is 'Permission codes granted under a vehicle_delegation. Examples: vehicle:read, vehicle:lock, vehicle:unlock, driver:assign, trip:read, odometer:read.';

alter table vehicle_delegation_permission
    owner to b2b_portal;

create index idx_vdp_permission_code
    on vehicle_delegation_permission (permission_code);

create unique index uq_vdp_delegation_permission
    on vehicle_delegation_permission (delegation_id, permission_code);

create policy vdp_modify_policy on vehicle_delegation_permission
    as permissive
    for all
    using (EXISTS (SELECT 1
                   FROM vehicle_delegation d
                   WHERE (d.id = vehicle_delegation_permission.delegation_id)))
    with check (EXISTS (SELECT 1
                        FROM vehicle_delegation d
                        WHERE (d.id = vehicle_delegation_permission.delegation_id)));

create policy vdp_select_policy on vehicle_delegation_permission
    as permissive
    for select
    using (EXISTS (SELECT 1
                   FROM vehicle_delegation d
                   WHERE (d.id = vehicle_delegation_permission.delegation_id)));

grant delete, insert, select, update on vehicle_delegation_permission to portal_app;

create table vehicle_ownership
(
    id                      bigint                                          not null
        primary key,
    country_code            text                                            not null
        constraint vo_country_check
            check (length(country_code) = 2),
    owning_tenant_id        bigint                                          not null
        constraint vo_owning_tenant_id_fkey
            references identity.tenant,
    owning_tenant_path      ltree                                           not null,
    organization_id         bigint,
    vehicle_id              bigint                                          not null
        constraint vo_vehicle_fkey
            references vehicle
            on delete restrict,
    owner_kind              text                                            not null
        constraint vo_owner_kind_check
            check (owner_kind = ANY (ARRAY ['ORGANIZATION'::text, 'INDIVIDUAL'::text])),
    owner_organization_id   bigint
        constraint vo_owner_organization_fkey
            references identity.organization,
    legal_name              text                                            not null,
    legal_address           text                                            not null,
    tax_id_or_citizen_id    text,
    representative_name     text,
    vehicle_registration_no text,
    registration_office     text,
    registration_date       date,
    purchase_contract_no    text,
    ownership_type          text                     default 'OWNED'::text  not null
        constraint vo_ownership_type_check
            check (ownership_type = ANY (ARRAY ['OWNED'::text, 'LEASED'::text, 'FINANCED'::text])),
    contract_id             bigint
        constraint vo_contract_fkey
            references contract,
    valid_from              timestamp with time zone default now()          not null,
    valid_to                timestamp with time zone,
    status                  text                     default 'ACTIVE'::text not null
        constraint vo_status_check
            check (status = ANY (ARRAY ['ACTIVE'::text, 'TRANSFERRED'::text, 'EXPIRED'::text])),
    created_at              timestamp with time zone default now()          not null,
    updated_at              timestamp with time zone default now()          not null,
    created_by              bigint,
    updated_by              bigint,
    version                 bigint                   default 0              not null,
    constraint vo_active_open_window
        check (((status = 'ACTIVE'::text) AND (valid_to IS NULL)) OR (status <> 'ACTIVE'::text)),
    constraint vo_dates_order
        check ((valid_to IS NULL) OR (valid_to >= valid_from)),
    constraint vo_owner_xor
        check (((owner_kind = 'ORGANIZATION'::text) AND (owner_organization_id IS NOT NULL)) OR
               ((owner_kind = 'INDIVIDUAL'::text) AND (owner_organization_id IS NULL)))
);

comment on table vehicle_ownership is 'Per-vehicle legal ownership record with Cavet snapshot and temporal validity. owner_kind = ORGANIZATION (FK identity.organization) or INDIVIDUAL (snapshot fields only). At most ONE ACTIVE row per vehicle.';

comment on column vehicle_ownership.legal_name is 'Cavet snapshot — owner name as printed on giấy đăng ký xe. Immutable after registration.';

comment on column vehicle_ownership.tax_id_or_citizen_id is 'MST (ORGANIZATION) hoặc CCCD (INDIVIDUAL).';

alter table vehicle_ownership
    owner to b2b_portal;

create index idx_vo_citizen_id
    on vehicle_ownership (tax_id_or_citizen_id)
    where (tax_id_or_citizen_id IS NOT NULL);

create index idx_vo_owner_org
    on vehicle_ownership (owner_organization_id)
    where (owner_organization_id IS NOT NULL);

create index idx_vo_path_gist
    on vehicle_ownership using gist (owning_tenant_path);

create index idx_vo_status_valid_from
    on vehicle_ownership (status, valid_from);

create index idx_vo_vehicle
    on vehicle_ownership (vehicle_id);

create unique index uq_vo_vehicle_active
    on vehicle_ownership (vehicle_id)
    where (status = 'ACTIVE'::text);

create trigger trg_vo_touch
    before update
    on vehicle_ownership
    for each row
execute procedure ops.touch_updated_at();

create policy vo_modify_policy on vehicle_ownership
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND
                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                  (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
                  (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy vo_select_policy on vehicle_ownership
    as permissive
    for select
    using (((country_code = current_setting('app.country_code'::text, true)) AND
            (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
              (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
             ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
              (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
             (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text))) OR (EXISTS (SELECT 1
                                                                                            FROM vehicle v
                                                                                            WHERE (v.id = vehicle_ownership.vehicle_id))));

grant delete, insert, select, update on vehicle_ownership to portal_app;

create table driver
(
    id                    bigint                                           not null
        primary key,
    country_code          text                                             not null
        constraint driver_country_check
            check (length(country_code) = 2),
    owning_tenant_id      bigint                                           not null
        references identity.tenant,
    owning_tenant_path    ltree                                            not null,
    organization_id       bigint
        references identity.organization,
    full_name             text                                             not null,
    email                 text,
    phone_encrypted       bytea,
    active                boolean                  default true            not null,
    effective_from        timestamp with time zone default now()           not null,
    effective_until       timestamp with time zone,
    created_at            timestamp with time zone default now()           not null,
    updated_at            timestamp with time zone default now()           not null,
    created_by            bigint,
    updated_by            bigint,
    version               bigint                   default 0               not null,
    photo_object_key      text
        constraint driver_photo_object_key_length
            check ((photo_object_key IS NULL) OR (char_length(photo_object_key) <= 1024)),
    note                  text
        constraint driver_note_length
            check ((note IS NULL) OR (char_length(note) <= 1000)),
    user_account_id       bigint
                                                                           references identity.user_account
                                                                               on delete set null,
    status                text                     default 'ACTIVE'::text  not null
        constraint driver_status_check
            check (status = ANY
                   (ARRAY ['ACTIVE'::text, 'INACTIVE'::text, 'SUSPENDED'::text, 'TERMINATED'::text, 'PENDING'::text])),
    branch_path           ltree,
    phone_hash            text,
    status_reason         text,
    oneprofile_sap_id     text,
    oneprofile_one_id     text,
    account_active        boolean                  default true            not null,
    first_name            text,
    last_name             text,
    oneprofile_profile_id text,
    oneprofile_state      text                     default 'UNKNOWN'::text not null
        constraint driver_oneprofile_state_check
            check (oneprofile_state = ANY (ARRAY ['UNKNOWN'::text, 'LINKED'::text, 'NOT_FOUND'::text])),
    oneprofile_checked_at timestamp with time zone,
    constraint driver_active_status_sync
        check (active = (status = 'ACTIVE'::text))
);

comment on column driver.photo_object_key is 'Ảnh tài xế — MinIO object key in the b2b-private bucket (PII per Nghị định 13). Resolved to a short-lived presigned-GET on read. Nullable, max 1024 chars.';

comment on column driver.note is 'Ghi chú — admin free-text note about the driver. Nullable, max 1000 chars.';

comment on column driver.user_account_id is 'Optional 1:0..1 link to identity.user_account — set when a portal login is provisioned for this driver. NULL until an account is linked.';

comment on column driver.status is 'Trạng thái tài xế trong DNVT: ACTIVE (đang hoạt động) / INACTIVE (không hoạt động) / SUSPENDED (tạm khóa-tạm dừng) / TERMINATED (đã nghỉ) / PENDING (chờ xử lý-chưa đủ thông tin). Source of truth for the lifecycle; `active` is derived (active = status == ACTIVE).';

comment on column driver.branch_path is 'Chi nhánh tài xế thuộc về — một node identity.tenant trong subtree DNVT (org_unit_type=BRANCH). Thuộc tính hiển thị/lọc, KHÔNG phải RLS anchor (owning_tenant_path vẫn là anchor, ghim ở gốc DNVT). NULL = thuộc gốc DNVT.';

comment on column driver.phone_hash is 'HMAC-SHA256(app_key, normalize(phone)) hex — equality key for per-DNVT duplicate-check. Plaintext stays in phone_encrypted; this hash is searchable. App-computed on write.';

comment on column driver.status_reason is 'Lý do của lần chuyển trạng thái gần nhất (SUSPENDED/TERMINATED) — BRD-006 UC5/UC8. NULL khi ACTIVE. Khác cột note (ghi chú tự do).';

comment on column driver.account_active is 'OneProfile accountActive: whether the driver''s OneProfile account is active. A false value must stay visible (not hidden) in the vehicle driver list.';

comment on column driver.first_name is 'Driver given name (OneProfile firstName). Nullable supplement to full_name.';

comment on column driver.last_name is 'Driver family name (OneProfile lastName). Nullable supplement to full_name.';

comment on column driver.oneprofile_profile_id is 'Trường "id" trong hồ sơ get-by-tel — khác oneID (rỗng với tài khoản GSM) và khác sapID.';

comment on column driver.oneprofile_state is 'Tài xế có hồ sơ trên OneProfile hay chưa: UNKNOWN (chưa kiểm tra được) | LINKED | NOT_FOUND. Ghi bởi get-by-tel lúc tạo tài xế và bởi trình quét trong org sync.';

comment on column driver.oneprofile_checked_at is 'Thời điểm lookup OneProfile gần nhất trả về kết quả dứt khoát (LINKED/NOT_FOUND).';

alter table driver
    owner to b2b_portal;

create table asset_assignment
(
    id                   bigint                                 not null
        primary key,
    country_code         text                                   not null
        constraint aa_country_check
            check (length(country_code) = 2),
    owning_tenant_id     bigint                                 not null
        references identity.tenant,
    owning_tenant_path   ltree                                  not null,
    organization_id      bigint
        references identity.organization,
    vehicle_id           bigint                                 not null
        references vehicle,
    role                 text                                   not null
        constraint aa_role_check
            check (role = 'DRIVER'::text),
    active               boolean                  default true  not null,
    effective_from       timestamp with time zone default now() not null,
    effective_until      timestamp with time zone,
    created_at           timestamp with time zone default now() not null,
    updated_at           timestamp with time zone default now() not null,
    driver_id            bigint                                 not null
        references driver,
    master               boolean                  default false not null,
    oneprofile_joined_at timestamp with time zone
);

comment on column asset_assignment.master is 'OneProfile drive/list master flag: true when this driver is the master driver of the vehicle.';

comment on column asset_assignment.oneprofile_joined_at is 'OneProfile drive/list "joined" timestamp — when the driver was linked to the vehicle upstream. Null for assignments not sourced from OneProfile.';

alter table asset_assignment
    owner to b2b_portal;

create index idx_aa_org
    on asset_assignment (organization_id);

create index idx_aa_driver
    on asset_assignment (driver_id)
    where (active = true);

create index idx_aa_owning_tenant
    on asset_assignment (owning_tenant_id);

create index idx_aa_path_gist
    on asset_assignment using gist (owning_tenant_path);

create index idx_aa_vehicle
    on asset_assignment (vehicle_id)
    where (active = true);

create unique index uq_aa_vehicle_driver_active
    on asset_assignment (vehicle_id, driver_id)
    where (active = true);

create trigger trg_aa_touch
    before update
    on asset_assignment
    for each row
execute procedure ops.touch_updated_at();

create policy aa_modify_policy on asset_assignment
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND
                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                  (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
                  (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy aa_select_policy on asset_assignment
    as permissive
    for select
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text) OR (EXISTS (SELECT 1
                                                                                         FROM (vehicle_assignment ha
                                                                                             JOIN tenant ht
                                                                                               ON ((ht.id = ha.assignee_tenant_id)))
                                                                                         WHERE ((ha.vehicle_id = asset_assignment.vehicle_id) AND
                                                                                                (ha.country_code = current_setting('app.country_code'::text, true)) AND
                                                                                                (ha.active = true) AND
                                                                                                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                                                                                                  (ht.tenant_path =
                                                                                                   (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                                                                                                 ((current_setting('app.scope_mode'::text, true) =
                                                                                                   'SELF_AND_CHILDREN'::text) AND
                                                                                                  (ht.tenant_path <@
                                                                                                   (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree))))))));

grant delete, insert, select, update on asset_assignment to portal_app;

create index idx_driver_org
    on driver (organization_id);

create index idx_driver_owning_tenant
    on driver (owning_tenant_id);

create index idx_driver_path_gist
    on driver using gist (owning_tenant_path);

create unique index uq_driver_user_account
    on driver (user_account_id)
    where (user_account_id IS NOT NULL);

create index idx_driver_phone_hash
    on driver (country_code, phone_hash)
    where (phone_hash IS NOT NULL);

create index idx_driver_branch_path
    on driver using gist (branch_path)
    where (branch_path IS NOT NULL);

create index idx_driver_email_country
    on driver (country_code, lower(email))
    where (status <> 'TERMINATED'::text);

create index idx_driver_country_created_at
    on driver (country_code asc, created_at desc, id asc);

create trigger trg_driver_touch
    before update
    on driver
    for each row
execute procedure ops.touch_updated_at();

create policy driver_modify_policy on driver
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND
                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                  (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
                  (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy driver_select_policy on driver
    as permissive
    for select
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text) OR
            (owning_tenant_path @> (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)));

grant delete, insert, select, update on driver to portal_app;

create table assignment_batch
(
    id                   bigint                                         not null
        primary key,
    country_code         text                                           not null
        constraint assignment_batch_country_check
            check (length(country_code) = 2),
    owning_tenant_id     bigint                                         not null,
    owning_tenant_path   ltree                                          not null,
    organization_id      bigint,
    name                 text                                           not null
        constraint assignment_batch_name_length
            check (char_length(name) <= 120),
    note                 text
        constraint assignment_batch_note_length
            check ((note IS NULL) OR (char_length(note) <= 1000)),
    status               text                     default 'DRAFT'::text not null,
    requested_count      integer                                        not null
        constraint assignment_batch_requested_count_check
            check (requested_count >= 0),
    assigned_count       integer,
    skipped_count        integer,
    created_by           bigint                                         not null,
    created_at           timestamp with time zone default now()         not null,
    updated_at           timestamp with time zone default now()         not null,
    completed_at         timestamp with time zone,
    version              bigint                   default 0             not null,
    op_synced_count      integer,
    op_failed_count      integer,
    op_needs_check_count integer,
    creator_scope_mode   text,
    source_config        text
);

comment on table assignment_batch is 'Lô phân công tài xế vận hành xe. Vòng đời: DRAFT (đang dựng/sửa bản nháp, mở lại sửa tiếp được) → COMPLETED (đã xác nhận) hoặc CANCELLED. requested_count = số tài xế người dùng yêu cầu phân công; assigned_count/skipped_count chốt khi xác nhận. Scope theo owning_tenant_path (DNVT), RLS như biz.driver.';

comment on column assignment_batch.status is 'Batch lifecycle status — valid values owned by the app enum BatchStatus (DRAFT | PROCESSING | COMPLETED | CANCELLED). Not constrained in DB by design.';

comment on column assignment_batch.requested_count is 'Số lượng tài xế cần phân công người dùng nhập khi tạo lô.';

comment on column assignment_batch.creator_scope_mode is 'RLS scope_mode of the batch creator (ScopeMode name: SELF_ONLY | SELF_AND_CHILDREN), captured at create() so resume restores the exact creator scope. NULL for pre-migration rows → app defaults to SELF_AND_CHILDREN.';

comment on column assignment_batch.source_config is 'Opaque FE resume-state for the batch wizard source step (JSON: branch scope + vehicle status filter), captured at create() so a DRAFT reopens with the same source config. NULL for pre-migration rows. The backend never parses or acts on it.';

alter table assignment_batch
    owner to b2b_portal;

create index idx_assignment_batch_scope
    on assignment_batch using gist (owning_tenant_path);

create index idx_assignment_batch_status
    on assignment_batch (country_code asc, status asc, created_at desc);

create policy assignment_batch_modify_policy on assignment_batch
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND
                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                  (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
                  (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy assignment_batch_select_policy on assignment_batch
    as permissive
    for select
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

grant delete, insert, select, update on assignment_batch to portal_app;

create table assignment_batch_line
(
    id                 bigint                                 not null
        primary key,
    country_code       text                                   not null
        constraint assignment_batch_line_country_check
            check (length(country_code) = 2),
    owning_tenant_path ltree                                  not null,
    batch_id           bigint                                 not null
        constraint assignment_batch_line_batch_fkey
            references assignment_batch
            on delete cascade,
    position           integer                                not null,
    driver_id          bigint                                 not null,
    vehicle_id         bigint,
    edited             boolean                  default false not null,
    outcome            text
        constraint assignment_batch_line_outcome_check
            check ((outcome IS NULL) OR (outcome = ANY (ARRAY ['SUCCESS'::text, 'FAILED'::text]))),
    fail_code          text,
    fail_message       text
        constraint assignment_batch_line_fail_message_length
            check ((fail_message IS NULL) OR (char_length(fail_message) <= 500)),
    assignment_id      bigint,
    created_at         timestamp with time zone default now() not null,
    updated_at         timestamp with time zone default now() not null,
    op_sync_status     text
        constraint assignment_batch_line_op_sync_status_chk
            check ((op_sync_status IS NULL) OR (op_sync_status = ANY
                                                (ARRAY ['NOT_SYNCED'::text, 'SYNCING'::text, 'SYNCED'::text, 'SYNC_FAILED'::text, 'NEEDS_CHECK'::text]))),
    op_sync_code       text,
    op_sync_message    text,
    op_synced_at       timestamp with time zone,
    constraint assignment_batch_line_result_shape
        check ((outcome IS NULL) OR ((outcome = 'SUCCESS'::text) AND (fail_code IS NULL)) OR
               ((outcome = 'FAILED'::text) AND (fail_code IS NOT NULL)))
);

comment on table assignment_batch_line is 'Một dòng của lô phân công — một tài xế (slot cố định) với xe đề xuất (nullable lúc nháp = "Chưa chọn xe"). Phục vụ cả bản nháp (outcome NULL) lẫn kết quả (outcome SUCCESS/FAILED sau xác nhận). Lưu nháp = ghi đè toàn bộ line của lô theo snapshot. assignment_id là tham chiếu mềm tới biz.asset_assignment(id) tạo ra khi SUCCESS (không hard-FK để tránh ràng buộc chéo).';

comment on column assignment_batch_line.edited is 'Người dùng đã chỉnh sửa dòng này thủ công (đổi xe/kéo-thả/swap). "Tạo lại đề xuất" không ghi đè dòng edited trừ khi tạo lại toàn bộ.';

comment on column assignment_batch_line.outcome is 'NULL khi đang nháp; SUCCESS / FAILED sau xác nhận.';

comment on column assignment_batch_line.assignment_id is 'Soft ref tới biz.asset_assignment(id) — phân công tài xế được tạo khi dòng SUCCESS. NULL khi nháp hoặc FAILED.';

alter table assignment_batch_line
    owner to b2b_portal;

create unique index uq_assignment_batch_line_driver
    on assignment_batch_line (batch_id, driver_id);

create index idx_assignment_batch_line_order
    on assignment_batch_line (batch_id, position);

create index idx_assignment_batch_line_scope
    on assignment_batch_line using gist (owning_tenant_path);

create index idx_assignment_batch_line_path_gist
    on assignment_batch_line using gist (owning_tenant_path);

create policy assignment_batch_line_modify_policy on assignment_batch_line
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND
                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                  (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
                  (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy assignment_batch_line_select_policy on assignment_batch_line
    as permissive
    for select
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

grant delete, insert, select, update on assignment_batch_line to portal_app;

create table active_trip
(
    vehicle_id         bigint                                 not null
        primary key
        references vehicle,
    trip_id            bigint                                 not null,
    driver_user_id     bigint,
    started_at         timestamp with time zone               not null,
    last_seen_at       timestamp with time zone               not null,
    country_code       text                                   not null
        constraint active_trip_country_check
            check (length(country_code) = 2),
    holder_tenant_path ltree                                  not null,
    source_tag         text,
    created_at         timestamp with time zone default now() not null,
    updated_at         timestamp with time zone default now() not null
);

alter table active_trip
    owner to b2b_portal;

create index idx_active_trip_holder_path_gist
    on active_trip using gist (holder_tenant_path);

create trigger trg_active_trip_touch
    before update
    on active_trip
    for each row
execute procedure ops.touch_updated_at();

create policy active_trip_modify_policy on active_trip
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (holder_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (holder_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND
                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                  (holder_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
                  (holder_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy active_trip_select_policy on active_trip
    as permissive
    for select
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (holder_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (holder_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

grant delete, insert, select, update on active_trip to portal_app;

create table export_job
(
    id                    bigint                                 not null
        primary key,
    job_type              text                                   not null
        constraint export_job_type_check
            check (job_type = 'ODOMETER_REPORT'::text),
    requested_by_user_id  bigint                                 not null
        references identity.user_account,
    requester_tenant_path ltree                                  not null,
    country_code          text                                   not null
        constraint export_job_country_check
            check (length(country_code) = 2),
    requested_at          timestamp with time zone default now() not null,
    completed_at          timestamp with time zone,
    expires_at            timestamp with time zone               not null,
    status                export_status                          not null,
    params_json           jsonb                                  not null,
    row_count             integer,
    storage_key           text,
    failure_reason        text,
    idempotency_key_hash  text                                   not null,
    request_body_hash     text                                   not null,
    source_tag            text,
    created_at            timestamp with time zone default now() not null,
    updated_at            timestamp with time zone default now() not null
);

alter table export_job
    owner to b2b_portal;

create index idx_export_requested_by
    on export_job (requested_by_user_id);

create index idx_export_requester_path_gist
    on export_job using gist (requester_tenant_path);

create index idx_export_status_requested
    on export_job (status, requested_at);

create unique index uq_export_idempotency
    on export_job (requested_by_user_id, idempotency_key_hash);

create trigger trg_export_job_touch
    before update
    on export_job
    for each row
execute procedure ops.touch_updated_at();

create policy export_job_modify_policy on export_job
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (requester_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (requester_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND
                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                  (requester_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
                  (requester_tenant_path <@
                   (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy export_job_select_policy on export_job
    as permissive
    for select
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (requester_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (requester_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

grant delete, insert, select, update on export_job to portal_app;

create table odometer_daily
(
    vehicle_id         bigint                                 not null
        references vehicle,
    business_date      date                                   not null,
    country_code       text                                   not null
        constraint odo_country_check
            check (length(country_code) = 2),
    vin                text                                   not null,
    plate_number       text,
    driver_display     text,
    holder_tenant_id   bigint                                 not null
        references identity.tenant,
    holder_tenant_path ltree                                  not null,
    start_odo_km       numeric(10, 2),
    end_odo_km         numeric(10, 2),
    delta_km           numeric(10, 2),
    data_status        odometer_data_status                   not null,
    note               text,
    source_tag         text,
    created_at         timestamp with time zone default now() not null,
    primary key (vehicle_id, business_date)
);

alter table odometer_daily
    owner to b2b_portal;

create index idx_odo_country_date_brin
    on odometer_daily using brin (country_code, business_date);

create index idx_odo_holder_path_gist
    on odometer_daily using gist (holder_tenant_path);

create index idx_odo_holder_tenant
    on odometer_daily (holder_tenant_id);

create policy odo_daily_modify_policy on odometer_daily
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (holder_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (holder_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND
                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                  (holder_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
                  (holder_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy odo_daily_select_policy on odometer_daily
    as permissive
    for select
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (holder_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (holder_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

grant delete, insert, select, update on odometer_daily to portal_app;

create table odometer_reading
(
    id                 bigint                                 not null
        primary key,
    country_code       text                                   not null
        constraint odom_country_check
            check (length(country_code) = 2),
    owning_tenant_id   bigint                                 not null
        references identity.tenant,
    owning_tenant_path ltree                                  not null,
    organization_id    bigint
        references identity.organization,
    vehicle_id         bigint                                 not null
        references vehicle,
    reading_km         numeric(10, 2)                         not null,
    reading_at         timestamp with time zone               not null,
    created_at         timestamp with time zone default now() not null
);

alter table odometer_reading
    owner to b2b_portal;

create index idx_odom_org
    on odometer_reading (organization_id);

create index idx_odom_owning_tenant
    on odometer_reading (owning_tenant_id);

create index idx_odom_path_gist
    on odometer_reading using gist (owning_tenant_path);

create index idx_odom_vehicle_at
    on odometer_reading (vehicle_id asc, reading_at desc);

create policy odom_modify_policy on odometer_reading
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND
                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                  (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
                  (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy odom_select_policy on odometer_reading
    as permissive
    for select
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

grant delete, insert, select, update on odometer_reading to portal_app;

create table trip
(
    id                 bigint                                                         not null
        primary key,
    country_code       text                                                           not null
        constraint trip_country_check
            check (length(country_code) = 2),
    owning_tenant_id   bigint                                                         not null
        references identity.tenant,
    owning_tenant_path ltree                                                          not null,
    organization_id    bigint
        references identity.organization,
    vehicle_id         bigint                                                         not null
        references vehicle,
    driver_user_id     bigint
        references identity.user_account,
    started_at         timestamp with time zone                                       not null,
    ended_at           timestamp with time zone,
    status             trip_status              default 'ACTIVE'::trip_status         not null,
    created_at         timestamp with time zone default now()                         not null,
    updated_at         timestamp with time zone default now()                         not null,
    vin                text,
    plate_number       text,
    driver_display     text,
    distance_km        numeric(10, 2),
    duration_seconds   integer,
    start_lat          numeric(9, 6),
    start_lng          numeric(9, 6),
    end_lat            numeric(9, 6),
    end_lng            numeric(9, 6),
    route_polyline     text,
    data_quality       trip_data_quality        default 'COMPLETE'::trip_data_quality not null,
    holder_tenant_id   bigint,
    holder_tenant_path ltree,
    source_tag         text
);

alter table trip
    owner to b2b_portal;

create index idx_trip_org
    on trip (organization_id);

create index idx_trip_country_started_brin
    on trip using brin (country_code, started_at);

create index idx_trip_driver_user
    on trip (driver_user_id)
    where (driver_user_id IS NOT NULL);

create index idx_trip_holder_path_gist
    on trip using gist (holder_tenant_path);

create index idx_trip_holder_tenant
    on trip (holder_tenant_id)
    where (holder_tenant_id IS NOT NULL);

create index idx_trip_owning_tenant
    on trip (owning_tenant_id);

create index idx_trip_path_gist
    on trip using gist (owning_tenant_path);

create index idx_trip_vehicle_started
    on trip (vehicle_id asc, started_at desc);

create trigger trg_trip_touch
    before update
    on trip
    for each row
execute procedure ops.touch_updated_at();

create policy trip_modify_policy on trip
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND
                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                  (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
                  (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy trip_select_policy on trip
    as permissive
    for select
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text) OR ((holder_tenant_path IS NOT NULL) AND
                                                                                 (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                                                                                   (holder_tenant_path =
                                                                                    (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                                                                                  ((current_setting('app.scope_mode'::text, true) =
                                                                                    'SELF_AND_CHILDREN'::text) AND
                                                                                   (holder_tenant_path <@
                                                                                    (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree))))));

grant delete, insert, select, update on trip to portal_app;

create table vehicle_battery_telemetry
(
    vehicle_id               bigint                                          not null
        primary key
        references vehicle
            on delete cascade,
    soc_pct                  double precision                                not null,
    soh_pct                  double precision                                not null,
    charge_cycles            integer                                         not null,
    pack_voltage_v           double precision                                not null,
    pack_current_a           double precision                                not null,
    cell_temp_min_c          double precision                                not null,
    cell_temp_max_c          double precision                                not null,
    cell_voltage_min_mv      integer                                         not null,
    cell_voltage_max_mv      integer                                         not null,
    rated_capacity_ah        double precision                                not null,
    cumulative_charged_wh    bigint                                          not null,
    cumulative_discharged_wh bigint                                          not null,
    charging                 boolean                  default false          not null,
    charge_state             text
        constraint vbt_charge_state_check
            check ((charge_state IS NULL) OR
                   (charge_state = ANY (ARRAY ['PRECHARGE'::text, 'CC'::text, 'CV'::text, 'PROTECTION'::text]))),
    charge_mode              text
        constraint vbt_charge_mode_check
            check ((charge_mode IS NULL) OR (charge_mode = ANY (ARRAY ['NORMAL'::text, 'FAST'::text]))),
    charge_voltage_v         double precision,
    charge_current_a         double precision,
    remaining_minutes        integer,
    charger_temp_c           double precision,
    protection_status        text                     default 'NORMAL'::text not null
        constraint vbt_protection_status_check
            check (protection_status = ANY (ARRAY ['NORMAL'::text, 'WARNING'::text, 'FAULT'::text])),
    protection_codes         text                     default ''::text       not null,
    recorded_at              timestamp with time zone default now()          not null
);

alter table vehicle_battery_telemetry
    owner to b2b_portal;

create policy vbt_modify_policy on vehicle_battery_telemetry
    as permissive
    for all
    using (EXISTS (SELECT 1
                   FROM vehicle v
                   WHERE (v.id = vehicle_battery_telemetry.vehicle_id)))
    with check (EXISTS (SELECT 1
                        FROM vehicle v
                        WHERE (v.id = vehicle_battery_telemetry.vehicle_id)));

create policy vbt_select_policy on vehicle_battery_telemetry
    as permissive
    for select
    using (EXISTS (SELECT 1
                   FROM vehicle v
                   WHERE (v.id = vehicle_battery_telemetry.vehicle_id)));

grant delete, insert, select, update on vehicle_battery_telemetry to portal_app;

create table payment_confirmation
(
    id               bigint                                             not null
        constraint payment_confirmation_pk
            primary key,
    country_code     text                                               not null,
    organization_id  bigint                                             not null
        constraint payment_confirmation_org_fk
            references identity.organization,
    sap_customer_id  text                                               not null,
    debt_type        text                                               not null
        constraint payment_confirmation_debt_type_check
            check (debt_type = ANY
                   (ARRAY ['ESCOOTER_VENTO_LEASING'::text, 'ESCOOTER_PREPAID_BATTERY'::text, 'ESCOOTER_BATTERY_SWAP'::text])),
    bill_id          text                                               not null,
    status           text                     default 'SUBMITTED'::text not null
        constraint payment_confirmation_status_check
            check (status = ANY
                   (ARRAY ['SUBMITTED'::text, 'UNDER_REVIEW'::text, 'APPROVED'::text, 'REJECTED'::text, 'NEED_MORE_INFO'::text, 'CANCELLED'::text])),
    paid_amount      bigint                                             not null
        constraint payment_confirmation_paid_amount_check
            check (paid_amount > 0),
    reference_amount bigint,
    payment_date     date                                               not null,
    transaction_code text                                               not null,
    transfer_content text                                               not null,
    payer_bank       text,
    payer_account    text,
    payee_account    text,
    note             text,
    debt_snapshot    text                                               not null,
    submitted_by     bigint
        constraint payment_confirmation_submitted_by_fk
            references identity.user_account,
    submitted_at     timestamp with time zone default now()             not null,
    reviewed_by      bigint
        constraint payment_confirmation_reviewed_by_fk
            references identity.user_account,
    reviewed_at      timestamp with time zone,
    review_note      text,
    reject_reason    text,
    created_at       timestamp with time zone default now()             not null,
    updated_at       timestamp with time zone default now()             not null,
    bill_count       integer                  default 1                 not null,
    payee_bank       text
);

comment on table payment_confirmation is 'BRD-019 payment-confirmation: a company''s declaration that it paid ONE eScooter debt (debt_type, bill_id) outside B2B. debt_snapshot = the debt data at submit time (JSON, for reconciliation/traceability). status drives the review workflow (UC5/UC6). B2B is not the debt source-of-truth.';

alter table payment_confirmation
    owner to b2b_portal;

create index idx_payment_confirmation_txn
    on payment_confirmation (country_code, organization_id, transaction_code);

create index idx_payment_confirmation_org
    on payment_confirmation (organization_id asc, submitted_at desc);

create policy payment_confirmation_select_policy on payment_confirmation
    as permissive
    for select
    using (country_code = current_setting('app.country_code'::text, true));

create policy payment_confirmation_modify_policy on payment_confirmation
    as permissive
    for all
    using (country_code = current_setting('app.country_code'::text, true))
    with check (country_code = current_setting('app.country_code'::text, true));

grant delete, insert, select, update on payment_confirmation to portal_app;

create table payment_confirmation_file
(
    id                      bigint                                 not null
        constraint payment_confirmation_file_pk
            primary key,
    payment_confirmation_id bigint                                 not null
        constraint payment_confirmation_file_pc_fk
            references payment_confirmation
            on delete cascade,
    country_code            text                                   not null,
    object_key              text                                   not null
        constraint payment_confirmation_file_object_key_unique
            unique,
    file_name               text                                   not null,
    content_type            text                                   not null
        constraint payment_confirmation_file_content_type_check
            check (content_type = ANY
                   (ARRAY ['application/pdf'::text, 'image/png'::text, 'image/jpeg'::text, 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'::text])),
    size_bytes              bigint                                 not null
        constraint payment_confirmation_file_size_check
            check ((size_bytes > 0) AND (size_bytes <= 10485760)),
    uploaded_by             bigint
        constraint payment_confirmation_file_uploaded_by_fk
            references identity.user_account,
    uploaded_at             timestamp with time zone default now() not null
);

comment on table payment_confirmation_file is 'Proof documents (bank statement, transfer slip, …) attached to a payment_confirmation. Bytes live in the private S3 bucket under object_key; this row is the metadata. PDF/PNG/JPG/XLSX, <=10 MB.';

alter table payment_confirmation_file
    owner to b2b_portal;

create index idx_payment_confirmation_file_pc
    on payment_confirmation_file (payment_confirmation_id);

create policy payment_confirmation_file_select_policy on payment_confirmation_file
    as permissive
    for select
    using (country_code = current_setting('app.country_code'::text, true));

create policy payment_confirmation_file_modify_policy on payment_confirmation_file
    as permissive
    for all
    using (country_code = current_setting('app.country_code'::text, true))
    with check (country_code = current_setting('app.country_code'::text, true));

grant delete, insert, select, update on payment_confirmation_file to portal_app;

create table org_sync_run
(
    id                      bigint                                 not null
        primary key,
    country_code            text                                   not null
        constraint org_sync_run_country_check
            check (length(country_code) = 2),
    owning_tenant_id        bigint                                 not null,
    owning_tenant_path      ltree                                  not null,
    organization_id         bigint                                 not null,
    state                   text                                   not null
        constraint org_sync_run_state_check
            check (state = ANY (ARRAY ['RUNNING'::text, 'DONE'::text, 'FAILED'::text])),
    started_at              timestamp with time zone default now() not null,
    finished_at             timestamp with time zone,
    vehicles_created        integer                  default 0     not null,
    vehicles_updated        integer                  default 0     not null,
    vehicles_conflict       integer                  default 0     not null,
    vehicles_related_only   integer                  default 0     not null,
    vehicles_detached       integer                  default 0     not null,
    drivers_created         integer                  default 0     not null,
    drivers_updated         integer                  default 0     not null,
    assignments_added       integer                  default 0     not null,
    assignments_deactivated integer                  default 0     not null,
    failures                integer                  default 0     not null,
    error_code              text,
    actor_user_id           bigint                                 not null,
    created_at              timestamp with time zone default now() not null,
    drivers_linked          integer                  default 0     not null,
    drivers_not_found       integer                  default 0     not null
);

comment on table org_sync_run is 'Append-only log of OneProfile org-sync runs (BRD-007 UC1). Latest row per organization_id backs the "last sync" result panel. RUNNING on dispatch -> DONE (counts) / FAILED (error_code, e.g. ORG_NOT_ONEPROFILE_LINKED).';

comment on column org_sync_run.drivers_linked is 'Số tài xế của tổ chức được xác nhận có hồ sơ OneProfile trong lần sync này.';

comment on column org_sync_run.drivers_not_found is 'Số tài xế của tổ chức chưa có hồ sơ OneProfile trong lần sync này.';

alter table org_sync_run
    owner to b2b_portal;

create index idx_org_sync_run_org_started
    on org_sync_run (organization_id asc, started_at desc);

create policy org_sync_run_modify_policy on org_sync_run
    as permissive
    for all
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)))
    with check ((country_code = current_setting('app.country_code'::text, true)) AND
                (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
                  (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
                  (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
                 (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

create policy org_sync_run_select_policy on org_sync_run
    as permissive
    for select
    using ((country_code = current_setting('app.country_code'::text, true)) AND
           (((current_setting('app.scope_mode'::text, true) = 'SELF_ONLY'::text) AND
             (owning_tenant_path = (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            ((current_setting('app.scope_mode'::text, true) = 'SELF_AND_CHILDREN'::text) AND
             (owning_tenant_path <@ (NULLIF(current_setting('app.scope_node'::text, true), ''::text))::ltree)) OR
            (current_setting('app.scope_mode'::text, true) = 'GLOBAL'::text)));

grant delete, insert, select, update on org_sync_run to portal_app;

create table payment_confirmation_bill
(
    id                      bigint not null
        constraint payment_confirmation_bill_pk
            primary key,
    payment_confirmation_id bigint not null
        constraint payment_confirmation_bill_pc_fk
            references payment_confirmation
            on delete cascade,
    country_code            text   not null,
    debt_type               text   not null
        constraint payment_confirmation_bill_debt_type_check
            check (debt_type = ANY
                   (ARRAY ['ESCOOTER_VENTO_LEASING'::text, 'ESCOOTER_PREPAID_BATTERY'::text, 'ESCOOTER_BATTERY_SWAP'::text])),
    bill_id                 text   not null,
    reference_amount        bigint
);

comment on table payment_confirmation_bill is 'Bills covered by a batch payment_confirmation (BRD-019). One row per (debt_type, bill_id) the batch settles; reference_amount = that bill''s amount-to-pay at submit time. Single-bill confirmations do not use this table (their bill lives on the parent).';

alter table payment_confirmation_bill
    owner to b2b_portal;

create index idx_payment_confirmation_bill_pc
    on payment_confirmation_bill (payment_confirmation_id);

create index idx_payment_confirmation_bill_lookup
    on payment_confirmation_bill (country_code, debt_type, bill_id);

create policy payment_confirmation_bill_select_policy on payment_confirmation_bill
    as permissive
    for select
    using (country_code = current_setting('app.country_code'::text, true));

create policy payment_confirmation_bill_modify_policy on payment_confirmation_bill
    as permissive
    for all
    using (country_code = current_setting('app.country_code'::text, true))
    with check (country_code = current_setting('app.country_code'::text, true));

grant delete, insert, select, update on payment_confirmation_bill to portal_app;

create function backfill_owning_path() returns trigger
    language plpgsql
as
$$
DECLARE
    t_country_code TEXT;
    t_path         LTREE;
    t_org          BIGINT;
BEGIN
    SELECT country_code, tenant_path, organization_id
      INTO t_country_code, t_path, t_org
    FROM identity.tenant
    WHERE id = NEW.owning_tenant_id;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'owning_tenant_id % not found', NEW.owning_tenant_id;
    END IF;
    NEW.country_code       := t_country_code;
    NEW.owning_tenant_path := t_path;
    NEW.organization_id    := t_org;
    RETURN NEW;
END;
$$;

alter function backfill_owning_path() owner to b2b_portal;

create trigger trg_contract_backfill_owning_path
    before insert
    on contract
    for each row
execute procedure backfill_owning_path();

create trigger trg_vehicle_backfill_owning_path
    before insert
    on vehicle
    for each row
execute procedure backfill_owning_path();

create trigger trg_ha_backfill_owning_path
    before insert
    on vehicle_assignment
    for each row
execute procedure backfill_owning_path();

create trigger trg_vc_backfill_owning_path
    before insert
    on vehicle_command
    for each row
execute procedure backfill_owning_path();

create trigger trg_vd_backfill_owning_path
    before insert
    on vehicle_delegation
    for each row
execute procedure backfill_owning_path();

create trigger trg_vo_backfill_owning_path
    before insert
    on vehicle_ownership
    for each row
execute procedure backfill_owning_path();

create trigger trg_aa_backfill_owning_path
    before insert
    on asset_assignment
    for each row
execute procedure backfill_owning_path();

create trigger trg_driver_backfill_owning_path
    before insert
    on driver
    for each row
execute procedure backfill_owning_path();

create trigger trg_odom_backfill
    before insert
    on odometer_reading
    for each row
execute procedure backfill_owning_path();

create trigger trg_trip_backfill
    before insert
    on trip
    for each row
execute procedure backfill_owning_path();

create function cascade_vehicle_scope() returns trigger
    language plpgsql
as
$$
BEGIN
    UPDATE biz.vehicle_command
       SET owning_tenant_id   = NEW.owning_tenant_id,
           owning_tenant_path = NEW.owning_tenant_path
     WHERE vehicle_id = NEW.id
       AND owning_tenant_path = OLD.owning_tenant_path;
    UPDATE biz.odometer_reading
       SET owning_tenant_id   = NEW.owning_tenant_id,
           owning_tenant_path = NEW.owning_tenant_path
     WHERE vehicle_id = NEW.id
       AND owning_tenant_path = OLD.owning_tenant_path;
    RETURN NULL;
END;
$$;

alter function cascade_vehicle_scope() owner to b2b_portal;

create trigger trg_vehicle_scope_cascade
    after update
        of owning_tenant_path
    on vehicle
    for each row
    when (old.owning_tenant_path IS DISTINCT FROM new.owning_tenant_path)
execute procedure cascade_vehicle_scope();




-- ============================================================================
-- 4. OPS SCHEMA
-- ============================================================================
SET search_path = ops, identity, public;

create table audit_log
(
    id              bigint                                 not null
        primary key,
    country_code    text                                   not null
        constraint audit_log_country_code_lower_ck
            check (country_code = lower(country_code)),
    tenant_id       bigint,
    actor_user_id   bigint
        references identity.user_account,
    action          text                                   not null,
    resource_type   text                                   not null,
    resource_id     text,
    request_id      uuid,
    policy_decision jsonb,
    delta           jsonb,
    created_at      timestamp with time zone default now() not null,
    resource_code   text,
    organization_id bigint
);

comment on column audit_log.organization_id is 'Tổ chức (identity.organization.id) mà hàng audit thuộc về, suy từ tenant_id lúc INSERT (trigger trg_audit_log_set_org). Cho phép lọc audit theo phạm vi tổ chức ở tầng app mà không join bảng RLS. NULL khi tenant_id NULL hoặc không phân giải được trong scope ghi.';

alter table audit_log
    owner to b2b_portal;

create index idx_audit_action_resource_code
    on audit_log (action asc, resource_code asc, created_at desc)
    where (resource_code IS NOT NULL);

create index idx_audit_action_time
    on audit_log (action asc, created_at desc);

create index idx_audit_actor
    on audit_log (actor_user_id asc, created_at desc);

create index idx_audit_tenant
    on audit_log (tenant_id asc, created_at desc);

create index idx_audit_resource
    on audit_log (resource_type, resource_id);

create index idx_audit_created_at
    on audit_log (created_at);

create index idx_audit_org
    on audit_log (organization_id asc, created_at desc)
    where (organization_id IS NOT NULL);

create policy audit_log_modify_policy on audit_log
    as permissive
    for all
    using (country_code = current_setting('app.country_code'::text, true))
    with check (country_code = current_setting('app.country_code'::text, true));

create policy audit_log_select_policy on audit_log
    as permissive
    for select
    using (country_code = current_setting('app.country_code'::text, true));

grant insert, select on audit_log to portal_app;

create table idempotency_key
(
    key                  text                                   not null,
    actor_user_id        bigint                                 not null
        references identity.user_account,
    endpoint             text                                   not null,
    body_sha256          bytea                                  not null
        constraint ck_idempotency_body_sha
            check (octet_length(body_sha256) = 32),
    response_status_code integer                                not null
        constraint ck_idempotency_status
            check ((response_status_code = 0) OR ((response_status_code >= 100) AND (response_status_code <= 599))),
    response_body        jsonb,
    created_at           timestamp with time zone default now() not null,
    expires_at           timestamp with time zone,
    constraint pk_idempotency_key
        primary key (key, actor_user_id, endpoint)
);

alter table idempotency_key
    owner to b2b_portal;

create index idx_idempotency_expires_at
    on idempotency_key (expires_at)
    where (expires_at IS NOT NULL);

grant delete, insert, select on idempotency_key to portal_app;

create table outbox_event
(
    id              bigint                                           not null
        primary key,
    aggregate_type  text                                             not null,
    aggregate_id    text                                             not null,
    event_type      text                                             not null,
    payload         jsonb                                            not null,
    status          text                     default 'PENDING'::text not null
        constraint ck_outbox_status
            check (status = ANY (ARRAY ['PENDING'::text, 'PUBLISHED'::text, 'FAILED'::text])),
    created_at      timestamp with time zone default now()           not null,
    published_at    timestamp with time zone,
    next_attempt_at timestamp with time zone default now()           not null,
    retry_count     integer                  default 0               not null,
    last_error      text
);

alter table outbox_event
    owner to b2b_portal;

create index idx_outbox_unpublished
    on outbox_event (next_attempt_at, created_at)
    where (published_at IS NULL);

grant insert, select, update on outbox_event to portal_app;

create table policy_template
(
    template_code  text                                                         not null
        primary key,
    description    text                                                         not null,
    rule_dsl       text                                                         not null,
    engine         policy_engine_enum       default 'LOCAL'::policy_engine_enum not null,
    schema_version integer                  default 1                           not null,
    created_at     timestamp with time zone default now()                       not null
);

alter table policy_template
    owner to b2b_portal;

create table policy_config
(
    id              bigint                                                       not null
        primary key,
    template_code   text                                                         not null
        references policy_template,
    organization_id bigint
        references identity.organization,
    engine          policy_engine_enum       default 'LOCAL'::policy_engine_enum not null,
    config_json     jsonb                    default '{}'::jsonb                 not null,
    active          boolean                  default true                        not null,
    effective_from  timestamp with time zone default now()                       not null,
    effective_until timestamp with time zone,
    created_at      timestamp with time zone default now()                       not null,
    updated_at      timestamp with time zone default now()                       not null
);

alter table policy_config
    owner to b2b_portal;

create index idx_policy_config_org
    on policy_config (organization_id)
    where (active = true);

create index idx_policy_config_template
    on policy_config (template_code);

grant select on policy_config to portal_app;

grant select on policy_template to portal_app;

create table webhook_nonce
(
    source       text                                   not null,
    nonce        text                                   not null,
    seen_at      timestamp with time zone default now() not null,
    committed_at timestamp with time zone,
    constraint webhook_nonce_pk
        primary key (source, nonce)
);

comment on table webhook_nonce is 'Replay-protection nonce store for HMAC-authenticated webhooks. Operational cleanup: DELETE WHERE seen_at < now() - interval ''10 minutes''.';

comment on column webhook_nonce.committed_at is 'NULL = delivery in-flight (PENDING); non-NULL = terminal outcome reached (COMMITTED), so a duplicate is answered idempotently (200) rather than reprocessed. Retention still keyed on seen_at.';

alter table webhook_nonce
    owner to b2b_portal;

create index idx_webhook_nonce_seen_at
    on webhook_nonce (seen_at);

grant delete, insert, select on webhook_nonce to portal_app;

create or replace function touch_updated_at() returns trigger
    language plpgsql
as
$$
BEGIN
    NEW.updated_at := NOW();
    RETURN NEW;
END;
$$;

alter function touch_updated_at() owner to b2b_portal;

create trigger trg_policy_config_touch
    before update
    on policy_config
    for each row
execute procedure touch_updated_at();

create function fn_audit_log_immutable() returns trigger
    language plpgsql
as
$$
BEGIN
    RAISE EXCEPTION 'ops.audit_log is append-only: % is not permitted (forensic immutability)', TG_OP
        USING ERRCODE = '42501';
END;
$$;

alter function fn_audit_log_immutable() owner to b2b_portal;

create trigger trg_audit_log_immutable
    before update or delete
    on audit_log
    for each row
execute procedure fn_audit_log_immutable();

create trigger trg_audit_log_no_truncate
    before truncate
    on audit_log
execute procedure fn_audit_log_immutable();

create function fn_audit_log_set_org() returns trigger
    language plpgsql
as
$$
BEGIN
    IF NEW.organization_id IS NULL AND NEW.tenant_id IS NOT NULL THEN
        SELECT t.organization_id INTO NEW.organization_id
          FROM identity.tenant t
         WHERE t.id = NEW.tenant_id;
    END IF;
    RETURN NEW;
END;
$$;

alter function fn_audit_log_set_org() owner to b2b_portal;

create trigger trg_audit_log_set_org
    before insert
    on audit_log
    for each row
execute procedure fn_audit_log_set_org();




-- ============================================================================
-- 5. TELEMETRY SCHEMA
-- ============================================================================
SET search_path = telemetry, public;

create table if not exists battery
(
    battery_id bigint generated always as identity
        primary key,
    device_id  text                                   not null
        unique,
    created_at timestamp with time zone default now() not null
);

create table if not exists battery_state
(
    battery_id           bigint                                 not null
        primary key
        references battery,
    scooter_id           bigint,
    vin_encode           text,
    act                  bigint                                 not null,
    ingest_ts            bigint,
    soc                  numeric(7, 1),
    soh                  numeric(7, 1),
    odo                  numeric(12, 1),
    trip                 numeric(7, 1),
    speed                numeric(7, 1),
    cycle                integer,
    mode                 smallint,
    status               smallint,
    voltage              numeric(7, 1),
    current_             numeric(7, 1),
    temperature          numeric(7, 1),
    block_state          smallint,
    latitude             numeric(9, 6),
    longitude            numeric(9, 6),
    mcu_hw_version       text,
    mcu_boot_version     text,
    mcu_sw_version       text,
    charger_hw_version   text,
    charger_boot_version text,
    charger_sw_version   text,
    hmi_hw_version       text,
    hmi_sw_version       text,
    software_version     text,
    last_telemetry_act   bigint,
    seen_count           bigint                   default 0     not null,
    updated_at           timestamp with time zone default now() not null,
    error_flags          jsonb,
    valid_as_of          jsonb
);

comment on column battery_state.block_state is 'Latest scu_block_vehicle. A parked pack reports 0.';

comment on column battery_state.valid_as_of is 'For each field carried from an earlier record, {"speed":{"act":...,"trace_id":"..."}}. NULL = every field came from this act.';

create index if not exists battery_state_scooter_idx
    on battery_state (scooter_id);

create index if not exists battery_state_vin_idx
    on battery_state (vin_encode);

create table if not exists battery_telemetry
(
    battery_id       bigint not null,
    act              bigint not null,
    scooter_id       bigint,
    soc              numeric(7, 1),
    soh              numeric(7, 1),
    odo              numeric(12, 1),
    trip             numeric(7, 1),
    speed            numeric(7, 1),
    cycle            integer,
    mode             smallint,
    status           smallint,
    voltage          numeric(7, 1),
    current_         numeric(7, 1),
    temperature      numeric(7, 1),
    block_state      smallint,
    latitude         numeric(9, 6),
    longitude        numeric(9, 6),
    ingest_ts        bigint,
    battery_act      bigint,
    battery_trace_id text,
    vehicle_trace_id text,
    error_flags      jsonb,
    primary key (battery_id, act)
)
    partition by RANGE (act);

comment on column battery_telemetry.block_state is 'scu_block_vehicle as reported: 0 unlock, 1 server, 2 internal, 3 MCU. NULL = not reported. A parked pack reports 0.';

comment on column battery_telemetry.battery_act is 'act of the PACKAGE1 reading merged in; with the device id it identifies that record. NULL = not recorded.';

comment on column battery_telemetry.battery_trace_id is 'trace of the PACKAGE1 record that wrote the join cache entry. NULL = not recorded.';

comment on column battery_telemetry.vehicle_trace_id is 'trace of the ENTIRECAR1 record that produced this row. NULL = not recorded.';

comment on column battery_telemetry.error_flags is 'Faults set on this record, {"scu_fail_mcu":4}. NULL = none. Values are stored as reported; a reader checks the owning ECU''s flag before believing one.';

create index if not exists battery_telemetry_act_brin
    on battery_telemetry using brin (act);

create table if not exists battery_attachment_event
(
    id               bigint                   default nextval('battery_attachment_event_id_seq'::regclass) not null,
    battery_id       bigint                                                                                not null,
    scooter_id       bigint,
    act              bigint                                                                                not null,
    event            text                                                                                  not null
        constraint battery_attachment_event_event_check
            check (event = ANY (ARRAY ['attach'::text, 'detach'::text])),
    soc              numeric(7, 1),
    latitude         numeric(9, 6),
    longitude        numeric(9, 6),
    created_at       timestamp with time zone default now()                                                not null,
    reason           text,
    prev_vin_encode  text,
    prev_scooter_id  bigint,
    prev_act         bigint,
    vin_encode       text,
    error_flags      jsonb,
    vehicle_trace_id text,
    primary key (id, act)
)
    partition by RANGE (act);

create index if not exists battery_attachment_event_bat_idx
    on battery_attachment_event (battery_id, act);

create index if not exists battery_attachment_event_scooter_idx
    on battery_attachment_event (scooter_id, act);

create table if not exists battery_firmware_event
(
    id               bigint                   default nextval('battery_firmware_event_id_seq'::regclass) not null,
    battery_id       bigint                                                                              not null,
    act              bigint                                                                              not null,
    component        smallint                                                                            not null,
    old_version      text,
    new_version      text,
    created_at       timestamp with time zone default now()                                              not null,
    reason           text,
    prev_act         bigint,
    error_flags      jsonb,
    vehicle_trace_id text,
    primary key (id, act)
)
    partition by RANGE (act);

comment on column battery_firmware_event.prev_act is 'Act old_version was last valid at. May be far older than act: a version is carried forward until the device resends it.';

create index if not exists battery_firmware_event_bat_idx
    on battery_firmware_event (battery_id, act);

create table if not exists battery_telemetry_p20260909
    partition of battery_telemetry
        (
            constraint battery_telemetry_p20260909_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-09 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-10 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1788912000') TO ('1788998400');

create table if not exists battery_telemetry_p20260910
    partition of battery_telemetry
        (
            constraint battery_telemetry_p20260910_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-10 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-11 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1788998400') TO ('1789084800');

create table if not exists battery_telemetry_p20260911
    partition of battery_telemetry
        (
            constraint battery_telemetry_p20260911_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-11 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-12 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789084800') TO ('1789171200');

create table if not exists battery_telemetry_p20260912
    partition of battery_telemetry
        (
            constraint battery_telemetry_p20260912_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-12 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-13 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789171200') TO ('1789257600');

create table if not exists battery_telemetry_p20260913
    partition of battery_telemetry
        (
            constraint battery_telemetry_p20260913_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-13 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-14 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789257600') TO ('1789344000');

create table if not exists battery_telemetry_p20260914
    partition of battery_telemetry
        (
            constraint battery_telemetry_p20260914_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-14 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-15 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789344000') TO ('1789430400');

create table if not exists battery_telemetry_p20260915
    partition of battery_telemetry
        (
            constraint battery_telemetry_p20260915_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-15 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-16 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789430400') TO ('1789516800');

create table if not exists battery_telemetry_p20260916
    partition of battery_telemetry
        (
            constraint battery_telemetry_p20260916_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-16 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-17 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789516800') TO ('1789603200');

create table if not exists battery_telemetry_p20260917
    partition of battery_telemetry
        (
            constraint battery_telemetry_p20260917_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-17 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-18 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789603200') TO ('1789689600');

create table if not exists battery_telemetry_p20260918
    partition of battery_telemetry
        (
            constraint battery_telemetry_p20260918_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-18 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-19 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789689600') TO ('1789776000');

create table if not exists battery_telemetry_p20260919
    partition of battery_telemetry
        (
            constraint battery_telemetry_p20260919_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-19 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-20 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789776000') TO ('1789862400');

create table if not exists battery_telemetry_p20260920
    partition of battery_telemetry
        (
            constraint battery_telemetry_p20260920_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-20 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-21 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789862400') TO ('1789948800');

create table if not exists battery_telemetry_p20260921
    partition of battery_telemetry
        (
            constraint battery_telemetry_p20260921_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-21 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-22 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789948800') TO ('1790035200');

create table if not exists battery_telemetry_p20260922
    partition of battery_telemetry
        (
            constraint battery_telemetry_p20260922_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-22 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-23 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1790035200') TO ('1790121600');

create table if not exists battery_telemetry_p20260923
    partition of battery_telemetry
        (
            constraint battery_telemetry_p20260923_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-23 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-24 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1790121600') TO ('1790208000');

create table if not exists battery_telemetry_default
    partition of battery_telemetry
        DEFAULT;

create table if not exists battery_attachment_event_p20260601
    partition of battery_attachment_event
        (
            constraint battery_attachment_event_p20260601_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-06-01 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-07-01 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1780272000') TO ('1782864000');

create table if not exists battery_attachment_event_p20260701
    partition of battery_attachment_event
        (
            constraint battery_attachment_event_p20260701_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-07-01 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-08-01 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1782864000') TO ('1785542400');

create table if not exists battery_attachment_event_p20260801
    partition of battery_attachment_event
        (
            constraint battery_attachment_event_p20260801_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-08-01 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-01 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1785542400') TO ('1788220800');

create table if not exists battery_attachment_event_p20260901
    partition of battery_attachment_event
        (
            constraint battery_attachment_event_p20260901_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-01 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-10-01 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1788220800') TO ('1790812800');

create table if not exists battery_attachment_event_p20261001
    partition of battery_attachment_event
        (
            constraint battery_attachment_event_p20261001_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-10-01 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-11-01 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1790812800') TO ('1793491200');

create table if not exists battery_attachment_event_p20261101
    partition of battery_attachment_event
        (
            constraint battery_attachment_event_p20261101_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-11-01 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-12-01 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1793491200') TO ('1796083200');

create table if not exists battery_attachment_event_p20261201
    partition of battery_attachment_event
        (
            constraint battery_attachment_event_p20261201_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-12-01 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2027-01-01 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1796083200') TO ('1798761600');

create table if not exists battery_attachment_event_default
    partition of battery_attachment_event
        DEFAULT;

create table if not exists battery_firmware_event_p20260601
    partition of battery_firmware_event
        (
            constraint battery_firmware_event_p20260601_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-06-01 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-07-01 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1780272000') TO ('1782864000');

create table if not exists battery_firmware_event_p20260701
    partition of battery_firmware_event
        (
            constraint battery_firmware_event_p20260701_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-07-01 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-08-01 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1782864000') TO ('1785542400');

create table if not exists battery_firmware_event_p20260801
    partition of battery_firmware_event
        (
            constraint battery_firmware_event_p20260801_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-08-01 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-01 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1785542400') TO ('1788220800');

create table if not exists battery_firmware_event_p20260901
    partition of battery_firmware_event
        (
            constraint battery_firmware_event_p20260901_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-01 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-10-01 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1788220800') TO ('1790812800');

create table if not exists battery_firmware_event_p20261001
    partition of battery_firmware_event
        (
            constraint battery_firmware_event_p20261001_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-10-01 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-11-01 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1790812800') TO ('1793491200');

create table if not exists battery_firmware_event_p20261101
    partition of battery_firmware_event
        (
            constraint battery_firmware_event_p20261101_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-11-01 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-12-01 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1793491200') TO ('1796083200');

create table if not exists battery_firmware_event_p20261201
    partition of battery_firmware_event
        (
            constraint battery_firmware_event_p20261201_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-12-01 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2027-01-01 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1796083200') TO ('1798761600');

create table if not exists battery_firmware_event_default
    partition of battery_firmware_event
        DEFAULT;

create table if not exists kinesis_shard_checkpoint
(
    key_prefix       text                     default ''::text     not null,
    stream_id        text                                          not null,
    shard_id         text                                          not null,
    owner            text,
    epoch            bigint                   default 0            not null,
    continuation_seq text,
    shard_status     text                     default 'OPEN'::text not null,
    parent_shard_id  text,
    updated_at       timestamp with time zone default now()        not null,
    primary key (key_prefix, stream_id, shard_id)
)
    with (fillfactor = 70, autovacuum_vacuum_scale_factor = 0.0, autovacuum_vacuum_threshold = 50, autovacuum_analyze_scale_factor = 0.0, autovacuum_analyze_threshold = 50);

comment on table kinesis_shard_checkpoint is 'One row per Kinesis shard: its position and the epoch that fences a stale owner. Never partitioned, never expired.';

create table if not exists vehicle_gps_fix
(
    device_id  text          not null,
    act        bigint        not null,
    vin_encode text,
    latitude   numeric(9, 6) not null,
    longitude  numeric(9, 6) not null,
    speed      numeric(6, 2),
    primary key (device_id, act)
)
    partition by RANGE (act);

create index if not exists vehicle_gps_fix_vin_idx
    on vehicle_gps_fix (vin_encode, act);

create table if not exists vehicle_gps_fix_p20260909
    partition of vehicle_gps_fix
        (
            constraint vehicle_gps_fix_p20260909_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-09 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-10 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1788912000') TO ('1788998400');

create table if not exists vehicle_gps_fix_p20260910
    partition of vehicle_gps_fix
        (
            constraint vehicle_gps_fix_p20260910_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-10 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-11 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1788998400') TO ('1789084800');

create table if not exists vehicle_gps_fix_p20260911
    partition of vehicle_gps_fix
        (
            constraint vehicle_gps_fix_p20260911_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-11 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-12 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789084800') TO ('1789171200');

create table if not exists vehicle_gps_fix_p20260912
    partition of vehicle_gps_fix
        (
            constraint vehicle_gps_fix_p20260912_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-12 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-13 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789171200') TO ('1789257600');

create table if not exists vehicle_gps_fix_p20260913
    partition of vehicle_gps_fix
        (
            constraint vehicle_gps_fix_p20260913_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-13 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-14 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789257600') TO ('1789344000');

create table if not exists vehicle_gps_fix_p20260914
    partition of vehicle_gps_fix
        (
            constraint vehicle_gps_fix_p20260914_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-14 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-15 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789344000') TO ('1789430400');

create table if not exists vehicle_gps_fix_p20260915
    partition of vehicle_gps_fix
        (
            constraint vehicle_gps_fix_p20260915_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-15 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-16 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789430400') TO ('1789516800');

create table if not exists vehicle_gps_fix_p20260916
    partition of vehicle_gps_fix
        (
            constraint vehicle_gps_fix_p20260916_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-16 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-17 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789516800') TO ('1789603200');

create table if not exists vehicle_gps_fix_p20260917
    partition of vehicle_gps_fix
        (
            constraint vehicle_gps_fix_p20260917_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-17 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-18 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789603200') TO ('1789689600');

create table if not exists vehicle_gps_fix_p20260918
    partition of vehicle_gps_fix
        (
            constraint vehicle_gps_fix_p20260918_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-18 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-19 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789689600') TO ('1789776000');

create table if not exists vehicle_gps_fix_p20260919
    partition of vehicle_gps_fix
        (
            constraint vehicle_gps_fix_p20260919_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-19 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-20 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789776000') TO ('1789862400');

create table if not exists vehicle_gps_fix_p20260920
    partition of vehicle_gps_fix
        (
            constraint vehicle_gps_fix_p20260920_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-20 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-21 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789862400') TO ('1789948800');

create table if not exists vehicle_gps_fix_p20260921
    partition of vehicle_gps_fix
        (
            constraint vehicle_gps_fix_p20260921_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-21 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-22 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789948800') TO ('1790035200');

create table if not exists vehicle_gps_fix_p20260922
    partition of vehicle_gps_fix
        (
            constraint vehicle_gps_fix_p20260922_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-22 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-23 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1790035200') TO ('1790121600');

create table if not exists vehicle_gps_fix_p20260923
    partition of vehicle_gps_fix
        (
            constraint vehicle_gps_fix_p20260923_partition_check
                check ((to_timestamp((act)::double precision) >= '2026-09-23 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((act)::double precision) < '2026-09-24 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1790121600') TO ('1790208000');

create table if not exists vehicle_gps_fix_default
    partition of vehicle_gps_fix
        DEFAULT;

create table if not exists vehicle_gps_segment
(
    vin_encode   text   not null,
    device_id    text   not null,
    start_act    bigint not null,
    start_lat    numeric(9, 6),
    start_lng    numeric(9, 6),
    last_act     bigint,
    last_lat     numeric(9, 6),
    last_lng     numeric(9, 6),
    build_source text   not null
        constraint vehicle_gps_segment_build_source_check
            check (build_source = ANY
                   (ARRAY ['OPEN'::text, 'VEHICLE_STATE_GO_OFF'::text, 'ATTACHMENT_CHANGED'::text, 'SEGMENT_STALE'::text, 'REAPED'::text])),
    primary key (vin_encode, device_id, start_act)
)
    partition by RANGE (start_act);

create index if not exists vehicle_gps_segment_open_idx
    on vehicle_gps_segment (vin_encode, device_id)
    where (build_source = 'OPEN'::text);

create table if not exists vehicle_gps_segment_p20260909
    partition of vehicle_gps_segment
        (
            constraint vehicle_gps_segment_p20260909_partition_check
                check ((to_timestamp((start_act)::double precision) >=
                        '2026-09-09 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((start_act)::double precision) <
                        '2026-09-10 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1788912000') TO ('1788998400');

create table if not exists vehicle_gps_segment_p20260910
    partition of vehicle_gps_segment
        (
            constraint vehicle_gps_segment_p20260910_partition_check
                check ((to_timestamp((start_act)::double precision) >=
                        '2026-09-10 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((start_act)::double precision) <
                        '2026-09-11 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1788998400') TO ('1789084800');

create table if not exists vehicle_gps_segment_p20260911
    partition of vehicle_gps_segment
        (
            constraint vehicle_gps_segment_p20260911_partition_check
                check ((to_timestamp((start_act)::double precision) >=
                        '2026-09-11 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((start_act)::double precision) <
                        '2026-09-12 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789084800') TO ('1789171200');

create table if not exists vehicle_gps_segment_p20260912
    partition of vehicle_gps_segment
        (
            constraint vehicle_gps_segment_p20260912_partition_check
                check ((to_timestamp((start_act)::double precision) >=
                        '2026-09-12 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((start_act)::double precision) <
                        '2026-09-13 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789171200') TO ('1789257600');

create table if not exists vehicle_gps_segment_p20260913
    partition of vehicle_gps_segment
        (
            constraint vehicle_gps_segment_p20260913_partition_check
                check ((to_timestamp((start_act)::double precision) >=
                        '2026-09-13 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((start_act)::double precision) <
                        '2026-09-14 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789257600') TO ('1789344000');

create table if not exists vehicle_gps_segment_p20260914
    partition of vehicle_gps_segment
        (
            constraint vehicle_gps_segment_p20260914_partition_check
                check ((to_timestamp((start_act)::double precision) >=
                        '2026-09-14 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((start_act)::double precision) <
                        '2026-09-15 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789344000') TO ('1789430400');

create table if not exists vehicle_gps_segment_p20260915
    partition of vehicle_gps_segment
        (
            constraint vehicle_gps_segment_p20260915_partition_check
                check ((to_timestamp((start_act)::double precision) >=
                        '2026-09-15 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((start_act)::double precision) <
                        '2026-09-16 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789430400') TO ('1789516800');

create table if not exists vehicle_gps_segment_p20260916
    partition of vehicle_gps_segment
        (
            constraint vehicle_gps_segment_p20260916_partition_check
                check ((to_timestamp((start_act)::double precision) >=
                        '2026-09-16 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((start_act)::double precision) <
                        '2026-09-17 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789516800') TO ('1789603200');

create table if not exists vehicle_gps_segment_p20260917
    partition of vehicle_gps_segment
        (
            constraint vehicle_gps_segment_p20260917_partition_check
                check ((to_timestamp((start_act)::double precision) >=
                        '2026-09-17 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((start_act)::double precision) <
                        '2026-09-18 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789603200') TO ('1789689600');

create table if not exists vehicle_gps_segment_p20260918
    partition of vehicle_gps_segment
        (
            constraint vehicle_gps_segment_p20260918_partition_check
                check ((to_timestamp((start_act)::double precision) >=
                        '2026-09-18 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((start_act)::double precision) <
                        '2026-09-19 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789689600') TO ('1789776000');

create table if not exists vehicle_gps_segment_p20260919
    partition of vehicle_gps_segment
        (
            constraint vehicle_gps_segment_p20260919_partition_check
                check ((to_timestamp((start_act)::double precision) >=
                        '2026-09-19 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((start_act)::double precision) <
                        '2026-09-20 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789776000') TO ('1789862400');

create table if not exists vehicle_gps_segment_p20260920
    partition of vehicle_gps_segment
        (
            constraint vehicle_gps_segment_p20260920_partition_check
                check ((to_timestamp((start_act)::double precision) >=
                        '2026-09-20 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((start_act)::double precision) <
                        '2026-09-21 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789862400') TO ('1789948800');

create table if not exists vehicle_gps_segment_p20260921
    partition of vehicle_gps_segment
        (
            constraint vehicle_gps_segment_p20260921_partition_check
                check ((to_timestamp((start_act)::double precision) >=
                        '2026-09-21 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((start_act)::double precision) <
                        '2026-09-22 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1789948800') TO ('1790035200');

create table if not exists vehicle_gps_segment_p20260922
    partition of vehicle_gps_segment
        (
            constraint vehicle_gps_segment_p20260922_partition_check
                check ((to_timestamp((start_act)::double precision) >=
                        '2026-09-22 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((start_act)::double precision) <
                        '2026-09-23 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1790035200') TO ('1790121600');

create table if not exists vehicle_gps_segment_p20260923
    partition of vehicle_gps_segment
        (
            constraint vehicle_gps_segment_p20260923_partition_check
                check ((to_timestamp((start_act)::double precision) >=
                        '2026-09-23 00:00:00+00'::timestamp with time zone) AND
                       (to_timestamp((start_act)::double precision) <
                        '2026-09-24 00:00:00+00'::timestamp with time zone))
            )
        FOR VALUES FROM ('1790121600') TO ('1790208000');

create table if not exists vehicle_gps_segment_default
    partition of vehicle_gps_segment
        DEFAULT;



SET search_path = public;
