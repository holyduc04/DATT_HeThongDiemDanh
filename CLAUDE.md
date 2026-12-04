# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Reading code: query the knowledge graph, do not read files

This repo is indexed in the **codebase-memory** MCP server as project `D-DATN-DATT_HeThongDiemDanh`. **Explore and read source through the graph tools. Do not reach for `Read`, `Grep`, `Glob`, `cat`, or `findstr` as the first move** — a graph query answers a structural question in ~500 tokens where a grep sweep costs tens of thousands.

| Question | Call |
|---|---|
| Where is X defined? | `search_graph(label="Method", name_pattern=".*X.*")` |
| Read the source of X | `get_code_snippet(qualified_name="...")` |
| Who calls X? What does X call? | `trace_path(function_name="X", direction="both", depth=3)` |
| Orientation on a subsystem | `get_architecture(path="core-backend/src/main/java/com/attendance/service")` |
| Multi-hop or cross-cutting | `query_graph` (Cypher) |
| What did my own edits touch? | `detect_changes()` |
| Dead code | `search_graph(max_degree=0, exclude_entry_points=true)` |

Qualified names are rooted at the project name, e.g.
`D-DATN-DATT_HeThongDiemDanh.core-backend.src.main.java.com.attendance.service.AttendanceService.saveCheckOut`.

`trace_path` needs an exact name — resolve it with `search_graph` first. Results page at 50; check `has_more` and pass `offset`.

### Fallback to file reads — allowed only in these cases

State which case applies when you do it.

1. **Coverage gap.** `check_index_coverage` reports the path as `parse_partial`, `skipped`, or `not_indexed`. Call it once with every path you intend to cite. Known gaps as of the current index: `ai-face-service/Dockerfile` (L9–23), `core-backend/Dockerfile` (L15–25), and one line each in `admin_add_user.html` (138), `admin_manage_leaves.html` (7), `admin_manage_users.html` (93), `employee_dashboard.html` (270). `core-backend/src/main/java` has no recorded gap.
2. **Non-code or literal text the graph does not model:** `.env.example`, `docker-compose.yml`, `application.yml`, Markdown, and string literals — including the Vietnamese status values in the domain rules below.
3. **Editing.** `Edit`/`Write` require a prior `Read` of the target file. Read it at edit time, not during exploration.
4. **Negative or exhaustive claims** ("nothing else calls this", "this is the only caller"). Run `check_index_coverage` over the scope, then grep to confirm. The graph signal is best-effort and never proves absence.

`.cbmignore` keeps `ai-face-service/.venv/` (1927 git-tracked files) and `core-backend/target/` out of the graph — do not remove those entries. Re-run `index_repository` after a batch of edits or the graph goes stale.

## Overview

Smart attendance & payroll system ("Hệ Thống Chấm Công"). Two deployable services:

- `core-backend/` — Spring Boot 3.5.16 / Java 25 LTS. All business logic, REST API, JWT auth, WebSocket, scheduling, Excel export, **and the entire frontend** (static HTML/vanilla JS served from `src/main/resources/static/`). Port 8080.
- `ai-face-service/` — Flask + `face_recognition` (dlib). Stateless; only extracts and compares 128-D face encodings. Port 5000.

MySQL 8 is the only datastore. Cloudinary holds all uploaded images. `README.md` is authoritative for feature descriptions and is written in Vietnamese.

## Commands

```bash
# Full stack (uses host MySQL on 3306)
docker compose up --build
docker compose --profile docker-db up --build   # also start a MySQL container

# Backend only
cd core-backend && mvn spring-boot:run
mvn package                                     # build jar
mvn package -DskipTests

# AI service only
cd ai-face-service && python -m venv .venv && .venv\Scripts\activate
pip install -r requirements.txt && python app.py
```

There is **no `src/test/` directory and no test dependency in `pom.xml`** — the project has zero automated tests. Verification is manual: log in at `http://localhost:8080/login.html`; AI health check is `GET http://localhost:5000/`.

`cp .env.example .env` before Docker runs. `dlib` (via `face_recognition`) needs CMake / Visual C++ Build Tools when installed outside Docker.

## Request flow

Face check-in ([CheckInController.java:47](core-backend/src/main/java/com/attendance/controller/CheckInController.java#L47)) is the canonical path and shows the layering every feature follows:

1. `LocationService.validateGps(payload, ...)` — GPS geofence, rejected before anything else.
2. `AuthenticatedUserService.getCurrentUser()` — resolves the `User` entity. The Spring Security principal is a bare `Long` user id (set by `JwtAuthenticationFilter`), **not** a `UserDetails`. Never inject `UserDetails`; always go through this service.
3. `FaceAiClient.verifyFace(imageBase64, knownEncoding)` — POSTs to the Flask service with an `X-API-Key` header. `User.faceEncoding` is stored as a **JSON string of 128 doubles** in a TEXT column and is deserialized with Jackson at every call site.
4. `FileStorageService.saveSnapshot(...)` — uploads to Cloudinary, returns a `secure_url` persisted into `Attendance.snapshotPath`.
5. `AttendanceService` computes status and persists.

`FaceAiClient.verifyFace` and `FileStorageService` **swallow exceptions and return `false` / `null`** rather than propagating. A null snapshot URL or a false match may mean "AI service is down", not "wrong face".

## Domain rules that are easy to get wrong

**Status strings are untyped and bilingual.** `Attendance.status` is a plain `String` mixing English constants (`ON_TIME`, `LATE`, `EARLY_LEAVE`, `LATE_AND_EARLY_LEAVE`, `OUT_TIME`) with Vietnamese ones (`VẮNG MẶT`, `QUÊN CHECK-OUT`, `CÓ PHÉP`, `LÀM TỪ XA`, `CHỜ DUYỆT TỪ XA`, `TỪ CHỐI`). Some comparison sites also accept legacy variants (`ĐÚNG GIỜ`, `ĐI MUỘN`, `REMOTE`, `NGHI_PHEP`). When adding a status, grep for **all** existing spellings — `ReportService` matches with `status.contains(...)` across several of them.

**Shifts resolve per-day, not per-user.** Always use `AttendanceService.getEffectiveShift(user, date)`: a `UserShiftSchedule` row for that exact date overrides `user.shift`. Falls back to 08:00–17:00 when both are null.

**Overnight shifts** are detected as `shiftEnd.isBefore(shiftStart)` and take a completely separate branch in check-in status, check-out status, and minute calculation. Any change to shift-time logic must handle both branches.

**Worked minutes** (`Attendance.totalHours` — despite the name, the column stores **minutes**) are clamped to the shift window, then **60 minutes are subtracted for lunch whenever the total is ≥ 240**. An approved OT request for that day (`leaveRequestRepository.countApprovedOT`) lifts the end-of-shift cap.

**Payroll** ([ReportService.java:64-111](core-backend/src/main/java/com/attendance/service/ReportService.java#L64-L111)): `dailyRate = baseSalary / standardDays`, penalty is a hardcoded `50000` VND per late or early-leave day, final salary floored at 0. Standard days come from `WorkingDayService` (`attendance.working-days`, default Mon–Sat).

**The nightly close** (`AttendanceScheduler`, cron `attendance.scheduler.cron`, default 23:00) skips non-working days, skips `ROLE_ADMIN` and non-`ACTIVE` users, marks absences and missing check-outs, and emails offenders. It loads all users and all of today's attendances into memory and joins in-stream — keep it that way rather than querying per user.

## Auth & authorization

- Stateless JWT; the token carries id, role, status, and `mustChangePassword`.
- `JwtAuthenticationFilter` short-circuits with 401 if token status is `INACTIVE`, and with 403 on any `/api/v1/**` outside `/api/v1/auth/**` while `mustChangePassword` is true. A new endpoint is automatically behind that gate.
- Roles are authorities named exactly `ROLE_ADMIN`, `ROLE_MANAGER`, `ROLE_EMPLOYEE`. There is no `@PreAuthorize` anywhere — **all route authorization lives in the `SecurityConfig` matcher chain**, so adding an admin endpoint means adding a matcher there. Ordering matters: the specific `/api/v1/admin/dashboard/**` (admin+manager) rule must stay above the catch-all `/api/v1/admin/**` (admin-only).
- `anyRequest().permitAll()` — static HTML pages are public; the frontend enforces its own role gate from `localStorage`.

## Frontend conventions

Each page in `static/` is a self-contained HTML file with inline `<style>` and `<script>`; there is no build step, bundler, or framework. Pages read `jwt_token`, `user_role`, `user_name`, `user_id`, `must_change_password` from `localStorage` and send `Authorization: Bearer <token>` on `fetch`. Manager/admin approval screens subscribe to the STOMP topic `/topic/leaves` over SockJS at `/ws-attendance`. `sw.js` + `manifest.json` make it an installable PWA — bump the cache name in `sw.js` when changing cached assets.

## Configuration notes

- Config precedence: env var → `application.yml` default. `.env.example` documents every variable; `docker-compose.yml` passes them through.
- **Company GPS coordinates and the 100 m radius are hardcoded constants** in [LocationService.java:10-12](core-backend/src/main/java/com/attendance/service/LocationService.java#L10-L12), not configuration. Deploying elsewhere requires a code change.
- `HIBERNATE_DDL_AUTO=update` — the schema is generated from JPA entities and there are no migration files. Entity changes alter the live schema on next boot.
- `spring.servlet.multipart.max-file-size` (4 MB) and the AI service's `AI_SERVICE_MAX_IMAGE_BYTES` (4 MB) must be raised together.
- `TZ=Asia/Ho_Chi_Minh` is set in both the JDBC URL and the containers; all date logic uses server-local `LocalDate.now()`.
- `FileStorageService` is Cloudinary-only despite the README mentioning local storage; without `CLOUDINARY_URL` every upload silently returns null.

## Known inconsistencies

- README previously said Java 17; the POM and backend Dockerfile now use **Java 25 LTS**.
- `docker-compose.yml` hardcodes a real-looking Cloudinary credential and an ngrok hostname as defaults for `CLOUDINARY_URL` / `ATTENDANCE_APP_BASE_URL`.
