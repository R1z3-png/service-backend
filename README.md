# Service Backend

Бэкенд на Kotlin и Spring Boot MVC. Для запуска нужен JDK 25. Укажите его каталог в `JAVA_HOME`. Gradle Wrapper скачает Gradle и зависимости при первой сборке.

## Запуск в PowerShell

Для основного API нужны Docker с Compose и JDK 25. Из корня проекта выполните

```powershell
docker compose up -d --wait postgres
.\gradlew.bat bootRun
```

В другом окне PowerShell проверьте состояние приложения

```powershell
(Invoke-RestMethod http://localhost:8080/actuator/health).status
```

Ожидаемый ответ — `UP`. Для остановки нажмите Ctrl+C в окне запуска.
Если порт занят, перед запуском задайте `$env:SERVER_PORT = '8081'` и замените порт в запросе.

## Бронирования

PostgreSQL 17 доступен на `127.0.0.1:5432`. База и пользователь — `bookings`. Для изменения порта и локального пароля задайте `DB_PORT` и `DB_PASSWORD` перед первым запуском Compose и приложения. Команда `docker compose down` остановит контейнер и сохранит данные в томе.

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

Тесты бронирований создают отдельную временную схему PostgreSQL, применяют миграции и проверяют API, включая одновременные запросы на один интервал.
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
