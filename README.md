# TableTennisApp (DB)

JavaFX + SQLite table tennis booking and result management app.

## Quick Features Implemented

- Schema migration safety for fresh and legacy DBs (`table_number`, `slot_day`, old booking columns).
- Atomic booking transaction (slot booking + credit deduction in one transaction).
- Weekly credit reset (once per week, Monday-based week key).
- Deterministic no-show lifecycle with one-time penalties + `penalty_logs`.
- Leaderboard ranking with tie-breakers (score, win rate, matches, ELO, name).
- Role-aware admin action (`runPenaltySweepAsAdmin`).
- Centralized booking/result validation.
- Random match organizer for eligible singles/doubles slots.
- ELO updates on result save.
- Player history view (matches + penalties).
- Referral support in signup flow.
- Live availability board with one-tap singles quick match (shows ELO and auto-books nearest free slot for both players).

## Prerequisites

- JDK 25 (or change `maven.compiler.source/target` in `pom.xml`)
- Maven 3.9+

## Run

```powershell
mvn clean javafx:run
```

## Test

```powershell
mvn test
```

## Notes

- Database path defaults to `tabletennis.db`.
- For tests, DB URL is overridden by JVM property `tt.db.url`.

