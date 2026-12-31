# Security Documentation

## 1. Authentication Overview

The system uses **JWT (JSON Web Token)** for authentication with an **access token + refresh token** mechanism:

- **Access Token**: short-lived (15 minutes), used to authenticate API requests.
- **Refresh Token**: long-lived (7 days), stored in the database, used to obtain a new access token when the old one expires.
- **Refresh Token Rotation**: each time a refresh token is used, the system issues a new access/refresh token pair and invalidates the old refresh token (enhances security).

## 2. Core Components

### 2.1. `JwtTokenProvider`
- **Purpose**: Create, parse, and validate JWTs.
- **Secret key**: Configured in `application.properties` (`jwt.secretKey`), must be at least 32 characters for HS256.
- **Claims**:
    - `sub`: userId (as UUID string).
    - `email`: user's email.
    - `authorization`: role (e.g., `"ROLE_USER"`).
    - `iat`, `exp`: issued at and expiration times.
- **Main methods**:
    - `generateAccessToken(userId, email, authorities)`
    - `validateToken(token)`
    - `getUserIdFromToken(token)`
    - `getEmail(token)`
    - `getAuthorities(token)`

### 2.2. `JwtAuthenticationFilter` (OncePerRequestFilter)
- **Purpose**: Intercept every request, extract JWT from the `Authorization` header, validate it, and set the authentication into the `SecurityContextHolder`.
- **Processing flow**:
    1. Extract token from header (format `Bearer <token>`).
    2. If token is valid, extract userId and authorities from the token.
    3. Create a `UsernamePasswordAuthenticationToken` with principal = userId, credentials = null, authorities = list of `GrantedAuthority`.
    4. Set the authentication into `SecurityContextHolder`.
    5. If any error occurs (expired token, signature failure, etc.), log the error and **do not set authentication** – the request still proceeds (Spring Security will later return 401 if the endpoint requires authentication).
- **Note**: Do not throw exceptions out of the filter to avoid breaking the filter chain; ensure no critical errors slip through.

### 2.3. `CustomUserDetails` implements `UserDetails`
- **Purpose**: Adapter between the `User` entity and Spring Security.
- Contains: email (username), password hash, role.
- Used by `AuthenticationManager` during login.

### 2.4. `SecurityConfig`
- **Spring Security configuration**:
    - Disable CSRF (stateless JWT).
    - Configure public endpoints: `/api/auth/**` (except `/api/auth/logout-all`), `GET /api/invite/*`, `/ws/**`.
    - Swagger UI / OpenAPI docs (`/swagger-ui/**`, `/v3/api-docs/**`) are controlled by `app.swagger.enabled` (`true` in dev, `false` / denied in production).
    - All other endpoints require authentication.
    - Add `JwtAuthenticationFilter` before `BasicAuthenticationFilter`.
    - Configure CORS (allow credentials, but specify exact frontend origin instead of `*` in production).
    - Stateless session management.
    - Exception handling via `JwtAuthEntryPoint` (returns 401 JSON response).

### 2.5. WebSocket / STOMP Security (`StompAuthChannelInterceptor`)
- **`CONNECT`**: Requires `Authorization: Bearer <token>`, validates JWT, and binds `userId` as the STOMP `Principal` without logging raw tokens.
- **`SUBSCRIBE`**: Enforces a strict destination allowlist to prevent IDOR:
    - `/user/queue/chat` (bound to the authenticated principal).
    - `/topic/channels/{channelId}`: requires a valid UUID belonging to a `CHANNEL` conversation; private channels (`isPublic = false`) require active membership (`ConversationMember` with `leftAt IS NULL`).
    - All other `/topic/**`, `/queue/**`, or cross-user destinations are rejected.

## 3. Detailed Authentication Flow

### 3.1. Registration (`POST /api/auth/register`)
1. Receive `RegisterRequest` (email, username, password).
2. Check if email or username already exists.
3. Encode password using `BCryptPasswordEncoder`.
4. Save user to database.
5. Call `buildAuthResponse`:
    - Generate access token (via `JwtTokenProvider`).
    - Create refresh token (via `RefreshTokenService`): generates a random UUID and stores its **SHA-256 hex digest** (64 chars) in `refresh_tokens`.
6. Return `AuthResponse` containing access token, userId, email (refresh token is issued solely via HTTP-only cookie; `refreshToken` in JSON body is nulled).

### 3.2. Login (`POST /api/auth/login`)
1. Receive `LoginRequest` (email, password).
2. `AuthenticationManager` authenticates using `CustomUserDetailsService` (loads user by email) and checks password.
3. On success, retrieve `CustomUserDetails` from the `Authentication` object.
4. Call `buildAuthResponse` (same as registration) to generate token pair.
5. Return `AuthResponse`.

### 3.3. Refresh Token (`POST /api/auth/refresh`)
1. Extract the old refresh token from the HTTP-only cookie.
2. Call `RefreshTokenService.rotateRefreshToken(oldToken)`:
    - Hash the presented token with SHA-256 and validate it: exists in DB, not expired, not revoked.
    - Mark the old token as revoked (`revoked = true`).
    - Generate a **new UUID-based refresh token**, store its **SHA-256 hash** in DB with the same user ID and a new expiry.
    - Return `RefreshTokenResponse` containing userId, email, role, and the **new plain-text refresh token** (used once to set the new HTTP-only cookie).
3. Use userId, email, and role to generate a new access token.
4. Set the new HTTP-only refresh cookie, clear `refreshToken` from the JSON body (`null`), and return `AuthResponse`.

### 3.4. Logout (`POST /api/auth/logout` & `POST /api/auth/logout-all`)
- `POST /api/auth/logout`: Idempotently revokes the refresh token identified by cookie (if present/valid) via SHA-256 lookup, clears the HTTP-only cookie, and returns `204 No Content`.
- `POST /api/auth/logout-all`: Requires a valid JWT. Marks **all active refresh tokens** associated with the authenticated user as revoked (based on userId from `SecurityContext`) and clears the cookie.

## 4. Authorization Mechanism

- **Role-Based Access Control (RBAC)**.
- Role is stored in the `User` entity (enum: `USER`, `ADMIN`, etc.).
- When creating a JWT, the role is placed in the `authorization` claim.
- In `JwtAuthenticationFilter`, the role is converted to `GrantedAuthority` and attached to the `Authentication`.
- Authorization checks can be done at:
    - **HttpSecurity level**: e.g., `.requestMatchers("/admin/**").hasRole("ADMIN")`.
    - **Method security**: use `@PreAuthorize("hasRole('USER')")` (requires `@EnableGlobalMethodSecurity`).

**Business rule**: Users can only access their own data. This is enforced in the service layer by comparing the `userId` from the token with resource ownership/membership. Conversation participant lists redact member `email` values (`null`); a user's own email is returned only on `/api/users/me`.

## 5. Security Considerations & Best Practices

- **Secret key**: Store in environment variables, never commit to version control.
- **Refresh & Reset token storage**:
    - Both refresh tokens and password-reset tokens are generated as random UUIDs and stored in PostgreSQL as **SHA-256 hex digests** (via `TokenHashUtil`), never in plaintext.
    - Refresh tokens are delivered exclusively via HTTP-only cookies (never echoed in `/api/auth/refresh` JSON bodies).
    - Each refresh token is bound to a specific user and has an expiration; rotation ensures single-use semantics.
- **Media Upload Validation**: Uploaded files and avatars are validated against file magic bytes (`FileSignatureValidator`) matching declared MIME type/extension and streamed through temporary files cleaned up immediately after Cloudinary upload.
- **CORS**: Specify exact frontend domain(s) instead of `*` when `allowCredentials = true`.
- **Logging**: Avoid logging email addresses, raw JWTs, or raw refresh/reset tokens at INFO/WARN/ERROR level.
- **Error handling**: `JwtAuthEntryPoint` returns a consistent 401 JSON response.
- **Token validation**: Access tokens are validated on every request; if expired, the client uses the refresh token to obtain a new pair.

## 6. Possible Extensions

- **Audit logging**: Log important events (login, refresh, logout) for security monitoring.
- **Rate limiting**: Apply to login and refresh endpoints to prevent brute-force attacks.

## 7. Authentication Flow Diagram (Text)

Client] --(1) Login (email/pw)--> [AuthController]
--> (2) AuthenticationManager --> (3) CustomUserDetailsService
--> (4) Generate JWT + RefreshToken (UUID) --> (5) Store refresh token (hashed) in DB
<--(6) Return token pair--

[Client] --(7) API request with JWT--> [JwtAuthenticationFilter]
--> (8) Validate JWT --> (9) Set Authentication in SecurityContext
--> (10) Controller processes request --> (11) Return response

[Client] --(12) Refresh token request--> [AuthController]
--> (13) RefreshTokenService.rotateRefreshToken()
--> (14) Delete old token, create new UUID token in DB
--> (15) Generate new access token
<--(16) Return new token pair--
