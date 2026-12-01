# Authorization

Spring Security loads roles and permissions from the existing RBAC tables for each valid JWT. `SUPER_ADMIN` becomes the `ROLE_SUPER_ADMIN` authority. Permissions such as `manage_users` keep their database names.

The HTTP filter permits health, registration, sign-in and public OpenAPI. Other routes require an authenticated account. Controllers get the caller's ID from `AccountPrincipal`. Protected service methods declare their own `@PreAuthorize` rule, which Spring checks before entering the method. [Spring Security method authorization](https://docs.spring.io/spring-security/reference/6.5/servlet/authorization/method-security.html)

| Operation | Service rule |
| --- | --- |
| Own account, dashboard, onboarding, generation, practice, profile, progress, goals and quests | `isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)` checks that the supplied ID matches the authenticated account. |
| Leaderboard | `isAuthenticated()` |
| Manage users, list roles and reset progress | `hasRole('SUPER_ADMIN') or hasAuthority('manage_users')` |
| Manage courses | `hasRole('SUPER_ADMIN') or hasAuthority('manage_courses')` |
| Read analytics | `hasRole('SUPER_ADMIN') or hasAuthority('view_analytics')` |

## Resource ownership

Course and chapter reads check the owner and course visibility. Navigation also checks that the chapter belongs to the selected course. Chapter listings and course review use a lightweight course existence check. Question reads and grading match the owner's visible course. Attempts are scoped to their owner, and explanations also require the attempt to match the question. Generation jobs and goals are queried by both ID and owner. Quest claim retries are scoped by user and request ID.

These checks stay in repository queries and service transactions. The same lookup can find a resource and enforce ownership, and writes still validate the resource under the existing account lock. A resource that is missing, archived where visibility is required, or outside the caller's scope still returns `404`.

## Administrative account changes

The permission annotation grants access to the operation. For edits and resets, the service locks the target account, reads its roles once and calls `AccountAuthorization.checkUserManagement`. A delegated administrator with `manage_users` can manage candidates and assign the `CANDIDATE` role. Staff changes and elevated assignments require `SUPER_ADMIN`. An administrator cannot suspend themselves or change their own role. User reads retain the same `manage_users` scope. Administrator self-deletion through the profile remains forbidden.

## Sign-in and workers

Registration and sign-in are public. Sign-in verifies credentials before returning account data or issuing a JWT. The protected `/me` account lookup uses the same self-service rule as other protected account operations. Scheduled generation and grading use their existing internal entry points without an HTTP principal. They retain ownership checks, account locks and guarded state transitions.

| HTTP status | Meaning |
| --- | --- |
| 401 | Authentication is missing or invalid. |
| 403 | The caller lacks the required permission or a contextual account rule blocks the operation. |
| 404 | The resource is unavailable in the caller's scope. |
| 400 | An otherwise permitted account edit attempted self-suspension or a self-role change. |
