-- Firebase identity bridge and server-authoritative production queue.
-- No Firebase project is trusted until an owner explicitly registers it.

CREATE TABLE IF NOT EXISTS public.trusted_firebase_projects (
    project_id TEXT PRIMARY KEY CHECK (project_id ~ '^[a-z0-9][a-z0-9-]{4,29}$'),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE public.trusted_firebase_projects ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.trusted_firebase_projects FROM PUBLIC, anon, authenticated;

ALTER TABLE public.workshop_members
    ADD COLUMN IF NOT EXISTS firebase_uid TEXT;

CREATE UNIQUE INDEX IF NOT EXISTS idx_workshop_members_firebase_uid
    ON public.workshop_members(firebase_uid)
    WHERE firebase_uid IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_workshop_members_workshop_firebase_uid
    ON public.workshop_members(workshop_id, firebase_uid, active);

CREATE OR REPLACE FUNCTION public.current_verified_auth_subject()
RETURNS TEXT
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = pg_catalog, public, pg_temp
AS $$
    SELECT NULLIF(auth.jwt() ->> 'sub', '')
    WHERE
        (
            auth.jwt() ->> 'iss' = (
                'https://securetoken.google.com/' || (auth.jwt() ->> 'aud')
            )
            AND EXISTS (
                SELECT 1
                FROM public.trusted_firebase_projects p
                WHERE p.project_id = auth.jwt() ->> 'aud'
                  AND p.active = TRUE
            )
        )
        OR (
            auth.jwt() ->> 'iss' LIKE '%/auth/v1'
            AND NULLIF(auth.jwt() ->> 'sub', '') IS NOT NULL
        );
$$;

CREATE OR REPLACE FUNCTION public.current_workshop_role()
RETURNS TEXT
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
    SELECT wm.role_code
    FROM public.workshop_members wm
    WHERE wm.active = TRUE
      AND (
          wm.firebase_uid = public.current_verified_auth_subject()
          OR wm.auth_user_id::TEXT = public.current_verified_auth_subject()
      )
    ORDER BY wm.created_at
    LIMIT 1;
$$;

CREATE OR REPLACE FUNCTION public.current_linked_technician_id()
RETURNS TEXT
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
    SELECT wm.linked_technician_legacy_id
    FROM public.workshop_members wm
    WHERE wm.active = TRUE
      AND (
          wm.firebase_uid = public.current_verified_auth_subject()
          OR wm.auth_user_id::TEXT = public.current_verified_auth_subject()
      )
    ORDER BY wm.created_at
    LIMIT 1;
$$;

CREATE OR REPLACE FUNCTION public.is_active_workshop_member()
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.workshop_members wm
        WHERE wm.active = TRUE
          AND (
              wm.firebase_uid = public.current_verified_auth_subject()
              OR wm.auth_user_id::TEXT = public.current_verified_auth_subject()
          )
    );
$$;

CREATE OR REPLACE FUNCTION public.current_workshop_role_for(p_workshop_id TEXT)
RETURNS TEXT
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
    SELECT wm.role_code
    FROM public.workshop_members wm
    WHERE wm.workshop_id = p_workshop_id
      AND wm.active = TRUE
      AND (
          wm.firebase_uid = public.current_verified_auth_subject()
          OR wm.auth_user_id::TEXT = public.current_verified_auth_subject()
      )
    LIMIT 1;
$$;

CREATE OR REPLACE FUNCTION public.current_linked_technician_id_for(p_workshop_id TEXT)
RETURNS TEXT
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
    SELECT wm.linked_technician_legacy_id
    FROM public.workshop_members wm
    WHERE wm.workshop_id = p_workshop_id
      AND wm.active = TRUE
      AND (
          wm.firebase_uid = public.current_verified_auth_subject()
          OR wm.auth_user_id::TEXT = public.current_verified_auth_subject()
      )
    LIMIT 1;
$$;

CREATE OR REPLACE FUNCTION public.is_manager_for_workshop(p_workshop_id TEXT)
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
    SELECT public.current_workshop_role_for(p_workshop_id) IN ('OWNER', 'ADMIN');
$$;

CREATE OR REPLACE FUNCTION public.is_active_member_in_workshop(p_workshop_id TEXT)
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.workshop_members wm
        WHERE wm.workshop_id = p_workshop_id
          AND wm.active = TRUE
          AND (
              wm.firebase_uid = public.current_verified_auth_subject()
              OR wm.auth_user_id::TEXT = public.current_verified_auth_subject()
          )
    );
$$;

CREATE OR REPLACE FUNCTION public.link_firebase_workshop_membership(
    p_workshop_id TEXT DEFAULT 'reshoes_main'
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_uid TEXT := public.current_verified_auth_subject();
    v_email TEXT := LOWER(BTRIM(COALESCE(auth.jwt() ->> 'email', '')));
    v_member public.workshop_members%ROWTYPE;
BEGIN
    IF v_uid IS NULL
       OR auth.jwt() ->> 'email_verified' IS DISTINCT FROM 'true'
       OR auth.jwt() ->> 'iss' NOT LIKE 'https://securetoken.google.com/%' THEN
        RAISE EXCEPTION 'A verified Firebase sign-in is required'
            USING ERRCODE = '42501';
    END IF;

    SELECT *
    INTO v_member
    FROM public.workshop_members wm
    WHERE wm.active = TRUE
      AND wm.workshop_id = p_workshop_id
      AND LOWER(BTRIM(wm.email)) = v_email
    ORDER BY wm.created_at
    LIMIT 1
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'No active workshop membership matches this verified account'
            USING ERRCODE = '42501';
    END IF;

    IF v_member.firebase_uid IS NOT NULL AND v_member.firebase_uid <> v_uid THEN
        RAISE EXCEPTION 'This workshop membership is already linked to another account'
            USING ERRCODE = '42501';
    END IF;

    UPDATE public.workshop_members
    SET firebase_uid = v_uid,
        updated_at = NOW(),
        version = COALESCE(version, 1) + 1
    WHERE id = v_member.id;

    RETURN jsonb_build_object(
        'workshop_id', v_member.workshop_id,
        'legacy_id', v_member.legacy_id,
        'role_code', v_member.role_code,
        'linked_technician_legacy_id', v_member.linked_technician_legacy_id
    );
END;
$$;

REVOKE ALL ON FUNCTION public.link_firebase_workshop_membership(TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.link_firebase_workshop_membership(TEXT) TO anon, authenticated;

DROP POLICY IF EXISTS workshop_members_select ON public.workshop_members;
CREATE POLICY workshop_members_select ON public.workshop_members
    FOR SELECT USING (
        firebase_uid = public.current_verified_auth_subject()
        OR auth_user_id::TEXT = public.current_verified_auth_subject()
        OR public.is_manager_for_workshop(workshop_id)
    );
DROP POLICY IF EXISTS workshop_members_owner_write ON public.workshop_members;
CREATE POLICY workshop_members_owner_write ON public.workshop_members
    FOR ALL
    USING (public.current_workshop_role_for(workshop_id) = 'OWNER')
    WITH CHECK (public.current_workshop_role_for(workshop_id) = 'OWNER');

-- Replace legacy global-role RLS with membership checks scoped to each row's workshop.
DROP POLICY IF EXISTS technicians_read ON public.technicians;
CREATE POLICY technicians_read ON public.technicians
    FOR SELECT USING (public.is_active_member_in_workshop(workshop_id));
DROP POLICY IF EXISTS technicians_manager_write ON public.technicians;
CREATE POLICY technicians_manager_write ON public.technicians
    FOR ALL
    USING (public.is_manager_for_workshop(workshop_id))
    WITH CHECK (public.is_manager_for_workshop(workshop_id));

DROP POLICY IF EXISTS settings_read ON public.application_settings;
CREATE POLICY settings_read ON public.application_settings
    FOR SELECT USING (public.is_active_member_in_workshop(workshop_id));
DROP POLICY IF EXISTS settings_owner_write ON public.application_settings;
CREATE POLICY settings_owner_write ON public.application_settings
    FOR ALL
    USING (public.current_workshop_role_for(workshop_id) = 'OWNER')
    WITH CHECK (public.current_workshop_role_for(workshop_id) = 'OWNER');
DROP POLICY IF EXISTS catalog_read ON public.service_catalog_items;
CREATE POLICY catalog_read ON public.service_catalog_items
    FOR SELECT USING (public.is_active_member_in_workshop(workshop_id));
DROP POLICY IF EXISTS catalog_owner_write ON public.service_catalog_items;
CREATE POLICY catalog_owner_write ON public.service_catalog_items
    FOR ALL
    USING (public.current_workshop_role_for(workshop_id) = 'OWNER')
    WITH CHECK (public.current_workshop_role_for(workshop_id) = 'OWNER');
DROP POLICY IF EXISTS templates_read ON public.service_templates;
CREATE POLICY templates_read ON public.service_templates
    FOR SELECT USING (public.is_active_member_in_workshop(workshop_id));
DROP POLICY IF EXISTS templates_owner_write ON public.service_templates;
CREATE POLICY templates_owner_write ON public.service_templates
    FOR ALL
    USING (public.current_workshop_role_for(workshop_id) = 'OWNER')
    WITH CHECK (public.current_workshop_role_for(workshop_id) = 'OWNER');

DROP POLICY IF EXISTS printer_settings_read ON public.printer_receipt_settings;
CREATE POLICY printer_settings_read ON public.printer_receipt_settings
    FOR SELECT USING (public.is_active_member_in_workshop(workshop_id));
DROP POLICY IF EXISTS printer_settings_manager_write ON public.printer_receipt_settings;
CREATE POLICY printer_settings_manager_write ON public.printer_receipt_settings
    FOR ALL
    USING (public.is_manager_for_workshop(workshop_id))
    WITH CHECK (public.is_manager_for_workshop(workshop_id));
DROP POLICY IF EXISTS wa_templates_read ON public.whatsapp_templates;
CREATE POLICY wa_templates_read ON public.whatsapp_templates
    FOR SELECT USING (public.is_active_member_in_workshop(workshop_id));
DROP POLICY IF EXISTS wa_templates_manager_write ON public.whatsapp_templates;
CREATE POLICY wa_templates_manager_write ON public.whatsapp_templates
    FOR ALL
    USING (public.is_manager_for_workshop(workshop_id))
    WITH CHECK (public.is_manager_for_workshop(workshop_id));

DROP POLICY IF EXISTS customers_read ON public.customers;
CREATE POLICY customers_read ON public.customers
    FOR SELECT USING (public.is_active_member_in_workshop(workshop_id));
DROP POLICY IF EXISTS customers_manager_write ON public.customers;
CREATE POLICY customers_manager_write ON public.customers
    FOR ALL
    USING (public.is_manager_for_workshop(workshop_id))
    WITH CHECK (public.is_manager_for_workshop(workshop_id));

DROP POLICY IF EXISTS orders_read ON public.orders;
CREATE POLICY orders_read ON public.orders
    FOR SELECT USING (public.is_active_member_in_workshop(workshop_id));
DROP POLICY IF EXISTS orders_manager_insert ON public.orders;
CREATE POLICY orders_manager_insert ON public.orders
    FOR INSERT WITH CHECK (public.is_manager_for_workshop(workshop_id));
DROP POLICY IF EXISTS orders_manager_update ON public.orders;
CREATE POLICY orders_manager_update ON public.orders
    FOR UPDATE
    USING (public.is_manager_for_workshop(workshop_id))
    WITH CHECK (public.is_manager_for_workshop(workshop_id));
DROP POLICY IF EXISTS orders_owner_delete ON public.orders;
CREATE POLICY orders_owner_delete ON public.orders
    FOR DELETE USING (public.current_workshop_role_for(workshop_id) = 'OWNER');

DROP POLICY IF EXISTS shoes_read ON public.shoes;
CREATE POLICY shoes_read ON public.shoes
    FOR SELECT USING (public.is_active_member_in_workshop(workshop_id));
DROP POLICY IF EXISTS shoes_manager_write ON public.shoes;
CREATE POLICY shoes_manager_write ON public.shoes
    FOR INSERT WITH CHECK (public.is_manager_for_workshop(workshop_id));
DROP POLICY IF EXISTS shoes_manager_update ON public.shoes;
CREATE POLICY shoes_manager_update ON public.shoes
    FOR UPDATE
    USING (public.is_manager_for_workshop(workshop_id))
    WITH CHECK (public.is_manager_for_workshop(workshop_id));
DROP POLICY IF EXISTS shoes_owner_delete ON public.shoes;
CREATE POLICY shoes_owner_delete ON public.shoes
    FOR DELETE USING (public.current_workshop_role_for(workshop_id) = 'OWNER');

DROP POLICY IF EXISTS order_payments_read ON public.order_payments;
CREATE POLICY order_payments_read ON public.order_payments
    FOR SELECT USING (public.is_manager_for_workshop(workshop_id));
DROP POLICY IF EXISTS order_payments_manager_insert ON public.order_payments;
CREATE POLICY order_payments_manager_insert ON public.order_payments
    FOR INSERT WITH CHECK (public.is_manager_for_workshop(workshop_id));
DROP POLICY IF EXISTS order_photos_read ON public.order_photos;
CREATE POLICY order_photos_read ON public.order_photos
    FOR SELECT USING (public.is_active_member_in_workshop(workshop_id));
DROP POLICY IF EXISTS order_photos_manager_write ON public.order_photos;
CREATE POLICY order_photos_manager_write ON public.order_photos
    FOR ALL
    USING (public.is_manager_for_workshop(workshop_id))
    WITH CHECK (public.is_manager_for_workshop(workshop_id));

DROP POLICY IF EXISTS inventory_read ON public.inventory_items;
CREATE POLICY inventory_read ON public.inventory_items
    FOR SELECT USING (public.is_active_member_in_workshop(workshop_id));
DROP POLICY IF EXISTS inventory_manager_write ON public.inventory_items;
CREATE POLICY inventory_manager_write ON public.inventory_items
    FOR ALL
    USING (public.is_manager_for_workshop(workshop_id))
    WITH CHECK (public.is_manager_for_workshop(workshop_id));
DROP POLICY IF EXISTS inv_movements_read ON public.inventory_movements;
CREATE POLICY inv_movements_read ON public.inventory_movements
    FOR SELECT USING (public.is_active_member_in_workshop(workshop_id));
DROP POLICY IF EXISTS inv_movements_manager_insert ON public.inventory_movements;
CREATE POLICY inv_movements_manager_insert ON public.inventory_movements
    FOR INSERT WITH CHECK (public.is_manager_for_workshop(workshop_id));

DROP POLICY IF EXISTS assignments_read ON public.work_assignments;
CREATE POLICY assignments_read ON public.work_assignments
    FOR SELECT USING (public.is_active_member_in_workshop(workshop_id));
DROP POLICY IF EXISTS assignments_manager_all ON public.work_assignments;
CREATE POLICY assignments_manager_all ON public.work_assignments
    FOR ALL
    USING (public.is_manager_for_workshop(workshop_id))
    WITH CHECK (public.is_manager_for_workshop(workshop_id));
DROP POLICY IF EXISTS assignments_tech_update ON public.work_assignments;

DROP POLICY IF EXISTS work_photos_read ON public.work_photos;
CREATE POLICY work_photos_read ON public.work_photos
    FOR SELECT USING (public.is_active_member_in_workshop(workshop_id));
DROP POLICY IF EXISTS work_photos_member_insert ON public.work_photos;
CREATE POLICY work_photos_member_insert ON public.work_photos
    FOR INSERT WITH CHECK (
        public.is_manager_for_workshop(workshop_id)
        OR (
            public.current_workshop_role_for(workshop_id) = 'TECHNICIAN'
            AND EXISTS (
                SELECT 1
                FROM public.work_assignments wa
                WHERE wa.workshop_id = work_photos.workshop_id
                  AND wa.legacy_id = work_photos.assignment_legacy_id
                  AND wa.assigned_to_uid = public.current_verified_auth_subject()
                  AND wa.status IN ('CLAIMED', 'IN_PROGRESS', 'REWORK')
            )
        )
    );
DROP POLICY IF EXISTS work_photos_manager_update ON public.work_photos;
CREATE POLICY work_photos_manager_update ON public.work_photos
    FOR UPDATE
    USING (
        public.is_manager_for_workshop(workshop_id)
        OR (
            public.is_active_member_in_workshop(workshop_id)
            AND uploaded_by_uid = public.current_verified_auth_subject()
        )
    )
    WITH CHECK (
        public.is_manager_for_workshop(workshop_id)
        OR (
            public.is_active_member_in_workshop(workshop_id)
            AND uploaded_by_uid = public.current_verified_auth_subject()
        )
    );

DROP POLICY IF EXISTS stage_history_read ON public.stage_progress_history;
CREATE POLICY stage_history_read ON public.stage_progress_history
    FOR SELECT USING (public.is_active_member_in_workshop(workshop_id));
DROP POLICY IF EXISTS stage_history_member_insert ON public.stage_progress_history;

DROP POLICY IF EXISTS qc_read ON public.qc_inspections;
CREATE POLICY qc_read ON public.qc_inspections
    FOR SELECT USING (public.is_active_member_in_workshop(workshop_id));
DROP POLICY IF EXISTS qc_manager_insert ON public.qc_inspections;

DROP POLICY IF EXISTS earnings_select ON public.technician_earnings;
CREATE POLICY earnings_select ON public.technician_earnings
    FOR SELECT USING (
        public.is_manager_for_workshop(workshop_id)
        OR (
            public.is_active_member_in_workshop(workshop_id)
            AND technician_legacy_id = public.current_linked_technician_id_for(workshop_id)
        )
    );
DROP POLICY IF EXISTS earnings_manager_write ON public.technician_earnings;
CREATE POLICY earnings_manager_write ON public.technician_earnings
    FOR ALL
    USING (public.is_manager_for_workshop(workshop_id))
    WITH CHECK (public.is_manager_for_workshop(workshop_id));

DROP POLICY IF EXISTS payrolls_select ON public.payrolls;
CREATE POLICY payrolls_select ON public.payrolls
    FOR SELECT USING (
        public.is_manager_for_workshop(workshop_id)
        OR (
            public.is_active_member_in_workshop(workshop_id)
            AND technician_legacy_id = public.current_linked_technician_id_for(workshop_id)
        )
    );
DROP POLICY IF EXISTS payrolls_manager_write ON public.payrolls;
CREATE POLICY payrolls_manager_write ON public.payrolls
    FOR ALL
    USING (public.is_manager_for_workshop(workshop_id))
    WITH CHECK (public.is_manager_for_workshop(workshop_id));

DROP POLICY IF EXISTS payroll_payments_select ON public.payroll_payments;
CREATE POLICY payroll_payments_select ON public.payroll_payments
    FOR SELECT USING (
        public.is_manager_for_workshop(workshop_id)
        OR (
            public.is_active_member_in_workshop(workshop_id)
            AND technician_legacy_id = public.current_linked_technician_id_for(workshop_id)
        )
    );
DROP POLICY IF EXISTS payroll_payments_manager_insert ON public.payroll_payments;
CREATE POLICY payroll_payments_manager_insert ON public.payroll_payments
    FOR INSERT WITH CHECK (public.is_manager_for_workshop(workshop_id));
DROP POLICY IF EXISTS adjustments_select ON public.financial_adjustments;
CREATE POLICY adjustments_select ON public.financial_adjustments
    FOR SELECT USING (
        public.is_manager_for_workshop(workshop_id)
        OR (
            public.is_active_member_in_workshop(workshop_id)
            AND technician_legacy_id = public.current_linked_technician_id_for(workshop_id)
        )
    );
DROP POLICY IF EXISTS adjustments_manager_insert ON public.financial_adjustments;
CREATE POLICY adjustments_manager_insert ON public.financial_adjustments
    FOR INSERT WITH CHECK (public.is_manager_for_workshop(workshop_id));

DROP POLICY IF EXISTS owner_opex_only ON public.owner_operating_expenses;
CREATE POLICY owner_opex_only ON public.owner_operating_expenses
    FOR ALL
    USING (public.current_workshop_role_for(workshop_id) = 'OWNER')
    WITH CHECK (public.current_workshop_role_for(workshop_id) = 'OWNER');
DROP POLICY IF EXISTS owner_targets_only ON public.owner_financial_targets;
CREATE POLICY owner_targets_only ON public.owner_financial_targets
    FOR ALL
    USING (public.current_workshop_role_for(workshop_id) = 'OWNER')
    WITH CHECK (public.current_workshop_role_for(workshop_id) = 'OWNER');
DROP POLICY IF EXISTS owner_snapshots_only ON public.financial_period_snapshots;
CREATE POLICY owner_snapshots_only ON public.financial_period_snapshots
    FOR ALL
    USING (public.current_workshop_role_for(workshop_id) = 'OWNER')
    WITH CHECK (public.current_workshop_role_for(workshop_id) = 'OWNER');
DROP POLICY IF EXISTS owner_other_entries_only ON public.owner_other_financial_entries;
CREATE POLICY owner_other_entries_only ON public.owner_other_financial_entries
    FOR ALL
    USING (public.current_workshop_role_for(workshop_id) = 'OWNER')
    WITH CHECK (public.current_workshop_role_for(workshop_id) = 'OWNER');
DROP POLICY IF EXISTS owner_expense_categories_only ON public.owner_expense_categories;
CREATE POLICY owner_expense_categories_only ON public.owner_expense_categories
    FOR ALL
    USING (public.current_workshop_role_for(workshop_id) = 'OWNER')
    WITH CHECK (public.current_workshop_role_for(workshop_id) = 'OWNER');
DROP POLICY IF EXISTS archive_batches_manager_read ON public.archive_batches;
CREATE POLICY archive_batches_manager_read ON public.archive_batches
    FOR SELECT USING (public.is_manager_for_workshop(workshop_id));
DROP POLICY IF EXISTS archive_batches_owner_write ON public.archive_batches;
CREATE POLICY archive_batches_owner_write ON public.archive_batches
    FOR ALL
    USING (public.current_workshop_role_for(workshop_id) = 'OWNER')
    WITH CHECK (public.current_workshop_role_for(workshop_id) = 'OWNER');

DROP POLICY IF EXISTS wa_logs_read ON public.whatsapp_message_logs;
CREATE POLICY wa_logs_read ON public.whatsapp_message_logs
    FOR SELECT USING (public.is_active_member_in_workshop(workshop_id));
DROP POLICY IF EXISTS wa_logs_insert ON public.whatsapp_message_logs;
CREATE POLICY wa_logs_insert ON public.whatsapp_message_logs
    FOR INSERT WITH CHECK (public.is_active_member_in_workshop(workshop_id));
DROP POLICY IF EXISTS activity_logs_read ON public.activity_logs;
CREATE POLICY activity_logs_read ON public.activity_logs
    FOR SELECT USING (public.is_manager_for_workshop(workshop_id));
DROP POLICY IF EXISTS activity_logs_insert ON public.activity_logs;
CREATE POLICY activity_logs_insert ON public.activity_logs
    FOR INSERT WITH CHECK (public.is_active_member_in_workshop(workshop_id));

CREATE OR REPLACE FUNCTION public.prevent_technician_wage_tampering()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
BEGIN
    IF public.current_workshop_role_for(NEW.workshop_id) = 'TECHNICIAN' THEN
        IF NEW.wage_snapshot_rp IS DISTINCT FROM OLD.wage_snapshot_rp THEN
            RAISE EXCEPTION 'Technicians are not allowed to modify stage wage snapshots';
        END IF;
        IF NEW.archived IS DISTINCT FROM OLD.archived THEN
            RAISE EXCEPTION 'Technicians are not allowed to archive assignments';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION public.reshoes_backfill_uuid_foreign_keys(TEXT)
    FROM PUBLIC, anon, authenticated;

ALTER TABLE public.orders
    ADD COLUMN IF NOT EXISTS global_queue_number BIGINT,
    ADD COLUMN IF NOT EXISTS queue_received_at TIMESTAMPTZ;

ALTER TABLE public.work_assignments
    ADD COLUMN IF NOT EXISTS stage_queue_number BIGINT,
    ADD COLUMN IF NOT EXISTS queue_eligible_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS queue_blocks_following BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS claimed_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS work_result TEXT;

CREATE TABLE IF NOT EXISTS public.production_queue_counters (
    workshop_id TEXT NOT NULL,
    queue_kind TEXT NOT NULL CHECK (queue_kind IN ('ORDER', 'STAGE')),
    service_code TEXT NOT NULL DEFAULT '',
    stage_code TEXT NOT NULL DEFAULT '',
    last_number BIGINT NOT NULL DEFAULT 0 CHECK (last_number >= 0),
    PRIMARY KEY (workshop_id, queue_kind, service_code, stage_code),
    CHECK (
        (queue_kind = 'ORDER' AND service_code = '' AND stage_code = '')
        OR (queue_kind = 'STAGE' AND service_code <> '' AND stage_code <> '')
    )
);
ALTER TABLE public.production_queue_counters ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.production_queue_counters FROM PUBLIC, anon, authenticated;

CREATE TABLE IF NOT EXISTS public.production_queue_commands (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL,
    idempotency_key UUID NOT NULL,
    actor_uid TEXT NOT NULL,
    action TEXT NOT NULL,
    assignment_legacy_id TEXT NOT NULL,
    result JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, idempotency_key)
);
ALTER TABLE public.production_queue_commands ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.production_queue_commands FROM PUBLIC, anon, authenticated;

CREATE TABLE IF NOT EXISTS public.production_queue_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL,
    assignment_legacy_id TEXT NOT NULL,
    order_legacy_id TEXT NOT NULL,
    shoe_legacy_id TEXT NOT NULL,
    actor_uid TEXT NOT NULL,
    actor_name TEXT NOT NULL,
    actor_role TEXT NOT NULL,
    action TEXT NOT NULL,
    previous_status TEXT,
    new_status TEXT,
    previous_queue_number BIGINT,
    new_queue_number BIGINT,
    reason TEXT,
    details JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, id)
);
CREATE INDEX IF NOT EXISTS idx_production_queue_events_assignment
    ON public.production_queue_events(workshop_id, assignment_legacy_id, created_at DESC);
ALTER TABLE public.production_queue_events ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.production_queue_events FROM PUBLIC;
GRANT SELECT ON public.production_queue_events TO anon, authenticated;
DROP POLICY IF EXISTS production_queue_events_member_read ON public.production_queue_events;
CREATE POLICY production_queue_events_member_read ON public.production_queue_events
    FOR SELECT USING (public.is_active_member_in_workshop(workshop_id));

CREATE OR REPLACE FUNCTION public.allocate_production_queue_number()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_number BIGINT;
BEGIN
    IF TG_TABLE_NAME = 'orders' AND TG_OP = 'INSERT' THEN
        INSERT INTO public.production_queue_counters (
            workshop_id, queue_kind, service_code, stage_code, last_number
        )
        VALUES (NEW.workshop_id, 'ORDER', '', '', 1)
        ON CONFLICT (workshop_id, queue_kind, service_code, stage_code)
        DO UPDATE SET last_number = public.production_queue_counters.last_number + 1
        RETURNING last_number INTO v_number;

        NEW.global_queue_number := v_number;
        NEW.queue_received_at := clock_timestamp();
        RETURN NEW;
    END IF;

    IF TG_OP = 'INSERT' THEN
        NEW.stage_queue_number := NULL;
        NEW.queue_eligible_at := NULL;
    END IF;

    IF NEW.status = 'LOCKED' THEN
        NEW.stage_queue_number := NULL;
        NEW.queue_eligible_at := NULL;
        RETURN NEW;
    END IF;

    IF NEW.status IN ('WAITING', 'CLAIMED', 'IN_PROGRESS', 'PENDING_QC', 'REWORK', 'HOLD', 'BLOCKED')
       AND NEW.stage_queue_number IS NULL THEN
        INSERT INTO public.production_queue_counters (
            workshop_id, queue_kind, service_code, stage_code, last_number
        )
        VALUES (NEW.workshop_id, 'STAGE', NEW.service_code, NEW.stage_code, 1)
        ON CONFLICT (workshop_id, queue_kind, service_code, stage_code)
        DO UPDATE SET last_number = public.production_queue_counters.last_number + 1
        RETURNING last_number INTO v_number;

        NEW.stage_queue_number := v_number;
        NEW.queue_eligible_at := clock_timestamp();
    END IF;

    RETURN NEW;
END;
$$;

-- Existing imported orders receive stable numbers from their original creation order.
WITH numbered AS (
    SELECT id,
           ROW_NUMBER() OVER (
               PARTITION BY workshop_id
               ORDER BY created_at, order_number, legacy_id
           ) AS queue_number
    FROM public.orders
    WHERE global_queue_number IS NULL
)
UPDATE public.orders o
SET global_queue_number = n.queue_number,
    queue_received_at = COALESCE(o.queue_received_at, o.created_at)
FROM numbered n
WHERE n.id = o.id;

INSERT INTO public.production_queue_counters (
    workshop_id, queue_kind, service_code, stage_code, last_number
)
SELECT workshop_id, 'ORDER', '', '', MAX(global_queue_number)
FROM public.orders
GROUP BY workshop_id
ON CONFLICT (workshop_id, queue_kind, service_code, stage_code)
DO UPDATE SET last_number = GREATEST(
    public.production_queue_counters.last_number,
    EXCLUDED.last_number
);

WITH eligible AS (
    SELECT wa.id,
           ROW_NUMBER() OVER (
               PARTITION BY wa.workshop_id, wa.service_code, wa.stage_code
               ORDER BY COALESCE(
                   (
                       SELECT MIN(h.created_at)
                       FROM public.stage_progress_history h
                       WHERE h.workshop_id = wa.workshop_id
                         AND h.assignment_legacy_id = wa.legacy_id
                         AND h.new_status = 'WAITING'
                   ),
                   wa.created_at
               ), wa.order_number, wa.shoe_code, wa.stage_order, wa.legacy_id
           ) AS queue_number,
           COALESCE(
               (
                   SELECT MIN(h.created_at)
                   FROM public.stage_progress_history h
                   WHERE h.workshop_id = wa.workshop_id
                     AND h.assignment_legacy_id = wa.legacy_id
                     AND h.new_status = 'WAITING'
               ),
               wa.created_at
           ) AS eligible_at
    FROM public.work_assignments wa
    WHERE wa.status IN ('WAITING', 'CLAIMED', 'IN_PROGRESS', 'PENDING_QC', 'REWORK', 'HOLD', 'BLOCKED')
      AND wa.stage_queue_number IS NULL
)
UPDATE public.work_assignments wa
SET stage_queue_number = e.queue_number,
    queue_eligible_at = COALESCE(wa.queue_eligible_at, e.eligible_at)
FROM eligible e
WHERE e.id = wa.id;

INSERT INTO public.production_queue_counters (
    workshop_id, queue_kind, service_code, stage_code, last_number
)
SELECT workshop_id, 'STAGE', service_code, stage_code, MAX(stage_queue_number)
FROM public.work_assignments
WHERE stage_queue_number IS NOT NULL
GROUP BY workshop_id, service_code, stage_code
ON CONFLICT (workshop_id, queue_kind, service_code, stage_code)
DO UPDATE SET last_number = GREATEST(
    public.production_queue_counters.last_number,
    EXCLUDED.last_number
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_work_assignments_active_stage_queue
    ON public.work_assignments(workshop_id, service_code, stage_code, stage_queue_number)
    WHERE stage_queue_number IS NOT NULL
      AND status IN ('WAITING', 'CLAIMED', 'IN_PROGRESS', 'PENDING_QC', 'REWORK', 'HOLD', 'BLOCKED');

DROP TRIGGER IF EXISTS trg_orders_allocate_global_queue ON public.orders;
CREATE TRIGGER trg_orders_allocate_global_queue
    BEFORE INSERT ON public.orders
    FOR EACH ROW EXECUTE FUNCTION public.allocate_production_queue_number();

DROP TRIGGER IF EXISTS trg_assignments_allocate_stage_queue ON public.work_assignments;
CREATE TRIGGER trg_assignments_allocate_stage_queue
    BEFORE INSERT OR UPDATE OF status, stage_queue_number ON public.work_assignments
    FOR EACH ROW EXECUTE FUNCTION public.allocate_production_queue_number();

CREATE OR REPLACE FUNCTION public.guard_production_queue_mutations()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
BEGIN
    IF TG_TABLE_NAME = 'orders' THEN
        IF NEW.global_queue_number IS DISTINCT FROM OLD.global_queue_number
           OR NEW.queue_received_at IS DISTINCT FROM OLD.queue_received_at THEN
            RAISE EXCEPTION 'Order queue sequence is server-managed'
                USING ERRCODE = '42501';
        END IF;
        RETURN NEW;
    END IF;

    IF TG_OP = 'UPDATE'
       AND current_setting('app.production_queue_rpc', TRUE) IS DISTINCT FROM 'on'
       AND (
           NEW.status IS DISTINCT FROM OLD.status
           OR NEW.technician_id IS DISTINCT FROM OLD.technician_id
           OR NEW.technician_legacy_id IS DISTINCT FROM OLD.technician_legacy_id
           OR NEW.technician_name IS DISTINCT FROM OLD.technician_name
           OR NEW.assigned_to_uid IS DISTINCT FROM OLD.assigned_to_uid
           OR NEW.claimed_at IS DISTINCT FROM OLD.claimed_at
           OR NEW.started_at IS DISTINCT FROM OLD.started_at
           OR NEW.completed_at IS DISTINCT FROM OLD.completed_at
           OR NEW.stage_queue_number IS DISTINCT FROM OLD.stage_queue_number
           OR NEW.queue_eligible_at IS DISTINCT FROM OLD.queue_eligible_at
           OR NEW.queue_blocks_following IS DISTINCT FROM OLD.queue_blocks_following
           OR NEW.work_result IS DISTINCT FROM OLD.work_result
           OR NEW.qc_rejection_reason IS DISTINCT FROM OLD.qc_rejection_reason
           OR NEW.rework_count IS DISTINCT FROM OLD.rework_count
           OR (
               OLD.status IN ('WAITING', 'CLAIMED', 'IN_PROGRESS', 'PENDING_QC', 'REWORK', 'HOLD', 'BLOCKED')
               AND (
                   NEW.archived IS DISTINCT FROM OLD.archived
                   OR NEW.archive_batch_id IS DISTINCT FROM OLD.archive_batch_id
               )
           )
       ) THEN
        RAISE EXCEPTION 'Production queue state must be changed through an authorized queue operation'
            USING ERRCODE = '42501';
    END IF;

    IF TG_OP = 'INSERT' AND NEW.status NOT IN ('WAITING', 'LOCKED') THEN
        RAISE EXCEPTION 'New production stages must enter as WAITING or LOCKED'
            USING ERRCODE = '22023';
    END IF;
    IF TG_OP = 'INSERT' AND NEW.stage_order > 0 AND NEW.status = 'WAITING' THEN
        RAISE EXCEPTION 'Later production stages must remain LOCKED until the preceding stage is approved'
            USING ERRCODE = '22023';
    END IF;
    IF TG_OP = 'INSERT'
       AND (NEW.technician_id IS NOT NULL OR NEW.technician_legacy_id IS NOT NULL
            OR NEW.assigned_to_uid IS NOT NULL) THEN
        RAISE EXCEPTION 'New production stages cannot be pre-assigned; use the claim operation'
            USING ERRCODE = '42501';
    END IF;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_orders_guard_queue_sequence ON public.orders;
CREATE TRIGGER trg_orders_guard_queue_sequence
    BEFORE UPDATE ON public.orders
    FOR EACH ROW EXECUTE FUNCTION public.guard_production_queue_mutations();

DROP TRIGGER IF EXISTS trg_work_assignments_guard_queue_state ON public.work_assignments;
CREATE TRIGGER trg_work_assignments_guard_queue_state
    BEFORE INSERT OR UPDATE ON public.work_assignments
    FOR EACH ROW EXECUTE FUNCTION public.guard_production_queue_mutations();

CREATE OR REPLACE FUNCTION public.queue_begin_command(
    p_workshop_id TEXT,
    p_idempotency_key UUID,
    p_actor_uid TEXT,
    p_action TEXT,
    p_assignment_legacy_id TEXT
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_command public.production_queue_commands%ROWTYPE;
BEGIN
    IF p_idempotency_key IS NULL THEN
        RAISE EXCEPTION 'Idempotency key is required' USING ERRCODE = '22023';
    END IF;

    INSERT INTO public.production_queue_commands (
        workshop_id, idempotency_key, actor_uid, action, assignment_legacy_id
    )
    VALUES (p_workshop_id, p_idempotency_key, p_actor_uid, p_action, p_assignment_legacy_id)
    ON CONFLICT (workshop_id, idempotency_key) DO NOTHING;

    SELECT *
    INTO v_command
    FROM public.production_queue_commands c
    WHERE c.workshop_id = p_workshop_id
      AND c.idempotency_key = p_idempotency_key
    FOR UPDATE;

    IF v_command.actor_uid <> p_actor_uid
       OR v_command.action <> p_action
       OR v_command.assignment_legacy_id <> p_assignment_legacy_id THEN
        RAISE EXCEPTION 'Idempotency key was already used for a different queue operation'
            USING ERRCODE = '22023';
    END IF;

    RETURN v_command.result;
END;
$$;

CREATE OR REPLACE FUNCTION public.queue_finish_command(
    p_workshop_id TEXT,
    p_idempotency_key UUID,
    p_result JSONB
)
RETURNS VOID
LANGUAGE sql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
    UPDATE public.production_queue_commands
    SET result = p_result
    WHERE workshop_id = p_workshop_id
      AND idempotency_key = p_idempotency_key;
$$;

CREATE OR REPLACE FUNCTION public.lock_stage_queue(
    p_workshop_id TEXT,
    p_service_code TEXT,
    p_stage_code TEXT
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
BEGIN
    INSERT INTO public.production_queue_counters (
        workshop_id, queue_kind, service_code, stage_code, last_number
    )
    VALUES (p_workshop_id, 'STAGE', p_service_code, p_stage_code, 0)
    ON CONFLICT (workshop_id, queue_kind, service_code, stage_code) DO NOTHING;

    PERFORM 1
    FROM public.production_queue_counters c
    WHERE c.workshop_id = p_workshop_id
      AND c.queue_kind = 'STAGE'
      AND c.service_code = p_service_code
      AND c.stage_code = p_stage_code
    FOR UPDATE;
END;
$$;

CREATE OR REPLACE FUNCTION public.record_production_queue_event(
    p_assignment public.work_assignments,
    p_actor_uid TEXT,
    p_action TEXT,
    p_previous_status TEXT,
    p_new_status TEXT,
    p_previous_queue_number BIGINT,
    p_new_queue_number BIGINT,
    p_reason TEXT,
    p_details JSONB DEFAULT '{}'::jsonb
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_actor_name TEXT;
    v_actor_role TEXT;
BEGIN
    SELECT wm.display_name, wm.role_code
    INTO v_actor_name, v_actor_role
    FROM public.workshop_members wm
    WHERE wm.active = TRUE
      AND wm.workshop_id = p_assignment.workshop_id
      AND (
          wm.firebase_uid = p_actor_uid
          OR wm.auth_user_id::TEXT = p_actor_uid
      )
    LIMIT 1;

    INSERT INTO public.production_queue_events (
        workshop_id, assignment_legacy_id, order_legacy_id, shoe_legacy_id,
        actor_uid, actor_name, actor_role, action, previous_status, new_status,
        previous_queue_number, new_queue_number, reason, details
    )
    VALUES (
        p_assignment.workshop_id, p_assignment.legacy_id,
        p_assignment.order_legacy_id, p_assignment.shoe_legacy_id,
        p_actor_uid, COALESCE(v_actor_name, 'Anggota aktif'),
        COALESCE(v_actor_role, public.current_workshop_role_for(p_assignment.workshop_id)), p_action,
        p_previous_status, p_new_status, p_previous_queue_number,
        p_new_queue_number, NULLIF(BTRIM(p_reason), ''), COALESCE(p_details, '{}'::jsonb)
    );

    INSERT INTO public.stage_progress_history (
        workshop_id, legacy_id, order_legacy_id, order_number, shoe_legacy_id,
        shoe_code, assignment_legacy_id, stage_code, stage_name, previous_status,
        new_status, actor_uid, actor_name, notes, created_at
    )
    VALUES (
        p_assignment.workshop_id,
        'queue-event:' || gen_random_uuid()::TEXT,
        p_assignment.order_legacy_id,
        p_assignment.order_number,
        p_assignment.shoe_legacy_id,
        p_assignment.shoe_code,
        p_assignment.legacy_id,
        p_assignment.stage_code,
        p_assignment.stage_name,
        COALESCE(p_previous_status, 'UNKNOWN'),
        COALESCE(p_new_status, 'UNKNOWN'),
        p_actor_uid,
        COALESCE(v_actor_name, 'Anggota aktif'),
        NULLIF(BTRIM(COALESCE(p_reason, '')), ''),
        NOW()
    );
END;
$$;

CREATE OR REPLACE FUNCTION public.record_production_queue_earning(
    p_assignment public.work_assignments
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
BEGIN
    IF p_assignment.technician_legacy_id IS NULL
       OR p_assignment.wage_snapshot_rp <= 0 THEN
        RETURN;
    END IF;

    INSERT INTO public.technician_earnings (
        workshop_id, legacy_id, technician_legacy_id, technician_name,
        assignment_legacy_id, shoe_legacy_id, shoe_code, service_name,
        stage_name, amount_rp, period_month, paid_status, earned_at
    )
    VALUES (
        p_assignment.workshop_id,
        'earn_' || p_assignment.legacy_id,
        p_assignment.technician_legacy_id,
        COALESCE(p_assignment.technician_name, 'Teknisi'),
        p_assignment.legacy_id,
        p_assignment.shoe_legacy_id,
        p_assignment.shoe_code,
        p_assignment.service_name,
        p_assignment.stage_name,
        p_assignment.wage_snapshot_rp,
        TO_CHAR(NOW(), 'YYYY-MM'),
        'UNPAID',
        NOW()
    )
    ON CONFLICT (workshop_id, legacy_id) DO NOTHING;
END;
$$;

CREATE OR REPLACE FUNCTION public.claim_work_assignment(
    p_assignment_legacy_id TEXT,
    p_technician_legacy_id TEXT,
    p_idempotency_key UUID
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_actor_uid TEXT := public.current_verified_auth_subject();
    v_role TEXT;
    v_group RECORD;
    v_assignment public.work_assignments%ROWTYPE;
    v_technician public.technicians%ROWTYPE;
    v_member public.workshop_members%ROWTYPE;
    v_pending JSONB;
    v_limit INTEGER;
    v_active_count INTEGER;
    v_result JSONB;
BEGIN
    IF v_actor_uid IS NULL THEN
        RAISE EXCEPTION 'An authenticated workshop member is required' USING ERRCODE = '42501';
    END IF;

    SELECT workshop_id, service_code, stage_code
    INTO v_group
    FROM public.work_assignments
    WHERE legacy_id = p_assignment_legacy_id
    ORDER BY created_at
    LIMIT 1;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Production task not found' USING ERRCODE = 'P0002';
    END IF;
    v_role := public.current_workshop_role_for(v_group.workshop_id);

    PERFORM public.lock_stage_queue(v_group.workshop_id, v_group.service_code, v_group.stage_code);

    SELECT *
    INTO v_assignment
    FROM public.work_assignments
    WHERE workshop_id = v_group.workshop_id
      AND legacy_id = p_assignment_legacy_id
    FOR UPDATE;

    v_pending := public.queue_begin_command(
        v_assignment.workshop_id, p_idempotency_key, v_actor_uid,
        'CLAIM', v_assignment.legacy_id
    );
    IF v_pending IS NOT NULL THEN
        RETURN v_pending;
    END IF;

    IF v_role NOT IN ('OWNER', 'ADMIN', 'TECHNICIAN') THEN
        RAISE EXCEPTION 'Not authorized to claim production tasks' USING ERRCODE = '42501';
    END IF;
    IF v_assignment.status <> 'WAITING' OR v_assignment.archived THEN
        RAISE EXCEPTION 'Only an active WAITING task can be claimed' USING ERRCODE = '55000';
    END IF;

    IF v_role = 'TECHNICIAN' AND (
        p_technician_legacy_id IS NULL
        OR p_technician_legacy_id <> public.current_linked_technician_id_for(v_assignment.workshop_id)
    ) THEN
        RAISE EXCEPTION 'Technicians may claim only their own linked work account' USING ERRCODE = '42501';
    END IF;

    SELECT *
    INTO v_technician
    FROM public.technicians t
    WHERE t.workshop_id = v_assignment.workshop_id
      AND t.legacy_id = p_technician_legacy_id
      AND t.active = TRUE
    FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'The selected technician is not active' USING ERRCODE = '22023';
    END IF;

    SELECT *
    INTO v_member
    FROM public.workshop_members wm
    WHERE wm.workshop_id = v_assignment.workshop_id
      AND wm.linked_technician_legacy_id = p_technician_legacy_id
      AND wm.active = TRUE
      AND wm.firebase_uid IS NOT NULL
    LIMIT 1;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'The selected technician has no active linked account' USING ERRCODE = '22023';
    END IF;

    IF NOT (COALESCE(v_technician.skills, '[]'::jsonb) @> jsonb_build_array(v_assignment.required_skill)) THEN
        RAISE EXCEPTION 'Technician does not have the skill required for this stage' USING ERRCODE = '22023';
    END IF;

    SELECT LEAST(
        v_technician.max_active_tasks,
        COALESCE(MAX(s.max_active_tasks_per_tech), v_technician.max_active_tasks)
    )
    INTO v_limit
    FROM public.application_settings s
    WHERE s.workshop_id = v_assignment.workshop_id;
    v_limit := COALESCE(v_limit, v_technician.max_active_tasks);

    SELECT COUNT(*)
    INTO v_active_count
    FROM public.work_assignments wa
    WHERE wa.workshop_id = v_assignment.workshop_id
      AND wa.technician_legacy_id = p_technician_legacy_id
      AND wa.archived = FALSE
      AND wa.status IN ('CLAIMED', 'IN_PROGRESS', 'PENDING_QC', 'REWORK');
    IF v_active_count >= v_limit THEN
        RAISE EXCEPTION 'Technician has reached the active task limit of %', v_limit
            USING ERRCODE = '55000';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM public.work_assignments earlier
        WHERE earlier.workshop_id = v_assignment.workshop_id
          AND earlier.service_code = v_assignment.service_code
          AND earlier.stage_code = v_assignment.stage_code
          AND earlier.stage_queue_number < v_assignment.stage_queue_number
          AND earlier.archived = FALSE
          AND (
              earlier.status IN ('WAITING', 'CLAIMED', 'IN_PROGRESS', 'PENDING_QC', 'REWORK')
              OR (earlier.status IN ('HOLD', 'BLOCKED') AND earlier.queue_blocks_following)
          )
    ) THEN
        RAISE EXCEPTION 'An earlier task must be completed or explicitly skipped first'
            USING ERRCODE = '55000';
    END IF;

    PERFORM set_config('app.production_queue_rpc', 'on', TRUE);
    UPDATE public.work_assignments wa
    SET status = 'CLAIMED',
        technician_id = v_technician.id,
        technician_legacy_id = v_technician.legacy_id,
        technician_name = v_technician.name,
        assigned_to_uid = v_member.firebase_uid,
        claimed_at = NOW(),
        updated_by = v_actor_uid
    WHERE wa.id = v_assignment.id
    RETURNING * INTO v_assignment;

    PERFORM public.record_production_queue_event(
        v_assignment, v_actor_uid, 'CLAIMED', 'WAITING', 'CLAIMED',
        v_assignment.stage_queue_number, v_assignment.stage_queue_number,
        NULL, jsonb_build_object('technician_legacy_id', v_technician.legacy_id)
    );
    v_result := to_jsonb(v_assignment);
    PERFORM public.queue_finish_command(v_assignment.workshop_id, p_idempotency_key, v_result);
    RETURN v_result;
END;
$$;

CREATE OR REPLACE FUNCTION public.reassign_work_assignment(
    p_assignment_legacy_id TEXT,
    p_technician_legacy_id TEXT,
    p_reason TEXT,
    p_idempotency_key UUID
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_actor_uid TEXT := public.current_verified_auth_subject();
    v_assignment public.work_assignments%ROWTYPE;
    v_technician public.technicians%ROWTYPE;
    v_member public.workshop_members%ROWTYPE;
    v_pending JSONB;
    v_limit INTEGER;
    v_active_count INTEGER;
    v_previous_technician TEXT;
    v_previous_status TEXT;
    v_result JSONB;
BEGIN
    SELECT *
    INTO v_assignment
    FROM public.work_assignments
    WHERE legacy_id = p_assignment_legacy_id
    ORDER BY created_at
    LIMIT 1;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Production task not found' USING ERRCODE = 'P0002';
    END IF;

    PERFORM public.lock_stage_queue(
        v_assignment.workshop_id, v_assignment.service_code, v_assignment.stage_code
    );
    SELECT *
    INTO v_assignment
    FROM public.work_assignments
    WHERE workshop_id = v_assignment.workshop_id
      AND legacy_id = p_assignment_legacy_id
    FOR UPDATE;

    v_pending := public.queue_begin_command(
        v_assignment.workshop_id, p_idempotency_key, v_actor_uid,
        'REASSIGN', v_assignment.legacy_id
    );
    IF v_pending IS NOT NULL THEN RETURN v_pending; END IF;

    IF NOT public.is_manager_for_workshop(v_assignment.workshop_id) THEN
        RAISE EXCEPTION 'Only an OWNER or ADMIN may reassign production tasks'
            USING ERRCODE = '42501';
    END IF;
    IF v_assignment.archived
       OR v_assignment.status NOT IN ('WAITING', 'CLAIMED', 'REWORK') THEN
        RAISE EXCEPTION 'Only an active waiting, claimed, or rework task can be reassigned'
            USING ERRCODE = '55000';
    END IF;
    IF LENGTH(BTRIM(COALESCE(p_reason, ''))) < 5 OR LENGTH(p_reason) > 1000 THEN
        RAISE EXCEPTION 'A reason of at least five characters is required'
            USING ERRCODE = '22023';
    END IF;

    SELECT *
    INTO v_technician
    FROM public.technicians t
    WHERE t.workshop_id = v_assignment.workshop_id
      AND t.legacy_id = p_technician_legacy_id
      AND t.active = TRUE
    FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'The selected technician is not active' USING ERRCODE = '22023';
    END IF;
    IF NOT (COALESCE(v_technician.skills, '[]'::jsonb) @> jsonb_build_array(v_assignment.required_skill)) THEN
        RAISE EXCEPTION 'Technician does not have the skill required for this stage'
            USING ERRCODE = '22023';
    END IF;

    SELECT *
    INTO v_member
    FROM public.workshop_members wm
    WHERE wm.workshop_id = v_assignment.workshop_id
      AND wm.linked_technician_legacy_id = p_technician_legacy_id
      AND wm.active = TRUE
      AND wm.firebase_uid IS NOT NULL
    LIMIT 1;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'The selected technician has no active linked account'
            USING ERRCODE = '22023';
    END IF;

    SELECT LEAST(
        v_technician.max_active_tasks,
        COALESCE(MAX(s.max_active_tasks_per_tech), v_technician.max_active_tasks)
    )
    INTO v_limit
    FROM public.application_settings s
    WHERE s.workshop_id = v_assignment.workshop_id;
    v_limit := COALESCE(v_limit, v_technician.max_active_tasks);

    SELECT COUNT(*)
    INTO v_active_count
    FROM public.work_assignments wa
    WHERE wa.workshop_id = v_assignment.workshop_id
      AND wa.technician_legacy_id = p_technician_legacy_id
      AND wa.legacy_id <> v_assignment.legacy_id
      AND wa.archived = FALSE
      AND wa.status IN ('CLAIMED', 'IN_PROGRESS', 'PENDING_QC', 'REWORK');
    IF v_active_count >= v_limit THEN
        RAISE EXCEPTION 'Technician has reached the active task limit of %', v_limit
            USING ERRCODE = '55000';
    END IF;

    v_previous_technician := v_assignment.technician_legacy_id;
    v_previous_status := v_assignment.status;
    PERFORM set_config('app.production_queue_rpc', 'on', TRUE);
    UPDATE public.work_assignments wa
    SET status = 'CLAIMED',
        technician_id = v_technician.id,
        technician_legacy_id = v_technician.legacy_id,
        technician_name = v_technician.name,
        assigned_to_uid = v_member.firebase_uid,
        claimed_at = COALESCE(wa.claimed_at, NOW()),
        updated_by = v_actor_uid
    WHERE wa.id = v_assignment.id
    RETURNING * INTO v_assignment;

    PERFORM public.record_production_queue_event(
        v_assignment, v_actor_uid, 'REASSIGNED',
        v_previous_status, 'CLAIMED',
        v_assignment.stage_queue_number, v_assignment.stage_queue_number,
        p_reason,
        jsonb_build_object(
            'previous_technician_legacy_id', v_previous_technician,
            'technician_legacy_id', v_technician.legacy_id
        )
    );
    v_result := to_jsonb(v_assignment);
    PERFORM public.queue_finish_command(v_assignment.workshop_id, p_idempotency_key, v_result);
    RETURN v_result;
END;
$$;

CREATE OR REPLACE FUNCTION public.start_work_assignment(
    p_assignment_legacy_id TEXT,
    p_idempotency_key UUID
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_actor_uid TEXT := public.current_verified_auth_subject();
    v_role TEXT;
    v_assignment public.work_assignments%ROWTYPE;
    v_pending JSONB;
    v_result JSONB;
    v_previous TEXT;
BEGIN
    SELECT *
    INTO v_assignment
    FROM public.work_assignments
    WHERE legacy_id = p_assignment_legacy_id
    ORDER BY created_at
    LIMIT 1
    FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Production task not found' USING ERRCODE = 'P0002';
    END IF;
    v_role := public.current_workshop_role_for(v_assignment.workshop_id);

    v_pending := public.queue_begin_command(
        v_assignment.workshop_id, p_idempotency_key, v_actor_uid,
        'START', v_assignment.legacy_id
    );
    IF v_pending IS NOT NULL THEN RETURN v_pending; END IF;

    IF NOT public.is_active_member_in_workshop(v_assignment.workshop_id)
       OR v_role IS NULL
       OR (
           v_role = 'TECHNICIAN'
           AND v_assignment.assigned_to_uid IS DISTINCT FROM v_actor_uid
       ) THEN
        RAISE EXCEPTION 'Only the assigned technician or a manager may start this task'
            USING ERRCODE = '42501';
    END IF;
    IF v_assignment.status NOT IN ('CLAIMED', 'REWORK') THEN
        RAISE EXCEPTION 'Only a CLAIMED or REWORK task can be started' USING ERRCODE = '55000';
    END IF;

    v_previous := v_assignment.status;
    PERFORM set_config('app.production_queue_rpc', 'on', TRUE);
    UPDATE public.work_assignments wa
    SET status = 'IN_PROGRESS',
        started_at = COALESCE(wa.started_at, NOW()),
        updated_by = v_actor_uid
    WHERE wa.id = v_assignment.id
    RETURNING * INTO v_assignment;

    PERFORM public.record_production_queue_event(
        v_assignment, v_actor_uid, 'STARTED', v_previous, 'IN_PROGRESS',
        v_assignment.stage_queue_number, v_assignment.stage_queue_number, NULL
    );
    v_result := to_jsonb(v_assignment);
    PERFORM public.queue_finish_command(v_assignment.workshop_id, p_idempotency_key, v_result);
    RETURN v_result;
END;
$$;

CREATE OR REPLACE FUNCTION public.submit_work_assignment(
    p_assignment_legacy_id TEXT,
    p_work_result TEXT,
    p_work_notes TEXT,
    p_idempotency_key UUID
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_actor_uid TEXT := public.current_verified_auth_subject();
    v_assignment public.work_assignments%ROWTYPE;
    v_pending JSONB;
    v_result JSONB;
    v_next public.work_assignments%ROWTYPE;
    v_next_group RECORD;
    v_new_status TEXT;
BEGIN
    SELECT *
    INTO v_assignment
    FROM public.work_assignments
    WHERE legacy_id = p_assignment_legacy_id
    ORDER BY created_at
    LIMIT 1
    FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Production task not found' USING ERRCODE = 'P0002';
    END IF;

    v_pending := public.queue_begin_command(
        v_assignment.workshop_id, p_idempotency_key, v_actor_uid,
        'SUBMIT', v_assignment.legacy_id
    );
    IF v_pending IS NOT NULL THEN RETURN v_pending; END IF;

    IF NOT public.is_active_member_in_workshop(v_assignment.workshop_id)
       OR v_assignment.assigned_to_uid IS DISTINCT FROM v_actor_uid THEN
        RAISE EXCEPTION 'Only the assigned technician may submit this task' USING ERRCODE = '42501';
    END IF;
    IF v_assignment.status <> 'IN_PROGRESS' THEN
        RAISE EXCEPTION 'Only an IN_PROGRESS task can be submitted' USING ERRCODE = '55000';
    END IF;
    IF LENGTH(BTRIM(COALESCE(p_work_result, ''))) < 8 THEN
        RAISE EXCEPTION 'Work result must include a meaningful completion summary'
            USING ERRCODE = '22023';
    END IF;
    IF LENGTH(COALESCE(p_work_notes, '')) > 2000 OR LENGTH(p_work_result) > 2000 THEN
        RAISE EXCEPTION 'Work summary and notes must be 2000 characters or fewer'
            USING ERRCODE = '22023';
    END IF;

    IF v_assignment.require_photo_before AND NOT EXISTS (
        SELECT 1 FROM public.work_photos p
        WHERE p.workshop_id = v_assignment.workshop_id
          AND p.assignment_legacy_id = v_assignment.legacy_id
          AND p.photo_type = 'BEFORE'
          AND p.upload_status = 'UPLOADED'
    ) THEN
        RAISE EXCEPTION 'A synced BEFORE photo is required before completion' USING ERRCODE = '55000';
    END IF;
    IF v_assignment.require_photo_process AND NOT EXISTS (
        SELECT 1 FROM public.work_photos p
        WHERE p.workshop_id = v_assignment.workshop_id
          AND p.assignment_legacy_id = v_assignment.legacy_id
          AND p.photo_type = 'PROCESS'
          AND p.upload_status = 'UPLOADED'
    ) THEN
        RAISE EXCEPTION 'A synced PROCESS photo is required before completion' USING ERRCODE = '55000';
    END IF;
    IF v_assignment.require_photo_after AND NOT EXISTS (
        SELECT 1 FROM public.work_photos p
        WHERE p.workshop_id = v_assignment.workshop_id
          AND p.assignment_legacy_id = v_assignment.legacy_id
          AND p.photo_type = 'AFTER'
          AND p.upload_status = 'UPLOADED'
    ) THEN
        RAISE EXCEPTION 'A synced AFTER photo is required before completion' USING ERRCODE = '55000';
    END IF;

    v_new_status := CASE WHEN v_assignment.require_qc THEN 'PENDING_QC' ELSE 'APPROVED' END;
    PERFORM set_config('app.production_queue_rpc', 'on', TRUE);
    UPDATE public.work_assignments wa
    SET status = v_new_status,
        work_result = BTRIM(p_work_result),
        work_notes = NULLIF(BTRIM(COALESCE(p_work_notes, '')), ''),
        photo_count = (
            SELECT COUNT(*)::INTEGER
            FROM public.work_photos p
            WHERE p.workshop_id = wa.workshop_id
              AND p.assignment_legacy_id = wa.legacy_id
              AND p.upload_status = 'UPLOADED'
        ),
        completed_at = CASE WHEN v_assignment.require_qc THEN wa.completed_at ELSE NOW() END,
        updated_by = v_actor_uid
    WHERE wa.id = v_assignment.id
    RETURNING * INTO v_assignment;

    IF NOT v_assignment.require_qc THEN
        SELECT *
        INTO v_next
        FROM public.work_assignments wa
        WHERE wa.workshop_id = v_assignment.workshop_id
          AND wa.shoe_legacy_id = v_assignment.shoe_legacy_id
          AND wa.stage_order > v_assignment.stage_order
          AND wa.status = 'LOCKED'
          AND wa.archived = FALSE
        ORDER BY wa.stage_order
        LIMIT 1;

        IF FOUND THEN
            PERFORM public.lock_stage_queue(
                v_assignment.workshop_id, v_next.service_code, v_next.stage_code
            );
            SELECT *
            INTO v_next
            FROM public.work_assignments wa
            WHERE wa.id = v_next.id
            FOR UPDATE;
            UPDATE public.work_assignments
            SET status = 'WAITING', updated_by = v_actor_uid
            WHERE id = v_next.id;
            UPDATE public.shoes
            SET current_stage_index = v_next.stage_order,
                status = 'IN_PROGRESS',
                updated_by = v_actor_uid
            WHERE workshop_id = v_assignment.workshop_id
              AND legacy_id = v_assignment.shoe_legacy_id;
        ELSE
            UPDATE public.shoes
            SET status = 'COMPLETED',
                current_stage_index = total_stages,
                updated_by = v_actor_uid
            WHERE workshop_id = v_assignment.workshop_id
              AND legacy_id = v_assignment.shoe_legacy_id;
            UPDATE public.orders o
            SET status = 'COMPLETED', updated_by = v_actor_uid
            WHERE o.workshop_id = v_assignment.workshop_id
              AND o.legacy_id = v_assignment.order_legacy_id
              AND NOT EXISTS (
                  SELECT 1 FROM public.shoes s
                  WHERE s.workshop_id = o.workshop_id
                    AND s.order_legacy_id = o.legacy_id
                    AND s.status <> 'COMPLETED'
                    AND s.archived = FALSE
              );
        END IF;
        PERFORM public.record_production_queue_earning(v_assignment);
    END IF;

    PERFORM public.record_production_queue_event(
        v_assignment, v_actor_uid, 'SUBMITTED', 'IN_PROGRESS', v_new_status,
        v_assignment.stage_queue_number, v_assignment.stage_queue_number, NULL
    );
    v_result := to_jsonb(v_assignment);
    PERFORM public.queue_finish_command(v_assignment.workshop_id, p_idempotency_key, v_result);
    RETURN v_result;
END;
$$;

CREATE OR REPLACE FUNCTION public.review_work_assignment(
    p_assignment_legacy_id TEXT,
    p_approved BOOLEAN,
    p_notes TEXT,
    p_rejection_reason TEXT,
    p_idempotency_key UUID,
    p_evidence_photo_id TEXT DEFAULT NULL
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_actor_uid TEXT := public.current_verified_auth_subject();
    v_assignment public.work_assignments%ROWTYPE;
    v_pending JSONB;
    v_result JSONB;
    v_next public.work_assignments%ROWTYPE;
    v_next_group RECORD;
    v_qc_id TEXT;
    v_new_status TEXT;
BEGIN
    SELECT *
    INTO v_assignment
    FROM public.work_assignments
    WHERE legacy_id = p_assignment_legacy_id
    ORDER BY created_at
    LIMIT 1
    FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Production task not found' USING ERRCODE = 'P0002';
    END IF;

    v_pending := public.queue_begin_command(
        v_assignment.workshop_id, p_idempotency_key, v_actor_uid,
        CASE WHEN p_approved THEN 'QC_APPROVE' ELSE 'QC_REJECT' END,
        v_assignment.legacy_id
    );
    IF v_pending IS NOT NULL THEN RETURN v_pending; END IF;

    IF NOT public.is_manager_for_workshop(v_assignment.workshop_id) THEN
        RAISE EXCEPTION 'Only an OWNER or ADMIN may review quality control'
            USING ERRCODE = '42501';
    END IF;
    IF v_assignment.status <> 'PENDING_QC' THEN
        RAISE EXCEPTION 'Only a PENDING_QC task can be reviewed' USING ERRCODE = '55000';
    END IF;
    IF NOT p_approved AND LENGTH(BTRIM(COALESCE(p_rejection_reason, ''))) < 5 THEN
        RAISE EXCEPTION 'A clear rejection reason is required' USING ERRCODE = '22023';
    END IF;
    IF LENGTH(COALESCE(p_notes, '')) > 2000
       OR LENGTH(COALESCE(p_rejection_reason, '')) > 1000 THEN
        RAISE EXCEPTION 'QC notes exceed the allowed length' USING ERRCODE = '22023';
    END IF;

    v_new_status := CASE WHEN p_approved THEN 'APPROVED' ELSE 'REWORK' END;
    PERFORM set_config('app.production_queue_rpc', 'on', TRUE);
    UPDATE public.work_assignments wa
    SET status = v_new_status,
        qc_rejection_reason = CASE WHEN p_approved THEN NULL ELSE BTRIM(p_rejection_reason) END,
        rework_count = CASE WHEN p_approved THEN wa.rework_count ELSE wa.rework_count + 1 END,
        completed_at = CASE WHEN p_approved THEN NOW() ELSE NULL END,
        updated_by = v_actor_uid
    WHERE wa.id = v_assignment.id
    RETURNING * INTO v_assignment;

    v_qc_id := 'queue-qc:' || v_assignment.legacy_id || ':' || p_idempotency_key::TEXT;
    INSERT INTO public.qc_inspections (
        workshop_id, legacy_id, assignment_legacy_id, shoe_legacy_id, shoe_code,
        service_name, stage_name, technician_legacy_id, technician_name,
        inspector_id, inspector_name, result, notes, rejection_reason, evidence_photo_id
    )
    VALUES (
        v_assignment.workshop_id, v_qc_id, v_assignment.legacy_id,
        v_assignment.shoe_legacy_id, v_assignment.shoe_code,
        v_assignment.service_name, v_assignment.stage_name,
        COALESCE(v_assignment.technician_legacy_id, ''),
        COALESCE(v_assignment.technician_name, ''),
        v_actor_uid,
        COALESCE((
            SELECT wm.display_name FROM public.workshop_members wm
            WHERE wm.firebase_uid = v_actor_uid AND wm.active = TRUE LIMIT 1
        ), 'Anggota aktif'),
        CASE WHEN p_approved THEN 'APPROVED' ELSE 'REJECTED' END,
        NULLIF(BTRIM(COALESCE(p_notes, '')), ''),
        CASE WHEN p_approved THEN NULL ELSE BTRIM(p_rejection_reason) END,
        p_evidence_photo_id
    )
    ON CONFLICT (workshop_id, legacy_id) DO NOTHING;

    IF p_approved THEN
        SELECT *
        INTO v_next
        FROM public.work_assignments wa
        WHERE wa.workshop_id = v_assignment.workshop_id
          AND wa.shoe_legacy_id = v_assignment.shoe_legacy_id
          AND wa.stage_order > v_assignment.stage_order
          AND wa.status = 'LOCKED'
          AND wa.archived = FALSE
        ORDER BY wa.stage_order
        LIMIT 1;

        IF FOUND THEN
            PERFORM public.lock_stage_queue(
                v_assignment.workshop_id, v_next.service_code, v_next.stage_code
            );
            SELECT *
            INTO v_next
            FROM public.work_assignments wa
            WHERE wa.id = v_next.id
            FOR UPDATE;
            UPDATE public.work_assignments
            SET status = 'WAITING', updated_by = v_actor_uid
            WHERE id = v_next.id;
            UPDATE public.shoes
            SET current_stage_index = v_next.stage_order,
                status = 'IN_PROGRESS',
                updated_by = v_actor_uid
            WHERE workshop_id = v_assignment.workshop_id
              AND legacy_id = v_assignment.shoe_legacy_id;
        ELSE
            UPDATE public.shoes
            SET status = 'COMPLETED',
                current_stage_index = total_stages,
                updated_by = v_actor_uid
            WHERE workshop_id = v_assignment.workshop_id
              AND legacy_id = v_assignment.shoe_legacy_id;
            UPDATE public.orders o
            SET status = 'COMPLETED', updated_by = v_actor_uid
            WHERE o.workshop_id = v_assignment.workshop_id
              AND o.legacy_id = v_assignment.order_legacy_id
              AND NOT EXISTS (
                  SELECT 1 FROM public.shoes s
                  WHERE s.workshop_id = o.workshop_id
                    AND s.order_legacy_id = o.legacy_id
                    AND s.status <> 'COMPLETED'
                    AND s.archived = FALSE
              );
        END IF;
        PERFORM public.record_production_queue_earning(v_assignment);
    ELSE
        UPDATE public.shoes
        SET status = 'REWORK', updated_by = v_actor_uid
        WHERE workshop_id = v_assignment.workshop_id
          AND legacy_id = v_assignment.shoe_legacy_id;
    END IF;

    PERFORM public.record_production_queue_event(
        v_assignment, v_actor_uid,
        CASE WHEN p_approved THEN 'QC_APPROVED' ELSE 'QC_REJECTED' END,
        'PENDING_QC', v_new_status, v_assignment.stage_queue_number,
        v_assignment.stage_queue_number,
        CASE WHEN p_approved THEN NULL ELSE p_rejection_reason END,
        jsonb_build_object('notes', NULLIF(BTRIM(COALESCE(p_notes, '')), ''))
    );
    v_result := to_jsonb(v_assignment);
    PERFORM public.queue_finish_command(v_assignment.workshop_id, p_idempotency_key, v_result);
    RETURN v_result;
END;
$$;

CREATE OR REPLACE FUNCTION public.set_work_assignment_queue_state(
    p_assignment_legacy_id TEXT,
    p_target_status TEXT,
    p_blocks_following BOOLEAN,
    p_reason TEXT,
    p_idempotency_key UUID
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_actor_uid TEXT := public.current_verified_auth_subject();
    v_assignment public.work_assignments%ROWTYPE;
    v_pending JSONB;
    v_result JSONB;
    v_previous TEXT;
BEGIN
    SELECT *
    INTO v_assignment
    FROM public.work_assignments
    WHERE legacy_id = p_assignment_legacy_id
    ORDER BY created_at
    LIMIT 1;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Production task not found' USING ERRCODE = 'P0002';
    END IF;
    PERFORM public.lock_stage_queue(
        v_assignment.workshop_id, v_assignment.service_code, v_assignment.stage_code
    );
    SELECT * INTO v_assignment
    FROM public.work_assignments
    WHERE workshop_id = v_assignment.workshop_id
      AND legacy_id = p_assignment_legacy_id
    FOR UPDATE;

    v_pending := public.queue_begin_command(
        v_assignment.workshop_id, p_idempotency_key, v_actor_uid,
        'QUEUE_STATE:' || COALESCE(p_target_status, ''), v_assignment.legacy_id
    );
    IF v_pending IS NOT NULL THEN RETURN v_pending; END IF;

    IF NOT public.is_manager_for_workshop(v_assignment.workshop_id) THEN
        RAISE EXCEPTION 'Only an OWNER or ADMIN may change queue holds or cancellations'
            USING ERRCODE = '42501';
    END IF;
    IF p_target_status NOT IN ('WAITING', 'HOLD', 'BLOCKED', 'CANCELLED') THEN
        RAISE EXCEPTION 'Unsupported queue state' USING ERRCODE = '22023';
    END IF;
    IF LENGTH(BTRIM(COALESCE(p_reason, ''))) < 5 OR LENGTH(p_reason) > 1000 THEN
        RAISE EXCEPTION 'A reason of at least five characters is required' USING ERRCODE = '22023';
    END IF;
    IF p_target_status = 'WAITING'
       AND v_assignment.status NOT IN ('HOLD', 'BLOCKED') THEN
        RAISE EXCEPTION 'Only a held or blocked task can be resumed' USING ERRCODE = '55000';
    END IF;
    IF p_target_status IN ('HOLD', 'BLOCKED', 'CANCELLED')
       AND v_assignment.status NOT IN ('WAITING', 'HOLD', 'BLOCKED') THEN
        RAISE EXCEPTION 'Only a waiting or held task can be held, blocked, or cancelled'
            USING ERRCODE = '55000';
    END IF;

    v_previous := v_assignment.status;
    PERFORM set_config('app.production_queue_rpc', 'on', TRUE);
    UPDATE public.work_assignments wa
    SET status = p_target_status,
        queue_blocks_following = CASE
            WHEN p_target_status IN ('HOLD', 'BLOCKED') THEN p_blocks_following
            ELSE FALSE
        END,
        updated_by = v_actor_uid
    WHERE wa.id = v_assignment.id
    RETURNING * INTO v_assignment;

    PERFORM public.record_production_queue_event(
        v_assignment, v_actor_uid, 'QUEUE_STATE_CHANGED', v_previous,
        p_target_status, v_assignment.stage_queue_number,
        v_assignment.stage_queue_number, p_reason,
        jsonb_build_object('blocks_following', v_assignment.queue_blocks_following)
    );
    v_result := to_jsonb(v_assignment);
    PERFORM public.queue_finish_command(v_assignment.workshop_id, p_idempotency_key, v_result);
    RETURN v_result;
END;
$$;

CREATE OR REPLACE FUNCTION public.move_work_assignment_queue(
    p_assignment_legacy_id TEXT,
    p_before_assignment_legacy_id TEXT,
    p_reason TEXT,
    p_idempotency_key UUID
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_actor_uid TEXT := public.current_verified_auth_subject();
    v_assignment public.work_assignments%ROWTYPE;
    v_before public.work_assignments%ROWTYPE;
    v_pending JSONB;
    v_result JSONB;
    v_ids TEXT[];
    v_waiting_ids TEXT[];
    v_active_ids TEXT[];
    v_new_ids TEXT[];
    v_target_index INTEGER;
    v_before_index INTEGER;
    v_old_queue_number BIGINT;
    v_offset BIGINT;
BEGIN
    SELECT *
    INTO v_assignment
    FROM public.work_assignments
    WHERE legacy_id = p_assignment_legacy_id
    ORDER BY created_at
    LIMIT 1;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Production task not found' USING ERRCODE = 'P0002';
    END IF;
    PERFORM public.lock_stage_queue(
        v_assignment.workshop_id, v_assignment.service_code, v_assignment.stage_code
    );
    SELECT * INTO v_assignment
    FROM public.work_assignments
    WHERE workshop_id = v_assignment.workshop_id
      AND legacy_id = p_assignment_legacy_id
    FOR UPDATE;

    v_pending := public.queue_begin_command(
        v_assignment.workshop_id, p_idempotency_key, v_actor_uid,
        'QUEUE_MOVE', v_assignment.legacy_id
    );
    IF v_pending IS NOT NULL THEN RETURN v_pending; END IF;

    IF NOT public.is_manager_for_workshop(v_assignment.workshop_id) THEN
        RAISE EXCEPTION 'Only an OWNER or ADMIN may reorder the production queue'
            USING ERRCODE = '42501';
    END IF;
    IF v_assignment.status <> 'WAITING' THEN
        RAISE EXCEPTION 'Only a WAITING task can be moved' USING ERRCODE = '55000';
    END IF;
    IF LENGTH(BTRIM(COALESCE(p_reason, ''))) < 5 OR LENGTH(p_reason) > 1000 THEN
        RAISE EXCEPTION 'A reason of at least five characters is required' USING ERRCODE = '22023';
    END IF;
    IF p_before_assignment_legacy_id = p_assignment_legacy_id THEN
        RAISE EXCEPTION 'A task cannot be moved before itself' USING ERRCODE = '22023';
    END IF;

    IF p_before_assignment_legacy_id IS NOT NULL THEN
        SELECT * INTO v_before
        FROM public.work_assignments wa
        WHERE wa.workshop_id = v_assignment.workshop_id
          AND wa.legacy_id = p_before_assignment_legacy_id
          AND wa.service_code = v_assignment.service_code
          AND wa.stage_code = v_assignment.stage_code
          AND wa.status = 'WAITING'
          AND wa.archived = FALSE
        FOR UPDATE;
        IF NOT FOUND THEN
            RAISE EXCEPTION 'Target position must be another WAITING task in the same stage queue'
                USING ERRCODE = '22023';
        END IF;
    END IF;

    SELECT COALESCE(MAX(stage_queue_number), 0) + COUNT(*) + 1
    INTO v_offset
    FROM public.work_assignments wa
    WHERE wa.workshop_id = v_assignment.workshop_id
      AND wa.service_code = v_assignment.service_code
      AND wa.stage_code = v_assignment.stage_code
      AND wa.status IN ('WAITING', 'CLAIMED', 'IN_PROGRESS', 'PENDING_QC', 'REWORK', 'HOLD', 'BLOCKED');

    SELECT ARRAY_AGG(legacy_id ORDER BY stage_queue_number, queue_eligible_at, created_at)
    INTO v_active_ids
    FROM public.work_assignments wa
    WHERE wa.workshop_id = v_assignment.workshop_id
      AND wa.service_code = v_assignment.service_code
      AND wa.stage_code = v_assignment.stage_code
      AND wa.status IN ('CLAIMED', 'IN_PROGRESS', 'PENDING_QC', 'REWORK', 'HOLD', 'BLOCKED')
      AND wa.archived = FALSE;

    SELECT ARRAY_AGG(legacy_id ORDER BY stage_queue_number, queue_eligible_at, created_at)
    INTO v_waiting_ids
    FROM public.work_assignments wa
    WHERE wa.workshop_id = v_assignment.workshop_id
      AND wa.service_code = v_assignment.service_code
      AND wa.stage_code = v_assignment.stage_code
      AND wa.status = 'WAITING'
      AND wa.archived = FALSE;

    v_waiting_ids := COALESCE(v_waiting_ids, ARRAY[]::TEXT[]);
    v_active_ids := COALESCE(v_active_ids, ARRAY[]::TEXT[]);
    v_target_index := ARRAY_POSITION(v_waiting_ids, p_assignment_legacy_id);
    v_waiting_ids := ARRAY_REMOVE(v_waiting_ids, p_assignment_legacy_id);
    IF p_before_assignment_legacy_id IS NULL THEN
        v_waiting_ids := ARRAY_APPEND(v_waiting_ids, p_assignment_legacy_id);
    ELSE
        v_before_index := ARRAY_POSITION(v_waiting_ids, p_before_assignment_legacy_id);
        IF v_before_index IS NULL THEN
            RAISE EXCEPTION 'Target position is not in the waiting queue' USING ERRCODE = '22023';
        END IF;
        v_waiting_ids :=
            COALESCE(v_waiting_ids[1:v_before_index - 1], ARRAY[]::TEXT[])
            || ARRAY[p_assignment_legacy_id]
            || COALESCE(v_waiting_ids[v_before_index:ARRAY_LENGTH(v_waiting_ids, 1)], ARRAY[]::TEXT[]);
    END IF;
    v_new_ids := v_active_ids || v_waiting_ids;

    UPDATE public.work_assignments wa
    SET stage_queue_number = wa.stage_queue_number + v_offset
    WHERE wa.workshop_id = v_assignment.workshop_id
      AND wa.service_code = v_assignment.service_code
      AND wa.stage_code = v_assignment.stage_code
      AND wa.status IN ('WAITING', 'CLAIMED', 'IN_PROGRESS', 'PENDING_QC', 'REWORK', 'HOLD', 'BLOCKED')
      AND wa.archived = FALSE;

    UPDATE public.work_assignments wa
    SET stage_queue_number = numbered.new_number,
        queue_eligible_at = COALESCE(wa.queue_eligible_at, NOW()),
        updated_by = v_actor_uid
    FROM (
        SELECT item.legacy_id, item.ordinality AS new_number
        FROM UNNEST(v_new_ids) WITH ORDINALITY AS item(legacy_id, ordinality)
    ) numbered
    WHERE wa.workshop_id = v_assignment.workshop_id
      AND wa.legacy_id = numbered.legacy_id;

    v_old_queue_number := v_assignment.stage_queue_number;
    SELECT * INTO v_assignment
    FROM public.work_assignments
    WHERE workshop_id = v_assignment.workshop_id
      AND legacy_id = p_assignment_legacy_id;

    PERFORM public.record_production_queue_event(
        v_assignment, v_actor_uid, 'QUEUE_REORDERED', 'WAITING', 'WAITING',
        v_old_queue_number, v_assignment.stage_queue_number, p_reason,
        jsonb_build_object('before_assignment_legacy_id', p_before_assignment_legacy_id)
    );
    v_result := to_jsonb(v_assignment);
    PERFORM public.queue_finish_command(v_assignment.workshop_id, p_idempotency_key, v_result);
    RETURN v_result;
END;
$$;

REVOKE ALL ON FUNCTION public.claim_work_assignment(TEXT, TEXT, UUID) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.reassign_work_assignment(TEXT, TEXT, TEXT, UUID) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.start_work_assignment(TEXT, UUID) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.submit_work_assignment(TEXT, TEXT, TEXT, UUID) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.review_work_assignment(TEXT, BOOLEAN, TEXT, TEXT, UUID, TEXT) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.set_work_assignment_queue_state(TEXT, TEXT, BOOLEAN, TEXT, UUID) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.move_work_assignment_queue(TEXT, TEXT, TEXT, UUID) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.queue_begin_command(TEXT, UUID, TEXT, TEXT, TEXT) FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.queue_finish_command(TEXT, UUID, JSONB) FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.lock_stage_queue(TEXT, TEXT, TEXT) FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.record_production_queue_earning(public.work_assignments)
    FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.allocate_production_queue_number() FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.guard_production_queue_mutations() FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.record_production_queue_event(
    public.work_assignments, TEXT, TEXT, TEXT, TEXT, BIGINT, BIGINT, TEXT, JSONB
) FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.current_verified_auth_subject() FROM PUBLIC;
REVOKE ALL ON FUNCTION public.current_workshop_role() FROM PUBLIC;
REVOKE ALL ON FUNCTION public.current_linked_technician_id() FROM PUBLIC;
REVOKE ALL ON FUNCTION public.is_active_workshop_member() FROM PUBLIC;
REVOKE ALL ON FUNCTION public.current_workshop_role_for(TEXT) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.current_linked_technician_id_for(TEXT) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.is_manager_for_workshop(TEXT) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.is_active_member_in_workshop(TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.current_verified_auth_subject() TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.current_workshop_role() TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.current_linked_technician_id() TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.is_active_workshop_member() TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.current_workshop_role_for(TEXT) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.current_linked_technician_id_for(TEXT) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.is_manager_for_workshop(TEXT) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.is_active_member_in_workshop(TEXT) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.claim_work_assignment(TEXT, TEXT, UUID) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.reassign_work_assignment(TEXT, TEXT, TEXT, UUID) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.start_work_assignment(TEXT, UUID) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.submit_work_assignment(TEXT, TEXT, TEXT, UUID) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.review_work_assignment(TEXT, BOOLEAN, TEXT, TEXT, UUID, TEXT) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.set_work_assignment_queue_state(TEXT, TEXT, BOOLEAN, TEXT, UUID) TO anon, authenticated;
GRANT EXECUTE ON FUNCTION public.move_work_assignment_queue(TEXT, TEXT, TEXT, UUID) TO anon, authenticated;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_publication_tables
        WHERE pubname = 'supabase_realtime'
          AND schemaname = 'public'
          AND tablename = 'production_queue_events'
    ) THEN
        ALTER PUBLICATION supabase_realtime ADD TABLE public.production_queue_events;
    END IF;
END;
$$;
