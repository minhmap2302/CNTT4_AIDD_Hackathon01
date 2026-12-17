# Implementation Plan – PawCare Clinic (Hackathon 01)

## Phasing Overview

| Phase | Scope | Acceptance |
|---|---|---|
| **Phase 0** | Docs (AGENTS.md, specification.md, this file) | Reviewed and approved by student |
| **Phase 1** | Problem 1 – Core Stay Management | All P1 test cases pass; npm run build OK |
| **Phase 2** | Problem 2 – Reschedule + History | All P2 test cases pass |
| **Phase 3** | Problem 3 – Complete + Daily Report | All P3 test cases pass |
| **Phase 4** | Problem 4 – Diff analysis in submission.md | submission.md filled with 3 bugs |
| **Phase 5** | Final cleanup – build, git, submission.md | git status clean; build OK |

---

## Phase 0 – Documentation

### Files created
```
AGENTS.md                  ← project conventions for agent
docs/specification.md      ← full requirements, edge cases, out-of-scope
docs/implementation-plan.md ← this file
```

### Acceptance criteria
- [ ] All three files committed under `docs: define project rules and implementation plan`.
- [ ] No `.env`, no build artifacts staged.

---

## Phase 1 – Problem 1: Core Stay Management

### Backend files to create

```
src/main/java/com/pawcare/
  entity/StayStatus.java          ← enum BOOKED, CANCELLED, COMPLETED
  entity/Stay.java                ← JPA entity mapping stays table
  repository/StayRepository.java  ← JpaRepository + custom queries
  dto/CreateStayRequest.java      ← request body for POST /api/stays
  dto/StayResponse.java           ← (use entity directly or dedicated DTO)
  exception/ApiException.java     ← RuntimeException with HttpStatus + message
  exception/GlobalExceptionHandler.java ← @RestControllerAdvice
  service/StayService.java        ← business logic
  controller/StayController.java  ← REST endpoints
```

### Endpoints

| Method | Path | Description |
|---|---|---|
| GET | `/api/stays` | List/filter stays |
| POST | `/api/stays` | Create new stay |
| PATCH | `/api/stays/{id}/cancel` | Cancel a stay |

### Business logic checklist (P1)
- [x] Trim + case-insensitive LIKE for `petName` filter.
- [x] Reject `status` values outside `{BOOKED, CANCELLED, COMPLETED}` → 400.
- [x] Validate `petName`, `ownerName` non-blank.
- [x] Validate `kennelType` ∈ {SMALL, LARGE}.
- [x] Parse and validate `checkInDate` as strict `LocalDate`; reject calendar-invalid dates.
- [x] Reject `checkInDate` before TODAY.
- [x] Validate `nights` ∈ [1, 30].
- [x] Count BOOKED for same date + same kennelType; reject if ≥ 4 → 409.
- [x] Compute `totalPrice` server-side.
- [x] Save with `status=BOOKED`, return 201.
- [x] Cancel: 404 if not found; 409 if not BOOKED; set CANCELLED; return 200.

### Frontend changes (App.jsx)
- Load stays list on mount and after every mutation.
- Wire filter form: petName input + status select → `GET /api/stays?petName=&status=`.
- Wire create form → `POST /api/stays` → show 201 data or error banner.
- Add Cancel button per row (only enabled when status=BOOKED) → `PATCH /api/stays/{id}/cancel`.
- Display `totalFee` and `rescheduleCount` columns (already present in table header).

### Acceptance test cases (P1)

| # | Input | Expected |
|---|---|---|
| P1-01 | GET /api/stays (no filter) | 200, array of 9 rows, sorted by id |
| P1-02 | GET /api/stays?petName=%20milo%20 | 200, contains id=1 (Milo) |
| P1-03 | GET /api/stays?status=BOOKED | 200, only BOOKED rows |
| P1-04 | GET /api/stays?status=INVALID | 400 {"error":"..."} |
| P1-05 | POST small 2 nights 2026-12-24 | 201, totalPrice=400000 |
| P1-06 | POST large 3 nights 2026-12-24 | 201, totalPrice=750000 |
| P1-07 | POST checkInDate=2026-02-31 | 400 |
| P1-08 | POST checkInDate=2026-12-19 (< TODAY) | 400 |
| P1-09 | POST nights=0 | 400 |
| P1-10 | POST nights=31 | 400 |
| P1-11 | POST SMALL 2026-12-26 (4 already BOOKED) | 409 |
| P1-12 | POST LARGE 2026-12-26 (0 LARGE BOOKED) | 201 |
| P1-13 | PATCH /api/stays/1/cancel | 200, status=CANCELLED |
| P1-14 | PATCH /api/stays/1/cancel (already CANCELLED) | 409 |
| P1-15 | PATCH /api/stays/5/cancel (COMPLETED) | 409 |
| P1-16 | PATCH /api/stays/999/cancel | 404 |
| P1-17 | SELECT * FROM stays WHERE id=1 in MySQL | Row still exists |

### Git commit for P1
```
feat: implement core stay management
```
Files expected in diff:
- `pawcare-clinic/backend/src/main/java/com/pawcare/entity/*`
- `pawcare-clinic/backend/src/main/java/com/pawcare/repository/*`
- `pawcare-clinic/backend/src/main/java/com/pawcare/service/*`
- `pawcare-clinic/backend/src/main/java/com/pawcare/controller/StayController.java`
- `pawcare-clinic/backend/src/main/java/com/pawcare/dto/*`
- `pawcare-clinic/backend/src/main/java/com/pawcare/exception/*`
- `pawcare-clinic/frontend/src/App.jsx`
- `pawcare-clinic/submission.md` (P1 evidence section filled)

---

## Phase 2 – Problem 2: Reschedule + History

### Backend additions

```
entity/RescheduleLog.java          ← JPA entity for reschedule_logs table
repository/RescheduleLogRepository.java
dto/RescheduleRequest.java
dto/RescheduleResponse.java        ← {stay, fee, history}
service/StayService.java           ← add rescheduleStay(), getHistory()
controller/StayController.java     ← PATCH /api/stays/{id}/reschedule
                                      GET  /api/stays/{id}/history
```

### Endpoints

| Method | Path | Description |
|---|---|---|
| PATCH | `/api/stays/{id}/reschedule` | Reschedule a BOOKED stay |
| GET | `/api/stays/{id}/history` | Get reschedule history |

### Fee formula reminder
`daysInAdvance = DAYS.between(today, stay.getCheckInDate())`  
where `today` is loaded from `${pawcare.today}`.

### Acceptance test cases (P2)

| # | Input | Expected |
|---|---|---|
| P2-01 | Reschedule #1 (checkIn 25th) to 2026-12-28 | daysInAdvance=5, fee=0 |
| P2-02 | Reschedule #2 (checkIn 22nd) to 2026-12-25 | daysInAdvance=2, fee=90000 |
| P2-03 | Reschedule #3 (checkIn 20th=TODAY) to 2026-12-25 | daysInAdvance=0, fee=150000 |
| P2-04 | Reschedule same stay a 3rd time | 409 max reschedule |
| P2-05 | Reschedule CANCELLED stay | 409 |
| P2-06 | Reschedule to full date (SMALL 2026-12-26) | 409 |
| P2-07 | Reschedule to date before TODAY | 400 |
| P2-08 | Reschedule to same date as current | 400 |
| P2-09 | GET /api/stays/1/history after reschedule | array with 1 log entry |
| P2-10 | Reload page → history still visible | data persisted in MySQL |

### Git commit for P2
```
feat: implement reschedule with fee and history
```

---

## Phase 3 – Problem 3: Complete + Daily Report

### Backend additions

```
dto/CompleteRequest.java
dto/DailyReportResponse.java
service/StayService.java     ← add completeStay(), getDailyReport()
controller/StayController.java ← PATCH /api/stays/{id}/complete
                                  GET  /api/report?date=
```

### Columns added to `stays` (via JPA ddl-auto)
- `discount INT NOT NULL DEFAULT 0`
- `final_amount INT` (nullable until COMPLETED)

### Acceptance test cases (P3)

| # | Input | Expected |
|---|---|---|
| P3-01 | Complete #1 (400k, 2n) with PAW10 | discount=40000, finalAmount=360000 |
| P3-02 | Complete #2 (600k, 3n) with PAW10 | discount=60000, finalAmount=540000 (or +totalFee if rescheduled) |
| P3-03 | Complete with loyaltyCode="BAD" | 400 |
| P3-04 | Complete 1-night stay with PAW10 | 400 |
| P3-05 | Complete CANCELLED stay | 409 |
| P3-06 | Complete COMPLETED stay | 409 |
| P3-07 | Cancel/reschedule after COMPLETED | 409 |
| P3-08 | GET /api/report?date=2026-12-26 | small used=4, available=0; large used=0, available=4 |
| P3-09 | GET /api/report?date=2026-12-20 | large used=1 (Lucky BOOKED) |
| P3-10 | GET /api/report (no date) | 400 |
| P3-11 | GET /api/report?date=2026-13-01 | 400 |

### Git commit for P3
```
feat: implement complete stay and daily report
```

---

## Phase 4 – Diff Analysis (Problem 4)

No code changes. Fill the table in `submission.md` section 5 with the 3 bugs
already identified in `docs/specification.md` Section 5.

---

## Phase 5 – Final Cleanup

Steps:
1. Run `npm run build` in `frontend/` → must exit 0.
2. Run `git status` → must be clean (or only untracked non-sensitive files).
3. Run `git log --oneline` → must show ≥ 3 meaningful commits after the baseline.
4. Fill all evidence sections in `submission.md` with real output.
5. Final commit:
   ```
   docs: fill submission evidence and final cleanup
   ```

---

## Git Commit History Target

```
61a08ce  (baseline, do not modify)
<hash>   docs: define project rules and implementation plan
<hash>   feat: implement core stay management
<hash>   feat: implement reschedule with fee and history
<hash>   feat: implement complete stay and daily report
<hash>   docs: fill submission evidence and final cleanup
```

Minimum 3 commits beyond baseline (rule: ≥ 3 commits with clear progress).

---

## Notes on CORS and Proxy

- Backend `CorsConfig` already allows origin `http://localhost:5173` for `/api/**`
  with methods `GET, POST, PUT, DELETE, OPTIONS`.
- Vite proxy forwards all `/api/*` requests to `http://localhost:8080`.
- The `PATCH` method is **not** listed in `CorsConfig` → **must add `"PATCH"` to
  `allowedMethods`** before implementing cancel/reschedule/complete endpoints.

---

## Risk Register

| Risk | Mitigation |
|---|---|
| `ddl-auto=update` doesn't add new columns to existing table | Use `@Column(columnDefinition=...)` with NOT NULL + DEFAULT in entity, or run init.sql to drop/recreate |
| Calendar-invalid date parsing | Use `DateTimeFormatter.ofPattern("yyyy-MM-dd").withResolverStyle(STRICT)` |
| Capacity query counting wrong kennel type | Query must include `AND kennel_type = ?` |
| Fee tier computed from wrong date pair | Always compute `DAYS.between(today, oldCheckInDate)` |
| npm run build fails due to lint | Keep JSX simple; no unused imports |
