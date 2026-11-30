-- ============================================================================
-- ReShoes Row Level Security (RLS), Server Validation & Realtime Publication
-- Migration: 002_reshoes_rls_and_realtime.sql
--
-- Role Matrix enforced strictly at PostgreSQL server level:
--  - OWNER (1): Full access to all workshop tables, users, pricing, inventory,
--               transactions, owner financials, and application settings.
--  - ADMIN (1): Orders, customers, POS, payments, QC, inventory movements,
--               catalog reads, operational tables. Blocked from Owner-only
--               financial tables and user-role privilege escalation.
--  - TECHNICIAN (4): Read orders/catalog/inventory; update assigned work
--               assignments, work notes, progress photos; read own earnings &
--               payrolls only. Blocked from changing prices, payments, or
--               other technicians' payrolls.
-- ============================================================================

-- Helper functions reading authenticated caller's workshop role securely
CREATE OR REPLACE FUNCTION public.current_workshop_role()
RETURNS TEXT
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT role_code
    FROM public.workshop_members
    WHERE auth_user_id = auth.uid()
      AND active = TRUE
    LIMIT 1;
$$;

CREATE OR REPLACE FUNCTION public.current_linked_technician_id()
RETURNS TEXT
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT linked_technician_legacy_id
    FROM public.workshop_members
    WHERE auth_user_id = auth.uid()
      AND active = TRUE
    LIMIT 1;
$$;

CREATE OR REPLACE FUNCTION public.is_active_workshop_member()
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.workshop_members
        WHERE auth_user_id = auth.uid()
          AND active = TRUE
    );
$$;

CREATE OR REPLACE FUNCTION public.is_owner()
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT public.current_workshop_role() = 'OWNER';
$$;

CREATE OR REPLACE FUNCTION public.is_manager()
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT public.current_workshop_role() IN ('OWNER', 'ADMIN');
$$;

-- Enable RLS across ALL domain tables
DO $$
DECLARE
    tbl TEXT;
BEGIN
    FOREACH tbl IN ARRAY ARRAY[
        'user_roles', 'workshop_members', 'technicians', 'application_settings',
        'printer_receipt_settings', 'whatsapp_templates', 'customers',
        'inventory_items', 'inventory_movements', 'service_catalog_items',
        'service_templates', 'orders', 'shoes', 'work_assignments',
        'order_payments', 'order_photos', 'work_photos', 'qc_inspections',
        'technician_earnings', 'payrolls', 'payroll_payments',
        'financial_adjustments', 'owner_operating_expenses',
        'owner_financial_targets', 'financial_period_snapshots',
        'owner_other_financial_entries', 'stage_progress_history',
        'whatsapp_message_logs', 'activity_logs'
    ]
    LOOP
        EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY;', tbl);
    END LOOP;
END $$;

-- ----------------------------------------------------------------------------
-- user_roles: readable by active members, immutable from client
-- ----------------------------------------------------------------------------
DROP POLICY IF EXISTS user_roles_read ON public.user_roles;
CREATE POLICY user_roles_read ON public.user_roles
    FOR SELECT USING (public.is_active_workshop_member());

-- ----------------------------------------------------------------------------
-- workshop_members: self-read for all, full management for OWNER only
-- ----------------------------------------------------------------------------
DROP POLICY IF EXISTS workshop_members_select ON public.workshop_members;
CREATE POLICY workshop_members_select ON public.workshop_members
    FOR SELECT USING (auth_user_id = auth.uid() OR public.is_manager());

DROP POLICY IF EXISTS workshop_members_owner_write ON public.workshop_members;
CREATE POLICY workshop_members_owner_write ON public.workshop_members
    FOR ALL USING (public.is_owner()) WITH CHECK (public.is_owner());

-- ----------------------------------------------------------------------------
-- application_settings, service_catalog_items, service_templates:
-- Readable by all active members; editable ONLY by OWNER (Admin can update
-- catalog only if explicitly granted via Owner — strict Owner price control)
-- ----------------------------------------------------------------------------
DROP POLICY IF EXISTS settings_read ON public.application_settings;
CREATE POLICY settings_read ON public.application_settings
    FOR SELECT USING (public.is_active_workshop_member());

DROP POLICY IF EXISTS settings_owner_write ON public.application_settings;
CREATE POLICY settings_owner_write ON public.application_settings
    FOR ALL USING (public.is_owner()) WITH CHECK (public.is_owner());

DROP POLICY IF EXISTS catalog_read ON public.service_catalog_items;
CREATE POLICY catalog_read ON public.service_catalog_items
    FOR SELECT USING (public.is_active_workshop_member());

DROP POLICY IF EXISTS catalog_owner_write ON public.service_catalog_items;
CREATE POLICY catalog_owner_write ON public.service_catalog_items
    FOR ALL USING (public.is_owner()) WITH CHECK (public.is_owner());

DROP POLICY IF EXISTS templates_read ON public.service_templates;
CREATE POLICY templates_read ON public.service_templates
    FOR SELECT USING (public.is_active_workshop_member());

DROP POLICY IF EXISTS templates_owner_write ON public.service_templates;
CREATE POLICY templates_owner_write ON public.service_templates
    FOR ALL USING (public.is_owner()) WITH CHECK (public.is_owner());

-- ----------------------------------------------------------------------------
-- technicians, printer_receipt_settings, whatsapp_templates
-- ----------------------------------------------------------------------------
DROP POLICY IF EXISTS technicians_read ON public.technicians;
CREATE POLICY technicians_read ON public.technicians
    FOR SELECT USING (public.is_active_workshop_member());

DROP POLICY IF EXISTS technicians_manager_write ON public.technicians;
CREATE POLICY technicians_manager_write ON public.technicians
    FOR ALL USING (public.is_manager()) WITH CHECK (public.is_manager());

DROP POLICY IF EXISTS printer_settings_read ON public.printer_receipt_settings;
CREATE POLICY printer_settings_read ON public.printer_receipt_settings
    FOR SELECT USING (public.is_active_workshop_member());

DROP POLICY IF EXISTS printer_settings_manager_write ON public.printer_receipt_settings;
CREATE POLICY printer_settings_manager_write ON public.printer_receipt_settings
    FOR ALL USING (public.is_manager()) WITH CHECK (public.is_manager());

DROP POLICY IF EXISTS wa_templates_read ON public.whatsapp_templates;
CREATE POLICY wa_templates_read ON public.whatsapp_templates
    FOR SELECT USING (public.is_active_workshop_member());

DROP POLICY IF EXISTS wa_templates_manager_write ON public.whatsapp_templates;
CREATE POLICY wa_templates_manager_write ON public.whatsapp_templates
    FOR ALL USING (public.is_manager()) WITH CHECK (public.is_manager());

-- ----------------------------------------------------------------------------
-- customers, orders, shoes, order_payments, order_photos:
-- All active members can read; OWNER & ADMIN can insert/update;
-- Only OWNER can delete orders (monthly batch reset / order deletion)
-- ----------------------------------------------------------------------------
DROP POLICY IF EXISTS customers_read ON public.customers;
CREATE POLICY customers_read ON public.customers
    FOR SELECT USING (public.is_active_workshop_member());

DROP POLICY IF EXISTS customers_manager_write ON public.customers;
CREATE POLICY customers_manager_write ON public.customers
    FOR ALL USING (public.is_manager()) WITH CHECK (public.is_manager());

DROP POLICY IF EXISTS orders_read ON public.orders;
CREATE POLICY orders_read ON public.orders
    FOR SELECT USING (public.is_active_workshop_member());

DROP POLICY IF EXISTS orders_manager_insert ON public.orders;
CREATE POLICY orders_manager_insert ON public.orders
    FOR INSERT WITH CHECK (public.is_manager());

DROP POLICY IF EXISTS orders_manager_update ON public.orders;
CREATE POLICY orders_manager_update ON public.orders
    FOR UPDATE USING (public.is_manager()) WITH CHECK (public.is_manager());

DROP POLICY IF EXISTS orders_owner_delete ON public.orders;
CREATE POLICY orders_owner_delete ON public.orders
    FOR DELETE USING (public.is_owner());

DROP POLICY IF EXISTS shoes_read ON public.shoes;
CREATE POLICY shoes_read ON public.shoes
    FOR SELECT USING (public.is_active_workshop_member());

DROP POLICY IF EXISTS shoes_manager_write ON public.shoes;
CREATE POLICY shoes_manager_write ON public.shoes
    FOR INSERT WITH CHECK (public.is_manager());

DROP POLICY IF EXISTS shoes_manager_update ON public.shoes;
CREATE POLICY shoes_manager_update ON public.shoes
    FOR UPDATE USING (public.is_manager()) WITH CHECK (public.is_manager());

DROP POLICY IF EXISTS shoes_owner_delete ON public.shoes;
CREATE POLICY shoes_owner_delete ON public.shoes
    FOR DELETE USING (public.is_owner());

DROP POLICY IF EXISTS order_payments_read ON public.order_payments;
CREATE POLICY order_payments_read ON public.order_payments
    FOR SELECT USING (public.is_manager());

DROP POLICY IF EXISTS order_payments_manager_insert ON public.order_payments;
CREATE POLICY order_payments_manager_insert ON public.order_payments
    FOR INSERT WITH CHECK (public.is_manager());

DROP POLICY IF EXISTS order_photos_read ON public.order_photos;
CREATE POLICY order_photos_read ON public.order_photos
    FOR SELECT USING (public.is_active_workshop_member());

DROP POLICY IF EXISTS order_photos_manager_write ON public.order_photos;
CREATE POLICY order_photos_manager_write ON public.order_photos
    FOR ALL USING (public.is_manager()) WITH CHECK (public.is_manager());

-- ----------------------------------------------------------------------------
-- inventory_items & inventory_movements:
-- Readable by all active members; writable by OWNER & ADMIN (auto stock-out
-- during POS order creation + manual stock-in/reorder)
-- ----------------------------------------------------------------------------
DROP POLICY IF EXISTS inventory_read ON public.inventory_items;
CREATE POLICY inventory_read ON public.inventory_items
    FOR SELECT USING (public.is_active_workshop_member());

DROP POLICY IF EXISTS inventory_manager_write ON public.inventory_items;
CREATE POLICY inventory_manager_write ON public.inventory_items
    FOR ALL USING (public.is_manager()) WITH CHECK (public.is_manager());

DROP POLICY IF EXISTS inv_movements_read ON public.inventory_movements;
CREATE POLICY inv_movements_read ON public.inventory_movements
    FOR SELECT USING (public.is_active_workshop_member());

DROP POLICY IF EXISTS inv_movements_manager_insert ON public.inventory_movements;
CREATE POLICY inv_movements_manager_insert ON public.inventory_movements
    FOR INSERT WITH CHECK (public.is_manager());

-- ----------------------------------------------------------------------------
-- work_assignments, work_photos, stage_progress_history:
-- Technicians can view waiting/assigned tasks and update their own assigned
-- work status, work notes, and upload progress photos (cannot edit wages/prices)
-- ----------------------------------------------------------------------------
DROP POLICY IF EXISTS assignments_read ON public.work_assignments;
CREATE POLICY assignments_read ON public.work_assignments
    FOR SELECT USING (public.is_active_workshop_member());

DROP POLICY IF EXISTS assignments_manager_all ON public.work_assignments;
CREATE POLICY assignments_manager_all ON public.work_assignments
    FOR ALL USING (public.is_manager()) WITH CHECK (public.is_manager());

DROP POLICY IF EXISTS assignments_tech_update ON public.work_assignments;
CREATE POLICY assignments_tech_update ON public.work_assignments
    FOR UPDATE
    USING (
        public.current_workshop_role() = 'TECHNICIAN'
        AND (
            status = 'WAITING'
            OR technician_legacy_id = public.current_linked_technician_id()
        )
    )
    WITH CHECK (
        public.current_workshop_role() = 'TECHNICIAN'
        AND technician_legacy_id = public.current_linked_technician_id()
    );

DROP POLICY IF EXISTS work_photos_read ON public.work_photos;
CREATE POLICY work_photos_read ON public.work_photos
    FOR SELECT USING (public.is_active_workshop_member());

DROP POLICY IF EXISTS work_photos_member_insert ON public.work_photos;
CREATE POLICY work_photos_member_insert ON public.work_photos
    FOR INSERT WITH CHECK (public.is_active_workshop_member());

DROP POLICY IF EXISTS work_photos_manager_update ON public.work_photos;
CREATE POLICY work_photos_manager_update ON public.work_photos
    FOR UPDATE USING (public.is_manager() OR uploaded_by_uid = auth.uid()::text);

DROP POLICY IF EXISTS stage_history_read ON public.stage_progress_history;
CREATE POLICY stage_history_read ON public.stage_progress_history
    FOR SELECT USING (public.is_active_workshop_member());

DROP POLICY IF EXISTS stage_history_member_insert ON public.stage_progress_history;
CREATE POLICY stage_history_member_insert ON public.stage_progress_history
    FOR INSERT WITH CHECK (public.is_active_workshop_member());

-- ----------------------------------------------------------------------------
-- qc_inspections, technician_earnings, payrolls, payroll_payments, adjustments:
-- Managers read/write; Technicians strictly read ONLY their own records
-- ----------------------------------------------------------------------------
DROP POLICY IF EXISTS qc_read ON public.qc_inspections;
CREATE POLICY qc_read ON public.qc_inspections
    FOR SELECT USING (public.is_active_workshop_member());

DROP POLICY IF EXISTS qc_manager_insert ON public.qc_inspections;
CREATE POLICY qc_manager_insert ON public.qc_inspections
    FOR INSERT WITH CHECK (public.is_manager());

DROP POLICY IF EXISTS earnings_select ON public.technician_earnings;
CREATE POLICY earnings_select ON public.technician_earnings
    FOR SELECT USING (
        public.is_manager()
        OR technician_legacy_id = public.current_linked_technician_id()
    );

DROP POLICY IF EXISTS earnings_manager_write ON public.technician_earnings;
CREATE POLICY earnings_manager_write ON public.technician_earnings
    FOR ALL USING (public.is_manager()) WITH CHECK (public.is_manager());

DROP POLICY IF EXISTS payrolls_select ON public.payrolls;
CREATE POLICY payrolls_select ON public.payrolls
    FOR SELECT USING (
        public.is_manager()
        OR technician_legacy_id = public.current_linked_technician_id()
    );

DROP POLICY IF EXISTS payrolls_manager_write ON public.payrolls;
CREATE POLICY payrolls_manager_write ON public.payrolls
    FOR ALL USING (public.is_manager()) WITH CHECK (public.is_manager());

DROP POLICY IF EXISTS payroll_payments_select ON public.payroll_payments;
CREATE POLICY payroll_payments_select ON public.payroll_payments
    FOR SELECT USING (
        public.is_manager()
        OR technician_legacy_id = public.current_linked_technician_id()
    );

DROP POLICY IF EXISTS payroll_payments_manager_insert ON public.payroll_payments;
CREATE POLICY payroll_payments_manager_insert ON public.payroll_payments
    FOR INSERT WITH CHECK (public.is_manager());

DROP POLICY IF EXISTS adjustments_select ON public.financial_adjustments;
CREATE POLICY adjustments_select ON public.financial_adjustments
    FOR SELECT USING (
        public.is_manager()
        OR technician_legacy_id = public.current_linked_technician_id()
    );

DROP POLICY IF EXISTS adjustments_manager_insert ON public.financial_adjustments;
CREATE POLICY adjustments_manager_insert ON public.financial_adjustments
    FOR INSERT WITH CHECK (public.is_manager());

-- ----------------------------------------------------------------------------
-- OWNER-ONLY FINANCIAL INTELLIGENCE TABLES (Strictly blocked for Admin & Tech)
-- ----------------------------------------------------------------------------
DROP POLICY IF EXISTS owner_opex_only ON public.owner_operating_expenses;
CREATE POLICY owner_opex_only ON public.owner_operating_expenses
    FOR ALL USING (public.is_owner()) WITH CHECK (public.is_owner());

DROP POLICY IF EXISTS owner_targets_only ON public.owner_financial_targets;
CREATE POLICY owner_targets_only ON public.owner_financial_targets
    FOR ALL USING (public.is_owner()) WITH CHECK (public.is_owner());

DROP POLICY IF EXISTS owner_snapshots_only ON public.financial_period_snapshots;
CREATE POLICY owner_snapshots_only ON public.financial_period_snapshots
    FOR ALL USING (public.is_owner()) WITH CHECK (public.is_owner());

DROP POLICY IF EXISTS owner_other_entries_only ON public.owner_other_financial_entries;
CREATE POLICY owner_other_entries_only ON public.owner_other_financial_entries
    FOR ALL USING (public.is_owner()) WITH CHECK (public.is_owner());

-- ----------------------------------------------------------------------------
-- whatsapp_message_logs & activity_logs (Append-only)
-- ----------------------------------------------------------------------------
DROP POLICY IF EXISTS wa_logs_read ON public.whatsapp_message_logs;
CREATE POLICY wa_logs_read ON public.whatsapp_message_logs
    FOR SELECT USING (public.is_active_workshop_member());

DROP POLICY IF EXISTS wa_logs_insert ON public.whatsapp_message_logs;
CREATE POLICY wa_logs_insert ON public.whatsapp_message_logs
    FOR INSERT WITH CHECK (public.is_active_workshop_member());

DROP POLICY IF EXISTS activity_logs_read ON public.activity_logs;
CREATE POLICY activity_logs_read ON public.activity_logs
    FOR SELECT USING (public.is_manager());

DROP POLICY IF EXISTS activity_logs_insert ON public.activity_logs;
CREATE POLICY activity_logs_insert ON public.activity_logs
    FOR INSERT WITH CHECK (public.is_active_workshop_member());

-- ============================================================================
-- SERVER-SIDE VALIDATION TRIGGER: Prevent Technicians from tampering wages
-- ============================================================================
CREATE OR REPLACE FUNCTION public.prevent_technician_wage_tampering()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    IF public.current_workshop_role() = 'TECHNICIAN' THEN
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

DROP TRIGGER IF EXISTS trg_work_assignments_guard ON public.work_assignments;
CREATE TRIGGER trg_work_assignments_guard
    BEFORE UPDATE ON public.work_assignments
    FOR EACH ROW
    EXECUTE FUNCTION public.prevent_technician_wage_tampering();

-- ============================================================================
-- SUPABASE REALTIME PUBLICATION (Idempotent enrollment for multi-device sync)
-- ============================================================================
DO $$
DECLARE
    rt_tbl TEXT;
BEGIN
    FOREACH rt_tbl IN ARRAY ARRAY[
        'orders', 'shoes', 'work_assignments', 'inventory_items',
        'inventory_movements', 'service_catalog_items', 'service_templates',
        'order_payments', 'technician_earnings', 'payrolls', 'customers',
        'application_settings'
    ]
    LOOP
        IF NOT EXISTS (
            SELECT 1
            FROM pg_publication_tables
            WHERE pubname = 'supabase_realtime'
              AND schemaname = 'public'
              AND tablename = rt_tbl
        ) THEN
            EXECUTE format('ALTER PUBLICATION supabase_realtime ADD TABLE public.%I;', rt_tbl);
        END IF;
    END LOOP;
END $$;
