# Authorization

## Rules inherited from session authentication

| Previous endpoint group | Existing rule | Contextual restrictions |
| --- | --- | --- |
| `/admin/users`, `/admin/users/{id}`, `/admin/users/roles`, user edits, XP reset, progress reset | Super administrator or `manage_users` | Limited administrators cannot manage staff or give elevated roles. Administrators cannot change their own role or suspend themselves. |
| `/admin/courses`, course details, status changes and deletion | Super administrator or `manage_courses` | Writes lock the owner row and keep dependent data consistent. |
| `/admin/overview` and `/admin/analytics` | Super administrator or `view_analytics` | Read-only aggregates. |
| Dashboard, onboarding, generation, practice, profile, progress, leaderboard, goals and quests | Any authenticated account | Controllers supply the signed-in ID. Candidate resource lookups match ownership in the database. Staff cannot delete their own accounts. |
| Health, login, registration and public OpenAPI | Public | Login verifies credentials and the active account flag. |

The old fallback for other `/admin/**` paths was super-administrator access. Each implemented administrative endpoint belongs to one of the three explicit groups above.

## How authorization works now

The database still stores accounts, roles and permissions in `users`, `roles`, `permissions`, `user_roles` and `role_permissions`. A role groups permissions. Spring Security represents each role and permission as a `GrantedAuthority`. For example, `SUPER_ADMIN` becomes `ROLE_SUPER_ADMIN` and `manage_courses` remains `manage_courses`. Use `hasRole('SUPER_ADMIN')` for the role and `hasAuthority('manage_courses')` for the permission.

`SecurityFilterChain` makes health, login, registration and OpenAPI public and requires authentication elsewhere. `@EnableMethodSecurity` enables `@PreAuthorize` checks when Spring invokes a protected service bean. The expression is evaluated before the service body or its transaction runs. [Spring Security method authorization](https://docs.spring.io/spring-security/reference/6.5/servlet/authorization/method-security.html)

| Spring service methods | `@PreAuthorize` expression |
| --- | --- |
| `AdminService.users`, `user`, `roles`, `editUser`, `reset` | `hasRole('SUPER_ADMIN') or hasAuthority('manage_users')` |
| `AdminService.courses`, `course`, `changeCourse`, `deleteCourse` | `hasRole('SUPER_ADMIN') or hasAuthority('manage_courses')` |
| `AdminService.overview` for both overview and analytics | `hasRole('SUPER_ADMIN') or hasAuthority('view_analytics')` |
| `DashboardService.load`, `listCourses`, `getCourse`, `listChapters`, `saveLocation` | `isAuthenticated() and principal.userId == #userId` |
| `OnboardingService.find`, `save` | `isAuthenticated() and principal.userId == #userId` |
| `CourseJobService.start`, `get`, `latest` | `isAuthenticated() and principal.userId == #userId` |
| `PracticeService.questions`, `courseReview`, `submit`, `attempt`, `explain` | `isAuthenticated() and principal.userId == #userId` |
| `ProfileService.rename`, `changePassword`, `deleteAccount` | `isAuthenticated() and principal.userId == #userId` |
| `ProgressService.summary`, `goals`, `addGoal`, `updateGoal`, `removeGoal` | `isAuthenticated() and principal.userId == #userId` |
| `ProgressService.leaderboard` | `isAuthenticated()` |
| `QuestService.list`, `claim` | `isAuthenticated() and principal.userId == #userId` |
| `TokenRevocationService.revoke` | `isAuthenticated() and authentication.details == #token` |

## Ownership and contextual rules

Controllers derive the user ID from the authenticated principal. Services also compare the ID parameter to the principal. For resource requests the service queries by both resource ID and owner, keeping courses, chapters, questions, attempts, jobs, goals and claim replays scoped to that account. An administrator's access to staff actions or privileged role assignment is checked inside `AdminService` against the actual signed-in actor. Account deletion retains the administrator restriction.

```mermaid
sequenceDiagram
    participant C as Controller
    participant P as Spring service proxy
    participant S as Service
    participant R as JPA repository
    C->>P: Call with authenticated identity
    alt Authenticated identity lacks the required permission
        P-->>C: Access denied (403)
    else Policy allows the call
        P->>S: Run the service method
        S->>R: Look up the resource for its owner
        R-->>S: Matching resource or empty result
        S-->>C: Result or resource unavailable (404)
    end
```

| Status | Meaning |
| --- | --- |
| 401 | Credentials are missing, invalid, expired or revoked. The desktop returns to sign-in on a protected request. |
| 403 | A signed-in account lacks permission or fails a contextual authorization rule. |
| 404 | The resource is absent or outside the signed-in account's scope. |

Spring checks annotations when a call enters the proxied bean. Calling a helper from within the same class stays inside the bean, so service entry points enforce the policy before helpers run. Any nested calls in dashboard and job services apply the same owner rule as the outer method. Administrator course writes share a private lookup with the protected read method. Administrative user writes obtain the actor from the security context.

The scheduler processes generation and grading without an HTTP principal. `SaveGeneratedCourses.save` and the package-level grading methods are trusted worker operations with no HTTP mapping. They retain account locks, ownership checks, guarded status transitions and transactions. Internal account lookup also supports registration, login and the JWT filter, while `/me` supplies the verified principal's ID.
