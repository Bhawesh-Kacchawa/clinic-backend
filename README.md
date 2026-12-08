# clinic-backend

## Deploy on Render with Docker

Render can build the included `Dockerfile` as a Web Service. Create a Render PostgreSQL database, then create a Web Service for this repository and select **Docker** as the runtime. Render detects the root `Dockerfile`; the app listens on Render's `PORT` (or port `8080` locally).

Add these environment variables to the Web Service, using the PostgreSQL database's internal host, database name, username, and password:

| Variable | Value |
| --- | --- |
| `DB_URL` | `jdbc:postgresql://<internal-host>:5432/<database-name>` |
| `DB_USERNAME` | Database username |
| `DB_PASSWORD` | Database password |
| `JWT_SECRET` | A private Base64-encoded key of at least 256 bits (for example, generate one with `openssl rand -base64 32`) |
| `FRONTEND_ORIGIN` | The deployed frontend's origin |

Do not use the development JWT key or enable the `dev` Spring profile in production.

### Optional first-deploy data bootstrap

For a new, empty production database, you can temporarily set these Render environment variables to create the initial clinic, doctor account, and today's morning/evening sessions:

| Variable | Value |
| --- | --- |
| `APP_BOOTSTRAP_ENABLED` | `true` |
| `APP_BOOTSTRAP_CLINIC_NAME` | Your clinic's display name |
| `APP_BOOTSTRAP_CLINIC_SLUG` | The slug used by the frontend, such as `demo-dental` |
| `APP_BOOTSTRAP_DOCTOR_NAME` | Doctor's display name |
| `APP_BOOTSTRAP_DOCTOR_EMAIL` | Doctor's login email |
| `APP_BOOTSTRAP_DOCTOR_PASSWORD` | A unique password of at least 12 characters |

The bootstrap runs transactionally and only creates data when the `clinic` table is empty. It creates today's sessions in `Asia/Kolkata` time: morning 09:00–13:00 and evening 17:00–21:00, each with 20 appointments and 15-minute intervals. After the first successful startup, set `APP_BOOTSTRAP_ENABLED` to `false` or remove it. Create future sessions through the authenticated `POST /api/staff/sessions` endpoint.

## Staff authentication and sessions

Staff can sign in with `POST /api/auth/login` using an email address and password:

```json
{
  "email": "doctor@example.com",
  // doctor@demo-dental.local
  "password": "your-password"
  // 1234
}
```

The response contains the same Bearer JWT in both `accessToken` and `token` fields for dashboard compatibility. It also contains `role`, `doctorName` (the doctor's full name, or null for a super-admin), `clinicId`, `clinicName`, `clinicSlug`, `planExpired`, and `daysLeft`. Use `clinicSlug` in the clinic-specific URLs below. A suspended or expired clinic, or a plan expiry date before today in Asia/Kolkata, sets `planExpired` to true; `daysLeft` is signed and is null when no expiry date is set. The clinic fields are null for a super-admin. Send the JWT as `Authorization: Bearer <token>` when calling `/api/staff/**`. Tokens include the staff ID, clinic ID, and role and expire after `JWT_EXPIRATION_SECONDS` (one hour by default). Staff booking and session queries use the clinic ID in the verified token.

All staff passwords must be stored as BCrypt hashes. The development seed account is configured by `DEMO_DOCTOR_EMAIL` and `DEMO_DOCTOR_PASSWORD`.

Create a session with `POST /api/staff/sessions` using `type`, `date`, `startTime`, `endTime`, `maxAppointments`, `avgMinutes`, and ISO-8601 `bookingOpensAt`. The authenticated active doctor is assigned to the session. Update those scheduling fields (excluding `type` and `date`) with `PATCH /api/staff/sessions`, including the session `id`. Change booking status with `PATCH /api/staff/sessions/{id}/status` and an `action` of `Open`, `Pause`, or `Close`.

The same scheduling fields can also be updated with `PUT /api/clinics/{slug}/sessions/{type}`, including the session `id`. If the body includes `type`, it must match the URL. The session ID, clinic slug, and type must all belong to the authenticated staff member's clinic. Both update endpoints apply only supplied fields; times are local to the clinic.

Create an online booking with `POST /api/public/bookings` using `sessionId`, `patientName`, `phone`, and optional `address`. Booking details returned in the staff queue include the patient's `address`.

Morning-session online booking closes automatically at 12:00 noon India time. To reopen today's morning session, send an authenticated `PATCH /api/clinics/{slug}/sessions/MORNING/status` with `{"action":"Open"}` (or use the staff session ID status endpoint). This override lasts for the session date; `Pause` or `Close` cancels it. Reopening makes booking available immediately, subject to available slots. Evening availability continues to follow its configured booking status.

Get a session's ordered bookings with `GET /api/staff/sessions/{id}/queue`. Advance the queue with `POST /api/staff/queue/call-next` and a JSON `sessionId`; the current serving booking is completed and the next booked booking starts. When there is no next booking, the response sets `queueEmpty` to `true`. Call a specific booked or called token with `POST /api/staff/queue/call/{bookingId}`; it moves to `SERVING` and any current serving token becomes `DONE`.

For today's session by clinic slug and session type, call the next patient with `POST /api/clinics/{slug}/sessions/{type}/call-next` (for example, `/api/clinics/demo-dental/sessions/EVENING/call-next`). This secured endpoint requires a staff Bearer token and returns the updated ordered `queue` along with the completed and serving bookings.

Alternatively, call a selected patient directly with `PATCH /api/clinics/{slug}/bookings/{bookingId}/status`. The selected booked or called patient becomes `SERVING`, and any currently serving patient in that session becomes `DONE`.

Skip a booked, called, or serving token with `POST /api/staff/queue/{bookingId}/skip`; it increments `skipCount` and advances to the next booked token when no other token is currently serving. Requeue a skipped or no-show token with `POST /api/staff/queue/{bookingId}/requeue`; it returns to `BOOKED` without changing `tokenNo` and is placed immediately after the serving token (or at the end if no token is serving). Mark an unserved token as a no-show with `POST /api/staff/queue/{bookingId}/no-show`. Add a walk-in with `POST /api/staff/bookings/walk-in` and `sessionId`, `patientName`, `phone`, and optional `address`; walk-ins are appended to that session's queue.

Staff queue changes are recorded in the clinic-scoped audit log with staff ID, token number, action, and before/after status. Fetch it with `GET /api/staff/audit-log`. Undo the most recent audited action for a booking with `POST /api/staff/queue/undo` and JSON `{"bookingId":"<booking UUID>"}`. Undo is rejected if the booking has changed since that event or that event has already been undone.

Queue actions that affect more than one booking (such as advancing or skipping into the next token) are audited as one operation and are reverted together by undo. An undone walk-in is retained as a cancelled booking so its audit history and token number remain intact.

Set `JWT_SECRET` to a private Base64-encoded key of at least 256 bits. Only the `dev` profile supplies a development default; other profiles require an explicit key. `/api/public/**` remains accessible without authentication.

## Public clinic, settings, and administration APIs

The public clinic profile and booking endpoints do not require a login:

- `GET /api/public/clinics/{slug}` returns clinic name/logo/contact details, today's `bookingAvailable`, a `message` explaining unavailability, the next eligible opening time today (or `null`), and the configured morning/evening shift times.
- `GET /api/public/clinics/{slug}/sessions` returns today's sessions for that clinic.
- `POST /api/public/clinics/{slug}/appointments` accepts the same JSON as `POST /api/public/bookings` (`sessionId`, `patientName`, `phone`, and optional `address`) and returns the same booking response. The slug is checked against the selected session's clinic. When today's profile says booking is unavailable, both POST routes return 403 with the same message, even for a future session.

Both public booking POST routes share a rolling limit of five requests per minute per remote IP, including invalid or rejected requests. Further requests return 429. Limits are stored in PostgreSQL and shared across app instances; expired entries are periodically removed. The application uses the direct remote address and does not trust forwarded IP headers, so a reverse proxy must be configured to expose the actual client address through a trusted server configuration if per-client limiting is needed behind it.

The legacy public booking and booking-status routes remain accessible using a session or booking UUID without a login. Treat those UUIDs as bearer capabilities: anyone who has one can use the corresponding public operation.
When using a session type (`MORNING` or `EVENING`) instead of a UUID, use the clinic-specific appointments route above; the legacy `/api/public/bookings` route resolves session types against the configured default clinic.

Clinic staff can read `GET /api/clinic/settings`; only doctors can replace settings with `PUT /api/clinic/settings`. The JSON contains `morningStart`, `morningEnd`, `eveningStart`, `eveningEnd`, `maxPerShift`, `avgMinutesPerPatient`, `bookingOpenTime`, and `bookingEnabled`. Times are local `HH:mm` values in Asia/Kolkata.

Super-admin users authenticate through the same `/api/auth/login` endpoint and receive `role: "SUPER_ADMIN"` in the response. Only that role can access `/api/admin/clinics` to list/create clinics and update clinic status or plan. The clinic list includes `messagingEnabled` and `appointmentsThisMonth`. New clinic slugs must be unique and contain only lowercase letters, digits, and hyphens. A newly created clinic gets the default booking settings and a doctor account whose temporary password is the submitted `tempPassword`, in the same transaction.

Today's morning and evening sessions are created on demand when the public clinic profile or sessions are requested, or a booking is attempted. Each missing session uses that clinic's current settings and its first active doctor (ordered by name and ID). Existing sessions are never overwritten, so a paused or closed session stays that way. Settings changes apply to sessions created afterward. If there is no active doctor, missing sessions cannot be created. The clinic's booking-enabled flag, plan and status still control public availability, and the noon morning cutoff still applies.

Clinic creation accepts optional `address` (up to 500 characters) and `phone` (up to 30 characters). Admin clinic responses include the clinic's `address` and `phone` (both may be null), and a `doctors` array with each doctor's `id`, `name`, `email`, and `active` status. To change a doctor's login email or set a new password, send `PATCH /api/admin/clinics/{clinicId}/doctors/{doctorId}` with JSON containing `email`, `password`, or both. Email addresses must be unique across staff accounts; passwords must be nonblank and at most 72 UTF-8 bytes. Passwords are stored as BCrypt hashes and are never returned. Existing tokens remain valid until they expire after a password or email change.

When running with the `prod` Spring profile, initial clinic/doctor settings may be supplied with `app.bootstrap.clinic-name`, `app.bootstrap.clinic-slug`, `app.bootstrap.doctor-name`, `app.bootstrap.doctor-email`, and `app.bootstrap.doctor-password`. Configure `app.bootstrap.super-admin-email` and `app.bootstrap.super-admin-password` together to provision a super-admin account; `app.bootstrap.super-admin-name` is optional. Passwords are stored as BCrypt hashes.

Migration V7 backfills booking clinic IDs from their sessions and audit clinic IDs from the referenced booking or actor. It fails instead of assigning an unknown tenant if an audit row cannot be resolved, or if an existing session references a doctor from another clinic. Resolve such data before retrying the migration.

Tenant isolation is enforced by the application services, not PostgreSQL row-level security. Generic JPA repository methods remain available and must not be used for tenant data without an ownership check.

To run the tenant-isolation integration tests, set `TENANT_TEST_DB_URL` and `TENANT_TEST_DB_USER` to a dedicated empty PostgreSQL database and run `./mvnw -Dtest=TenantIsolationPostgresTest test`. The test applies Flyway migrations to that database.
