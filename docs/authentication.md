# JWT authentication

JavaFX sends username or email and password to `POST /api/v1/auth/login`. Spring Security's `AuthenticationManager` checks the stored password and the account's active flag. A successful login can upgrade an imported SHA-256 password hash to BCrypt.

The response contains `accessToken`, `tokenType` (`Bearer`), `expiresAt` (an ISO-8601 UTC timestamp) and the existing `account` object. Login responses use `Cache-Control: no-store`. Registration still returns account details and the user signs in separately. `GET /api/v1/me` still returns the current account. Upgrade the backend and desktop together because the login response and request credentials have changed.

```mermaid
sequenceDiagram
    participant D as JavaFX AuthApi
    participant C as AuthController
    participant M as AuthenticationManager
    participant A as AccountDetailsService
    participant J as JwtService
    D->>C: POST /api/v1/auth/login with credentials
    C->>M: Authenticate username or email
    M->>A: Load account and authorities
    A-->>M: AccountPrincipal
    M-->>C: Authenticated principal
    C->>J: Issue signed access token for user ID
    J-->>C: JWT with an expiry date
    C-->>D: Credentials and account details
    Note over D: Keep the access token in memory
```

## What runs on each request

`ApiClient` adds `Authorization: Bearer <accessToken>` for JSON requests and multipart CV uploads. The client keeps credentials in memory for its configured backend address. Opening a different backend creates a client with empty credentials. Changing screens cancels old work, and a late login response can only save its token while its original login attempt is current.

`JwtAuthenticationFilter` reads the Authorization header and asks `JwtService` to verify the signature and claims. `AccountDetailsService` checks the account, credential version and revocation record, then reloads current roles and permissions. The filter puts an `AccountPrincipal` in Spring Security's `SecurityContextHolder` for the request. Controllers can read that principal with `@AuthenticationPrincipal`.

| Class | Responsibility |
| --- | --- |
| `SecurityConfig` | Configures the password provider, public routes, stateless HTTP security, the JWT filter, and authentication and permission errors. |
| `AuthController` | Handles registration, login, current account and logout. |
| `AccountPasswordEncoder` | Verifies BCrypt and imported SHA-256 hashes. `AccountService` upgrades a verified legacy hash. |
| `JwtService` | Uses Spring Security JOSE and Nimbus to sign and verify HS256 tokens. Checks the issuer, user ID, token ID, credential version and timestamps. |
| `JwtAuthenticationFilter` | Establishes the authenticated principal for the current HTTP request. |
| `AccountDetailsService` and `AccountPrincipal` | Load current account data and authorities. The principal carries the stable ID and credential version. |
| `TokenRevocationService` | Revokes the token used to sign out and prunes expired revocations. |
| Desktop `AuthApi` and `ApiClient` | Decode the login response, store the token in memory, attach it to requests and clear it on sign-out or a 401 for the current token. |

An access token contains the database user ID as its subject, the issuer, issue time, expiration, credential version and a random JWT ID. Tokens are signed and can be read by anyone who obtains a copy, so the payload excludes passwords, hashes, email addresses and authorities.

## Configuration and expiration

| Environment variable | Value |
| --- | --- |
| `JWT_SECRET` | Required Base64-encoded random key of at least 32 bytes. Generate a fresh key for each environment and keep it outside the repository. |
| `JWT_ISSUER` | Defaults to `interviewai-spring`. |
| `JWT_EXPIRATION_MINUTES` | Defaults to 30. The value must be positive. |

Use the same key and issuer across normal restarts. Rotating either makes previously signed tokens invalid. Use HTTPS for credentials sent across a network. JavaFX normalizes a 401 on protected screens into a sign-in prompt. A 403 is reported as a permission error on the current screen.

## Revocation and sign-out

The existing `users.session_version` column acts as the credential version. Password changes, suspension, reactivation, and role changes through the administration API increment it. Deleting the account also prevents token authentication. Direct changes to role membership or role permissions take effect when an otherwise valid token is checked again.

`POST /api/v1/auth/logout` records the current JWT ID and expiration in the Flyway V9 `revoked_tokens` table and returns 204. A later request with that token receives 401. Other valid tokens from the same account remain usable. The scheduled cleanup deletes expired revocations. Requests that already passed authentication can finish.

JavaFX clears its local token during sign-out. If it cannot confirm the server response, it tells the user local sign-out succeeded and server revocation could not be confirmed. Another copy of that token may remain usable until it expires or its credential version changes.

## Session-based and JWT trade-offs

The previous server stored authentication by session ID. The current server verifies a signed, short-lived bearer credential on every request. Reading account status and current authorities from the database supports immediate access changes. The revocation table supplies per-token logout and retains entries only through expiration. Anyone with a valid bearer token can present it, which makes HTTPS and careful token handling important. [Spring Security stateless authentication](https://docs.spring.io/spring-security/reference/6.5/servlet/authentication/session-management.html)

## Verification

- H2 Maven verification passed 44 backend tests and 15 desktop tests. The full MySQL 8.4.13 run passed the same counts. Three focused MySQL tests passed after the final session cleanup, including recovery that confirms a revoked token stays revoked after restart while another token remains valid.
- All 17 desktop tests passed with the candidate, administrator and restart journeys enabled against the packaged MySQL backend. The candidate retained 1,290 XP, the completed chapter, the review state and the saved goal after restart.
- The packaged backend upgraded a populated MySQL V8 fixture to V9. Dumps of the pre-existing application tables matched byte for byte and all ten checked API responses matched. The packaged backend returned 401 when a signed-out token was reused.
- The provider tests used local Gemini and OpenRouter fixtures. Live-provider acceptance and remote deployment acceptance were outside this verification.
