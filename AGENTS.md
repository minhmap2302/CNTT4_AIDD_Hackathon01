# AGENTS.md – PawCare Clinic: Project Convention for AI Agent

## 1. Identity & Scope

This document defines binding rules for every AI-assisted coding session on the
`pawcare-clinic` project. The agent MUST follow all rules below before generating
any code, diff, or file operation.

---

## 2. Technology Constraints (non-negotiable)

| Item | Fixed value |
|---|---|
| Java version | 17 |
| Spring Boot | 3.3.5 (already declared in `build.gradle`) |
| Build tool | Gradle (Kotlin DSL **not** used – stick to Groovy `build.gradle`) |
| Database | MySQL 8 on port 3306, schema `pawcare_db` |
| Backend port | 8080 |
| Frontend | React 18 + Vite 5 (packages already in `package.json`) |
| Frontend port | 5173 |
| System date constant | `PAWCARE_TODAY` env var, default `2026-12-20` – **never change the default** |

**Do NOT** upgrade any dependency version. **Do NOT** add new dependencies beyond
what is already in `build.gradle` and `package.json` unless a dependency is
strictly required and no existing one covers the need.

---

## 3. File Safety Rules

| File / Path | Rule |
|---|---|
| `.env` | NEVER open, read, print, modify, or stage for commit |
| `sample-agent.diff` | NEVER modify |
| `database/init.sql` | NEVER modify (9 seed rows must remain unchanged) |
| `backend/build/`, `backend/.gradle/` | NEVER commit |
| `frontend/node_modules/`, `frontend/dist/` | NEVER commit |
| `*.log`, `.idea/`, `*.iml` | NEVER commit |

---

## 4. Code Conventions

### 4.1 Naming
- All new file names, class names, variable names, method names, and column names
  use **English** with meaningful words (no abbreviations like `s`, `sv`, `ctr`).
- Package root: `com.pawcare`
- Sub-packages: `entity`, `repository`, `service`, `controller`, `dto`, `exception`

### 4.2 Formatting
- Indentation: **2 spaces** for Java (matches existing starter files).
- Line length: max 120 chars.
- No wildcard imports (`import com.pawcare.*`).

### 4.3 Backend
- Entity class annotated with `@Entity`, `@Table`, using `@Column` with explicit
  `name` matching the `snake_case` MySQL column.
- Repository extends `JpaRepository`; custom JPQL/HQL preferred over native SQL.
- Service class annotated with `@Service`, `@Transactional` on write methods.
- Controller annotated with `@RestController`, `@RequestMapping("/api/...")`.
- All validation and business logic lives in the **Service** layer, not the
  Controller or Repository.
- A single `GlobalExceptionHandler` (`@RestControllerAdvice`) handles all
  `ApiException` instances and returns `{ "error": "..." }` JSON.
- HTTP status codes:
  - `200` – successful read/update
  - `201` – successful create
  - `400` – validation error (bad input, invalid date, out-of-range nights, etc.)
  - `404` – resource not found
  - `409` – business rule conflict (capacity full, wrong status, reschedule limit, etc.)
- Never throw raw `RuntimeException`; always use the project's `ApiException`.

### 4.4 Frontend (React)
- All API calls use the native `fetch` API (no axios – not in `package.json`).
- All API calls go through relative paths (`/api/...`), letting Vite proxy handle
  the port forwarding – no hardcoded `localhost:8080`.
- State is managed with React hooks (`useState`, `useEffect`) only – no Redux.
- Error messages from API are read from the response body field `error` and
  displayed in the existing `.banner.err` / `.banner.ok` elements.
- After every mutating operation (create, cancel, reschedule, complete), the stays
  list is re-fetched so the UI reflects the latest DB state.
- Do NOT remove or rename existing CSS classes in `styles.css`.

### 4.5 MySQL / JPA
- `ddl-auto=update` is already set; the agent may add new columns to the `stays`
  table or add new tables (e.g., `reschedule_logs`) by updating the Entity only –
  do NOT write raw `ALTER TABLE` or `CREATE TABLE` SQL outside of `init.sql`.
- Primary keys: `BIGINT AUTO_INCREMENT`, mapped as `Long` in Java.
- Enum types stored as `VARCHAR` in the DB; mapped with
  `@Enumerated(EnumType.STRING)`.
- Date columns mapped as `java.time.LocalDate`.

---

## 5. Business Logic Constants (must match the exam spec exactly)

| Constant | Value |
|---|---|
| `SMALL` price per night | 200,000 VND |
| `LARGE` price per night | 250,000 VND |
| Max BOOKED per kennel type per day | 4 |
| Max reschedule count per stay | 2 |
| Reschedule fee – ≥ 3 days advance | 0 VND |
| Reschedule fee – 1–2 days advance | 15% of `totalPrice` (rounded to int) |
| Reschedule fee – 0 days (same day) | 30% of `totalPrice` (rounded to int) |
| Reschedule fee – past check-in | Reject with 409 |
| Loyalty code `PAW10` | 10% discount on `totalPrice`, min 2 nights, cap 100,000 VND |
| `finalAmount` formula | `totalPrice + totalFee - discount` |
| Valid statuses | `BOOKED`, `CANCELLED`, `COMPLETED` |

---

## 6. What the Agent MUST NOT Do

1. Invent features beyond the four problems stated in the exam.
2. Delete data rows from the `stays` table (soft-state only: status update).
3. Fake test evidence – every output in `submission.md` must come from an actual
   running system.
4. Change the default `PAWCARE_TODAY` value.
5. Commit any secret, build artifact, or generated file listed in `.gitignore`.
6. Modify `sample-agent.diff`.
7. Modify `database/init.sql`.

---

## 7. Verification Checklist (agent runs before marking a problem done)

- [ ] `./gradlew bootRun` starts without error (or compilation succeeds).
- [ ] `GET /api/health` returns `{"ok":true,"today":"2026-12-20"}`.
- [ ] All acceptance criteria for the target problem pass via `curl` or browser.
- [ ] `npm run build` exits 0 with no errors in `frontend/`.
- [ ] `git status` shows no untracked sensitive files.
- [ ] `git diff --stat` covers only files within the stated scope.
