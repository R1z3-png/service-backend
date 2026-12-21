# Service Backend

Сервис бронирования переговорных на Kotlin и Spring Boot MVC. [Контракт OpenAPI 3.1](openapi.yaml) описывает создание, поиск и отмену заявок.

[Успешный запуск CI № 3](https://github.com/R1z3-png/service-backend/actions/runs/50753905497) для коммита `aedbe19` в ветке `main`.

## Запуск в PowerShell

Понадобятся JDK 25 и запущенный Docker с Compose. Укажите каталог JDK в `JAVA_HOME`. Выполняйте команды из корня проекта. При первой сборке Gradle Wrapper скачает Gradle и зависимости.

### 1. Запустите PostgreSQL 17

```powershell
docker compose up -d --wait postgres
docker compose ps postgres
```

Дождитесь статуса `healthy`. По умолчанию база доступна на `127.0.0.1:5432`. Имя базы и пользователя — `bookings`. Чтобы изменить порт или пароль, задайте `DB_PORT` и `DB_PASSWORD` в этом окне PowerShell до первого запуска Compose.

### 2. Запустите приложение

В том же окне выполните команду и оставьте процесс запущенным.

```powershell
.\gradlew.bat bootRun
```

Если порт 8080 занят, перед запуском задайте `$env:SERVER_PORT = '8081'` и замените порт в запросах.

### 3. Проверьте запуск

В другом окне PowerShell запросите состояние сервиса и список заявок.

```powershell
(Invoke-RestMethod http://localhost:8080/actuator/health).status
Invoke-RestMethod http://localhost:8080/bookings | ConvertTo-Json -Depth 5
```

Первая команда должна вернуть `UP`. На новой базе вторая вернёт страницу с пустым массивом `items` и `hasNext: false`.

### 4. Остановите сервис

Нажмите Ctrl+C в окне приложения. Затем остановите контейнер PostgreSQL. Данные сохранятся в томе `bookings-data`.

```powershell
docker compose down
```

## Бронирования

При запуске Spring Boot применяет Flyway из `src/main/resources/db/migration`. Миграция V1 создаёт переговорные 1, 2 и 3 без заявок. Для изменений схемы добавляйте V2, V3 и следующие файлы. Содержимое применённых миграций сохраняйте без изменений.

```powershell
$headers = @{ 'Idempotency-Key' = [guid]::NewGuid().ToString() }
$body = @{
    roomId = 1
    email = 'user@example.com'
    startsAt = '2027-01-15T10:00:00+03:00'
    endsAt = '2027-01-15T11:00:00+03:00'
} | ConvertTo-Json
$booking = Invoke-RestMethod http://localhost:8080/bookings -Method Post -Headers $headers -ContentType application/json -Body $body
Invoke-RestMethod "http://localhost:8080/bookings/$($booking.id)"
Invoke-RestMethod "http://localhost:8080/bookings/$($booking.id)/cancellations" -Method Post
```

До отмены новая заявка с другим ключом на ту же комнату и точную пару моментов начала и конца вернёт 409. Пересечение с другими границами допустимо. Повтор с исходным ключом и теми же данными возвращает исходный ответ. Текущий статус доступен через GET.

## Сборка и тесты

```powershell
docker compose up -d --wait postgres
.\gradlew.bat clean build
```

Интеграционные тесты создают временную схему PostgreSQL и применяют миграции. Они проверяют создание и отмену заявок, сохранение данных после перезапуска приложения и одновременное бронирование одного интервала двумя клиентами.
Собранный JAR можно запустить отдельно

```powershell
& "$env:JAVA_HOME\bin\java.exe" -jar .\build\libs\service-backend-0.0.1-SNAPSHOT.jar
```

## GitHub Actions

[CI](https://github.com/R1z3-png/service-backend/actions/workflows/ci.yml) запускается при каждом push, для pull request в `main` и вручную через Run workflow.

Две задачи выполняются параллельно на Ubuntu 24.04.

- `Validate OpenAPI` проверяет структуру `openapi.yaml` и ссылки на схемы. Соответствие реализации контракту эта проверка не оценивает.
- `Build and test on Java 25` поднимает PostgreSQL через Compose, выполняет `./gradlew clean build`, запускает собранный JAR и ждёт ответа `UP` от Actuator.

В разделе Artifacts доступны отчёты JUnit и HTML (`test-reports`), а после успешной проверки JAR — архив `service-backend`. Срок хранения составляет 7 дней. После проверки runner останавливает приложение.

## IntelliJ IDEA

Откройте корень проекта и дождитесь синхронизации Gradle. Для запуска используйте задачу `bootRun` или функцию `main` в `ServiceApplication.kt`.
