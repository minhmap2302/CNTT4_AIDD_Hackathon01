# Specification – PawCare Clinic (Hackathon 01, Đề số 01)

## 0. System Baseline

| Item | Value |
|---|---|
| System date (TODAY) | `2026-12-20` (from env `PAWCARE_TODAY`, default unchanged) |
| Backend URL | `http://localhost:8080` |
| Frontend URL | `http://localhost:5173` |
| Database | `pawcare_db` on MySQL 8 |

### Seed data (9 stays from `database/init.sql`, DO NOT MODIFY)

| ID | Pet | Type | CheckIn | Nights | TotalPrice | Status |
|---|---|---|---|---|---|---|
| 1 | Milo | SMALL | 2026-12-25 | 2 | 400,000 | BOOKED |
| 2 | Bong | SMALL | 2026-12-22 | 3 | 600,000 | BOOKED |
| 3 | Lucky | LARGE | 2026-12-20 | 2 | 500,000 | BOOKED |
| 4 | Kiki | SMALL | 2026-12-28 | 1 | 200,000 | CANCELLED |
| 5 | Max | LARGE | 2026-12-15 | 2 | 500,000 | COMPLETED |
| 6 | Su | SMALL | 2026-12-26 | 1 | 200,000 | BOOKED |
| 7 | Bi | SMALL | 2026-12-26 | 1 | 200,000 | BOOKED |
| 8 | Na | SMALL | 2026-12-26 | 1 | 200,000 | BOOKED |
| 9 | Xoai | SMALL | 2026-12-26 | 1 | 200,000 | BOOKED |

> Stays 6–9: 4 BOOKED SMALL on 2026-12-26 → capacity FULL for SMALL on that date.

---

## 1. Database Schema

### Table `stays` (extended from init.sql as needed via JPA `ddl-auto=update`)

| Column | Type | Notes |
|---|---|---|
| `id` | BIGINT PK AUTO_INCREMENT | |
| `pet_name` | VARCHAR(100) NOT NULL | |
| `owner_name` | VARCHAR(100) NOT NULL | |
| `kennel_type` | VARCHAR(10) NOT NULL | `SMALL` or `LARGE` |
| `check_in_date` | DATE NOT NULL | |
| `nights` | INT NOT NULL | 1–30 |
| `total_price` | INT NOT NULL | computed by backend |
| `status` | VARCHAR(20) NOT NULL | `BOOKED` / `CANCELLED` / `COMPLETED` |
| `reschedule_count` | INT NOT NULL DEFAULT 0 | added for Problem 2 |
| `total_fee` | INT NOT NULL DEFAULT 0 | cumulative reschedule fees |
| `discount` | INT NOT NULL DEFAULT 0 | added for Problem 3 |
| `final_amount` | INT | null until COMPLETED |

### Table `reschedule_logs` (new, for Problem 2)

| Column | Type | Notes |
|---|---|---|
| `id` | BIGINT PK AUTO_INCREMENT | |
| `stay_id` | BIGINT NOT NULL FK→stays.id | |
| `old_date` | DATE NOT NULL | |
| `new_date` | DATE NOT NULL | |
| `days_in_advance` | INT NOT NULL | days between TODAY and old check-in date |
| `fee` | INT NOT NULL | fee charged for this reschedule event |
| `rescheduled_at` | DATETIME NOT NULL | timestamp of when the reschedule was performed |

---

## 2. Problem 1 – Core Stay Management

### 2.1 List & Filter Stays

**Endpoint:** `GET /api/stays`  
**Query params (all optional):**
- `petName` – partial match, case-insensitive, trim whitespace from both ends.
- `status` – exact match, one of `BOOKED` / `CANCELLED` / `COMPLETED`.

**Success:** `200` – JSON array sorted ascending by `id`.  
**Error cases:**
- `status` supplied but not in the three valid values → `400 { "error": "..." }`.

**Edge cases:**
- `petName=" milo "` → trims to `milo` → matches "Milo" (case-insensitive LIKE `%milo%`).
- Both params absent → return all 9 rows.
- `petName` only → filter by name only.
- `status` only → filter by status only.
- Both params → AND condition.

### 2.2 Create Stay

**Endpoint:** `POST /api/stays`  
**Request body (JSON):**
```json
{
  "petName": "string, required, non-empty after trim",
  "ownerName": "string, required, non-empty after trim",
  "kennelType": "SMALL | LARGE",
  "checkInDate": "YYYY-MM-DD",
  "nights": "integer 1–30"
}
```

**Validation (→ 400 if violated):**
1. `petName` / `ownerName`: must not be null or blank after trim.
2. `kennelType`: must be exactly `SMALL` or `LARGE`.
3. `checkInDate`: must match `YYYY-MM-DD` regex AND be a calendar-valid date
   (e.g., `2026-02-31` is rejected). Must not be before TODAY (`2026-12-20`).
4. `nights`: must be an integer in `[1, 30]`.

**Capacity check (→ 409 if violated):**  
Count rows where `status = 'BOOKED'` AND `check_in_date = checkInDate`
AND `kennel_type = kennelType`. If count ≥ 4, reject.  
SMALL and LARGE capacities are **independent** (each has its own limit of 4).

**On success:**
- `totalPrice = pricePerNight × nights` (SMALL=200,000; LARGE=250,000).
- `status = BOOKED`, `rescheduleCount = 0`, `totalFee = 0`.
- Save to MySQL.
- Return `201` with the created stay object.

**Edge cases:**
- `2026-12-26` SMALL → 4 already BOOKED → 409.
- `2026-12-26` LARGE → 0 BOOKED → allowed (201).
- `2026-12-19` (< TODAY) → 400.
- `2026-12-20` (= TODAY) → allowed.
- `nights = 0` → 400; `nights = 31` → 400.
- `2026-02-31` → invalid date → 400.

### 2.3 Cancel Stay

**Endpoint:** `PATCH /api/stays/{id}/cancel`  
**Path param:** `id` – the stay ID.

**Rules:**
- Stay not found → `404`.
- Status is `CANCELLED` or `COMPLETED` → `409`.
- Status is `BOOKED` → set `status = CANCELLED`, save, return `200` with updated stay.
- Row is NEVER deleted from MySQL.

**Edge cases:**
- Cancel already-CANCELLED stay → 409.
- Cancel COMPLETED stay → 409.
- Cancel non-existent ID (e.g., 999) → 404.

---

## 3. Problem 2 – Reschedule with Fee & History

### 3.1 Reschedule Stay

**Endpoint:** `PATCH /api/stays/{id}/reschedule`  
**Request body:**
```json
{ "newCheckInDate": "YYYY-MM-DD" }
```

**Validation (→ 400 if violated):**
1. `newCheckInDate` must be a valid `YYYY-MM-DD` calendar date.
2. Must not be before TODAY.
3. Must differ from current `checkInDate`.

**Business rules (→ 409 if violated):**
1. Stay status must be `BOOKED` (CANCELLED/COMPLETED → 409).
2. `rescheduleCount` must be < 2 (≥ 2 means max reached → 409).
3. Capacity on `newCheckInDate` for the same `kennelType` must be < 4 (BOOKED count).
4. If TODAY > current `checkInDate` (past check-in) → 409 (cannot reschedule past stays).

**Fee calculation** (based on `daysInAdvance = newCheckInDate_old_checkIn - TODAY`):
> `daysInAdvance = DAYS.between(TODAY, stay.checkInDate)`  ← days from TODAY to the **old** check-in date.

| daysInAdvance | Fee |
|---|---|
| ≥ 3 | 0 |
| 1 or 2 | `round(totalPrice × 0.15)` |
| 0 (same day) | `round(totalPrice × 0.30)` |
| < 0 (past) | Reject 409 |

**On success:**
- Update `checkInDate` to `newCheckInDate`.
- Increment `rescheduleCount` by 1.
- Add `fee` to `totalFee`.
- Insert a row into `reschedule_logs`.
- Return `200` with:
  ```json
  {
    "stay": { ...updated stay object... },
    "fee": 90000,
    "history": [ ...all reschedule_logs for this stay, ordered by rescheduled_at asc... ]
  }
  ```

**Edge cases:**
- 1st reschedule on stay #1 (checkIn 2026-12-25, TODAY 2026-12-20): daysInAdvance=5 → fee=0.
- 1st reschedule on stay #2 (checkIn 2026-12-22, TODAY 2026-12-20): daysInAdvance=2 → fee=15%×600000=90000.
- 1st reschedule on stay #3 (checkIn 2026-12-20, TODAY 2026-12-20): daysInAdvance=0 → fee=30%×500000=150000.
- Reschedule to full date → 409.
- 3rd reschedule attempt → 409.
- Reschedule CANCELLED → 409.

### 3.2 Get Reschedule History

**Endpoint:** `GET /api/stays/{id}/history`  
Returns all `reschedule_logs` for the stay, ordered ascending by `rescheduled_at`.  
Stay not found → 404.

---

## 4. Problem 3 – Complete Stay & Daily Report

### 4.1 Complete Stay

**Endpoint:** `PATCH /api/stays/{id}/complete`  
**Request body (optional field):**
```json
{ "loyaltyCode": "PAW10" }
```
(omitting `loyaltyCode` or passing `null`/empty → no discount)

**Rules:**
- Stay not found → 404.
- Status is `CANCELLED` or `COMPLETED` → 409.
- After COMPLETED: cancel and reschedule both rejected with 409.

**Loyalty code `PAW10`:**
- Valid only when `nights ≥ 2`.
- If `nights < 2` and `PAW10` is provided → 400.
- If any other non-empty string is provided → 400.
- Discount = `min(round(totalPrice × 0.10), 100000)`.
- No code or empty string → `discount = 0`.

**finalAmount formula:** `totalPrice + totalFee - discount`

**On success:**
- Set `status = COMPLETED`.
- Save `discount` and `finalAmount`.
- Return `200` with updated stay.

**Edge cases:**
- Stay #1 (400,000, 2 nights): PAW10 → discount=40,000; finalAmount=400,000+0−40,000=360,000.
- Stay #2 (600,000, 3 nights): PAW10 → discount=60,000; finalAmount=600,000+0−60,000=540,000.
  (If rescheduled first with fee 90,000: finalAmount=600,000+90,000−60,000=630,000.)
- Stay with totalPrice=1,200,000: PAW10 → 10%=120,000 → capped at 100,000.
- PAW10 on a 1-night stay → 400.
- Code "SAVE20" → 400.

### 4.2 Daily Report

**Endpoint:** `GET /api/report?date=YYYY-MM-DD`

**Validation:**
- `date` param missing → 400.
- `date` not a valid calendar date → 400.

**Response `200`:**
```json
{
  "date": "2026-12-26",
  "capacity": {
    "small": { "used": 4, "available": 0, "total": 4 },
    "large": { "used": 0, "available": 4, "total": 4 }
  },
  "revenue": {
    "completedCount": 0,
    "totalBaseRevenue": 0,
    "totalRescheduleFee": 0,
    "totalDiscount": 0,
    "totalFinalAmount": 0
  }
}
```

**Capacity:** Count `BOOKED` stays where `check_in_date = date`, grouped by `kennel_type`.  
**Revenue:** Aggregate over `COMPLETED` stays where `check_in_date = date`.

---

## 5. Problem 4 – Agent Diff Review (analysis only, no code changes)

The file `sample-agent.diff` contains 3 bugs to be identified and recorded in
`submission.md`. **No code changes are made** to implement or fix these bugs as
part of this exam — the analysis is documentary only.

**Bug 1 – Status guard removed from `cancelStay`**  
Location: `StayService.java`, lines 86–90 (the `-` block in the diff).  
The diff removes the status check:
```java
-    if (stay.getStatus() != StayStatus.BOOKED) {
-      throw new ApiException(HttpStatus.CONFLICT, "Only BOOKED stays can be cancelled");
-    }
```
Consequence: Any stay — CANCELLED or COMPLETED — can be cancelled again, corrupting
data integrity and violating business rules.  
Fix: Restore the guard block before `stay.setStatus(StayStatus.CANCELLED)`.

**Bug 2 – Capacity check ignores `kennelType`**  
Location: `rescheduleStay`, the capacity query:
```java
long usedCapacity = stayRepository.countByCheckInDateAndStatus(newDate, StayStatus.BOOKED);
```
This counts ALL kennel types together (SMALL + LARGE combined), not separately.
Consequence: A day with 4 LARGE bookings would block new SMALL bookings, and vice
versa, even though the spec requires each type to have its own limit of 4.  
Fix: Add `kennelType` to the query:
`stayRepository.countByCheckInDateAndKennelTypeAndStatus(newDate, stay.getKennelType(), StayStatus.BOOKED)`

**Bug 3 – `daysBefore` computed from wrong direction (old → new instead of TODAY → old)**  
Location: `rescheduleStay`:
```java
long daysBefore = ChronoUnit.DAYS.between(stay.getCheckInDate(), newDate);
```
This computes the difference between the **old** check-in date and the **new** date,
not between TODAY and the old check-in date. The result can be negative when the
new date is before the old date, and always produces a wrong fee tier.  
Consequence: Fee calculations are incorrect in every case; the "past check-in"
rejection also never fires correctly.  
Fix: `long daysBefore = ChronoUnit.DAYS.between(today, stay.getCheckInDate());`
where `today` is the system date (`PAWCARE_TODAY`), and reject with 409 if
`daysBefore < 0`.

---

## 6. Out of Scope (will NOT be implemented)

- Authentication / authorization (no login, no JWT).
- Pagination of the stays list.
- Email or push notifications.
- File upload / image management.
- Any endpoint or feature not described in Problems 1–3 above.
- Modifying `database/init.sql` or `sample-agent.diff`.
- Exposing any secrets or `.env` values.
