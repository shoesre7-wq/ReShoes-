-- Migration 004: Technician Production Queue & FIFO Workflow Control
-- Compatible with PostgreSQL 15+ / Supabase (Android & Web Shared Source of Truth)

BEGIN;

-- 1. Extend shoes (Work Orders) with global queue sequence & hold/block exception state
ALTER TABLE IF EXISTS public.shoes
  ADD COLUMN IF NOT EXISTS global_queue_seq BIGINT,
  ADD COLUMN IF NOT EXISTS queue_status TEXT NOT NULL DEFAULT 'ACTIVE'
    CHECK (queue_status IN ('ACTIVE', 'HOLD', 'BLOCKED', 'COMPLETED')),
  ADD COLUMN IF NOT EXISTS hold_reason TEXT,
  ADD COLUMN IF NOT EXISTS held_by_id TEXT,
  ADD COLUMN IF NOT EXISTS held_at_millis BIGINT;

-- 2. Production Queues (per service_type + stage FIFO ordering)
CREATE TABLE IF NOT EXISTS public.production_queues (
  id TEXT PRIMARY KEY,
  queue_date DATE NOT NULL DEFAULT CURRENT_DATE,
  service_type TEXT NOT NULL,
  stage_id TEXT NOT NULL,
  stage_queue_key TEXT NOT NULL,
  queue_number INTEGER NOT NULL CHECK (queue_number > 0),
  work_order_id TEXT NOT NULL REFERENCES public.shoes(id) ON DELETE CASCADE,
  assignment_id TEXT NOT NULL,
  queue_status TEXT NOT NULL DEFAULT 'LOCKED'
    CHECK (queue_status IN ('LOCKED', 'WAITING', 'READY', 'CLAIMED', 'IN_PROGRESS', 'PENDING_QC', 'APPROVED', 'REWORK', 'HOLD', 'BLOCKED', 'ARCHIVED')),
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  UNIQUE (stage_queue_key, work_order_id)
);

CREATE INDEX IF NOT EXISTS idx_production_queues_fifo
  ON public.production_queues (stage_queue_key, queue_status, queue_number);

-- 3. Production Stage Tasks (normalized stage execution & lock tracking)
CREATE TABLE IF NOT EXISTS public.production_stage_tasks (
  id TEXT PRIMARY KEY,
  work_order_id TEXT NOT NULL REFERENCES public.shoes(id) ON DELETE CASCADE,
  order_id TEXT NOT NULL REFERENCES public.orders(id) ON DELETE CASCADE,
  service_code TEXT NOT NULL,
  stage_id TEXT NOT NULL,
  stage_name TEXT NOT NULL,
  stage_sequence INTEGER NOT NULL CHECK (stage_sequence >= 0),
  queue_number INTEGER NOT NULL DEFAULT 1,
  assigned_technician_id TEXT,
  task_status TEXT NOT NULL DEFAULT 'LOCKED'
    CHECK (task_status IN ('LOCKED', 'WAITING', 'READY', 'CLAIMED', 'IN_PROGRESS', 'PENDING_QC', 'APPROVED', 'REWORK', 'ARCHIVED')),
  claimed_at TIMESTAMPTZ,
  started_at TIMESTAMPTZ,
  completed_at TIMESTAMPTZ,
  approved_at TIMESTAMPTZ,
  notes TEXT,
  rework_count INTEGER NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_stage_tasks_wo_seq
  ON public.production_stage_tasks (work_order_id, stage_sequence);

CREATE INDEX IF NOT EXISTS idx_stage_tasks_stage_fifo
  ON public.production_stage_tasks (service_code, stage_id, task_status, queue_number);

-- 4. Production Stage History (immutable timeline per work order)
CREATE TABLE IF NOT EXISTS public.production_stage_history (
  id TEXT PRIMARY KEY,
  work_order_id TEXT NOT NULL REFERENCES public.shoes(id) ON DELETE CASCADE,
  stage_id TEXT NOT NULL,
  technician_id TEXT,
  previous_status TEXT NOT NULL,
  new_status TEXT NOT NULL,
  notes TEXT,
  event_timestamp TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_stage_history_wo
  ON public.production_stage_history (work_order_id, event_timestamp DESC);

-- 5. Supervisor Queue Overrides (audit trail when bypassing or reordering FIFO)
CREATE TABLE IF NOT EXISTS public.production_queue_overrides (
  id TEXT PRIMARY KEY,
  work_order_id TEXT NOT NULL REFERENCES public.shoes(id) ON DELETE CASCADE,
  stage_id TEXT NOT NULL,
  old_queue_number INTEGER NOT NULL,
  new_queue_number INTEGER NOT NULL,
  supervisor_id TEXT NOT NULL,
  reason TEXT NOT NULL CHECK (LENGTH(TRIM(reason)) > 0),
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 6. Notifications (idempotent multi-device in-app + realtime alert store)
CREATE TABLE IF NOT EXISTS public.notifications (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL,
  work_order_id TEXT NOT NULL,
  shoe_code TEXT NOT NULL,
  notification_type TEXT NOT NULL
    CHECK (notification_type IN ('NEW_ORDER', 'TECHNICIAN_TURN', 'STAGE_COMPLETED', 'REMINDER', 'OVERDUE', 'REWORK', 'HOLD', 'QC_APPROVED')),
  title TEXT NOT NULL,
  message TEXT NOT NULL,
  is_read BOOLEAN NOT NULL DEFAULT FALSE,
  idempotency_key TEXT NOT NULL,
  deep_link_screen TEXT NOT NULL DEFAULT 'production_queue',
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  UNIQUE (user_id, idempotency_key)
);

CREATE INDEX IF NOT EXISTS idx_notifications_user_unread
  ON public.notifications (user_id, is_read, created_at DESC);

-- 7. Production Audit Logs (strict immutable security & supervisor action log)
CREATE TABLE IF NOT EXISTS public.production_audit_logs (
  id TEXT PRIMARY KEY,
  actor_id TEXT NOT NULL,
  actor_name TEXT NOT NULL,
  actor_role TEXT NOT NULL,
  action TEXT NOT NULL,
  entity_type TEXT NOT NULL,
  entity_id TEXT NOT NULL,
  work_order_code TEXT,
  stage_name TEXT,
  old_value TEXT,
  new_value TEXT,
  reason TEXT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 8. Guarantee 1 earning record per stage assignment (prevents duplicate payroll)
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'public' AND table_name = 'technician_earnings') THEN
    ALTER TABLE public.technician_earnings
      DROP CONSTRAINT IF EXISTS uq_technician_earnings_assignment;
    ALTER TABLE public.technician_earnings
      ADD CONSTRAINT uq_technician_earnings_assignment UNIQUE (assignment_id);
  END IF;
END $$;

-- 9. Helper: Recompute FIFO READY vs WAITING head-of-line for a given stage queue
CREATE OR REPLACE FUNCTION public.recompute_stage_queue_fifo(p_service_code TEXT, p_stage_id TEXT)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
AS $$
DECLARE
  v_head_id TEXT;
BEGIN
  -- Lock all unassigned active rows for this stage in FIFO order
  SELECT t.id INTO v_head_id
  FROM public.production_stage_tasks t
  JOIN public.shoes s ON s.id = t.work_order_id
  WHERE t.service_code = p_service_code
    AND t.stage_id = p_stage_id
    AND t.task_status IN ('WAITING', 'READY')
    AND s.queue_status = 'ACTIVE'
    AND NOT EXISTS (
      SELECT 1 FROM public.production_stage_tasks prev_t
      WHERE prev_t.work_order_id = t.work_order_id
        AND prev_t.stage_sequence < t.stage_sequence
        AND prev_t.task_status <> 'APPROVED'
    )
  ORDER BY t.queue_number ASC, t.created_at ASC
  LIMIT 1
  FOR UPDATE SKIP LOCKED;

  UPDATE public.production_stage_tasks t
  SET task_status = CASE WHEN t.id = v_head_id THEN 'READY' ELSE 'WAITING' END,
      updated_at = NOW()
  FROM public.shoes s
  WHERE s.id = t.work_order_id
    AND t.service_code = p_service_code
    AND t.stage_id = p_stage_id
    AND t.task_status IN ('WAITING', 'READY')
    AND s.queue_status = 'ACTIVE';
END;
$$;

-- 10. Atomic RPC: Claim Stage Task with strict FIFO & concurrency lock
CREATE OR REPLACE FUNCTION public.rpc_claim_stage_task(
  p_task_id TEXT,
  p_technician_id TEXT,
  p_actor_id TEXT
)
RETURNS public.production_stage_tasks
LANGUAGE plpgsql
SECURITY DEFINER
AS $$
DECLARE
  v_task public.production_stage_tasks;
  v_blocker_wo TEXT;
  v_shoe_status TEXT;
BEGIN
  SELECT * INTO v_task
  FROM public.production_stage_tasks
  WHERE id = p_task_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'TASK_NOT_FOUND';
  END IF;

  SELECT queue_status INTO v_shoe_status FROM public.shoes WHERE id = v_task.work_order_id;
  IF v_shoe_status <> 'ACTIVE' THEN
    RAISE EXCEPTION 'ORDER_HELD_OR_BLOCKED';
  END IF;

  IF v_task.task_status IN ('CLAIMED', 'IN_PROGRESS') THEN
    RAISE EXCEPTION 'ALREADY_CLAIMED';
  END IF;

  IF v_task.task_status = 'LOCKED' THEN
    RAISE EXCEPTION 'PREVIOUS_STAGE_INCOMPLETE';
  END IF;

  -- Check FIFO head-of-line on the server
  SELECT s.shoe_code INTO v_blocker_wo
  FROM public.production_stage_tasks t
  JOIN public.shoes s ON s.id = t.work_order_id
  WHERE t.service_code = v_task.service_code
    AND t.stage_id = v_task.stage_id
    AND t.task_status IN ('WAITING', 'READY')
    AND s.queue_status = 'ACTIVE'
    AND (t.queue_number < v_task.queue_number OR (t.queue_number = v_task.queue_number AND t.created_at < v_task.created_at))
  ORDER BY t.queue_number ASC
  LIMIT 1;

  IF v_blocker_wo IS NOT NULL OR v_task.task_status <> 'READY' THEN
    RAISE EXCEPTION 'FIFO_VIOLATION:%', COALESCE(v_blocker_wo, 'QUEUE_LOCKED');
  END IF;

  UPDATE public.production_stage_tasks
  SET task_status = 'CLAIMED',
      assigned_technician_id = p_technician_id,
      claimed_at = NOW(),
      updated_at = NOW()
  WHERE id = p_task_id
  RETURNING * INTO v_task;

  INSERT INTO public.production_stage_history(id, work_order_id, stage_id, technician_id, previous_status, new_status, notes)
  VALUES ('hist_' || gen_random_uuid(), v_task.work_order_id, v_task.stage_id, p_technician_id, 'READY', 'CLAIMED', 'Antrean diambil teknisi');

  PERFORM public.recompute_stage_queue_fifo(v_task.service_code, v_task.stage_id);
  RETURN v_task;
END;
$$;

-- 11. Atomic RPC: Supervisor Queue Override
CREATE OR REPLACE FUNCTION public.rpc_supervisor_override_queue(
  p_task_id TEXT,
  p_new_queue_number INTEGER,
  p_supervisor_id TEXT,
  p_supervisor_role TEXT,
  p_reason TEXT
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
AS $$
DECLARE
  v_task public.production_stage_tasks;
BEGIN
  IF p_supervisor_role NOT IN ('OWNER', 'ADMIN', 'QC_INSPECTOR') THEN
    RAISE EXCEPTION 'FORBIDDEN_SUPERVISOR_ONLY';
  END IF;
  IF LENGTH(TRIM(COALESCE(p_reason, ''))) = 0 THEN
    RAISE EXCEPTION 'REASON_REQUIRED';
  END IF;

  SELECT * INTO v_task FROM public.production_stage_tasks WHERE id = p_task_id FOR UPDATE;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'TASK_NOT_FOUND';
  END IF;

  INSERT INTO public.production_queue_overrides(id, work_order_id, stage_id, old_queue_number, new_queue_number, supervisor_id, reason)
  VALUES ('ovr_' || gen_random_uuid(), v_task.work_order_id, v_task.stage_id, v_task.queue_number, p_new_queue_number, p_supervisor_id, p_reason);

  UPDATE public.production_stage_tasks
  SET queue_number = p_new_queue_number, updated_at = NOW()
  WHERE id = p_task_id;

  PERFORM public.recompute_stage_queue_fifo(v_task.service_code, v_task.stage_id);
END;
$$;

-- 12. RLS Policies (Row Level Security)
ALTER TABLE public.production_queues ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.production_stage_tasks ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.production_stage_history ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.production_queue_overrides ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.notifications ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.production_audit_logs ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS p_queues_read ON public.production_queues;
CREATE POLICY p_queues_read ON public.production_queues FOR SELECT TO authenticated USING (TRUE);

DROP POLICY IF EXISTS p_tasks_read ON public.production_stage_tasks;
CREATE POLICY p_tasks_read ON public.production_stage_tasks FOR SELECT TO authenticated USING (TRUE);

DROP POLICY IF EXISTS p_notifications_own ON public.notifications;
CREATE POLICY p_notifications_own ON public.notifications FOR ALL TO authenticated
  USING (user_id = auth.uid()::TEXT) WITH CHECK (user_id = auth.uid()::TEXT);

-- Enable Realtime on queue & notification tables
ALTER PUBLICATION supabase_realtime ADD TABLE public.production_queues;
ALTER PUBLICATION supabase_realtime ADD TABLE public.production_stage_tasks;
ALTER PUBLICATION supabase_realtime ADD TABLE public.notifications;
ALTER PUBLICATION supabase_realtime ADD TABLE public.production_queue_overrides;

COMMIT;
