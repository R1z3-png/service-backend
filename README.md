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

## IntelliJ IDEA

Откройте корень проекта и дождитесь синхронизации Gradle. Для запуска используйте задачу `bootRun` или функцию `main` в `ServiceApplication.kt`.
