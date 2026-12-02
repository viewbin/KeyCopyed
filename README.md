# Key Copyed 1.0

Android-приложение (`copyed.key.private`): слепок ключа по фото → правка узора → чертёж 1:1 (PDF/SVG/DXF).

## Сборка
Залейте папку в репозиторий GitHub — Actions (`.github/workflows/build.yml`) соберёт `app-debug.apk`
(вкладка Actions → Artifacts). Либо локально: `gradle assembleDebug` (Gradle 8.7, JDK 17).

## Как пользоваться
1. Фото ключа сверху на контрастном фоне (или на экране «Светового стола») рядом с банковской картой.
2. Масштаб: две точки на карте → 85,6 мм.
3. Силуэт: тап по ключу, порог/сглаживание.
4. Узор: перетащите точки режущей грани, сохраните, экспортируйте чертёж.

Namespace кода — `copyed.key.app` (слово `private` недопустимо в пакете R-класса), applicationId — `copyed.key.private`.
