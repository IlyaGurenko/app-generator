# app-generator

Сервис генерации тестовых банковских реестров фиксированной ширины и прямой загрузки проводок в Oracle (`GRU.GRU_VISTA_TAB`) для контура `itone-pipeline`. Доставляет сгенерированные файлы в `app-publisher` и асинхронно регистрирует сгенерированные счета в `app-dispatcher`.

## Стек

- **Язык:** Java 21
- **Сборка:** Gradle 8.10, Shadow JAR (`com.github.johnrengelman.shadow:7.1.2`, артефакт `build/libs/app-generator-1.0-all.jar`, точка входа `ru.itone.illya4gurenko.GenerateFilesApp`)
- **HTTP-сервер:** встроенный `com.sun.net.httpserver.HttpServer` (без Spring Boot)
- **Транспорт и сериализация:** Apache HttpClient 5 (`5.3.1`), `java.net.http.HttpClient`, gRPC (`1.62.2`) и Protobuf (`3.25.3`, `file_service.proto`), Jackson (`2.17.0`), SnakeYAML (`2.2`)
- **Генерация данных:** DataFaker (`2.1.0`, локаль `ru`)
- **Базы данных и миграции:** PostgreSQL (`42.7.4`) + HikariCP (`5.1.0`) + Liquibase (`4.29.2`), Oracle JDBC (`ojdbc11:23.3.0.23.09`)
- **Наблюдаемость:** SLF4J `2.0.12` + Logback `1.5.3`, Micrometer `1.13.6` + Prometheus (`MetricsHttpServer`), OpenTelemetry SDK `1.43.0` + OTLP gRPC exporter (`TracingRegistry`)
- **Тестирование:** JUnit 5 (`5.10.0`), Mockito (`5.11.0`), JaCoCo

## Архитектура и логика работы

При старте `GenerateFilesApp` поднимает встроенный HTTP-сервер (`8080`) с обёрткой трассировки `TracingHttpHandler`, инициализирует пул соединений PostgreSQL и накатывает миграции Liquibase (`PostgresDataSourceManager`), запускает фоновый воркер синхронизации счетов (`DispatcherSyncWorker`) и management-сервер метрик (`MetricsHttpServer` на порту `8090`).

```text
POST /api/parametres --> ParametersHandler (пул file-gen-worker, 10 потоков)
                           |
                           v
                  GenerateEnrollVisitor
                    |-- запись файла в app-generator.files.file.out
                    |-- доставка: gRPC / HTTP Multipart / HTTP Chunked / shared dir --> app-publisher
                    +-- вставка счетов --> PostgreSQL (ACC_GEN_FILES.temp_generate_account -> generate_account)
                                                               |
                                                               v
                                                      DispatcherSyncWorker
                                                        |-- POST /register-account ---> app-dispatcher
                                                        +-- GET /check-register/{uuid}

POST /api/db/populate --> DbPopulateHandler (пул db-populate-worker, 5 потоков)
                            +-- DatabaseService (batch 1000) --> Oracle (GRU.GRU_VISTA_TAB)
```

Основные потоки обработки:

- **Генерация файлов (`ParametersHandler`, `GenerateEnrollVisitor`, `DataFakerGeneratorService`):**
  - Имя файла формируется `TitleFile` (`Z<bank><filial>.<nameAES>_ENROLL<n>.<julianDay>`).
  - Файл состоит из заголовка `Header` (`IMMEDIATE` или `INTIME`), строк тела фиксированной длины 152 символа (счёт в позициях `100..130`, кодировка `UTF-8`) и трейлера `Footer`.
  - При `percentage.invalid > 0` часть файлов намеренно повреждается по 7 сценариям: битый заголовок, несовпадение числа записей, битый трейлер, повреждённая строка клиента, неверная кодировка (`Windows-1251`/`KOI8-R`), пустой файл, файл из пробельных символов.
  - Счета из валидных файлов буферизуются батчами по 1000 записей в `ACC_GEN_FILES.temp_generate_account`, затем атомарно переносятся в `ACC_GEN_FILES.generate_account` (`ON CONFLICT DO NOTHING`) через `AccountDispatcherDao`.
  - Выбор транспорта доставки выполняется по приоритету включённых флагов: `grpc` (`StreamGrpcSenderService`) -> `multipart` (`ApacheMultipartSenderService`) -> `chunked` (`ChunkedFileSenderService`). Если все флаги выключены, файл остаётся в выходном каталоге для сканирования `app-publisher` через общий том.
- **Синхронизация счетов с `app-dispatcher` (`DispatcherSyncWorker`, `DispatcherClient`):**
  - Раз в `poll-interval-ms` захватывает до `batch-size` незарегистрированных счетов из `ACC_GEN_FILES.generate_account` через `FOR UPDATE SKIP LOCKED`, фиксирует запись в `ACC_GEN_FILES.transaction_dispatcher`.
  - Отправляет пачку в `POST /register-account` и опрашивает `GET /check-register/{batchUuid}` каждые 500 мс (таймаут 60 с). При `COMPLETED` выставляет `is_register_dispatcher = true`, при ошибке или таймауте освобождает `batch_uuid` для повторной отправки.
- **Прямая запись в Oracle (`DbPopulateHandler`, `DatabaseService`):** генерирует объекты `GruVistaTab` и выполняет пакетную вставку (`BATCH_SIZE = 1000`) в `GRU.GRU_VISTA_TAB` в обход `app-publisher`.

Таблицы PostgreSQL (схема `"ACC_GEN_FILES"`, миграция `src/main/resources/db/changelog/001-create-schema-and-tables.sql`, служебные таблицы Liquibase `databasechangelog_generator` / `databasechangeloglock_generator`):

- `temp_generate_account` — временный буфер сгенерированных счетов;
- `generate_account` — реестр уникальных счетов и флаг `is_register_dispatcher` (частичный индекс на незарегистрированных счетах);
- `transaction_dispatcher` — журнал отправленных пачек (`batch_uuid`, `status`, `request_payload`, `response_payload`, `http_status`, `accounts_count`).

Прикладные метрики (`MetricsRegistry`): `itone_generator_files_total{type}`, `itone_generator_send_total{channel,result}`, `itone_generator_dispatcher_sync_total{result}` и стандартные JVM/CPU-биндеры Micrometer.

## API и эндпоинты

### Прикладной HTTP API (порт `8080`)

| Метод | Путь | Назначение |
|---|---|---|
| `POST` | `/api/parametres` | Асинхронный запуск генерации файлов (`ParametersRequestDto`: `codeBank`, `codeFilial`, `nameAES`, `countRecords`, `countFiles`, `inTime`). Возвращает `200 OK` после постановки задачи в пул |
| `POST` | `/api/db/populate` | Асинхронная пакетная вставка записей в `GRU.GRU_VISTA_TAB` (`DbPopulateRequestDto`: `countRecords`) |

Пример запроса генерации файлов (см. также `rest-api.http`):

```json
{
  "codeBank": 1,
  "codeFilial": 2,
  "nameAES": "GPB",
  "countRecords": 100,
  "countFiles": 1,
  "inTime": null
}
```

### Аутентификация

- Оба прикладных эндпоинта требуют заголовки `X-Auth-User` и `X-Auth-Password` (`AuthService`, белый список пользователей `q1`, `q2`, `q3`).
- Если существует файл AES-ключа (`app-generator.files.crypto.key.path`, по умолчанию `./config/secret.key`), `X-Auth-Password` должен содержать Base64-шифртекст AES (`AESCryptoService`). Для шифрования/расшифровки вручную предусмотрена консольная утилита `ru.itone.illya4gurenko.CryptoApp`.
- Если файл ключа отсутствует, шифрование отключается и сравнивается открытый пароль.

### Метрики и исходящие протоколы

- `GET http://localhost:8090/actuator/prometheus` — метрики Prometheus на выделенном порту `app-generator.metrics.port` (`8090`). Отдельного HTTP health-эндпоинта нет.
- Исходящий gRPC: `ru.itone.illya4gurenko.grpc.FileUploadService/uploadFile` (`file_service.proto`).
- Исходящие вызовы в `app-dispatcher`: HTTP Basic Auth на `POST /register-account` и `GET /check-register/{batchUuid}`.
- Экспорт трейсов: OTLP gRPC на `OTEL_EXPORTER_OTLP_ENDPOINT` (по умолчанию `http://tempo:4317`).

## Конфигурация

Локальная конфигурация хранится в `src/main/resources/application.yaml`. Внешний файл (`.yaml`, `.yml` или `.properties`) подключается через JVM-аргумент `-Dapp-generator.file.property=/path/to/application.yaml`.

Приоритет источников в `AppConfig`: системные свойства JVM (`-Dfile.out`, `-Dcrypto.key`, `-Dapp-generator.file.logback`) > `sys-config-server` > внешний файл / classpath `application.yaml`.

Ключевые параметры `application.yaml`:

| Параметр | По умолчанию | Назначение |
|---|---|---|
| `app-generator.files.server.port` | `8080` | Порт HTTP API |
| `app-generator.metrics.port` | `8090` | Порт сервера метрик `/actuator/prometheus` |
| `app-generator.files.file.out` | `./generated` | Каталог сохранения файлов |
| `app-generator.files.file.send.{multipart,chunked,grpc}.enabled` | `true` / `false` / `false` | Включение способа доставки (в `config-server` для Docker все `false` — используется общий том) |
| `app-generator.files.receiver.url` | `http://localhost:8081/api/files/upload` | HTTP URL приёмника (`app-publisher`) |
| `app-generator.files.grpc.receiver.url` | `localhost:9090` | gRPC-адрес приёмника (`app-publisher`) |
| `app-generator.files.percentage.invalid` | `0` | Доля намеренно повреждённых файлов (`0`–`100`) |
| `app-generator.db.{url,user,password}` | `jdbc:oracle:thin:@//localhost:1521/XE`, `acc_app_adapter` | Параметры Oracle для `/api/db/populate` |
| `app-generator.pg.{url,user,password}` | `jdbc:postgresql://localhost:5432/itone_db`, `itone_user` | Параметры PostgreSQL (`pool.max-size: 10`, `pool.min-idle: 2`) |
| `app-generator.dispatcher.{url,username,password}` | `http://localhost:8085`, `generate-files` | Подключение к `app-dispatcher` |
| `app-generator.dispatcher.target.{jdbc-url,type}` | `jdbc:postgresql://localhost:5432/itone_db`, `POSTGRESQL` | Регистрируемый целевой источник данных |
| `app-generator.dispatcher.{batch-size,poll-interval-ms}` | `500`, `3000` | Размер пачки и интервал опроса очереди |
| `app-generator.dispatcher.unregistered-percent` | `0` | Доля счетов, намеренно не передаваемых в `app-dispatcher` |
| `app-generator.dispatcher.invalid-url-percent` | `0` | Доля счетов, регистрируемых с `invalid-url` (`jdbc:postgresql://localhost:5999/fake_db`) |

Интеграция с `sys-config-server` (`ConfigServerBootstrap`, переменные окружения или `-D`):

| Переменная | По умолчанию | Назначение |
|---|---|---|
| `SYS_CONFIG_ENABLED` | `false` | Включение загрузки конфигурации из `sys-config-server` |
| `SYS_CONFIG_SERVER_URL` | `http://sys-config-server:8080` | Базовый URL конфиг-сервера (сам факт задания также включает загрузку, если `SYS_CONFIG_ENABLED` не равен `false`) |
| `SYS_CONFIG_APPLICATION` | `app-generator` | Имя приложения в запросе `/api/v1/config/{application}/{profile}` |
| `SYS_CONFIG_PROFILE` | `docker` | Профиль конфигурации |
| `SYS_CONFIG_RETRIES` | `10` | Число попыток загрузки при старте |
| `SYS_CONFIG_RETRY_DELAY_MS` | `3000` | Пауза между попытками, мс |
| `SYS_CONFIG_FAIL_FAST` | `true` | Прерывать запуск при недоступности конфиг-сервера |

Переменные трейсинга (`TracingRegistry`): `OTEL_SDK_DISABLED` (`false`), `OTEL_EXPORTER_OTLP_ENDPOINT` (`http://tempo:4317`), `OTEL_SERVICE_NAME` (`app-generator`).

Логирование (`src/main/resources/file-logback.xml`, внешний файл через `-Dapp-generator.file.logback`): консоль и ротируемый файл `${app-generator.dynamic.log.path:-./logs}/app.log` (25 MB, 3 дня, лимит 1 GB). Формат:

```text
%d{yyyy-MM-dd HH:mm:ss.SSS} [%thread] %-5level %logger{36} - %msg%n
```

## Локальный запуск

Требуется **JDK 21** и запущенный PostgreSQL (`localhost:5432/itone_db`, пользователь `itone_user`). Для полного сценария также нужны `app-publisher` (`8081`/`9090`), `app-dispatcher` (`8085`) и Oracle (`1521/XE` для `/api/db/populate`).

1. Сборка fat JAR:

```bash
./gradlew clean shadowJar -x test
```

Windows PowerShell:

```powershell
.\gradlew.bat clean shadowJar -x test
```

2. Запуск JAR локально (без локального Tempo отключите OTLP-экспорт):

```bash
OTEL_SDK_DISABLED=true java -jar build/libs/app-generator-1.0-all.jar
```

С внешними конфигами:

```bash
java \
  -Dapp-generator.file.property=./config/application.yaml \
  -Dapp-generator.file.logback=./config/file-logback.xml \
  -jar build/libs/app-generator-1.0-all.jar
```

3. Запуск в Docker через `docker-compose.yml` (требует внешней сети `food_bridge` и файлов `./config/application.yaml`, `./config/file-logback.xml`):

```bash
docker network create food_bridge
docker compose up -d --build
```

4. Проверка метрик и API:

```bash
curl http://localhost:8090/actuator/prometheus

curl -X POST http://localhost:8080/api/parametres \
  -H "Content-Type: application/json" \
  -H "X-Auth-User: q1" \
  -H "X-Auth-Password: 12345678" \
  -d '{"codeBank":1,"codeFilial":2,"nameAES":"GPB","countRecords":10,"countFiles":1}'
```

Если в `./config/secret.key` присутствует AES-ключ, в `X-Auth-Password` передаётся зашифрованное значение вместо `12345678`.

## Тестирование

Требуется **JDK 21**.

Запуск unit-тестов (`src/test/java`):

```bash
./gradlew test
```

Windows PowerShell:

```powershell
.\gradlew.bat test
```

Генерация отчёта покрытия JaCoCo:

```bash
./gradlew test jacocoTestReport
```

В `build.gradle` объявлен source set `integrationTest` (`src/integrationTest/java`, класс `AppIntegrationTest`), но отдельная Gradle-задача типа `Test` для него не зарегистрирована. Компиляция интеграционного теста проверяется командой `./gradlew compileIntegrationTestJava`, запуск `AppIntegrationTest` выполняется напрямую из IDE (поднимает локальный `HttpServer` на порту `8089`).
