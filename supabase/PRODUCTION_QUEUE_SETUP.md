# Production queue setup

The production queue is server-authoritative in Supabase. Room remains the
local cache; queue actions require a configured, reachable Supabase backend and
are not reported as successful while offline. Firebase Authentication remains
the app's identity provider.

## Backend prerequisites

1. Apply migrations `001` through `004` in order to a development or staging
   Supabase project first. Review the migration SQL and back up existing data
   before applying it to any live project. Migration `004` updates row-level
   security policies to scope access by workshop and adds the queue RPCs.
2. Configure Supabase's API/JWT verification to accept ID tokens issued by the
   intended Firebase project. `auth.jwt()` only contains trusted claims after
   the API gateway verifies the token; the SQL allowlist is an additional
   project-issuer check, not a substitute for JWT signature verification.
3. Register the Firebase project ID in the privileged Supabase SQL editor:

   ```sql
   INSERT INTO public.trusted_firebase_projects (project_id, active)
   VALUES ('<firebase-project-id>', TRUE)
   ON CONFLICT (project_id) DO UPDATE SET active = TRUE;
   ```

   Do not put a Supabase service-role key in the Android app or repository.
4. Ensure each user has an active `workshop_members` row in the intended
   workshop whose email matches the user's verified Firebase email. On first
   queue access, the app links that row to the Firebase UID; an already-linked
   row cannot be claimed by a different account.
5. Configure `SUPABASE_URL` and `SUPABASE_ANON_KEY` using the existing Android
   build secrets mechanism. The app rejects service-role keys and placeholder
   values. Keep `google-services.json` and all privileged credentials out of
   Git.

## Queue behavior

The app uses server RPCs for membership linking, claiming, starting, submitting,
QC review, reassignment, queue holds/blocks, and queue reordering. RPCs validate
the caller's active membership and role in the specific workshop, enforce
queue transitions, and use idempotency keys. Waiting tasks are readable by
active workshop members so technicians can claim them; writes are constrained
to the corresponding manager/technician/QC actions.

Before production rollout, verify with separate test users in two workshops:
confirm each user can read only their workshop's orders, shoes, assignments,
photos, QC, earnings, and payroll records; confirm cross-workshop writes and
unauthorized queue transitions are denied; and test concurrent claims,
retries, connectivity loss, and QC photo upload.

No Supabase migration is applied or deployed by this change. A successful
Android build does not verify Firebase JWT trust, RLS behavior, or live queue
transitions; those require a configured staging backend and test memberships.
