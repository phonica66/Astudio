# Запуск на другом ПК (финальная инструкция)

Ниже пошагово, чтобы человек запустил проект без знания структуры БД.

## 1) Что передать вместе с проектом

1. Передай всю папку `demo` целиком.
2. Убедись, что в ней есть:
   - `demo/mvnw`
   - `demo/mvnw.cmd`
   - `demo/.mvn/wrapper/maven-wrapper.properties`
   - `demo/setup-db.cmd`
   - `demo/run-demo.cmd`
3. Рекомендуется: положи portable JDK в `demo/jdk` (тогда Java отдельно ставить не нужно).

## 2) Что нужно на другом ПК

1. Установленный PostgreSQL (сервер запущен).
2. Логин/пароль PostgreSQL пользователя (обычно `postgres`).
3. Интернет на первый запуск (чтобы `mvnw` скачал Maven и зависимости).

## 3) Создать базу Astudio автоматически

Открыть `cmd` в корне проекта и выполнить:

```cmd
set ASTUDIO_DB_USER=postgres
set ASTUDIO_DB_PASSWORD=your_password
demo\setup-db.cmd
```

Скрипт сам создаст БД `Astudio`, если ее нет.

## 4) Запустить приложение

В том же `cmd`:

```cmd
set ASTUDIO_DB_URL=jdbc:postgresql://localhost:5432/Astudio
set ASTUDIO_DB_USER=postgres
set ASTUDIO_DB_PASSWORD=your_password
demo\run-demo.cmd
```

Таблицы внутри БД приложение создаст само при первом успешном старте.

## 5) Перенести ваши данные (опционально)

1. На вашем ПК взять бэкапы из `%USERPROFILE%\.astudio\backups`.
2. Скопировать `.sql` на другой ПК в такой же путь `%USERPROFILE%\.astudio\backups`.
3. Запустить приложение.

Если БД пустая, приложение восстановит данные из последнего бэкапа автоматически.

## 6) Если что-то не запускается

1. Ошибка про Java: нужен JDK 17+ (или папка `demo/jdk`).
2. Ошибка `DB init failed`/`password authentication failed`: неверный пароль в `ASTUDIO_DB_PASSWORD`.
3. Ошибка `psql not found`: поставить PostgreSQL с command-line tools или добавить `psql` в `PATH`.
