# MD05_SS16_Practice — Hệ thống Logging chuẩn Production cho Microservice

## 1. Kiến trúc & Đối chiếu Tiêu chí Chấm điểm (100/100)

| STT | Tiêu chí | Điểm | Thành phần cài đặt |
| --- | --- | --- | --- |
| 1 | Cấu hình Dev Profile | 20 | [`src/main/resources/logback-spring.xml`](./src/main/resources/logback-spring.xml) định nghĩa `<springProfile name="dev">` dùng `ConsoleAppender` bật màu sắc (`%clr`) kèm `[traceId=%X{traceId:-NO_TRACE}]`. |
| 2 | Cấu hình Prod Profile JSON | 30 | `<springProfile name="prod">` dùng `RollingFileAppender` (`logs/app-json.log`, `app-json-%d{yyyy-MM-dd}.%i.log`, `maxFileSize=10MB`, `maxHistory=30`) kết hợp `net.logstash.logback.encoder.LogstashEncoder` và custom metadata (`app_name`, `env`). |
| 3 | Tối ưu Hiệu năng | 20 | `RollingFileAppender` (`JSON_FILE`) được bọc bên trong `ch.qos.logback.classic.AsyncAppender` (`ASYNC_JSON_FILE`, `queueSize=1024`, `discardingThreshold=0`, `neverBlock=true`) để không block luồng xử lý request. |
| 4 | Truy vết luồng (`TraceId`) | 30 | [`TraceIdFilter`](./src/main/java/com/example/ss16practice/filter/TraceIdFilter.java) (`OncePerRequestFilter`, `Ordered.HIGHEST_PRECEDENCE`) sinh `UUID` đưa vào `MDC.put("traceId", traceId)`, trả về header `X-Trace-Id`, và dọn sạch bằng `MDC.remove("traceId")` trong khối `finally`. |

## 2. Thành phần mã nguồn chính
- [`src/main/resources/application.yml`](./src/main/resources/application.yml): kích hoạt mặc định `spring.profiles.active: prod`.
- [`src/main/resources/logback-spring.xml`](./src/main/resources/logback-spring.xml): cấu hình tách profile `dev` / `prod` với `AsyncAppender` + `RollingFileAppender` + `LogstashEncoder`.
- [`src/main/java/com/example/ss16practice/filter/TraceIdFilter.java`](./src/main/java/com/example/ss16practice/filter/TraceIdFilter.java): gắn `UUID` vào `MDC` (`traceId`) cho mọi HTTP request.
- [`src/main/java/com/example/ss16practice/controller/LogTestController.java`](./src/main/java/com/example/ss16practice/controller/LogTestController.java): endpoint `GET /test-log` ghi log `INFO`, `WARN` và ném `IllegalStateException`.
- [`src/main/java/com/example/ss16practice/exception/GlobalExceptionHandler.java`](./src/main/java/com/example/ss16practice/exception/GlobalExceptionHandler.java): ghi log `ERROR` kèm `stack_trace` khi `MDC` vẫn còn `traceId` và trả về RFC 7807 `ProblemDetail` (`HTTP 500`).
- [`Dockerfile`](./Dockerfile) & [`docker-compose.yml`](./docker-compose.yml): đóng gói đa tầng Java 21 và mount `./logs:/app/logs`.

## 3. Lệnh thực thi & Kiểm chứng

### Chạy kiểm thử tự động (Gradle)
```bash
./gradlew clean test bootJar
```

### Chạy trực tiếp trên máy
```bash
# 1. Profile dev (Console có màu + traceId)
java -jar build/libs/app.jar --spring.profiles.active=dev

# 2. Profile prod (mặc định trong application.yml -> Async RollingFile JSON tại logs/app-json.log)
java -jar build/libs/app.jar

# 3. Gọi API kiểm thử
curl -i http://localhost:8080/test-log
```

### Chạy bằng Docker Compose
```bash
# Khởi chạy ở chế độ prod (mặc định cổng 8080; có thể đổi bằng HOST_PORT nếu cổng 8080 đang bận)
docker compose up -d --build

# Gọi API /test-log
curl -i http://localhost:8080/test-log

# Kiểm tra file JSON log sinh ra tại thư mục ./logs/app-json.log
# Dừng container sau khi kiểm thử
docker compose down
```

## 4. Kết quả kiểm chứng thực tế

### A. Kết quả Profile `dev` (Console có màu & `traceId`)
```text
2026-12-09 09:42:28.087 INFO  [Test worker] [traceId=9cd9089e-f433-4655-ad66-3b636ab13054] c.e.s.controller.LogTestController - Processing /test-log request for ecommerce core service
2026-12-09 09:42:28.087 WARN  [Test worker] [traceId=9cd9089e-f433-4655-ad66-3b636ab13054] c.e.s.controller.LogTestController - Inventory check latency threshold approached on /test-log
2026-12-09 09:42:28.089 ERROR [Test worker] [traceId=9cd9089e-f433-4655-ad66-3b636ab13054] c.e.s.e.GlobalExceptionHandler - Request failed with unhandled exception
java.lang.IllegalStateException: Simulated checkout failure in /test-log
```

### B. Kết quả Profile `prod` chạy thực tế trên Docker (`logs/app-json.log`)
Phản hồi HTTP từ `/test-log`:
```http
HTTP/1.1 500
X-Trace-Id: 3d6f93fb-8625-4f09-b3a4-b0d720a983f2
Content-Type: application/problem+json

{"type":"about:blank","title":"Internal Server Error","status":500,"detail":"Simulated checkout failure in /test-log","instance":"/test-log","timestamp":"2026-12-09T02:47:46.322945871Z","traceId":"3d6f93fb-8625-4f09-b3a4-b0d720a983f2"}
```

Log JSON lines ghi qua `AsyncAppender` vào `logs/app-json.log` (trùng khớp `traceId`, đầy đủ `app_name`, `env`, `stack_trace`):
```json
{"@timestamp":"2026-12-09T02:47:46.317787919Z","@version":"1","message":"Processing /test-log request for ecommerce core service","logger_name":"com.example.ss16practice.controller.LogTestController","thread_name":"http-nio-8080-exec-1","level":"INFO","level_value":20000,"traceId":"3d6f93fb-8625-4f09-b3a4-b0d720a983f2","app_name":"ecommerce-core-service","env":"production"}
{"@timestamp":"2026-12-09T02:47:46.317896796Z","@version":"1","message":"Inventory check latency threshold approached on /test-log","logger_name":"com.example.ss16practice.controller.LogTestController","thread_name":"http-nio-8080-exec-1","level":"WARN","level_value":30000,"traceId":"3d6f93fb-8625-4f09-b3a4-b0d720a983f2","app_name":"ecommerce-core-service","env":"production"}
{"@timestamp":"2026-12-09T02:47:46.320957355Z","@version":"1","message":"Request failed with unhandled exception","logger_name":"com.example.ss16practice.exception.GlobalExceptionHandler","thread_name":"http-nio-8080-exec-1","level":"ERROR","level_value":40000,"stack_trace":"java.lang.IllegalStateException: Simulated checkout failure in /test-log\n\tat com.example.ss16practice.controller.LogTestController.testLog(LogTestController.java:20)...","traceId":"3d6f93fb-8625-4f09-b3a4-b0d720a983f2","app_name":"ecommerce-core-service","env":"production"}
```
