<p align="center">
  <table>
    <tr>
      <td align="center" bgcolor="#202B45" style="padding:32px 48px; border-radius:12px;">
        <img src="src/main/resources/images/logoTico.png" alt="TICO" width="200" />
      </td>
    </tr>
  </table>
</p>

<h1 align="center">TICO — Backend</h1>

<p align="center">
  Sistema de gestión de tickets de soporte para CoHispania
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Java-21-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white" />
  <img src="https://img.shields.io/badge/Spring_Boot-3.5-6DB33F?style=for-the-badge&logo=springboot&logoColor=white" />
  <img src="https://img.shields.io/badge/Spring_Security-JWT-6DB33F?style=for-the-badge&logo=springsecurity&logoColor=white" />
  <img src="https://img.shields.io/badge/PostgreSQL-316192?style=for-the-badge&logo=postgresql&logoColor=white" />
  <img src="https://img.shields.io/badge/JavaMailSender-Email-EA4335?style=for-the-badge&logo=gmail&logoColor=white" />
</p>

---

## 📖 Sobre el proyecto

**TICO** (Tickets CoHispania) es una API REST para un sistema interno de gestión de tickets de soporte IT. Desarrollada como proyecto final de bootcamp, reemplaza Zendesk para el departamento de TI de CoHispania. Existen dos roles: **EMPLOYEE** (crea y realiza seguimiento de sus tickets) y **ADMIN** (gestiona, asigna, prioriza y cierra tickets).

Una funcionalidad clave es el **email threading**: cada ticket genera automáticamente un asunto de email fijo `[TIC-{id}] {título}` mediante `@PostPersist`, lo que garantiza que todas las respuestas y notificaciones aterricen en el mismo hilo de Gmail.

El proyecto fue desarrollado siguiendo un flujo de trabajo profesional con **Spring Boot 3.5**, **Spring Security + JWT**, arquitectura en capas **(Controller → Service → Repository)**, mappers **MapStruct** y pruebas unitarias con **JUnit + Mockito**.

La API es consumida por un frontend React ([ver README Frontend](../tico_frontEnd/README.md)).

### 🎯 Objetivos del proyecto

- Construir una API REST completa con Spring Boot 3
- Implementar autenticación stateless con Spring Security + JWT
- Gestionar dos roles de usuario (ADMIN / EMPLOYEE) con control de acceso por método (`@PreAuthorize`)
- Implementar el ciclo de vida completo de un ticket (OPEN → IN_PROGRESS → CLOSED / reapertura)
- Enviar notificaciones por email con hilo de conversación mediante JavaMailSender
- Aplicar arquitectura en capas con interfaces, MapStruct y manejo global de excepciones
- Escribir pruebas unitarias con JUnit y Mockito

---

## ✨ Funcionalidades principales

- 🔐 **Autenticación JWT** — login stateless, token devuelto en cabecera `Authorization` y en la cookie `__Host-tico_session` (`tico_session` cuando `app.session.cookie.secure=false`, en desarrollo) (HttpOnly, SameSite=Lax; `Secure` según `app.session.cookie.secure`); las escrituras hechas con la cookie exigen una prueba anti-CSRF en la cabecera `X-CSRF-TOKEN`
- 🔑 **Control de acceso por rol** — rutas protegidas por `ADMIN` / `EMPLOYEE` con `@PreAuthorize`
- ✉️ **Activación de cuenta por email** — el ADMIN crea usuarios; el empleado activa su cuenta con un código enviado por email
- 🔒 **Reseteo de contraseña** — flujo completo de recuperación por email con token temporal
- 🎫 **CRUD de tickets** — creación, consulta, asignación, cambio de estado y prioridad, cierre con mensaje y reapertura
- 💬 **Mensajería interna** — hilo de mensajes por ticket entre empleado y admin
- 🏷️ **Etiquetas** — creación, edición, activación/desactivación y asignación a tickets
- 👥 **Gestión de usuarios** — alta, edición, activación/desactivación y reasignación de tickets (ADMIN)
- 🔔 **Notificaciones** — sistema de notificaciones por evento (asignación, mensajes, cambios de estado)
- 📧 **Email threading** — asunto fijo `[TIC-{id}] {título}` para mantener el hilo en Gmail
- ⚠️ **Manejo global de excepciones** — respuestas de error consistentes en toda la API

---

## 🛠️ Tecnologías

| Tecnología        | Uso                                          |
| ----------------- | -------------------------------------------- |
| Java 21           | Lenguaje principal                           |
| Spring Boot 3.5   | Framework backend                            |
| Spring Security   | Autenticación y autorización                 |
| Spring Data JPA   | ORM con Hibernate                            |
| PostgreSQL        | Base de datos relacional (producción)        |
| H2                | Base de datos en memoria (tests)             |
| Maven             | Gestión de dependencias y build              |
| Lombok            | Reducción de boilerplate                     |
| MapStruct 1.6     | Mapeo entidad ↔ DTO                          |
| java-jwt 4.5      | Creación y validación de tokens JWT          |
| JavaMailSender    | Envío de emails (activación, notificaciones) |
| springdoc-openapi | Documentación Swagger UI                     |
| dotenv-java       | Variables de entorno desde `.env`            |
| JUnit + Mockito   | Pruebas unitarias                            |

---

## 📁 Estructura del proyecto

<details>
<summary><strong>Haz clic para expandir la estructura completa</strong></summary>

```
src/main/java/com/femcoders/tico/
│
├── config/
│   ├── AdminInitializer.java             → Crea el primer admin al arrancar si no hay ninguno
│   ├── CorsConfig.java                   → CORS (orígenes de `CORS_ALLOWED_ORIGINS`, separados por comas; por defecto localhost:5173)
│   └── OpenApiConfig.java                → Configuración Swagger
│
├── controller/
│   ├── ActivationController.java          → /api/activation
│   ├── AuthController.java                → /api/auth
│   ├── LabelController.java               → /api/labels
│   ├── NotificationController.java        → /api/notifications
│   ├── TicketController.java              → /api/tickets
│   ├── TicketMessageController.java       → /api/tickets/{id}/messages
│   └── UserController.java                → /api/users
│
├── dto/
│   ├── request/
│   │   ├── ActivationRequest.java
│   │   ├── AdminCreateUserRequest.java
│   │   ├── AssignAdminRequest.java
│   │   ├── ChangePriorityRequest.java
│   │   ├── ChangeStatusRequest.java
│   │   ├── CloseTicketRequest.java
│   │   ├── LabelRequest.java
│   │   ├── LoginRequest.java
│   │   ├── ResendCodeRequest.java
│   │   ├── ResetPasswordConfirmRequest.java
│   │   ├── ResetPasswordRequest.java
│   │   ├── TicketCreateRequest.java
│   │   ├── TicketFilterRequest.java
│   │   ├── TicketMessageRequest.java
│   │   └── UpdateUserRequest.java
│   └── response/
│       ├── AuthResponse.java
│       ├── CreateUserResponse.java
│       ├── CsrfResponse.java
│       ├── LabelResponse.java
│       ├── LabelSummary.java
│       ├── LabelTicketCountsResponse.java
│       ├── NotificationResponse.java
│       ├── NotificationSummaryResponse.java
│       ├── TicketMessageResponse.java
│       ├── TicketResponse.java
│       └── UserResponse.java
│
├── entity/
│   ├── ActivationToken.java
│   ├── Label.java
│   ├── Ticket.java
│   ├── TicketMessage.java
│   └── User.java
│
├── enums/
│   ├── TicketPriority.java    → LOW, MEDIUM, HIGH, CRITICAL
│   ├── TicketStatus.java      → OPEN, IN_PROGRESS, CLOSED
│   ├── TokenType.java
│   └── UserRole.java          → ADMIN, EMPLOYEE
│
├── exception/
│   ├── GlobalExceptionHandler.java
│   ├── BadRequestException.java          → 400
│   ├── ConflictException.java            → 409
│   ├── ForbiddenActionException.java     → 403 (regla de negocio, la sesión sigue siendo válida)
│   ├── InvalidValueException.java        → 400
│   ├── RateLimitException.java           → 429
│   ├── ResourceNotFoundException.java    → 404
│   ├── MaxUtf8Bytes.java                 → Anotación de validación: máximo de bytes en UTF-8
│   └── ExceptionResponseBuilder.java
│
├── mapper/
│   ├── LabelMapper.java
│   ├── TicketMapper.java
│   ├── TicketMessageMapper.java
│   └── UserMapper.java
│
├── repository/
│   ├── ActivationTokenRepository.java
│   ├── LabelRepository.java
│   ├── TicketMessageRepository.java
│   ├── TicketRepository.java
│   ├── TicketSpecification.java
│   └── UserRepository.java
│
├── scheduler/
│   └── TokenCleanupScheduler.java        → Elimina tokens y contadores de límite caducados
│
├── security/
│   ├── CustomAuthenticationManager.java
│   ├── JwtTokenService.java              → Crea y valida el JWT y la cookie de sesión
│   ├── PasswordEncoderConfig.java
│   ├── SecurityConfig.java               → Reglas de protección de rutas
│   ├── UserDetail.java
│   └── filter/
│       ├── CsrfFilter.java               → Exige la cabecera `X-CSRF-TOKEN` en las peticiones no seguras autenticadas con la cookie
│       ├── JWTAuthenticationFilter.java  → POST /login, emite JWT (cabecera y cookie)
│       └── JWTAuthorizationFilter.java   → Valida el Bearer token (o, sin cabecera, la cookie `tico_session`) en cada request
│
├── service/
    ├── ActivationService.java + ActivationServiceImpl.java
    ├── AuthService.java + AuthServiceImpl.java
    ├── EmailService.java
    ├── LabelService.java + LabelServiceImpl.java
    ├── NotificationService.java + NotificationServiceImpl.java
    ├── RateLimiterService.java
    ├── ServiceRules.java
    ├── TicketMessageService.java + TicketMessageServiceImpl.java
    ├── TicketService.java + TicketServiceImpl.java
    ├── UserService.java + UserServiceImpl.java
    ├── VerificationGate.java
    └── event/
        ├── TicketCreatedEvent.java
        ├── ActivationEmailEvent.java
        ├── PasswordResetEmailEvent.java
        └── TicketEmailEvent.java
│
└── utils/
    ├── EmailMaskingUtils.java
    ├── EmailTemplateBuilder.java
    ├── LabelMappingUtils.java
    └── TicketStatusHelper.java
```

> La arquitectura sigue el patrón **Controller → Service → Repository** con interfaces para desacoplar la lógica de negocio de la implementación.

---

```
src/test/java/com/femcoders/tico/
│
├── TicoApplicationTests.java              → Smoke test (el contexto de Spring arranca correctamente)
├── UnusedCodeRemovedTest.java
│
├── config/                                → Tests del inicializador del administrador
│   ├── AdminInitializerPersistenceTest.java
│   └── AdminInitializerTest.java
│
├── controller/                            → Tests de controladores (MockMvc en modo slice)
│   ├── ActivationControllerTest.java
│   ├── BadRequestErrorsTest.java
│   ├── LabelControllerTest.java
│   ├── LabelControllerValidationTest.java
│   ├── NotificationControllerTest.java
│   ├── NotificationEndpointTest.java
│   ├── TicketControllerTest.java
│   ├── TicketListFiltersWebTest.java
│   └── UserControllerTest.java
│
├── entity/                                → Tests unitarios de entidades
│   ├── ActivationTokenTest.java
│   └── TicketTest.java
│
├── exception/
│   └── OptimisticLockHandlingTest.java
│
├── integration/                           → Tests de integración (contexto completo Spring Boot + H2; los `Postgres*IT` y `ActivationMigrationIT` usan PostgreSQL con Testcontainers)
│   ├── ActivationFlowIT.java
│   ├── ActivationMigrationIT.java
│   ├── AdminInitializerIT.java
│   ├── ApiDocsCompletenessDevIT.java
│   ├── AssignVsDemotionIT.java
│   ├── CsrfProtectionIT.java
│   ├── DuplicateConflictFlowIT.java
│   ├── EmailFailureLoggingIT.java
│   ├── LabelCreationFlowIT.java
│   ├── LastActiveAdminIT.java
│   ├── LoginFlowIT.java
│   ├── PasswordLengthFlowIT.java
│   ├── PostgresMigrationIT.java
│   ├── PostgresTicketSortIT.java
│   ├── PostgresV6MigrationIT.java
│   ├── PostgresV8MigrationIT.java
│   ├── ProductionHardeningDevIT.java
│   ├── ProductionHardeningIT.java
│   ├── ProductionHardeningProxyIT.java
│   ├── SessionCookieIT.java
│   ├── SessionCookieInsecureIT.java
│   ├── TicketConcurrentSaveIT.java
│   ├── TicketCreationFlowIT.java
│   ├── TicketLifecycleFlowIT.java
│   ├── TicketMessageFlowIT.java
│   ├── UserCreationFlowIT.java
│   └── UserEmailChangeFlowIT.java
│
├── mapper/                                → Tests unitarios de mappers MapStruct
│   ├── LabelMapperTest.java
│   ├── TicketMapperTest.java
│   └── UserMapperTest.java
│
├── repository/                            → Tests de repositorio (Spring Data JPA + H2)
│   ├── ActivationTokenRepositoryTest.java
│   ├── LabelListQueryCountTest.java
│   ├── LabelRepositoryTest.java
│   ├── NotificationRepositoryTest.java
│   ├── NotificationUnreadPagingTest.java
│   ├── TicketListQueryCountTest.java
│   ├── TicketRepositoryTest.java
│   ├── TicketSpecificationTest.java
│   ├── UserRepositoryTest.java
│   └── UsersMigrationTest.java
│
├── scheduler/                             → Test del scheduler de limpieza de tokens caducados
│   └── TokenCleanupSchedulerTest.java
│
├── security/                              → Tests del servicio JWT, el gestor de autenticación y los filtros
│   ├── CustomAuthenticationManagerTest.java
│   ├── JwtTokenServiceTest.java
│   └── filter/
│       ├── JWTAuthenticationFilterTest.java
│       └── JWTAuthorizationFilterTest.java
│
├── service/                               → Tests unitarios de servicios con Mockito
│   ├── ActivationServiceImplTest.java
│   ├── AuthServiceImplTest.java
│   ├── EmailBodyTest.java
│   ├── EmailServiceTest.java
│   ├── LabelServiceImplTest.java
│   ├── NotificationServiceImplTest.java
│   ├── RateLimiterServiceTest.java
│   ├── TicketMessageServiceImplTest.java
│   ├── TicketNotificationRulesTest.java
│   ├── TicketServiceImplTest.java
│   ├── TicketServiceListFiltersTest.java
│   ├── UserServiceImplTest.java
│   └── VerificationGateTest.java
│
└── utils/
    ├── EmailMaskingUtilsTest.java
    └── EmailTemplateBuilderTest.java
```

</details>

---

## 🚀 Instalación y configuración

### Requisitos previos

- **Docker** con Docker Compose (no necesitas Java, Maven ni PostgreSQL)
- Los repositorios `tico-back` y `tico-front` clonados **uno al lado del otro**

### Pasos

1. **Clonar los dos repositorios, uno al lado del otro**

```bash
git clone https://github.com/Charlottedoulcet/tico-back.git tico-back
git clone https://github.com/Charlottedoulcet/tico-front.git tico-front
cd tico-back
```

2. **Crear el archivo `.env`**

```bash
cp .env.example .env
```

El archivo de ejemplo trae valores falsos para la base de datos, pero **no trae** `JWT_SECRET` ni `MAILPIT_PASSWORD`: ábrelo y rellénalos con valores propios y únicos **antes del primer arranque**. Así nadie más puede firmar tokens válidos ni leer los correos de Mailpit (que incluyen los códigos de recuperación de contraseña). Para el secreto JWT (mínimo 32 caracteres) puedes generar uno con `openssl rand -hex 32`. Si falta alguno (o no hay `.env`), `docker compose` falla y nombra la variable que falta.

3. **Configurar el primer admin (antes del primer arranque)**

Las líneas `ADMIN_*` vienen comentadas: sin ellas (y con `DEMO_MODE=false`) no existe ningún admin y no podrás iniciar sesión. Descoméntalas en `.env` y pon un email y una contraseña propios **antes del primer arranque** (cambiarlas después no modifica un admin ya creado).

   **Modo demo (`DEMO_MODE`)**: Compose arranca por defecto con `DEMO_MODE=true`, que crea al inicio, solo una vez, 3 cuentas ficticias activas (sin email de activación), 4 etiquetas, 5 tickets en distintos estados y algunos mensajes, todo en español. Puedes iniciar sesión sin configurar `ADMIN_*` con cualquiera de estas cuentas, todas con la contraseña **pública** `demo1234`:

   | Email | Rol |
   |-------|-----|
   | `demo-admin@example.com` | ADMIN |
   | `ana@example.com` | EMPLOYEE |
   | `luis@example.com` | EMPLOYEE |

   ⚠️ Es solo para uso local (los puertos se publican solo en `127.0.0.1`): no actives `DEMO_MODE` en un despliegue accesible desde Internet. Si configuras `ADMIN_*`, tu admin se crea igualmente y convive con el admin de demo. Pon `DEMO_MODE=false` en `.env` para no crear datos de demostración.

   🔒 **`DEMO_MODE=false` solo evita crear los datos en el futuro: no borra las cuentas de demo que ya existan en la base de datos.** Quien conozca la contraseña pública `demo1234` seguiría pudiendo entrar como `demo-admin@example.com` (ADMIN). Antes de exponer una base de datos que haya arrancado alguna vez con el modo demo (en un servidor, en Render, etc.), haz una de estas dos cosas:
   - **Recomendado, si no necesitas conservar los datos:** descarta la base de datos local con `docker compose down -v` (borra el volumen) y arranca de nuevo con `DEMO_MODE=false` y tus `ADMIN_*`.
   - **Si debes conservar los datos:** necesitas un admin propio que no sea de demo. Una base creada solo con el modo demo (el caso por defecto de Compose) puede tener únicamente `demo-admin@example.com` como admin, y añadir `ADMIN_*` después **no** crea otro admin porque ya existe uno. En ese caso, créalo con el propio admin de demo:
     1. Inicia sesión con `POST /login` como `demo-admin@example.com` / `demo1234` (y pide la prueba CSRF, ver más abajo, si usas la cookie de sesión).
     2. Crea tu admin con `POST /api/users` y el body `{ "name": "...", "email": "tu@email.com", "roles": ["ADMIN"] }`. En Compose el código de activación llega a Mailpit (http://localhost:8025); si el envío falla, la respuesta trae `activationEmailSent: false` y puedes pedir otro código con `POST /api/activation/resend`.
     3. Actívalo con `POST /api/activation/activate` (`email`, `code`, `password` y `confirmPassword`, con una contraseña propia de al menos 8 caracteres). Después comprueba que puedes iniciar sesión con él y cierra la sesión del admin de demo.
     4. Con tu admin, desactiva primero a `demo-admin@example.com` con `PATCH /api/users/{id}/active?reassignEmail=tu@email.com`: el parámetro reasigna a tu admin sus tickets abiertos (asignados y creados); sin él, la petición devuelve 409 si los tiene. Luego desactiva `ana@example.com` y `luis@example.com` con `PATCH /api/users/{id}/active` (si quieres conservar sus tickets abiertos para un empleado real, añade también `reassignEmail` con un empleado activo).
     5. Comprueba que `POST /login` con `demo1234` ya no funciona para ninguna de las tres cuentas.

4. **Arrancar todo**

```bash
docker compose up --build
```

Cuando termine de arrancar, abre:

| Servicio | Dirección |
| --- | --- |
| Front | http://localhost:5173 |
| API | http://localhost:8080 |
| Swagger | http://localhost:8080/swagger-ui.html |
| Mailpit (correos enviados) | http://localhost:8025 (usuario `MAILPIT_USER` y contraseña `MAILPIT_PASSWORD` de tu `.env`) |

Todos los puertos se publican solo en `127.0.0.1` y PostgreSQL no se expone. Compose arranca el back con el perfil `dev`: la cookie de sesión `tico_session` va sin `Secure` (funciona en `http://localhost`), Swagger está activado y los correos (activación de cuenta, recuperar contraseña) no salen a Internet: se ven en Mailpit.

Los datos se guardan en un volumen de Docker. `docker compose down` los conserva; `docker compose down -v` borra el volumen y deja la base de datos vacía.

### Variables de entorno

```env
# Database (PostgreSQL). Valores falsos, solo para uso local.
# Docker Compose los usa para crear la base de datos y conectar el back (Compose calcula DB_URL).
DB_NAME=tico
DB_USERNAME=tico_local
DB_PASSWORD=fake-local-db-password
# Solo para arrancar sin Docker (./mvnw spring-boot:run); Compose no lo usa.
DB_URL=jdbc:postgresql://localhost:5432/tico

# Auth (JWT). Obligatorio y sin valor de ejemplo: genera uno propio y único (mínimo 32 caracteres)
# antes del primer arranque, por ejemplo con: openssl rand -hex 32
JWT_SECRET=
JWT_EXPIRATION=86400000

# Mail (SMTP). Compose NO lo usa (el perfil dev usa Mailpit); solo para arrancar sin Docker o en Render.
MAIL_HOST=smtp.gmail.com
MAIL_PORT=587
MAIL_USERNAME=example-sender@example.com
MAIL_PASSWORD=example-mail-password-change-me
MAIL_FROM=noreply@example.com

# Primer admin (opcional; solo se crea si no existe ningún admin).
# Descomenta y pon valores propios y únicos antes del primer arranque: no uses estos de ejemplo.
# ADMIN_EMAIL=admin@example.com
# ADMIN_NAME=Example Admin
# ADMIN_PASSWORD=example-admin-password-change-me

# Modo demo (opcional, solo uso local): crea 3 cuentas ficticias (demo-admin@example.com, ana@example.com,
# luis@example.com) con la contraseña pública demo1234, más etiquetas y tickets de ejemplo. Compose lo activa
# por defecto (true); pon DEMO_MODE=false para desactivarlo.
# DEMO_MODE=true

# Mailpit (solo Compose): acceso a su web en http://localhost:8025.
# Usuario fijo de ejemplo; la contraseña es obligatoria y sin valor de ejemplo: pon una propia.
MAILPIT_USER=tico
MAILPIT_PASSWORD=

# Frontend. Compose NO lo usa (fija estos mismos valores); solo para arrancar sin Docker.
FRONTEND_URL=http://localhost:5173
CORS_ALLOWED_ORIGINS=http://localhost:5173

# Server (opcional; Compose NO lo usa; Render inyecta PORT automáticamente; solo necesario en local si quieres forzarlo)
# PORT=8080
```

Este bloque es el contenido de `.env.example`. Compose usa `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `JWT_EXPIRATION`, `MAILPIT_USER`, `MAILPIT_PASSWORD`, `ADMIN_*` y `DEMO_MODE`; el resto (`DB_URL`, `MAIL_*`, `FRONTEND_URL`, `CORS_ALLOWED_ORIGINS`, `PORT`) no lo usa (Compose fija sus propios valores) y solo sirve para arrancar sin Docker o en Render. **Obligatorias** sin Docker (sin ellas la aplicación no arranca): `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `JWT_EXPIRATION`, `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM` y `FRONTEND_URL`. `CORS_ALLOWED_ORIGINS` tiene un valor por defecto (`http://localhost:5173`). **Opcionales**: `ADMIN_EMAIL`, `ADMIN_NAME` y `ADMIN_PASSWORD` (sin ellos no se crea el primer admin) y `PORT` (por defecto `8080`). Los valores del ejemplo son falsos: sustitúyelos por los tuyos si despliegas en otro sitio. Si el correo no funciona, la aplicación arranca igual y solo falla el envío.

### Alternativa: arranque manual (sin Docker)

Necesitas **Java 21**, **Maven 3** y un **PostgreSQL** en el puerto `5432` con una base de datos `tico` (`CREATE DATABASE tico;`). Ajusta `DB_USERNAME` y `DB_PASSWORD` en `.env` a tu PostgreSQL. Para los tests hace falta además Docker en ejecución (`PostgresMigrationIT` levanta un PostgreSQL con Testcontainers).

```bash
./mvnw spring-boot:run
```

Esta ejecución usa la configuración base, pensada para producción: exige STARTTLS al servidor SMTP, la cookie de sesión es `__Host-tico_session` (`Secure`) y Swagger está desactivado. Para desarrollo local, arranca con el perfil `dev`:

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

El perfil `dev` usa un servidor de correo local en el puerto 1025 sin autenticación ni STARTTLS (`MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME` y `MAIL_PASSWORD` se ignoran), la cookie de sesión `tico_session` sin `Secure` y activa Swagger. El perfil se elige con este flag, no con una entrada en `.env`.

Las tablas se crean automáticamente al iniciar: Flyway aplica las migraciones de
`src/main/resources/db/migration/` y Hibernate solo valida que las entidades coincidan con
el esquema (`ddl-auto=validate`), sin alterarlo. Para cambios de esquema futuros, añade una
nueva migración con el siguiente número (`V9__...sql`) en vez de dejar que Hibernate lo haga
automáticamente.

`V8` hace que el email sea único sin distinguir mayúsculas (solo PostgreSQL). Si ya hay dos
emails que solo difieren en mayúsculas, el arranque falla con `V8 stopped: ...` y los lista:
no se modifica nada, hay que corregirlos a mano.

`V6` añade reglas de integridad. Si los datos existentes ya rompen una, el arranque falla con
un mensaje `V6 stopped: ...` que indica las filas afectadas: no se borra nada, hay que
corregirlas a mano y volver a arrancar.

La API estará disponible en `http://localhost:8080`.
La documentación Swagger estará en `http://localhost:8080/swagger-ui.html` (solo con el perfil `dev`, ver arriba; en la ejecución base y en producción está desactivada).

### Ejecutar los tests

```bash
./mvnw test
```

`PostgresMigrationIT`, `PostgresV6MigrationIT`, `PostgresV8MigrationIT`, `PostgresTicketSortIT` y `ActivationMigrationIT` necesitan **Docker en ejecución**: levantan un PostgreSQL real con Testcontainers. Sin Docker, esos tests fallan. Para saltarlos (así lo hace la software factory, que no tiene Docker): `./mvnw verify -DexcludedGroups=docker`.

---

## 🧪 Tests

El proyecto cuenta con varias decenas de clases de test (`*Test.java` y `*IT.java`) organizadas en estos niveles:

| Nivel            | Herramientas                               | Qué prueban                                                    |
| ---------------- | ------------------------------------------ | -------------------------------------------------------------- |
| Unitarios        | JUnit 5 + Mockito                          | Servicios, mappers, entidades, filtros JWT y scheduler         |
| Slice (web)      | `@WebMvcTest` + MockMvc                    | Controladores en aislamiento, sin contexto completo            |
| Repositorio      | `@DataJpaTest` + H2                        | Consultas Spring Data JPA contra base de datos en memoria      |
| Integración      | `@SpringBootTest` + MockMvc + H2           | Flujos end-to-end HTTP → servicio → repositorio → BD           |
| Integración (PostgreSQL) | `@SpringBootTest` + Testcontainers | Scripts Flyway sobre PostgreSQL real y `ddl-auto=validate` (requiere Docker) |
| Smoke test       | `@SpringBootTest`                          | Verifica que el contexto completo de Spring arranca sin errores |

### Tests de integración

Los tests de integración (`*IT.java`) levantan el **contexto completo de Spring Boot** usando H2 como base de datos en memoria (salvo `PostgresMigrationIT`, `PostgresV6MigrationIT`, `PostgresV8MigrationIT`, `PostgresTicketSortIT` y `ActivationMigrationIT`, que usan PostgreSQL con Testcontainers). Muchos tests están anotados con `@Transactional`, por lo que sus cambios en BD se revierten automáticamente al terminar; los que no lo están (p. ej. `AdminInitializerIT`, `AssignVsDemotionIT`, `EmailFailureLoggingIT`, `LastActiveAdminIT`, `TicketConcurrentSaveIT` y los de PostgreSQL) confirman sus cambios y limpian sus datos por su cuenta. El `EmailService` se sustituye por un mock (`@MockitoBean`) para evitar envíos reales de email. MockMvc ejecuta peticiones HTTP completas atravesando seguridad, controladores, servicios, repositorios y base de datos.

| Clase                      | Qué verifica                                                                                                                                                          |
| -------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `LoginFlowIT`              | Login correcto devuelve 200 con JWT en cabecera `Authorization`; contraseña incorrecta, usuario inactivo/desactivado o email inexistente devuelven 401 con el mismo mensaje, sin el email; tras 5 fallos el 6.º intento (incluso con la contraseña correcta) devuelve 429, otro email u otra IP no se bloquean y un login correcto reinicia el contador |
| `CsrfProtectionIT`         | Una escritura (POST/PUT) con solo la cookie y sin prueba o con una prueba errónea da 403 con el JSON de error estándar; con la prueba de `GET /api/auth/csrf` pasa; la prueba de otra sesión da 403 y la de una sesión cerrada nunca da 2xx; las lecturas con cookie, las peticiones con cabecera `Bearer` (con o sin cookie), `/login` y las rutas públicas no la necesitan; `GET /api/auth/csrf` da 401 sin autenticar y devuelve el mismo token en toda la sesión; el preflight CORS acepta `x-csrf-token` |
| `SessionCookieIT`          | Login correcto establece la cookie `tico_session` (HttpOnly, SameSite=Lax, Max-Age, Secure según la propiedad) con el mismo JWT que la cabecera y un login fallido o bloqueado no la establece; la cookie autentica sin cabecera, la cabecera gana sobre la cookie, una cookie inválida (firma, expirada, `sv`, usuario desactivado o duplicada) da 401 en rutas protegidas sin bloquear las públicas; `POST /api/auth/logout` devuelve 204, borra la cookie e invalida todas las sesiones; `GET /api/auth/me` devuelve el usuario actual; el preflight CORS incluye `Access-Control-Allow-Credentials` solo para orígenes permitidos |
| `UserCreationFlowIT`       | ADMIN crea usuario (queda inactivo y se genera token de activación en BD); EMPLOYEE recibe 403; sin autenticación recibe 401; email inválido, nombre vacío o roles vacíos devuelven 400 |
| `ActivationFlowIT`         | Token válido activa el usuario y persiste la nueva contraseña con BCrypt; token expirado devuelve 400 sin activar; reenvío de código genera un nuevo token distinto; reseteo de contraseña actualiza el hash en BD; tras 5 códigos incorrectos el código correcto devuelve 429 (cuenta inactiva / contraseña sin cambios); los intentos fallidos persisten en `failed_attempts`; un código nuevo empieza en 0; reenvío y solicitud de reseteo devuelven el mismo 200 vacío para emails inexistentes, activos, inactivos y desactivados, y solo envían email cuando corresponde (los eventos de email se leen con `@RecordApplicationEvents`, porque el envío ocurre tras el commit); el 4.º reenvío o reseteo del mismo email devuelve 429 (también si no existe); con el limitador real, reenvíos de activación + reseteos comparten el máximo de 3 emails y al agotarse devuelven 200 sin enviar; un reseteo de una cuenta inactiva no consume el límite; un código ya usado se trata como inexistente (404, no suma intentos); intentos concurrentes con código incorrecto se cuentan todos |
| `TicketCreationFlowIT`     | Ticket creado correctamente devuelve 201, se persiste en BD y el campo `emailSubject` comienza por `[TIC-`; sin autenticación → 401; título vacío o demasiado corto → 400 |
| `TicketLifecycleFlowIT`    | Ciclo completo: EMPLOYEE crea (OPEN) → ADMIN asigna (pasa automáticamente a IN_PROGRESS) → ADMIN cierra con mensaje (CLOSED, `closedAt` registrado) → un segundo cierre devuelve 409 → EMPLOYEE reabre (vuelve a IN_PROGRESS); EMPLOYEE no puede asignar ni cerrar (403) |
| `TicketMessageFlowIT`      | Admin asignado y empleado propietario pueden intercambiar mensajes y ambos quedan persistidos; otro empleado recibe 403; admin no asignado al ticket recibe 400; sin autenticación → 401; usuario sin rol (ni admin ni creador) recibe 403 al leer y al escribir |
| `LabelCreationFlowIT`      | ADMIN crea etiqueta y se persiste activa con el color correcto; EMPLOYEE recibe 403; sin autenticación → 401; formato de color inválido → 400; nombre duplicado (también si solo difiere en mayúsculas) → 409 sin guardar nada |
| `EmailFailureLoggingIT`    | Sin `@Transactional` (el email sale tras el commit): si el servidor de correo falla, reenvío y reseteo devuelven 200, guardan el token (el reseteo invalida los anteriores) y el error se registra una vez con el id de usuario y sin el email; si el servidor se bloquea, la respuesta no espera; si la transacción hace rollback no se envía nada |
| `PostgresMigrationIT`      | Con Docker, aplica todos los scripts de `db/migration` con Flyway a un PostgreSQL 16 vacío (historial con todos los scripts en éxito), comprueba que las columnas `users.deactivated`, `users.session_version` y `tickets.version` (`bigint`, NOT NULL, por defecto 0) existen y que un ticket insertado sin `version` queda con 0 y que el contexto arranca con `ddl-auto=validate` |
| `PostgresV6MigrationIT`    | Con Docker, actualiza una base de datos en V5 a la última versión: conserva las filas, crea los índices, rechaza mensajes sin ticket o destinatario, el borrado de un ticket o usuario con mensajes, roles duplicados y etiquetas que solo difieren en mayúsculas; si los datos ya rompen una regla, la migración falla con un mensaje claro sin borrar nada |
| `PostgresV8MigrationIT`    | Con Docker, con dos emails que solo difieren en mayúsculas, `V8` falla nombrándolos y conserva las dos filas |
| `UserEmailChangeFlowIT`    | Al cambiar el email de un usuario, sus sesiones abiertas dejan de valer (401), aunque el email antiguo se asigne a otra persona |
| `DuplicateConflictFlowIT`  | Crear o renombrar una etiqueta con un nombre ya usado, y crear o editar un usuario con el email de otro, devuelve 409 sin cambiar nada; conservar el propio nombre o email da 200; editar un usuario inexistente da 404 |
| `PasswordLengthFlowIT`     | Una contraseña de más de 72 bytes en UTF-8 se rechaza con 400 en activación y reseteo, sin consumir el código ni sumar un intento fallido; 72 bytes exactos se aceptan; en el login solo falla como credenciales incorrectas |
| `LastActiveAdminIT`        | Dos admins que se desactivan a la vez dejan siempre un admin activo; quitar el rol ADMIN al último admin activo se rechaza y conserva el rol |
| `AssignVsDemotionIT`       | Asignar un ticket y quitar el rol ADMIN a la vez nunca deja un ticket abierto asignado a un usuario sin rol ADMIN |
| `TicketConcurrentSaveIT`   | Sin `@Transactional`: si un compañero guarda un cambio entre la lectura y el guardado, la segunda escritura devuelve 409 y se conserva el primer cambio |
| `AdminInitializerIT`       | Con `ADMIN_*` configurados, se crea el primer administrador al arrancar y puede hacer login |
| `DemoDataInitializerIT`    | Con `DEMO_MODE` activo se crean 1 admin y 2 empleados que hacen login con `demo1234`, etiquetas, tickets de todos los estados y mensajes; un segundo arranque no duplica nada |
| `DemoDataWithAdminIT`      | Con `DEMO_MODE` y `ADMIN_*` conviven ambos admins y ambos hacen login; el admin existente no cambia |
| `DemoDataPartialStateIT`   | Con un admin ya existente se añaden los datos de demo una sola vez sin tocar al admin; si ya existe cualquiera de los emails de demo no se crea nada; una etiqueta de demo ya existente se reutiliza sin cambios |
| `DemoModeDisabledIT`       | Sin `DEMO_MODE` no se crea ningún dato de demo; valores por defecto en `application.properties` y `compose.yaml` |
| `SessionCookieInsecureIT`  | Con `app.session.cookie.secure=false` la cookie de sesión no lleva el atributo `Secure` |
| `ProductionHardeningIT`    | Con la configuración base (sin perfil `dev`): STARTTLS obligatorio para el correo, y la documentación de la API (`/v3/api-docs`, Swagger) no se sirve ni a anónimos ni a autenticados |
| `ProductionHardeningDevIT` | Con el perfil `dev`: el correo no exige STARTTLS y la documentación de la API se sirve a anónimos |
| `ProductionHardeningProxyIT` | Detrás de un proxy: envía HSTS si `X-Forwarded-Proto` indica HTTPS, limita el login por la IP reenviada e ignora una cabecera `Forwarded` falsificada |
| `ApiDocsCompletenessDevIT` | Con el perfil `dev`: todas las operaciones de los controladores aparecen en OpenAPI con resumen, respuestas descritas y los códigos de éxito y error reales |
| `ActivationMigrationIT`    | Con Docker, un código de activación antiguo en claro (6 caracteres) migrado por `V7` se trata como un token desconocido y los códigos nuevos se guardan con hash |
| `PostgresTicketSortIT`     | Con Docker, la ordenación de tickets por prioridad y por etiquetas funciona en PostgreSQL real |

### Límite de intentos (rate limit)

- **Emails de usuario**: no distinguen mayúsculas y se guardan en minúsculas. Cambiar el email de un usuario cierra sus sesiones abiertas.
- **Login**: cada intento se cuenta antes de comprobar la contraseña (sin bloqueos durante la autenticación). Con 5 intentos del mismo email (sin distinguir mayúsculas) desde la misma IP (`request.getRemoteAddr()`) en 15 minutos, los siguientes se rechazan durante 15 minutos desde el 5.º; además, 20 intentos desde la misma IP (con cualquier email) bloquean esa IP 15 minutos. La respuesta es 429 con un mensaje en español, incluso si la contraseña es correcta. Un login correcto borra el contador del email+IP y devuelve su intento al contador de la IP. Un email de más de 254 caracteres, un cuerpo mal formado o de más de 8 KB recibe 401 y cuenta solo para el límite de la IP.
- **Códigos**: un código incorrecto o caducado suma 1 a `failed_attempts`; desde 5 el código se rechaza con 429 y hay que pedir uno nuevo. El token se bloquea y se recarga con una fila bloqueada (`PESSIMISTIC_WRITE`) para que los intentos simultáneos no se pisen; un token que ya se ha usado deja de existir como código pendiente (404). Cualquiera que conozca el email puede agotar los intentos del código actual; la recuperación es pedir un código nuevo (sujeto al límite de 3 emails).
- **Solicitudes de reseteo**: antes de buscar al usuario se aplica una cuota propia de 3 solicitudes por email (sin distinguir mayúsculas) cada 15 minutos, también para emails inexistentes o inactivos; el reenvío de activación tiene su propia cuota igual. Son la única fuente de 429 en esos endpoints y no dependen de la cuenta; son independientes de la cuota de emails.
- **Contadores de emails**: crear el contador de un email nuevo consume un cupo de 20 contadores nuevos cada 15 minutos por IP; si se agota, la petición recibe 429. Una tarea programada elimina cada 15 minutos los contadores caducados. Atacar desde muchas IPs a la vez puede hacer crecer la memoria (aceptado: una sola instancia).
- **Emails**: máximo 3 emails por cuenta cada 15 minutos, compartidos entre reenvío de activación y reseteo de contraseña. Solo consume el límite un email que realmente se va a enviar (así no se puede bloquear el reenvío de activación de otra persona); si se agota, no se envía nada y la respuesta sigue siendo 200. En el reenvío de activación y el reseteo, el email se envía después de guardar los cambios (tras el commit) y en otro hilo: un servidor de correo lento no retrasa la respuesta y, si el envío falla, solo se registra en el log (con el id de usuario, sin el email) y la respuesta sigue siendo 200 con el token guardado. No hay reintentos.
- El estado se guarda en memoria: se reinicia con la aplicación y es por instancia.

---

## 🚀 Despliegue en Render

El proyecto incluye un `Dockerfile` (build multi-stage con Java 21) y un `render.yaml`
(Blueprint) que despliega en un solo paso la base de datos, este backend y el
[frontend](https://github.com/TicoFemcoders/tico_frontEnd).

### Opción 1 — Blueprint (recomendado)

1. En el dashboard de Render: **New → Blueprint** → conecta este repositorio (`tico_backEnd`).
2. Render detecta `render.yaml` y crea 3 recursos: la base de datos `tico-db`, el servicio web
   `tico-backend` (Docker) y el servicio estático `tico-frontend` (a partir del repo `tico_frontEnd`).
3. Antes de confirmar el deploy, rellena a mano las variables marcadas como *sync: false*
   (Render no puede autocompletarlas porque son secretos o dependen de una URL que solo se
   conoce tras el primer deploy):

   | Variable | De dónde sacarla |
   | --- | --- |
   | `DB_URL` | Página de la base de datos `tico-db` → *Internal Database URL*. Cambia el prefijo `postgres://` por `jdbc:postgresql://` (deja host, puerto y nombre de BD tal cual, sin usuario/contraseña en la URL) |
   | `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD` | Credenciales SMTP (p.ej. una contraseña de aplicación de Gmail). En producción el servidor SMTP debe ofrecer STARTTLS; si no, el correo no se envía |
   | `ADMIN_EMAIL`, `ADMIN_NAME`, `ADMIN_PASSWORD` | Datos del primer admin; solo se crea si la base de datos no tiene ningún admin |
   | `DEMO_MODE` | Opcional, solo uso local. `true` crea las cuentas de demo (`demo-admin@example.com`, `ana@example.com`, `luis@example.com`, contraseña pública `demo1234`) y datos de ejemplo; por defecto `false` (en Compose, `true`). No lo actives en Render; desactivarlo después no borra las cuentas ya creadas (ver el aviso del primer arranque) |
   | `MAIL_FROM` | Email remitente de las notificaciones |
   | `FRONTEND_URL` y `CORS_ALLOWED_ORIGINS` | URL pública que Render asigna a `tico-frontend`, p.ej. `https://tico-frontend.onrender.com` |
   | `VITE_API_URL` (en el servicio `tico-frontend`) | URL pública que Render asigna a `tico-backend`, p.ej. `https://tico-backend.onrender.com` |

   En producción la app lee `X-Forwarded-Proto` (para saber que la petición es HTTPS y enviar `Strict-Transport-Security`) y `X-Forwarded-For` (IP real del cliente, para el límite de intentos de login), con `server.forward-headers-strategy=native`. Tomcat solo las acepta si vienen de una dirección de red privada o local, e ignora la cabecera `Forwarded`. El proxy debe estar en esa red (si no, ajustar `server.tomcat.remoteip.internal-proxies`), sobrescribir esas dos cabeceras y conservar la cabecera `Host`.

   `JWT_SECRET` se genera solo (`generateValue: true`). Como el backend y el frontend se crean
   a la vez, la primera vez tendrás que hacer el deploy, copiar las dos URLs `.onrender.com`
   resultantes, pegarlas en las variables cruzadas de arriba y volver a desplegar cada servicio
   una vez desde el dashboard.

### Opción 2 — Servicios manuales

1. **New → PostgreSQL** → crea la base de datos y copia su *Internal Database URL*.
2. **New → Web Service** → conecta este repo, runtime **Docker** (usa el `Dockerfile` del repo).
3. Define las variables de entorno de `.env.example` en la pestaña *Environment* (`DB_URL` con
   prefijo `jdbc:postgresql://`, `JWT_SECRET`, credenciales SMTP, `FRONTEND_URL`,
   `CORS_ALLOWED_ORIGINS`...). Render inyecta `PORT` automáticamente; la app ya lo respeta
   (`server.port=${PORT:8080}`).
4. El health check está en `GET /actuator/health` (configúralo en *Settings → Health Check Path*).

---

## 🗄️ Modelo de datos

<details>
<summary><strong>Haz clic para expandir todas las tablas</strong></summary>

### users

| Campo        | Tipo      | Descripción                        |
| ------------ | --------- | ---------------------------------- |
| id           | BIGINT PK | Auto-generado                      |
| name         | VARCHAR   | Nombre completo                    |
| email        | VARCHAR   | Email único (login)                |
| passwordHash | VARCHAR   | BCrypt                             |
| isActive     | BOOLEAN   | `false` hasta activación por email |
| deactivated  | BOOLEAN   | `true` si un admin desactivó la cuenta (no cambia `isActive`) |
| createdAt    | TIMESTAMP | Auto-generado                      |
| updatedAt    | TIMESTAMP | Auto-actualizado                   |

### user_roles (tabla de unión — `@ElementCollection` sobre `User`)

| Campo   | Tipo      | Descripción      |
| ------- | --------- | ---------------- |
| user_id | BIGINT FK | → users          |
| role    | VARCHAR   | ADMIN o EMPLOYEE |

### activation_tokens

| Campo          | Tipo      | Descripción                                                          |
| -------------- | --------- | -------------------------------------------------------------------- |
| id             | BIGINT PK | Auto-generado                                                        |
| user_id        | BIGINT FK | → users                                                              |
| code           | VARCHAR(100)| Hash BCrypt del código (el código en claro solo se envía por email) |
| type           | VARCHAR   | ACTIVATION o RESET                                                   |
| expires_at     | TIMESTAMP | Caduca a los 30 minutos                                              |
| used           | BOOLEAN   | `true` cuando se usa o se invalida                                   |
| failed_attempts| INTEGER   | Intentos con código incorrecto o caducado (≥ 0); desde 5 se rechaza  |
| created_at     | TIMESTAMP | Auto-generado                                                        |

### tickets

| Campo          | Tipo      | Descripción                                          |
| -------------- | --------- | ---------------------------------------------------- |
| id             | BIGINT PK | Auto-generado                                        |
| title          | VARCHAR   | Título del ticket                                    |
| description    | TEXT      | Descripción del problema                             |
| status         | ENUM      | OPEN, IN_PROGRESS, CLOSED                            |
| priority       | ENUM      | LOW, MEDIUM, HIGH, CRITICAL                          |
| created_by     | FK        | → users (empleado creador)                           |
| assigned_to    | FK        | → users (admin asignado, nullable)                   |
| emailSubject   | VARCHAR   | `[TIC-{id}] {título}` — generado por `@PostPersist` |
| closingMessage | TEXT      | Mensaje de cierre del admin                          |
| createdAt      | TIMESTAMP | Auto-generado                                        |
| updatedAt      | TIMESTAMP | Auto-actualizado                                     |
| closedAt       | TIMESTAMP | Fecha de cierre                                      |
| version        | BIGINT    | Bloqueo optimista (`@Version`), NOT NULL, por defecto 0 |

### ticket_labels (tabla de unión M2M)

| Campo     | Tipo      | Descripción |
| --------- | --------- | ----------- |
| ticket_id | BIGINT FK | → tickets   |
| label_id  | BIGINT FK | → labels    |

### ticket_message

| Campo        | Tipo      | Descripción                     |
| ------------ | --------- | ------------------------------- |
| id           | BIGINT PK | Auto-generado                   |
| ticket_id    | BIGINT FK | → tickets                       |
| author_id    | FK        | → users                         |
| recipient_id | BIGINT    | ID del destinatario del mensaje |
| content      | TEXT      | Contenido del mensaje           |
| isRead       | BOOLEAN   | `false` por defecto             |
| createdAt    | TIMESTAMP | Auto-generado (`@PrePersist`)   |

### labels

| Campo     | Tipo       | Descripción           |
| --------- | ---------- | --------------------- |
| id        | BIGINT PK  | Auto-generado         |
| name      | VARCHAR    | Nombre único          |
| color     | VARCHAR(7) | Color hex (`#RRGGBB`) |
| isActive  | BOOLEAN    | `true` por defecto    |
| createdAt | TIMESTAMP  | Auto-generado         |
| updatedAt | TIMESTAMP  | Actualización manual  |

</details>

---

## 🔗 Endpoints de la API

<details>
<summary><strong>Haz clic para expandir todos los endpoints</strong></summary>

### 🔓 Autenticación — `/login` y `/api/auth` (Público)

| Método | Endpoint                     | Descripción                                      |
| ------ | ---------------------------- | ------------------------------------------------ |
| POST   | `/login`                     | Login — devuelve JWT en cabecera `Authorization` y en la cookie de sesión (`__Host-tico_session` por defecto; `tico_session` con el perfil `dev`; `Secure` según la propiedad `app.session.cookie.secure`: `true` por defecto, `false` en dev). Tras 5 fallos del mismo email desde la misma IP responde 429 durante 15 minutos. Todo fallo (email inexistente, contraseña incorrecta o cuenta desactivada) da 401 con el mismo mensaje y comprueba un hash |
| POST   | `/api/auth/password/request` | Solicitar reseteo de contraseña por email; responde 200 vacío exista o no la cuenta; si el envío del email falla solo se registra en el log y la respuesta sigue siendo 200 |
| POST   | `/api/auth/password/confirm` | Confirmar reseteo con token recibido por email   |
| POST   | `/api/auth/logout`           | (Autenticado) Con la cookie exige la cabecera `X-CSRF-TOKEN`. Cierra todas las sesiones del usuario (incrementa `sessionVersion`) y borra la cookie de sesión (`__Host-tico_session` por defecto, `tico_session` con el perfil `dev`); responde 204 |
| GET    | `/api/auth/csrf`             | (Autenticado, cookie o cabecera) Devuelve `{ "headerName": "X-CSRF-TOKEN", "token": "..." }`, la prueba anti-CSRF de la sesión actual |
| GET    | `/api/auth/me`               | (Autenticado) Devuelve el usuario actual (id, nombre, email y roles) |

#### Cómo obtiene y envía el front la prueba anti-CSRF

La cookie de sesión viaja sola en cada petición, así que otra web podría falsificar una escritura. Por eso toda petición
no segura (POST, PUT, PATCH, DELETE) autenticada con la cookie debe llevar una prueba; sin ella, o con una errónea, responde 403.
Las peticiones con la cabecera `Authorization: Bearer`, `/login` y las rutas públicas no la necesitan.

1. `POST /login` (la cookie queda establecida).
2. `GET /api/auth/csrf` → `{ "headerName": "X-CSRF-TOKEN", "token": "..." }`.
3. Enviar el token en la cabecera `X-CSRF-TOKEN` en cada escritura.
4. Tras un nuevo login (o logout) pedir la prueba de nuevo: cada sesión tiene la suya y la anterior deja de valer al cerrar sesión o caducar.

La prueba es un HMAC del JWT de la sesión con `JWT_SECRET`: no se guarda nada en el servidor. Dos logins del mismo usuario en el mismo segundo producen el mismo JWT (mismas claims y expiración al segundo), es decir, la misma credencial, y por tanto la misma prueba.

### ✉️ Activación de cuenta — `/api/activation` (Público)

| Método | Endpoint                   | Descripción                                  |
| ------ | -------------------------- | -------------------------------------------- |
| POST   | `/api/activation/activate` | Activar cuenta con código recibido por email |
| POST   | `/api/activation/resend`   | Reenviar código de activación; responde 200 vacío exista o no la cuenta; si el envío del email falla solo se registra en el log y la respuesta sigue siendo 200 |

### 🎫 Tickets — `/api/tickets` (Autenticado)

| Método | Endpoint                             | Acceso      | Descripción                            |
| ------ | ------------------------------------ | ----------- | -------------------------------------- |
| POST   | `/api/tickets`                       | Autenticado | Crear un nuevo ticket (`labelIds` obligatorio: al menos una etiqueta activa; 400 si alguna etiqueta no existe o está inactiva) |
| GET    | `/api/tickets`                       | ADMIN       | Listar todos los tickets (paginado). Filtros opcionales: `status` (admite varios valores separados por coma, p. ej. `OPEN,IN_PROGRESS`), `unassigned` (`true` = solo sin asignar), `priority`, `labelId`, `assigneeId`, `search` (título, sin distinguir mayúsculas, o ID del ticket: `12`, `TIC-12` o `TICO-12`; solo los tickets nuevos usan `TIC-` en su asunto y los antiguos conservan `TICO-`); admite `page`, `size`, `sort` (`priority` y `status` se ordenan por orden de negocio: LOW→CRITICAL, OPEN→CLOSED). |
| GET    | `/api/tickets/my-tickets`            | Autenticado | Tickets creados por el usuario autenticado (paginado). Filtros opcionales: `status` (admite varios valores separados por coma, p. ej. `OPEN,IN_PROGRESS`), `unassigned` (`true` = solo sin asignar), `priority`, `labelId`, `assigneeId`, `search` (título, sin distinguir mayúsculas, o ID del ticket: `12`, `TIC-12` o `TICO-12`; solo los tickets nuevos usan `TIC-` en su asunto y los antiguos conservan `TICO-`); admite `page`, `size`, `sort` (`priority` y `status` se ordenan por orden de negocio: LOW→CRITICAL, OPEN→CLOSED). |
| GET    | `/api/tickets/assigned`              | Autenticado | Tickets asignados al usuario autenticado (solo un admin puede tener tickets asignados). Filtros opcionales: `status` (admite varios valores separados por coma, p. ej. `OPEN,IN_PROGRESS`), `unassigned` (`true` = solo sin asignar), `priority`, `labelId`, `assigneeId`, `search` (título, sin distinguir mayúsculas, o ID del ticket: `12`, `TIC-12` o `TICO-12`; solo los tickets nuevos usan `TIC-` en su asunto y los antiguos conservan `TICO-`); admite `page`, `size`, `sort` (`priority` y `status` se ordenan por orden de negocio: LOW→CRITICAL, OPEN→CLOSED). |
| GET    | `/api/tickets/{id}/detail`           | Autenticado | Obtener detalle de un ticket           |
| PATCH  | `/api/tickets/{id}/assign-admin`     | ADMIN       | Asignar admin (solo admins activos, si no 400; `version` opcional en el body; 409 si está desfasada) |
| PATCH  | `/api/tickets/{id}/priority`         | ADMIN       | Cambiar prioridad (`version` opcional en el body; 409 si está desfasada; 409 si el ticket está cerrado) |
| PATCH  | `/api/tickets/{id}/status`           | ADMIN       | Cambiar estado (`version` opcional en el body; 409 si está desfasada; 409 si el ticket está cerrado) |
| PATCH  | `/api/tickets/{id}/close`            | ADMIN       | Cerrar ticket con mensaje (`version` opcional en el body; 409 si está desfasada; 409 si ya está cerrado) |
| PATCH  | `/api/tickets/{id}/reopen`           | Autenticado | Reabrir ticket cerrado (`?version=` opcional; 409 si está desfasada) |
| POST   | `/api/tickets/{id}/labels/{labelId}` | ADMIN       | Asignar etiqueta (`?version=` opcional; 409 si está desfasada) |
| DELETE | `/api/tickets/{id}/labels/{labelId}` | ADMIN       | Quitar etiqueta (`?version=` opcional; 409 si está desfasada) |

### 💬 Mensajes — `/api/tickets/{ticketId}/messages` (Autenticado)

| Método | Endpoint                           | Descripción                              |
| ------ | ---------------------------------- | ---------------------------------------- |
| GET    | `/api/tickets/{ticketId}/messages` | Obtener mensajes de un ticket (paginado) |
| POST   | `/api/tickets/{ticketId}/messages` | Enviar un mensaje en el ticket           |

### 🏷️ Etiquetas — `/api/labels`

| Método | Endpoint                      | Acceso      | Descripción                           |
| ------ | ----------------------------- | ----------- | ------------------------------------- |
| POST   | `/api/labels`                 | ADMIN       | Crear etiqueta                        |
| GET    | `/api/labels`                 | Autenticado | Listar todas las etiquetas (paginado) |
| GET    | `/api/labels/active`          | Autenticado | Listar etiquetas activas (sin paginar) |
| GET    | `/api/labels/filter?name=...` | Autenticado | Buscar etiquetas por nombre (paginado) |
| PUT    | `/api/labels/{id}`            | ADMIN       | Editar etiqueta                       |
| PATCH  | `/api/labels/{id}/deactivate` | ADMIN       | Desactivar etiqueta                   |
| PATCH  | `/api/labels/{id}/activate`   | ADMIN       | Activar etiqueta                      |

### 👥 Usuarios — `/api/users` (ADMIN)

| Método | Endpoint                 | Descripción                                                         |
| ------ | ------------------------ | ------------------------------------------------------------------- |
| POST   | `/api/users`             | Crear usuario (empleado). Responde 201 con los campos del usuario más `activationEmailSent` y `message` (`null` si el email de activación se envió; si falló, `false` y "Usuario creado, pero no se ha podido enviar el email de activación.") |
| GET    | `/api/users`             | Listar todos los usuarios (paginado)                                |
| GET    | `/api/users/admins`      | Listar todos los administradores (paginado)                         |
| GET    | `/api/users/{id}`        | Obtener usuario por ID                                              |
| PUT    | `/api/users/{id}`        | Editar usuario. Quitar el rol ADMIN se rechaza (409) mientras tenga tickets abiertos asignados; reasígnalos antes con `assign-admin` |
| PATCH  | `/api/users/{id}/active` | Activar / desactivar usuario (con reasignación opcional de tickets) |

### 🔔 Notificaciones — `/api/notifications` (Autenticado)

| Método | Endpoint                       | Descripción                                  |
| ------ | ------------------------------ | -------------------------------------------- |
| GET    | `/api/notifications`           | Obtener notificaciones paginadas con resumen |
| GET    | `/api/notifications/unread`    | Obtener notificaciones no leídas, paginadas (`page`, `size`) |
| PUT    | `/api/notifications/{id}/read` | Marcar notificación como leída               |
| PUT    | `/api/notifications/read-all`  | Marcar todas como leídas                     |

</details>

---

## 👥 Equipo

| Rol           | Nombre                  | GitHub                                                   | LinkedIn                                                         |
| ------------- | ----------------------- | -------------------------------------------------------- | ---------------------------------------------------------------- |
| Product Owner | Leonela Rivas           | [@Leonela88](https://github.com/Leonela88)               | [LinkedIn](https://www.linkedin.com/in/leonela-rivas-28a706246/) |
| Scrum Master  | Ingrid Lopez            | [@Nuclea88](https://github.com/Nuclea88)                 | [LinkedIn](https://www.linkedin.com/in/ingrid-lopez-poveda/)     |
| Developer     | Anna Costa              | [@annahico](https://github.com/annahico)                 | [LinkedIn](https://www.linkedin.com/in/annahico/)                |
| Developer     | Maria Jose Ozta         | [@majoz-t](https://github.com/majoz-t)                   | [LinkedIn](https://www.linkedin.com/in/maria-jose-ozta)          |
| Developer     | Sukaina Hadani          | [@sukisu91-alt](https://github.com/sukisu91-alt)         | [LinkedIn](https://www.linkedin.com/in/sukaina-hadani-97161b394) |
| Developer     | Marie-Charlotte Doulcet | [@Charlottedoulcet](https://github.com/Charlottedoulcet) | [LinkedIn](https://www.linkedin.com/in/marie-charlottedoulcet/)  |

> 💙 Proyecto desarrollado durante el **FemCoders Bootcamp — 7 al 29 de abril de 2026**

---

## 🌱 Posibles mejoras futuras

- 📎 **Adjuntos en tickets** — permitir adjuntar archivos o capturas de pantalla al crear un ticket
- 📊 **Panel de estadísticas avanzado** — métricas de tickets por estado, prioridad y tiempo de resolución para el ADMIN
