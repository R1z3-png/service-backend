# Service Backend

Бэкенд на Kotlin и Spring Boot MVC. Для запуска нужен JDK 25. Укажите его каталог в `JAVA_HOME`. Gradle Wrapper скачает Gradle и зависимости при первой сборке.

## Запуск в PowerShell

Из корня проекта выполните

```powershell
.\gradlew.bat bootRun
```

В другом окне PowerShell проверьте состояние приложения

```powershell
(Invoke-RestMethod http://localhost:8080/actuator/health).status
```

Ожидаемый ответ — `UP`. Для остановки нажмите Ctrl+C в окне запуска.
Если порт занят, перед запуском задайте `$env:SERVER_PORT = '8081'` и замените порт в запросе.

## Сборка и тесты

```powershell
.\gradlew.bat clean build
```

Интеграционный тест запускает приложение на свободном порту и проверяет HTTP-ответ Actuator.
Собранный JAR можно запустить отдельно

```powershell
& "$env:JAVA_HOME\bin\java.exe" -jar .\build\libs\service-backend-0.0.1-SNAPSHOT.jar
```

## GitHub Actions

[CI](https://github.com/R1z3-png/service-backend/actions/workflows/ci.yml) запускается при каждом push, для pull request в `main` и вручную через Run workflow.

Две задачи выполняются параллельно на Ubuntu 24.04.

- `Validate OpenAPI` проверяет структуру `openapi.yaml` и ссылки на схемы. Соответствие реализации контракту эта проверка не оценивает.
- `Build and test on Java 25` выполняет `./gradlew clean build`, запускает собранный JAR и ждёт ответа `UP` от Actuator.

В разделе Artifacts доступны отчёты JUnit и HTML (`test-reports`), а после успешной проверки JAR — архив `service-backend`. Срок хранения составляет 7 дней. После проверки runner останавливает приложение.

## IntelliJ IDEA

Откройте корень проекта и дождитесь синхронизации Gradle. Для запуска используйте задачу `bootRun` или функцию `main` в `ServiceApplication.kt`.
