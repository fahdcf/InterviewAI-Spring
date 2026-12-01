# JWT authentication

`POST /api/v1/auth/login` uses Spring Security's `AuthenticationManager` to verify a username or email and password. Successful legacy SHA-256 logins can upgrade the hash to BCrypt. `JwtService` signs an HS256 token containing the user ID as its subject, issuer, issue and expiration times, and the credential version. The response contains `accessToken`, `tokenType`, `expiresAt` and the `account` object. Login responses use `Cache-Control: no-store`.

```mermaid
sequenceDiagram
    participant J as JavaFX
    participant F as JwtAuthenticationFilter
    participant D as AccountDetailsService
    participant S as Secured service
    J->>F: Authorization Bearer access token
    F->>F: Verify token with JwtService
    F->>D: Load user by ID
    D->>D: Check active flag and credential version
    D-->>F: AccountPrincipal with current roles and permissions
    F->>S: Continue with the request security context
    S->>S: Check PreAuthorize and resource ownership
```

`SecurityConfig` sets stateless HTTP authentication, the public routes, and 401 and 403 responses. `AccountDetailsService` checks the account and loads its authorities in one read-only snapshot. `AuthController` handles sign-in, registration and `GET /me`. In JavaFX, `AuthApi` decodes the login response. `ApiClient` keeps the token in memory, attaches it to requests including CV uploads, and clears it on a 401 for the current credential. [Service authorization](authorization.md)

| Environment variable | Value |
| --- | --- |
| `JWT_SECRET` | Required Base64 key made from at least 32 random bytes. Use a separate key for each environment. |
| `JWT_ISSUER` | Defaults to `interviewai-spring`. |
| `JWT_EXPIRATION_MINUTES` | Defaults to 30 and must be positive. |

Keep the key and issuer stable across normal restarts. Use HTTPS when sending credentials over a network. Token payloads contain identity and expiry information. They exclude passwords, hashes, email addresses, roles and permissions. [Deployment instructions](deployment.md)

## Sign-out and credential changes

JavaFX sign-out clears its in-memory token. **A copied token can still be used until it expires or the account's credential version changes.** The server validates signed tokens on each request and stores no token identifiers. A 401 asks the user to sign in again. A 403 reports a permission problem.

The existing `users.session_version` column is the account credential version. A password change, suspension, reactivation or administrative role assignment increments it. Account deletion also ends access. Direct changes to roles or permissions are read on subsequent requests. V10 removes the old revocation table. Tokens issued by the V9 server carry a JWT ID and must be replaced by signing in again, so earlier sign-outs cannot be undone by the upgrade. [Database upgrade](database-upgrade.md)

## Verification

`JwtServiceTest` checks signatures, expiry and rejection of the V9 token format. `AuthControllerTest` checks stateless requests, credential invalidation, permissions and user ownership. `AuthApiTest` verifies that desktop sign-out clears the token without sending a logout request, and the HTTP suite checks that a valid token can remain usable after local sign-out.
