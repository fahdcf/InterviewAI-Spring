# Backend persistence

Spring Data JPA repositories work with entities under `model/entity`. Service methods map normal entity reads to REST DTOs. Flyway applies V1–V10 before Hibernate checks the schema with `ddl-auto=validate`.

## Relationships and transactions

- Users, roles and permissions use the two existing join tables. Authentication reads role and permission names for the current account.
- Choices point to questions, questions to chapters, and chapters to courses. These to-one associations are lazy. Practice reads fetch the chapter and course together with the question. A course stores an owner ID without a user foreign key. The admin listing uses a left join to handle legacy courses whose owners are missing.
- Onboarding preferences and CV text are separate tables keyed by the user. Generation jobs store the input snapshot. Attempt and quest claim keys combine user ID and request ID for safe retries. Flyway's foreign keys handle child deletions and nullable navigation or course links.
- Profile changes, navigation, onboarding, goals and quest state use the same pessimistic user lock as grading, generation saves and administrative writes. Managed account and goal updates use Hibernate dirty checking. Job claiming, stale grading checks and completion remain guarded database writes.
- Explicit flush and clear remain on attempt completion because local grading reads the updated attempt back in the same transaction. Course deletes clear managed data affected by database cascades. The course-job completion query flushes the saved course pair and navigation before marking the job successful.

## Explicit JPQL and HQL queries

Simple account and entity reads, queue lookups, ordered role reads, goal lookups and choice reads use built-in or derived methods. Each explicit query below either shapes a bounded read or performs a write that needs a single statement.

| Repository | Methods | Reason |
| --- | --- | --- |
| `AccountRepository` | `lockById`, `upgradePasswordHash` | Lock the user row and upgrade a hash only if it still matches the old value. |
| `AccountRepository` | `findRoles`, `findPermissions`, `findRolesForUsers`, `findAdminUsers`, `findAdminUser`, `countNewAccounts` | Read names without loading role graphs. Batch roles for an admin page, combine counts with paged account search, and group signups by date. |
| `CourseRepository` | `findAvailableCourses`, `findAvailableCourse`, `existsAvailableCourse`, `findAdminCourses`, `findAdminCourse` | Preserve owner and archive filters with nullable legacy statuses. Check availability without loading the course when only access matters. Admin views page and aggregate course data with a nullable owner. |
| `CourseRepository` | `completeIfReady`, `reopenCompleted`, `setCourseStatus`, `deleteByOwner`, `deleteCourse` | Check all chapters within the completion update, change status directly, or let the database cascade a deletion. |
| `ChapterRepository` | `findChapters`, `ownsChapter`, `countCompletedSince` | Return chapter counts in one query, check owner and visibility, and count completions within the date range. |
| `ChapterRepository` | `completeChapter`, `startChapter`, `resetProgress` | Preserve the first completion time, start only unstarted chapters, and reset a user's chapters in bulk. |
| `QuestionRepository` | `listQuestions`, `listCourseReview`, `findQuestion`, `countUpdatedSince` | Fetch owner-scoped questions with chapter and course together, and count questions updated after the quest reset. |
| `ChoiceRepository` | `findCourseChoices` | Read choice text for all questions in the course in one ordered query. |
| `PracticeRepository` | `latestAttempts`, `start`, `fail`, `recoverInterruptedAttempts`, `complete`, `deleteForUser` | Find latest attempts in bulk, guard transitions and grades, recover interrupted work and erase history in one statement. |
| `CourseJobRepository` | `start`, `saveProgress`, `succeed`, `stop`, `recoverInterruptedJobs` | Claim queued work once. Guard updates to running work and clear CV snapshots on success, failure or recovery. |
| `ProgressRepository` | `findRecentEvents`, `findTotalXp`, `averageXp`, `findActivityTimes`, `leaderboard`, `countDailyUsage` | Bound chart reads, select only dates for streaks, aggregate totals and usage, and page leaderboard results in the database. |
| `ProgressRepository`, `GoalRepository` | `resetXp`, `deleteForUser`, `resetProgress` | Reset or delete progress rows and goal baselines without loading them. |
| `OnboardingRepository`, `OnboardingCvRepository` | `find`, `countInterviewTypes`, `countLanguages`, `removeCv` | Return preferences and CV presence together without reading CV text, group analytics and delete the CV in one operation. |
| `FeedbackRepository` | `deleteByUserOrOwnedCourse`, `deleteForCourse` | Remove related feedback before deletion of the account or course. |

The leaderboard aggregate and onboarding join still return their public DTO directly. The remaining projections serve paged admin views, grouped counts and course-wide reads. [Spring Data query methods](https://docs.spring.io/spring-data/jpa/reference/jpa/query-methods.html)

## Five native statements

| Method | Reason |
| --- | --- |
| `OnboardingRepository.savePreferences` | MySQL upsert writes the preferences in one statement and preserves legacy columns such as the CV path. |
| `OnboardingCvRepository.saveCv` | MySQL upsert replaces or inserts the single CV row atomically. |
| `CourseJobRepository.queue` | `INSERT … SELECT` captures preferences and CV text in one statement with the existing job defaults. |
| `QuestionRepository.updateStatus` | The guarded update uses `CURRENT_TIMESTAMP(6)` so the daily quest can distinguish answers inside one second. |
| `QuestionRepository.resetProgress` | The bulk reset uses the original `CURRENT_TIMESTAMP` precision and scopes updates by course owner. |

Run `./mvnw clean verify` for H2. Set `TEST_DB_URL`, `TEST_DB_USER` and `TEST_DB_PASSWORD` for a disposable MySQL test schema. Use `-Pui-tests` for the JavaFX views. [Database upgrade](database-upgrade.md)
