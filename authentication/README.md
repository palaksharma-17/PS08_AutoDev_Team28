# Authentication & Security Component (`authentication/`)

Owned by the **Authentication Team Member**.

## Responsibilities
- Stateless JWT authentication (`JwtService`, `JwtAuthenticationFilter`) supporting both `Authorization: Bearer <jwt>` headers and `?token=<jwt>` query parameters for EventSource SSE streams.
- Role-Based Access Control (`Role`: `OWNER`, `REVIEWER`, `ADMIN`) via Spring Security `@EnableMethodSecurity`.
- User registration, login, current-user inspection (`/api/auth/**`), and admin role management (`/api/admin/users/**`).
- Seeded demo accounts (`owner/owner123`, `reviewer/reviewer123`, `admin/admin123`) via `AuthDataInitializer`.

## Standalone Verification
```bash
cd authentication
mvn test
```

## Integration
Compiled and wired directly into `backend/pom.xml` via `build-helper-maven-plugin` so Spring Boot loads `com.autodev.auth.*` beans, entities, and security filters automatically.
