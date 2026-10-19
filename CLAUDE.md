# b2b-intern

<!-- TODO: 1–2 câu mô tả project làm gì, ai dùng. -->

## Stack
- Java 17 (Gradle toolchain), Spring Boot 3.3.4, Gradle Kotlin DSL (`build.gradle.kts`)
- Spring Web, Validation, Actuator
- **Spring Data JDBC** (không phải JPA/Hibernate)
- PostgreSQL + Flyway
- Test: JUnit 5, Mockito, Testcontainers (PostgreSQL), ArchUnit
- Log JSON qua logstash-logback-encoder, có `traceId` trong MDC

## Lệnh thường dùng
- Build: `./gradlew build`
- Chạy app: `./gradlew bootRun`
- Toàn bộ test: `./gradlew test`
- Một test: `./gradlew test --tests "com.company.<...>.TenTest"`
- Integration test cần **Docker đang chạy** (Testcontainers). `DOCKER_API_VERSION=1.44` đã được set trong `build.gradle.kts`, không xoá.

Luôn dùng `./gradlew`, không dùng `gradle` cài global.

## Kiến trúc (Clean Architecture, được ArchUnit kiểm tra)
<!-- TODO: sửa tên package cho đúng với project thật. -->
```
com.company.<app>
├── domain/          # model, business rule – không phụ thuộc Spring
├── application/     # use case, port (interface)
├── infrastructure/  # repository Spring Data JDBC, adapter bên ngoài
└── web/             # controller, DTO request/response, exception handler
```
- Phụ thuộc chỉ đi vào trong: `web`/`infrastructure` → `application` → `domain`.
- `domain` không import `org.springframework.*`.
- Khi thêm class mới, đặt đúng tầng. Nếu test ArchUnit fail thì sửa code, **không sửa hay tắt rule ArchUnit** trừ khi mình đồng ý.

## Persistence: Spring Data JDBC
- Không dùng `@Entity`, `jakarta.persistence.*`, lazy loading hay `EntityManager`. Không thêm JPA/Hibernate.
- Dùng `@Table`, `@Id`, `@Column` của `org.springframework.data.*`.
- Thiết kế theo aggregate: một repository cho mỗi aggregate root; tham chiếu aggregate khác bằng id hoặc `AggregateReference`.
- Truy vấn phức tạp dùng `@Query` với SQL thuần hoặc `JdbcClient`/`NamedParameterJdbcTemplate`; luôn dùng tham số, không nối chuỗi SQL.

## Database migration (Flyway)
- File ở `src/main/resources/db/migration`, đặt tên `V<số>__<mo_ta>.sql` (ví dụ `V3__add_order_status.sql`).
- **Không bao giờ sửa migration đã chạy.** Muốn đổi schema thì tạo migration mới.
- Mỗi thay đổi schema phải đi kèm migration; không để Spring tự tạo bảng.

## REST API
- Controller chỉ nhận/trả DTO (ưu tiên `record`), không trả domain object trực tiếp.
- Validate input bằng `@Valid` + annotation của Jakarta Validation trên DTO.
- Xử lý lỗi tập trung bằng `@RestControllerAdvice`, trả về `ProblemDetail` (RFC 7807).
- URL dạng danh từ số nhiều (`/api/v1/orders`), đúng HTTP method và status code.

## Logging
- Dùng SLF4J (`private static final Logger log = LoggerFactory.getLogger(...)`), không dùng `System.out.println`.
- Log có cấu trúc, message ngắn gọn; `traceId` đã có trong MDC, không tự nối vào message.
- Không log mật khẩu, token, thông tin cá nhân.

## Testing
- Unit test: JUnit 5 + Mockito cho `domain` và `application`, không khởi động Spring.
- Integration test: `@SpringBootTest` hoặc `@DataJdbcTest` + Testcontainers PostgreSQL (`@ServiceConnection`). **Không dùng H2.**
- Controller test: `@WebMvcTest` + `MockMvc`.
- Bug fix: viết test tái hiện lỗi trước, rồi mới sửa.
- Chạy `./gradlew test` và đảm bảo pass trước khi báo xong việc.

## Java 17
- Được dùng: `record`, text block, switch expression, `instanceof` pattern matching.
- **Không dùng tính năng Java 21+** (virtual threads, record patterns, pattern matching trong `switch`, sequenced collections).

## Cấu hình & bảo mật
- Cấu hình trong `application.yml`, giá trị nhạy cảm lấy từ biến môi trường (`${DB_PASSWORD}`), không hardcode.
- Actuator: chỉ expose `health` và `info` ra ngoài.

## Hỏi trước khi làm
- Nâng version Spring Boot, Java hoặc Gradle plugin.
- Thêm dependency mới vào `build.gradle.kts`.
- Xoá/đổi tên bảng, cột, hoặc migration.
- Sửa hay tắt rule ArchUnit.

## Skill ECC nên dùng
- `springboot-patterns`, `springboot-tdd`, `springboot-security`, `springboot-verification`
- `api-design`, `database-migrations`, `postgres-patterns`, `docker-patterns`
- Review: agent `java-reviewer`, `database-reviewer`; lỗi build: `java-build-resolver`
- Bỏ qua `jpa-patterns` (project dùng Spring Data JDBC).
