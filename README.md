# Astudio

Astudio — desktop-приложение для управления студией услуг (JavaFX + PostgreSQL).

## Что умеет система

- регистрация, вход и восстановление пароля;
- роли пользователей: `USER`, `MANAGER`, `ADMIN`;
- запись клиентов на услуги;
- управление статусами записей (ожидание, подтверждено, отменено, выполнено, no-show);
- управление прайсом услуг;
- склад и учет расходов;
- учет транзакций (доход/расход) и расчет показателей;
- блокировка/разблокировка пользователей;
- автоматические backup-снимки БД и авто-восстановление из последнего бэкапа.

## Технологии

- Java 17
- JavaFX 21
- Maven
- PostgreSQL

## Требования

- JDK 17+ (рекомендуется Temurin/OpenJDK 17)
- PostgreSQL 14+ (обычно подходит и 13+)
- Maven 3.9+ (или `mvnd`)

## Быстрый старт (Windows PowerShell)

1. Создайте БД в PostgreSQL, например `Astudio`.
2. Задайте переменные окружения:

```powershell
$env:ASTUDIO_DB_URL="jdbc:postgresql://localhost:5432/Astudio"
$env:ASTUDIO_DB_USER="postgres"
$env:ASTUDIO_DB_PASSWORD="your_password"
```

3. (Опционально) задайте стартовые данные системных ролей:

```powershell
$env:ASTUDIO_ADMIN_PHONE="admin"
$env:ASTUDIO_ADMIN_PASSWORD="change_me_admin"
$env:ASTUDIO_MANAGER_PHONE="manager"
$env:ASTUDIO_MANAGER_PASSWORD="change_me_manager"
```

4. Запустите приложение:

```powershell
cd demo
mvn javafx:run
```

Если у вас установлен только Maven Daemon (`mvnd`), используйте:

```powershell
& "C:\Tools\apache-maven-3.9.6\bin\mvnd.cmd" -f pom.xml javafx:run
```

## Переменные окружения

Обязательные для реального запуска:

- `ASTUDIO_DB_URL`
- `ASTUDIO_DB_USER`
- `ASTUDIO_DB_PASSWORD`

Необязательные:

- `ASTUDIO_ADMIN_PHONE`
- `ASTUDIO_ADMIN_PASSWORD`
- `ASTUDIO_MANAGER_PHONE`
- `ASTUDIO_MANAGER_PASSWORD`
- `ASTUDIO_BACKUP_DIR` (путь для backup-файлов; по умолчанию `%USERPROFILE%\.astudio\backups`)

## Безопасность

- В репозиторий не должны попадать реальные пароли/токены.
- Используйте переменные окружения, а не хардкод в коде.
- После первого запуска смените дефолтные пароли системных учетных записей.

## Структура проекта

```text
Astudio/
  demo/
    src/main/java/example/com/   # Java-код приложения
    src/main/resources/fxml/     # FXML-экраны
    src/main/resources/styles.css
    pom.xml
```

## Частые проблемы

### 1) `mvn` не найден

Установите Maven или используйте `mvnd.cmd` по полному пути.

### 2) Приложение падает на старте с `DB init failed`

Проверьте:

- доступен ли PostgreSQL на `localhost:5432`;
- корректны ли `ASTUDIO_DB_USER` и `ASTUDIO_DB_PASSWORD`;
- существует ли БД из `ASTUDIO_DB_URL`.

### 3) Запускается Java 8 вместо Java 17

Проверьте:

```powershell
java -version
```

Должна быть версия `17.x`.

## Лицензия

Добавьте здесь выбранную лицензию (например, MIT), если планируете публичное использование.
