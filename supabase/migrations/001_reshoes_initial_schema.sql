-- ============================================================================
-- ReShoes Centralized PostgreSQL Schema Migration (Idempotent / Safe Re-run)
-- Migration: 001_reshoes_initial_schema.sql
-- Derived strictly from audited Room (ReShoesDatabase v7) & Firestore models.
--
-- Design guarantees:
--  1. UUID primary keys for all cloud records + preserved `legacy_id` with
--     UNIQUE(workshop_id, legacy_id) for lossless Local/Firestore migration.
--  2. NUMERIC(14,2) for all monetary amounts (no floating point precision loss).
--  3. Consistent TIMESTAMPTZ (`created_at`, `updated_at`), `created_by`,
--     `updated_by`, and optimistic locking `version` column.
--  4. `idempotency_key` UNIQUE constraints on orders, payments, inventory
--     movements, and payroll payments to eliminate duplicate transactions.
--  5. Preserves Google Drive Owner photo references (`storage_provider`,
--     `drive_file_id`, `drive_thumb_file_id`, `download_url`, etc.).
-- ============================================================================

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- Shared trigger: keep `updated_at` current and bump optimistic lock `version`
CREATE OR REPLACE FUNCTION public.reshoes_touch_updated_at_and_version()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    NEW.updated_at := NOW();
    IF TG_OP = 'UPDATE' THEN
        NEW.version := COALESCE(OLD.version, 1) + 1;
    END IF;
    RETURN NEW;
END;
$$;

-- ============================================================================
-- 1. USERS, ROLES & TECHNICIANS
-- ============================================================================

CREATE TABLE IF NOT EXISTS public.user_roles (
    code TEXT PRIMARY KEY CHECK (code IN ('OWNER', 'ADMIN', 'TECHNICIAN')),
    label TEXT NOT NULL,
    description TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO public.user_roles (code, label, description) VALUES
    ('OWNER', 'Owner', 'Akses penuh seluruh modul, konfigurasi, harga, pengguna, dan laporan keuangan'),
    ('ADMIN', 'Admin / Kasir', 'Mengelola order, pelanggan, POS, pembayaran, QC, dan operasional harian'),
    ('TECHNICIAN', 'Teknisi', 'Mengerjakan tugas tahapan, memperbarui status pengerjaan, mengunggah foto progres, melihat upah pribadi')
ON CONFLICT (code) DO NOTHING;

CREATE TABLE IF NOT EXISTS public.workshop_members (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    auth_user_id UUID UNIQUE REFERENCES auth.users(id) ON DELETE SET NULL,
    email TEXT NOT NULL,
    display_name TEXT NOT NULL,
    role_code TEXT NOT NULL REFERENCES public.user_roles(code),
    slot_code TEXT NOT NULL,
    linked_technician_legacy_id TEXT,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by TEXT,
    updated_by TEXT,
    version BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id),
    UNIQUE (workshop_id, email)
);

CREATE INDEX IF NOT EXISTS idx_workshop_members_auth_uid ON public.workshop_members(auth_user_id);
CREATE INDEX IF NOT EXISTS idx_workshop_members_role_active ON public.workshop_members(workshop_id, role_code, active);

CREATE TABLE IF NOT EXISTS public.technicians (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    linked_account_id TEXT,
    name TEXT NOT NULL,
    phone TEXT,
    role_title TEXT NOT NULL DEFAULT 'TECHNICIAN',
    skills JSONB NOT NULL DEFAULT '[]'::jsonb,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    max_active_tasks INTEGER NOT NULL DEFAULT 3 CHECK (max_active_tasks BETWEEN 1 AND 20),
    created_by TEXT,
    updated_by TEXT,
    version BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE INDEX IF NOT EXISTS idx_technicians_active ON public.technicians(workshop_id, active);

-- ============================================================================
-- 2. APPLICATION SETTINGS & POS PRINTER / WHATSAPP CONFIG
-- ============================================================================

CREATE TABLE IF NOT EXISTS public.application_settings (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL DEFAULT 'settings_default',
    shop_name TEXT NOT NULL DEFAULT 'ReShoes Shoecare',
    max_active_tasks_per_tech INTEGER NOT NULL DEFAULT 3,
    order_sequence BIGINT NOT NULL DEFAULT 0,
    bi_monthly_cycle_months INTEGER NOT NULL DEFAULT 2,
    last_archive_period TEXT,
    next_archive_schedule TEXT,
    image_storage_provider TEXT NOT NULL DEFAULT 'GOOGLE_DRIVE',
    drive_web_app_url TEXT,
    drive_root_folder_id TEXT,
    created_by TEXT,
    updated_by TEXT,
    version BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE TABLE IF NOT EXISTS public.printer_receipt_settings (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL DEFAULT 'printer_default',
    connection_type TEXT NOT NULL DEFAULT 'ANDROID_PRINT',
    bluetooth_device_name TEXT NOT NULL DEFAULT '',
    bluetooth_device_address TEXT NOT NULL DEFAULT '',
    paper_width_mm INTEGER NOT NULL DEFAULT 58,
    font_size TEXT NOT NULL DEFAULT 'NORMAL',
    margin_mm INTEGER NOT NULL DEFAULT 2,
    line_spacing_px INTEGER NOT NULL DEFAULT 4,
    copies INTEGER NOT NULL DEFAULT 1,
    business_name TEXT NOT NULL DEFAULT 'ReShoes Shoecare',
    tagline TEXT NOT NULL DEFAULT '',
    address_contact TEXT NOT NULL DEFAULT '',
    receipt_title TEXT NOT NULL DEFAULT 'NOTA ORDER',
    policy_notes TEXT NOT NULL DEFAULT '',
    closing_message TEXT NOT NULL DEFAULT '',
    show_logo BOOLEAN NOT NULL DEFAULT TRUE,
    show_customer_phone BOOLEAN NOT NULL DEFAULT TRUE,
    show_cashier_name BOOLEAN NOT NULL DEFAULT TRUE,
    show_deadline_estimate BOOLEAN NOT NULL DEFAULT TRUE,
    updated_by TEXT,
    version BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE TABLE IF NOT EXISTS public.whatsapp_templates (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    template_key TEXT NOT NULL,
    title TEXT NOT NULL,
    body TEXT NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    require_admin_approval BOOLEAN NOT NULL DEFAULT FALSE,
    updated_by TEXT,
    version BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, template_key)
);

-- ============================================================================
-- 3. CUSTOMERS (Normalized from Orders while keeping order customer snapshot)
-- ============================================================================

CREATE TABLE IF NOT EXISTS public.customers (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    name TEXT NOT NULL,
    phone TEXT,
    notes TEXT,
    total_orders INTEGER NOT NULL DEFAULT 0,
    created_by TEXT,
    updated_by TEXT,
    version BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE INDEX IF NOT EXISTS idx_customers_phone ON public.customers(workshop_id, phone);
CREATE INDEX IF NOT EXISTS idx_customers_name ON public.customers(workshop_id, name);

-- ============================================================================
-- 4. INVENTORY & MASTER SERVICE CATALOG (35 Services + 13 Inventory SKUs)
-- ============================================================================

CREATE TABLE IF NOT EXISTS public.inventory_items (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    sku_code TEXT NOT NULL,
    name TEXT NOT NULL,
    category TEXT NOT NULL,
    unit TEXT NOT NULL DEFAULT 'pcs',
    current_stock INTEGER NOT NULL DEFAULT 0 CHECK (current_stock >= 0),
    reorder_level INTEGER NOT NULL DEFAULT 2 CHECK (reorder_level >= 0),
    reorder_target_qty INTEGER NOT NULL DEFAULT 10 CHECK (reorder_target_qty >= 0),
    unit_cost_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00 CHECK (unit_cost_rp >= 0),
    supplier_name TEXT,
    notes TEXT,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by TEXT,
    updated_by TEXT,
    version BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id),
    UNIQUE (workshop_id, sku_code)
);

CREATE INDEX IF NOT EXISTS idx_inventory_items_category_active ON public.inventory_items(workshop_id, category, active);
CREATE INDEX IF NOT EXISTS idx_inventory_items_low_stock ON public.inventory_items(workshop_id, current_stock, reorder_level);

CREATE TABLE IF NOT EXISTS public.service_catalog_items (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    catalog_code TEXT NOT NULL,
    display_name TEXT NOT NULL,
    group_name TEXT NOT NULL,
    financial_category TEXT NOT NULL,
    workshop_service_code TEXT NOT NULL,
    default_pos_price_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00 CHECK (default_pos_price_rp >= 0),
    default_direct_material_cost_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00 CHECK (default_direct_material_cost_rp >= 0),
    linked_inventory_item_id UUID REFERENCES public.inventory_items(id) ON DELETE SET NULL,
    linked_inventory_legacy_id TEXT,
    inventory_usage_qty INTEGER NOT NULL DEFAULT 1 CHECK (inventory_usage_qty >= 0),
    is_addon BOOLEAN NOT NULL DEFAULT FALSE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INTEGER NOT NULL DEFAULT 0,
    created_by TEXT,
    updated_by TEXT,
    version BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, catalog_code)
);

CREATE INDEX IF NOT EXISTS idx_service_catalog_group_active ON public.service_catalog_items(workshop_id, group_name, active);

CREATE TABLE IF NOT EXISTS public.service_templates (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    code TEXT NOT NULL,
    name TEXT NOT NULL,
    description TEXT,
    stages_json JSONB NOT NULL DEFAULT '[]'::jsonb,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by TEXT,
    updated_by TEXT,
    version BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE INDEX IF NOT EXISTS idx_service_templates_code ON public.service_templates(workshop_id, code);

-- ============================================================================
-- 5. ORDERS, SHOES (ORDER ITEMS), WORK ASSIGNMENTS & POS PAYMENTS
-- ============================================================================

CREATE TABLE IF NOT EXISTS public.orders (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    idempotency_key TEXT UNIQUE,
    order_number TEXT NOT NULL,
    customer_id UUID REFERENCES public.customers(id) ON DELETE SET NULL,
    customer_name TEXT NOT NULL,
    customer_phone TEXT,
    notes TEXT,
    status TEXT NOT NULL DEFAULT 'OPEN',
    total_shoes INTEGER NOT NULL DEFAULT 1 CHECK (total_shoes >= 0),
    archived BOOLEAN NOT NULL DEFAULT FALSE,
    archive_batch_id TEXT,
    deadline_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    pos_subtotal_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    express_fee_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    delivery_fee_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    discount_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    total_bill_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    down_payment_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    amount_paid_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    payment_status TEXT NOT NULL DEFAULT 'UNPAID',
    payment_method TEXT,
    order_source TEXT NOT NULL DEFAULT 'POS_COUNTER',
    recognized_at TIMESTAMPTZ,
    created_by TEXT,
    updated_by TEXT,
    version BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id),
    UNIQUE (workshop_id, order_number)
);

CREATE INDEX IF NOT EXISTS idx_orders_status_archived ON public.orders(workshop_id, archived, status);
CREATE INDEX IF NOT EXISTS idx_orders_created_at ON public.orders(workshop_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_orders_payment_status ON public.orders(workshop_id, payment_status);

CREATE TABLE IF NOT EXISTS public.shoes (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    order_id UUID REFERENCES public.orders(id) ON DELETE CASCADE,
    order_legacy_id TEXT NOT NULL,
    order_number TEXT NOT NULL,
    shoe_code TEXT NOT NULL,
    customer_name TEXT NOT NULL,
    brand TEXT NOT NULL,
    model TEXT,
    color TEXT,
    material TEXT,
    service_code TEXT NOT NULL,
    service_name TEXT NOT NULL,
    service_catalog_code TEXT NOT NULL DEFAULT '',
    financial_category TEXT NOT NULL DEFAULT 'DEEP_CLEANING',
    template_id TEXT NOT NULL,
    template_version BIGINT NOT NULL DEFAULT 1,
    initial_condition_notes TEXT,
    qr_payload TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'WAITING',
    current_stage_index INTEGER NOT NULL DEFAULT 0,
    total_stages INTEGER NOT NULL DEFAULT 1,
    pos_price_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    direct_material_cost_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    recognized_revenue_at TIMESTAMPTZ,
    archived BOOLEAN NOT NULL DEFAULT FALSE,
    archive_batch_id TEXT,
    deadline_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by TEXT,
    updated_by TEXT,
    version BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE INDEX IF NOT EXISTS idx_shoes_order_legacy_id ON public.shoes(workshop_id, order_legacy_id);
CREATE INDEX IF NOT EXISTS idx_shoes_status ON public.shoes(workshop_id, status);
CREATE INDEX IF NOT EXISTS idx_shoes_code ON public.shoes(workshop_id, shoe_code);

CREATE TABLE IF NOT EXISTS public.work_assignments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    order_id UUID REFERENCES public.orders(id) ON DELETE CASCADE,
    order_legacy_id TEXT NOT NULL,
    order_number TEXT NOT NULL,
    shoe_id UUID REFERENCES public.shoes(id) ON DELETE CASCADE,
    shoe_legacy_id TEXT NOT NULL,
    shoe_code TEXT NOT NULL,
    shoe_summary TEXT,
    service_code TEXT NOT NULL,
    service_name TEXT NOT NULL,
    stage_code TEXT NOT NULL,
    stage_name TEXT NOT NULL,
    stage_order INTEGER NOT NULL DEFAULT 0,
    required_skill TEXT NOT NULL,
    estimated_minutes INTEGER NOT NULL DEFAULT 30,
    wage_snapshot_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    require_qc BOOLEAN NOT NULL DEFAULT TRUE,
    require_photo_before BOOLEAN NOT NULL DEFAULT TRUE,
    require_photo_process BOOLEAN NOT NULL DEFAULT FALSE,
    require_photo_after BOOLEAN NOT NULL DEFAULT TRUE,
    status TEXT NOT NULL DEFAULT 'WAITING',
    technician_id UUID REFERENCES public.technicians(id) ON DELETE SET NULL,
    technician_legacy_id TEXT,
    technician_name TEXT,
    assigned_to_uid TEXT,
    work_notes TEXT,
    qc_rejection_reason TEXT,
    rework_count INTEGER NOT NULL DEFAULT 0,
    photo_count INTEGER NOT NULL DEFAULT 0,
    archived BOOLEAN NOT NULL DEFAULT FALSE,
    archive_batch_id TEXT,
    deadline_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    created_by TEXT,
    updated_by TEXT,
    version BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE INDEX IF NOT EXISTS idx_work_assignments_status ON public.work_assignments(workshop_id, status);
CREATE INDEX IF NOT EXISTS idx_work_assignments_tech ON public.work_assignments(workshop_id, technician_legacy_id, status);
CREATE INDEX IF NOT EXISTS idx_work_assignments_order ON public.work_assignments(workshop_id, order_legacy_id);

CREATE TABLE IF NOT EXISTS public.order_payments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    idempotency_key TEXT UNIQUE,
    order_id UUID REFERENCES public.orders(id) ON DELETE CASCADE,
    order_legacy_id TEXT NOT NULL,
    order_number TEXT NOT NULL,
    amount_rp NUMERIC(14,2) NOT NULL CHECK (amount_rp > 0),
    payment_method TEXT NOT NULL,
    reference_note TEXT,
    recorded_by TEXT NOT NULL,
    recorded_by_name TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE INDEX IF NOT EXISTS idx_order_payments_order ON public.order_payments(workshop_id, order_legacy_id);

CREATE TABLE IF NOT EXISTS public.inventory_movements (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    idempotency_key TEXT UNIQUE,
    inventory_item_id UUID REFERENCES public.inventory_items(id) ON DELETE RESTRICT,
    item_legacy_id TEXT NOT NULL,
    item_name TEXT NOT NULL,
    movement_type TEXT NOT NULL CHECK (movement_type IN ('STOCK_IN', 'STOCK_OUT_ORDER', 'STOCK_OUT_MANUAL', 'REORDER_RECEIVED', 'ADJUSTMENT')),
    quantity_delta INTEGER NOT NULL,
    stock_before INTEGER NOT NULL,
    stock_after INTEGER NOT NULL,
    unit_cost_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    reference_order_legacy_id TEXT,
    reference_order_number TEXT,
    reference_shoe_code TEXT,
    notes TEXT,
    actor_uid TEXT NOT NULL,
    actor_name TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE INDEX IF NOT EXISTS idx_inventory_movements_item ON public.inventory_movements(workshop_id, item_legacy_id, created_at DESC);

-- ============================================================================
-- 6. PHOTO METADATA (Preserves Google Drive Owner & Firebase Storage URLs)
-- ============================================================================

CREATE TABLE IF NOT EXISTS public.order_photos (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    order_id UUID REFERENCES public.orders(id) ON DELETE CASCADE,
    order_legacy_id TEXT NOT NULL,
    shoe_legacy_id TEXT,
    doc_type TEXT NOT NULL DEFAULT 'INITIAL_CONDITION',
    is_primary BOOLEAN NOT NULL DEFAULT FALSE,
    caption TEXT,
    mime_type TEXT NOT NULL DEFAULT 'image/jpeg',
    file_size_bytes BIGINT NOT NULL DEFAULT 0,
    storage_provider TEXT DEFAULT 'GOOGLE_DRIVE',
    drive_file_id TEXT,
    drive_thumb_file_id TEXT,
    drive_folder_id TEXT,
    drive_file_name TEXT,
    drive_category TEXT,
    storage_path TEXT,
    download_url TEXT,
    thumbnail_path TEXT,
    thumbnail_url TEXT,
    upload_status TEXT NOT NULL DEFAULT 'UPLOADED',
    upload_error TEXT,
    retry_count INTEGER NOT NULL DEFAULT 0,
    uploaded_by_uid TEXT NOT NULL,
    uploaded_by_name TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE INDEX IF NOT EXISTS idx_order_photos_order ON public.order_photos(workshop_id, order_legacy_id);

CREATE TABLE IF NOT EXISTS public.work_photos (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    assignment_legacy_id TEXT NOT NULL,
    transaction_id TEXT,
    shoe_legacy_id TEXT,
    shoe_code TEXT,
    photo_type TEXT NOT NULL DEFAULT 'BEFORE',
    caption TEXT,
    mime_type TEXT NOT NULL DEFAULT 'image/jpeg',
    file_size_bytes BIGINT NOT NULL DEFAULT 0,
    storage_provider TEXT DEFAULT 'GOOGLE_DRIVE',
    drive_file_id TEXT,
    drive_thumb_file_id TEXT,
    drive_folder_id TEXT,
    drive_file_name TEXT,
    drive_category TEXT,
    storage_path TEXT,
    download_url TEXT,
    thumbnail_path TEXT,
    thumbnail_url TEXT,
    upload_status TEXT NOT NULL DEFAULT 'UPLOADED',
    upload_error TEXT,
    retry_count INTEGER NOT NULL DEFAULT 0,
    uploaded_by_uid TEXT NOT NULL,
    uploaded_by_name TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE INDEX IF NOT EXISTS idx_work_photos_assignment ON public.work_photos(workshop_id, assignment_legacy_id);

-- ============================================================================
-- 7. QC, TECHNICIAN EARNINGS, PAYROLLS & OWNER FINANCIALS
-- ============================================================================

CREATE TABLE IF NOT EXISTS public.qc_inspections (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    assignment_legacy_id TEXT NOT NULL,
    shoe_legacy_id TEXT NOT NULL,
    shoe_code TEXT NOT NULL,
    service_name TEXT NOT NULL,
    stage_name TEXT NOT NULL,
    technician_legacy_id TEXT NOT NULL,
    technician_name TEXT NOT NULL,
    inspector_id TEXT NOT NULL,
    inspector_name TEXT NOT NULL,
    result TEXT NOT NULL CHECK (result IN ('APPROVED', 'REJECTED')),
    notes TEXT,
    rejection_reason TEXT,
    evidence_photo_id TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE TABLE IF NOT EXISTS public.technician_earnings (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    technician_legacy_id TEXT NOT NULL,
    technician_name TEXT NOT NULL,
    assignment_legacy_id TEXT NOT NULL,
    shoe_legacy_id TEXT NOT NULL,
    shoe_code TEXT NOT NULL,
    service_name TEXT NOT NULL,
    stage_name TEXT NOT NULL,
    amount_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    period_month TEXT NOT NULL,
    payroll_legacy_id TEXT,
    paid_status TEXT NOT NULL DEFAULT 'UNPAID',
    earned_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE INDEX IF NOT EXISTS idx_tech_earnings_month_tech ON public.technician_earnings(workshop_id, period_month, technician_legacy_id);

CREATE TABLE IF NOT EXISTS public.payrolls (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    technician_legacy_id TEXT NOT NULL,
    technician_name TEXT NOT NULL,
    period_month TEXT NOT NULL,
    stage_count INTEGER NOT NULL DEFAULT 0,
    gross_earnings_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    adjustment_total_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    total_paid_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    outstanding_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    status TEXT NOT NULL DEFAULT 'DRAFT',
    approved_by_uid TEXT,
    version BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id),
    UNIQUE (workshop_id, period_month, technician_legacy_id)
);

CREATE INDEX IF NOT EXISTS idx_payrolls_month ON public.payrolls(workshop_id, period_month);

CREATE TABLE IF NOT EXISTS public.payroll_payments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    idempotency_key TEXT UNIQUE,
    payroll_legacy_id TEXT NOT NULL,
    technician_legacy_id TEXT NOT NULL,
    technician_name TEXT NOT NULL,
    period_month TEXT NOT NULL,
    amount_rp NUMERIC(14,2) NOT NULL CHECK (amount_rp > 0),
    method TEXT NOT NULL,
    reference_note TEXT,
    receipt_photo_id TEXT,
    recorded_by_uid TEXT NOT NULL,
    recorded_by_name TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE TABLE IF NOT EXISTS public.financial_adjustments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    payroll_legacy_id TEXT NOT NULL,
    technician_legacy_id TEXT NOT NULL,
    technician_name TEXT NOT NULL,
    period_month TEXT NOT NULL,
    amount_rp NUMERIC(14,2) NOT NULL,
    reason TEXT NOT NULL,
    created_by_uid TEXT NOT NULL,
    created_by_name TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE TABLE IF NOT EXISTS public.owner_operating_expenses (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    expense_date TIMESTAMPTZ NOT NULL,
    category_code TEXT NOT NULL,
    category_name TEXT NOT NULL,
    title TEXT NOT NULL,
    description TEXT,
    amount_rp NUMERIC(14,2) NOT NULL CHECK (amount_rp >= 0),
    payment_method TEXT NOT NULL,
    vendor_name TEXT,
    payment_account TEXT,
    status TEXT NOT NULL DEFAULT 'RECORDED',
    created_by TEXT NOT NULL,
    created_by_name TEXT NOT NULL,
    approved_by TEXT,
    version BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE TABLE IF NOT EXISTS public.owner_financial_targets (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL DEFAULT 'target_default',
    period_label TEXT NOT NULL,
    target_monthly_revenue_rp NUMERIC(14,2) NOT NULL DEFAULT 25000000.00,
    target_contribution_margin_pct NUMERIC(6,2) NOT NULL DEFAULT 55.00,
    target_operating_profit_margin_pct NUMERIC(6,2) NOT NULL DEFAULT 30.00,
    max_opex_ratio_pct NUMERIC(6,2) NOT NULL DEFAULT 25.00,
    updated_by TEXT,
    version BIGINT NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE TABLE IF NOT EXISTS public.financial_period_snapshots (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    period_label TEXT NOT NULL,
    period_start TIMESTAMPTZ NOT NULL,
    period_end TIMESTAMPTZ NOT NULL,
    recognized_revenue_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    direct_material_cost_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    approved_technician_wages_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    contribution_profit_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    total_opex_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    operating_profit_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    other_income_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    other_expense_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    tax_expense_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    net_profit_rp NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    total_orders_count INTEGER NOT NULL DEFAULT 0,
    total_pairs_count INTEGER NOT NULL DEFAULT 0,
    locked_by_uid TEXT NOT NULL,
    locked_by_name TEXT NOT NULL,
    locked_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE TABLE IF NOT EXISTS public.owner_other_financial_entries (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    entry_date TIMESTAMPTZ NOT NULL,
    entry_type TEXT NOT NULL,
    title TEXT NOT NULL,
    notes TEXT,
    amount_rp NUMERIC(14,2) NOT NULL,
    created_by TEXT NOT NULL,
    created_by_name TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

-- ============================================================================
-- 8. HISTORY, WHATSAPP LOGS, ARCHIVE & IMMUTABLE ACTIVITY LOGS
-- ============================================================================

CREATE TABLE IF NOT EXISTS public.stage_progress_history (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    order_legacy_id TEXT NOT NULL,
    order_number TEXT NOT NULL,
    shoe_legacy_id TEXT NOT NULL,
    shoe_code TEXT NOT NULL,
    assignment_legacy_id TEXT NOT NULL,
    stage_code TEXT NOT NULL,
    stage_name TEXT NOT NULL,
    previous_status TEXT NOT NULL,
    new_status TEXT NOT NULL,
    actor_uid TEXT NOT NULL,
    actor_name TEXT NOT NULL,
    notes TEXT,
    whatsapp_event_key TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE TABLE IF NOT EXISTS public.whatsapp_message_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    event_key TEXT NOT NULL,
    order_legacy_id TEXT NOT NULL,
    order_number TEXT NOT NULL,
    shoe_legacy_id TEXT,
    stage_code TEXT,
    template_key TEXT NOT NULL,
    recipient_phone TEXT NOT NULL,
    message_body TEXT NOT NULL,
    attachment_path TEXT,
    status TEXT NOT NULL,
    is_resend BOOLEAN NOT NULL DEFAULT FALSE,
    error_message TEXT,
    sent_by_uid TEXT NOT NULL,
    sent_by_name TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE TABLE IF NOT EXISTS public.activity_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workshop_id TEXT NOT NULL DEFAULT 'reshoes_central',
    legacy_id TEXT NOT NULL,
    actor_uid TEXT NOT NULL,
    actor_name TEXT NOT NULL,
    actor_role TEXT NOT NULL,
    action TEXT NOT NULL,
    entity_type TEXT NOT NULL,
    entity_id TEXT NOT NULL,
    details TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (workshop_id, legacy_id)
);

CREATE INDEX IF NOT EXISTS idx_activity_logs_created_at ON public.activity_logs(workshop_id, created_at DESC);

-- Attach `updated_at` & optimistic `version` triggers idempotently
DO $$
DECLARE
    tbl TEXT;
BEGIN
    FOREACH tbl IN ARRAY ARRAY[
        'workshop_members', 'technicians', 'application_settings', 'printer_receipt_settings',
        'whatsapp_templates', 'customers', 'inventory_items', 'service_catalog_items',
        'service_templates', 'orders', 'shoes', 'work_assignments', 'payrolls',
        'owner_operating_expenses', 'owner_financial_targets'
    ]
    LOOP
        EXECUTE format('DROP TRIGGER IF EXISTS trg_%I_touch ON public.%I;', tbl, tbl);
        EXECUTE format(
            'CREATE TRIGGER trg_%I_touch BEFORE UPDATE ON public.%I FOR EACH ROW EXECUTE FUNCTION public.reshoes_touch_updated_at_and_version();',
            tbl, tbl
        );
    END LOOP;
END $$;
