# Backend architecture

The backend follows one path from HTTP request to database. `security` authenticates the request, `controller` validates HTTP input and passes the signed-in user ID, `service` applies permissions and business rules, and `repository` reads or writes `model/entity`. Controllers return `dto/response` objects. Services map ordinary entity reads to these DTOs, keeping fields such as password hashes, stored CV text and expected answers inside the backend.

The earlier `model` package also held `Account`, `CourseJob`, `PracticeAttempt` and `PracticeQuestion`. Accounts, generation jobs, attempts and questions now use their entities inside the backend. `dto/response/CourseJob` is the existing public job response. Aggregates and batch reads still use small projections where the database can count, group, page or select fewer fields. [Persistence and query inventory](persistence.md)

## AI and other internal types

| Type | Purpose |
| --- | --- |
| `CourseInput` | Snapshot of the interview preferences and CV text read from the claimed job before provider calls. |
| `ChapterOutline` | Parsed title and topics for one chapter before full generation. |
| `GeneratedCourse`, `GeneratedChapter`, `GeneratedQuestion` | Provider content before validation and conversion to persistent entities. |
| `AnswerGrade` | Score and feedback from AI grading or local scoring, applied by the practice service. |
| `AccountPrincipal`, `JwtService.TokenClaims` | The request identity with current authorities, and the two validated identity values read from a JWT. |

AI models live with the clients and generator in `integration/ai`. CV extraction lives in `integration/document`. Worker code supplies the necessary text to provider clients without passing JPA entities to them. [Authentication flow](authentication.md)

## Authorization and transactions

JWT validation checks the signature, issuer, expiry, active account and credential version. `@PreAuthorize` checks the signed-in ID or administrative permission at service entry. Repository conditions check resource ownership. JavaFX sign-out clears memory. A copied token may remain usable until expiry or a credential change. [Authorization rules](authorization.md)

Course pairs, grades with XP, and quest rewards each commit in one transaction. Services lock the user row before changing shared state. Workers claim queued jobs with guarded updates and call AI outside transactions. Saving the result starts a short transaction and requires the database row to still be running. Flyway applies V10 and Hibernate validates the schema at startup. [Database upgrade](database-upgrade.md)

## Verification

- `mvn -B -ntp clean verify -Pui-tests` passed on H2 and disposable MySQL 8.4.13. Each run passed 45 backend and 15 desktop tests. Two live-provider tests and two optional packaged desktop tests were skipped in those runs.
- The packaged backend and JavaFX candidate, administrator and restart journeys passed with local Gemini and OpenRouter fixtures. The restart journey reopened the saved lesson, 1,290 XP and the saved goal after the backend restarted.
- A populated V9 MySQL database upgraded to V10. The SHA-256 checksum of the business-table dump and 12 sampled candidate API responses matched across the upgrade. A fresh MySQL database also applied V1–V10.
- Local Docker Compose configuration validated. The provider and deployment checks used local infrastructure.
