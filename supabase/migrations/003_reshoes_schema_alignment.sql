-- ============================================================================
-- ReShoes Schema Alignment & UUID Foreign-Key Backfill (Idempotent)
-- Migration: 003_reshoes_schema_alignment.sql
--
-- Remediates all audit gaps between ReShoesDatabase (Room v7) and
-- 001_reshoes_initial_schema.sql / 002_reshoes_rls_and_realtime.sql:
--  1. Aligns default `workshop_id` from 'reshoes_central' to 'reshoes_main'
--     (matching Android WorkshopCloudConstants.WORKSHOP_ID).
--  2. Aligns `printer_receipt_settings.legacy_id` default to
--     'default_printer_receipt' (matching PosOperationsDao).
--  3. Adds missing `owner_expense_categories` and `archive_batches` tables
--     with Row Level Security policies.
--  4. Provides idempotent `reshoes_backfill_uuid_foreign_keys()` helper to
--     hydrate UUID FK columns after legacy_id batch migration.
-- ============================================================================

-- 1. Align workshop_id defaults to 'reshoes_main' across all existing tables
DO $$
DECLARE
    tbl TEXT;
BEGIN
    FOREACH tbl IN ARRAY ARRAY[
        'workshop_members', 'technicians', 'application_settings',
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
        EXECUTE format(
            'ALTER TABLE public.%I ALTER COLUMN workshop_id SET DEFAULT %L;',
            tbl, 'reshoes_main'
        );
    END LOOP;
END $$;

-- 2. Align printer_receipt_settings singleton legacy_id default
ALTER TABLE public.printer_receipt_settings
    ALTER COLUMN legacy_id SET DEFAULT 'default_printer_receipt';

-- 3. Add missing Room table: owner_expense_categories (Owner-only RLS)
CREATE TABLE IF NOT EXISTS public.owner_expense_categories (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_main',
    code TEXT NOT NULL,
    name TEXT NOT NULL,
    description TEXT NOT NULL DEFAULT '',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INTEGER NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, code)
);

ALTER TABLE public.owner_expense_categories ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS owner_expense_categories_only ON public.owner_expense_categories;
CREATE POLICY owner_expense_categories_only ON public.owner_expense_categories
    FOR ALL USING (public.is_owner()) WITH CHECK (public.is_owner());

DROP TRIGGER IF EXISTS trg_owner_expense_categories_touch ON public.owner_expense_categories;
CREATE TRIGGER trg_owner_expense_categories_touch
    BEFORE UPDATE ON public.owner_expense_categories
    FOR EACH ROW EXECUTE FUNCTION public.reshoes_touch_updated_at_and_version();

-- 4. Add missing Room table: archive_batches (Manager read, Owner write)
CREATE TABLE IF NOT EXISTS public.archive_batches (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_main',
    legacy_id TEXT NOT NULL,
    period_label TEXT NOT NULL,
    start_month TEXT NOT NULL,
    end_month TEXT NOT NULL,
    order_count INTEGER NOT NULL DEFAULT 0,
    shoe_count INTEGER NOT NULL DEFAULT 0,
    assignment_count INTEGER NOT NULL DEFAULT 0,
    photo_count INTEGER NOT NULL DEFAULT 0,
    total_earnings_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    total_paid_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    payroll_clear BOOLEAN NOT NULL DEFAULT FALSE,
    qc_clear BOOLEAN NOT NULL DEFAULT FALSE,
    integrity_hash TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'ARCHIVED',
    approved_by_uid TEXT,
    version BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE INDEX IF NOT EXISTS idx_archive_batches_created_at
    ON public.archive_batches(workshop_id, created_at DESC);

ALTER TABLE public.archive_batches ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS archive_batches_manager_read ON public.archive_batches;
CREATE POLICY archive_batches_manager_read ON public.archive_batches
    FOR SELECT USING (public.is_manager());

DROP POLICY IF EXISTS archive_batches_owner_write ON public.archive_batches;
CREATE POLICY archive_batches_owner_write ON public.archive_batches
    FOR ALL USING (public.is_owner()) WITH CHECK (public.is_owner());

DROP TRIGGER IF EXISTS trg_archive_batches_touch ON public.archive_batches;
CREATE TRIGGER trg_archive_batches_touch
    BEFORE UPDATE ON public.archive_batches
    FOR EACH ROW EXECUTE FUNCTION public.reshoes_touch_updated_at_and_version();

-- 5. Post-migration UUID foreign-key hydration helper (Owner-only execution)
CREATE OR REPLACE FUNCTION public.reshoes_backfill_uuid_foreign_keys(
    p_workshop_id TEXT DEFAULT 'reshoes_main'
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_catalog INT := 0;
    v_shoes INT := 0;
    v_assignments_order_shoe INT := 0;
    v_assignments_tech INT := 0;
    v_order_payments INT := 0;
    v_order_photos INT := 0;
    v_inv_movements INT := 0;
BEGIN
    -- Enforce Owner-only execution when invoked through PostgREST/authenticated JWT;
    -- allow direct service/SQL Editor maintenance where auth.uid() is NULL.
    IF auth.uid() IS NOT NULL AND NOT public.is_owner() THEN
        RAISE EXCEPTION 'Forbidden: only active workshop OWNER may run UUID foreign-key backfill'
            USING ERRCODE = '42501';
    END IF;

    UPDATE public.service_catalog_items sc
    SET linked_inventory_item_id = ii.id
    FROM public.inventory_items ii
    WHERE sc.workshop_id = p_workshop_id
      AND ii.workshop_id = p_workshop_id
      AND sc.linked_inventory_item_id IS NULL
      AND sc.linked_inventory_legacy_id = ii.legacy_id;
    GET DIAGNOSTICS v_catalog = ROW_COUNT;

    UPDATE public.shoes s
    SET order_id = o.id
    FROM public.orders o
    WHERE s.workshop_id = p_workshop_id
      AND o.workshop_id = p_workshop_id
      AND s.order_id IS NULL
      AND s.order_legacy_id = o.legacy_id;
    GET DIAGNOSTICS v_shoes = ROW_COUNT;

    UPDATE public.work_assignments wa
    SET order_id = COALESCE(wa.order_id, o.id),
        shoe_id = COALESCE(wa.shoe_id, s.id)
    FROM public.orders o
    JOIN public.shoes s
      ON s.workshop_id = o.workshop_id
     AND s.order_legacy_id = o.legacy_id
    WHERE wa.workshop_id = p_workshop_id
      AND o.workshop_id = p_workshop_id
      AND wa.order_legacy_id = o.legacy_id
      AND wa.shoe_legacy_id = s.legacy_id
      AND (wa.order_id IS NULL OR wa.shoe_id IS NULL);
    GET DIAGNOSTICS v_assignments_order_shoe = ROW_COUNT;

    UPDATE public.work_assignments wa
    SET technician_id = t.id
    FROM public.technicians t
    WHERE wa.workshop_id = p_workshop_id
      AND t.workshop_id = p_workshop_id
      AND wa.technician_id IS NULL
      AND wa.technician_legacy_id IS NOT NULL
      AND wa.technician_legacy_id = t.legacy_id;
    GET DIAGNOSTICS v_assignments_tech = ROW_COUNT;

    UPDATE public.order_payments opay
    SET order_id = o.id
    FROM public.orders o
    WHERE opay.workshop_id = p_workshop_id
      AND o.workshop_id = p_workshop_id
      AND opay.order_id IS NULL
      AND opay.order_legacy_id = o.legacy_id;
    GET DIAGNOSTICS v_order_payments = ROW_COUNT;

    UPDATE public.order_photos op
    SET order_id = o.id
    FROM public.orders o
    WHERE op.workshop_id = p_workshop_id
      AND o.workshop_id = p_workshop_id
      AND op.order_id IS NULL
      AND op.order_legacy_id = o.legacy_id;
    GET DIAGNOSTICS v_order_photos = ROW_COUNT;

    UPDATE public.inventory_movements im
    SET inventory_item_id = ii.id
    FROM public.inventory_items ii
    WHERE im.workshop_id = p_workshop_id
      AND ii.workshop_id = p_workshop_id
      AND im.inventory_item_id IS NULL
      AND im.item_legacy_id = ii.legacy_id;
    GET DIAGNOSTICS v_inv_movements = ROW_COUNT;

    RETURN jsonb_build_object(
        'workshop_id', p_workshop_id,
        'catalog_linked', v_catalog,
        'shoes_linked', v_shoes,
        'assignments_linked', v_assignments_order_shoe + v_assignments_tech,
        'order_payments_linked', v_order_payments,
        'order_photos_linked', v_order_photos,
        'inventory_movements_linked', v_inv_movements
    );
END;
$$;

REVOKE ALL ON FUNCTION public.reshoes_backfill_uuid_foreign_keys(TEXT) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.reshoes_backfill_uuid_foreign_keys(TEXT) FROM anon;
GRANT EXECUTE ON FUNCTION public.reshoes_backfill_uuid_foreign_keys(TEXT) TO authenticated;

