<p align="right"><a href="README.md">English</a> | <strong>Русский</strong></p>

<p align="center"><img src="docs/img/icon.svg" width="112" alt="Zenkai Screen Recorder"></p>

<h1 align="center">Zenkai Screen Recorder</h1>

<p align="center">
  Автономный open-source рекордер экрана для Android с приоритетом надёжности файлов и плавным интерфейсом 120 Гц.<br>
  Без рекламы, аналитики, телеметрии и аккаунтов · 25 встроенных языков · GNU GPL-3.0-or-later.
</p>

<p align="center">
  <a href="https://github.com/treeplaceofficial/Zenkai/releases/latest"><img src="https://img.shields.io/github/v/release/treeplaceofficial/Zenkai?label=Release&color=E53935&style=flat-square" alt="Последний релиз"></a>
  <a href="https://github.com/treeplaceofficial/Zenkai/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/treeplaceofficial/Zenkai/ci.yml?branch=main&label=CI&style=flat-square" alt="Статус CI"></a>
  <a href="https://github.com/treeplaceofficial/Zenkai/actions/workflows/codeql.yml"><img src="https://img.shields.io/github/actions/workflow/status/treeplaceofficial/Zenkai/codeql.yml?branch=main&label=CodeQL&style=flat-square" alt="Статус CodeQL"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0--or--later-blue?style=flat-square" alt="Лицензия GPL-3.0-or-later"></a>
  <a href="#совместимость-с-android"><img src="https://img.shields.io/badge/Android-8.0%E2%80%9317%20(API%2026%E2%80%9337)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0-17"></a>
  <a href="#встроенные-языки"><img src="https://img.shields.io/badge/Languages-25%20built--in-6C63FF?style=flat-square" alt="25 встроенных языков"></a>
</p>

<p align="center">
  <b><a href="https://github.com/treeplaceofficial/Zenkai/releases/latest">Скачать APK</a></b> ·
  <a href="CHANGELOG.md">История версий</a> ·
  <a href="docs/ARCHITECTURE.md">Архитектура</a> ·
  <a href="docs/TESTING.md">Тестирование</a> ·
  <a href="SECURITY.md">Безопасность</a> ·
  <a href="CONTRIBUTING.md">Участие в разработке</a>
</p>

---

## О проекте

**Zenkai Screen Recorder** (`com.zenkai.recorder`) — локальное Android-приложение для записи экрана с акцентом на сохранность файлов, честную аппаратную телеметрию и плавный интерфейс на Jetpack Compose.

- **Автор и владелец проекта:** Raitorinkus
- **Официальный репозиторий:** https://github.com/treeplaceofficial/Zenkai
- **Лицензия:** [GNU GPL-3.0-or-later](LICENSE) с дополнительным условием атрибуции по разделу 7(b) ([`NOTICE`](NOTICE))

---

## Сетевая политика и приватность

**Вся основная функциональность записи, монтажа и библиотеки работает полностью автономно.**

Интернет используется **исключительно** для проверки и загрузки обновлений с официальных стабильных [GitHub Releases](https://github.com/treeplaceofficial/Zenkai/releases):

- Нет фоновых сетевых сервисов, периодических воркеров, проверок при запуске, телеметрии, аналитики, рекламы, аккаунтов и удалённых конфигураций.
- **Обновления строго по инициативе пользователя:** при запуске приложения и переключении вкладок сетевые запросы не выполняются. Обращение к GitHub Releases API происходит **исключительно по вашему нажатию «Проверить обновления»**, а скачивание и установка APK — только по явному нажатию. Во время начатой пользователем загрузки отображается системное уведомление с кнопкой отмены, а незавершённые файлы мгновенно удаляются при отмене или ошибке.
- **Честный Bug Report:** диагностический отчёт формируется локально с полным предпросмотром содержимого и полем для вашего описания; отправка возможна только вручную через системное меню «Поделиться» / «Копировать» (автоматической отправки в GitHub Issues без настроенного backend нет).
- **Строго локальное хранение:** `android:allowBackup="false"` и исключение `<cloud-backup>` гарантируют, что настройки, журналы, записи и скриншоты не выгружаются в облачные бэкапы.
- Каждый запрос и редирект (`301`/`302`/`307`/`308`) вручную сверяется со статическим HTTPS-allowlist официальных доменов GitHub.
- Перед передачей стандартному установщику Android проверяются **подписанный ECDSA P-256 манифест обновления** ([`docs/UPDATE_MANIFEST.md`](docs/UPDATE_MANIFEST.md)), **цепочка сертификатов подписи V2/V3**, `applicationId`, строгий рост `versionCode` (защита от downgrade), `minSdk`, свободное место и **SHA-256**.

Подробнее — в [`SECURITY.md`](SECURITY.md).

---

## Реализованные возможности

### Видео и кодирование
- Реальное определение аппаратных возможностей через `DeviceCapabilitiesRepository` (7-уровневая модель статусов, независимая проверка **AV1 Encoder** и **AV1 Decoder**, `isSizeSupported()` / `isSizeAndRateSupported()`) + запускаемый вручную тест кодека устройства («Что держит телефон»).
- Разрешение (как у экрана, стандартные и произвольные размеры, выравнивание кратно 16 px под макроблоки), 12 соотношений сторон + пользовательское, режимы вписывания и обрезки.
- Аппаратные кодеки **H.264 / AVC**, **H.265 / HEVC** и **AV1** (при наличии аппаратного энкодера на устройстве) в 8-битном SDR BT.709 пайплайне.
- Профили качества с **запоминанием профиля «Свой»** (ручные разрешение, FPS, битрейт, кодек, режим битрейта и движок сохраняются и всегда восстанавливаются при возврате на **«Свой»**, независимо от переключений на другие профили), ручной выбор FPS до частоты дисплея (60 / 90 / 120 FPS), битрейта, режима (`VBR` / `CBR` / `CQ`) и интервала ключевых кадров (1–5 с).
- Единая монотонная шкала `MediaClock` (`CLOCK_BOOTTIME`), потоки реального времени (`THREAD_PRIORITY_URGENT_AUDIO`), выделенный поток записи на диск `ZenkaiMuxWriterThread` с GOP-безопасной ограниченной очередью `SampleQueue` (`32 МиБ` / `512` семплов, пул буферов без лишних аллокаций), отдельный GOP-aware `ReplayBuffer`, монотонные `PTS` и безопасная финализация при таймауте.
- Обработка поворота и складных экранов без потери записанной части, `PARTIAL_WAKE_LOCK` для выживания в фоне и плавный 6-ступенчатый контроль нагрева (гистерезис `≥ 5 с`) и свободного места.

### Аудио
- Режимы: без звука, микрофон, системный звук (`AudioPlaybackCapture`, Android 10+; автоматическая деградация на Android 8–9) или оба источника — в одной дорожке или **двумя раздельными аудиодорожками**.
- **Студийная обработка (`AudioDsp`):** **автоприглушение (Auto-Ducking)** звука приложений (~−10 дБ) во время речи, гистерезисный **шумопорог (Noise Gate)** и **мягкий лимитер пиков** для защиты от перегруза даже при усилении микрофона до 300%.
- **Баланс громкости в реальном времени:** плавные ползунки громкости микрофона и приложений без щелчков прямо во время записи — и в Настройках, и в раскрытом Zenkai Dynamic Island.
- Выбор микрофона (встроенный, проводной, USB), частота дискретизации, битрейт, кодек (`AAC-LC` / `HE-AAC`), детерминированный счётчик сэмплов `AudioPtsClock` и **живой VU-метр микрофона** до начала записи с уровнем в дБ и предупреждениями о тишине, перегрузе или занятости.

### Интерфейс, оверлеи и навигация
- **Непрозрачные Push/Pop переходы вложенных экранов (`NavHost`)** с параллаксом `-25%` и чёрным scrim поверх всего корневого экрана (включая `NavigationBar`/`NavigationRail`), **парящая док-панель MD3 + Glass** с единой `HorizontalPager` (`beyondViewportPageCount = 3`), скраббингом и хаптиком, edge-to-edge альбомный `NavigationRail` и единый `ZenkaiOverlayHost` для всех диалогов и шторок (`alpha = 1.0f`, `translationY = 0f`, API 31+ `RenderEffect` блюр, без системных `Dialog`/`AlertDialog`).
- 4 вкладки (**Видео**, **Скриншоты**, **Настройки**, **Поддержка**), двухпозиционный переключатель **«Автоповорот»** (Вкл — следует за физическим поворотом; Выкл — сохраняет текущую ориентацию с доступом к системной кнопке поворота), темы Светлая / Тёмная / чистая AMOLED / Material You («Цвет из обоев») и адаптивные значки приложения.
- **Zenkai Dynamic Island:** плавающая капсула с живой микро-волной, таймером, таймлайном, телеметрией `FPS · кодек`, живым микшером громкости, скрытием без остановки записи и защитой от случайного нажатия на «Стоп».
- Системное уведомление и **Android 16+ Live Updates**, плитки Quick Settings, камера поверх экрана, водяной знак (логотип / текст), рисование и отметки моментов.

### Надёжность, плеер и инструменты
- Атомарное восстановление после сбоев (`RecoveryJournal` с `fd.sync()` + `.bak`) для `MediaStore`, SAF (`TREE`) и Android 8–9 (`FILE`), плюс восстановление незавершённых скриншотов.
- Двухуровневый кэш превью RAM + диск (`Thumbs`, `RGB_565`, ограниченный пул декодеров, дедупликация запросов, предзагрузка на скролле) и **Baseline + Startup Profiles** для плавной прокрутки 120 Гц.
- Встроенный видеоплеер Media3 (`TextureView` с бесшовным переходом `16:9 ↔ Fit` и свайпом вниз, нейтральная стеклянная временная шкала `VideoTimelineBar` с всплывающим превью времени и метками, автоскрытие HUD 3.5 с, приоритетные жесты, покадровый шаг VFR, выбор реальных аудиодорожек) и просмотрщик скриншотов с зумом 1x–5x.
- Обрезка в двух режимах: **Быстрый Remux** (по GOP без перекодирования) и **Точное перекодирование** (`Media3 Transformer` без MP4 edit-list trimming с пост-экспортной проверкой физического удаления сэмплов), а также **Merge**, **извлечение M4A**, **снимок кадра** и экспорт **GIF**.
- Интерактивный **мастер готовности OEM** (`OemReadinessWizard`) с живой проверкой ограничений батареи, Doze, энергосбережения, наложения поверх окон, уведомлений и экранов автозапуска (HyperOS, One UI, ColorOS/OxygenOS/realme UI, OriginOS, MagicOS).

---

## Совместимость с Android

Собрано с `minSdk = 26`, `targetSdk = 37`, `compileSdk = 37` ([`app/build.gradle.kts`](app/build.gradle.kts)).

| Версия Android | API | Поддержка и возможности |
| :--- | :---: | :--- |
| **Android 8.0–9** | 26–28 | Полная запись экрана (H.264 / H.265), запись микрофона, инструменты без перекодирования, хранилище `FILE` + `RecoveryJournal`, 25 языков. Системный звук (`AudioPlaybackCapture`) недоступен на API < 29. |
| **Android 10–11** | 29–30 | Добавляется `AudioPlaybackCapture` (системный звук и две раздельные дорожки), Scoped Storage (`MediaStore` + SAF) и аппаратная телеметрия кодеков. |
| **Android 12–13** | 31–33 | Добавляется Material You («Цвет из обоев»), системная синхронизация языка (`LocaleManager` на API 33+), разрешение `POST_NOTIFICATIONS` и раздельные медиа-разрешения. |
| **Android 14–15** | 34–35 | Полное соответствие Foreground Service `MediaProjection`, тактильный отклик `SEGMENT_FREQUENT_TICK` при скраббинге дока и аппаратный AV1 при поддержке процессора. |
| **Android 16–17** | 36–37 | Системные **Live Updates** (`POST_PROMOTED_NOTIFICATIONS`) в статус-баре / островке прошивки и полная поддержка целевого API 37. |

> **Ограничения платформы:** защищённый контент (`FLAG_SECURE` / DRM) и голосовые звонки не записываются по политике безопасности ОС Android. На агрессивных OEM-прошивках (HyperOS, ColorOS, OriginOS, One UI) для длительной фоновой работы может потребоваться снять ограничения батареи. Подробнее — в [`docs/COMPATIBILITY.md`](docs/COMPATIBILITY.md).

---

## Встроенные языки

Все **25 языков** (включая **RTL** для арабского, урду и персидского) вшиты непосредственно в APK (`app/src/main/res/values*`), переключаются внутри приложения в **Настройки → Внешний вид → Язык** и работают 100% офлайн:

| | | | | |
| :---: | :---: | :---: | :---: | :---: |
| **English**<br>`en` | **中文 (简体)**<br>`zh-CN` | **हिन्दी**<br>`hi` | **Español**<br>`es` | **العربية** *(RTL)*<br>`ar` |
| **Français**<br>`fr` | **বাংলা**<br>`bn` | **Português (BR)**<br>`pt-BR` | **Bahasa Indonesia**<br>`id` | **اردو** *(RTL)*<br>`ur` |
| **Русский**<br>`ru` | **Deutsch**<br>`de` | **日本語**<br>`ja` | **ਪੰਜਾਬੀ**<br>`pa-IN` | **मराठी**<br>`mr` |
| **Italiano**<br>`it` | **Türkçe**<br>`tr` | **한국어**<br>`ko` | **Tiếng Việt**<br>`vi` | **ไทย**<br>`th` |
| **Nederlands**<br>`nl` | **فارسی** *(RTL)*<br>`fa` | **Қазақша**<br>`kk` | **Oʻzbekcha**<br>`uz` | **Polski**<br>`pl` |

Подробнее о проверке локализаций — в [`docs/LOCALIZATION.md`](docs/LOCALIZATION.md).

---

## Установка и проверка подписи

1. Скачайте **`Zenkai-<версия>.apk`** со страницы [последнего стабильного релиза](https://github.com/treeplaceofficial/Zenkai/releases/latest).
2. Установите APK на устройство. Видео сохраняются в `Movies/Zenkai`, скриншоты — в `Pictures/Zenkai`, извлечённый звук — в `Music/Zenkai`.
3. Обновление доступно внутри приложения через **Поддержка → Обновления** или вручную поверх текущей версии.

### Проверка подписи APK (V2 + V3)

Все официальные релизы **Zenkai** подписаны одним релизным сертификатом (**SHA-256**):

```text
09:51:6D:4E:1C:62:02:CA:D6:1C:0C:EC:E4:79:A6:69:40:17:B6:8E:14:22:46:B1:03:55:61:85:B2:63:1F:40
```

```bash
apksigner verify --print-certs Zenkai-<версия>.apk
```

---

## Разрешения Android

| Разрешение | Назначение |
| :--- | :--- |
| `FOREGROUND_SERVICE*` | Стабильная работа записи экрана, микрофона, камеры и плавающей кнопки |
| `POST_NOTIFICATIONS` / `POST_PROMOTED_NOTIFICATIONS` | Уведомление управления записью и системный Live Update (Android 16+) |
| `RECORD_AUDIO` | Запись микрофона и системного звука (`AudioPlaybackCapture`) |
| `CAMERA` | Только при явном включении окна камеры поверх экрана |
| `SYSTEM_ALERT_WINDOW` | Zenkai Dynamic Island, рисование и камера поверх приложений |
| `READ_MEDIA_VIDEO` / `READ_MEDIA_IMAGES` (и storage на API ≤ 32) | Отображение и сохранение видео и скриншотов в библиотеке |
| `INTERNET` | **Только** кэшируемая проверка статуса релизов (TTL 12 ч) и скачивание проверенных APK с официального GitHub Releases по нажатию пользователя |
| `REQUEST_INSTALL_PACKAGES` | Запрашивается **только** в момент установки скачанного и проверенного обновления |

Разрешение `ACCESS_NETWORK_STATE` из сторонних библиотек удаляется (`tools:node="remove"`) и блокируется в CI.

---

## Сборка из исходного кода

Требуются **JDK 17+** и **Android SDK 37** (`compileSdk 37`, `build-tools 37.0.0`).

```bash
./gradlew testDebugUnitTest            # модульные тесты
./gradlew lintDebug                    # проверка lint
./gradlew assembleDebug                # отладочный APK (com.zenkai.recorder.debug)
./gradlew assembleRelease              # релизный APK (com.zenkai.recorder)
bash scripts/check_secrets.sh          # проверка отсутствия секретов и запрещённых разрешений
python3 scripts/verify_repo.py         # проверка структуры, 25 локализаций, манифеста и лицензий
bash scripts/verify_apk.sh --mode debug app/build/outputs/apk/debug/app-debug.apk
```

Автоматизация GitHub Actions (все Actions зафиксированы по commit SHA):
- [`.github/workflows/ci.yml`](.github/workflows/ci.yml) — проверки структуры, 25 локализаций, лицензий, секретов, unit-тестов, lint, сборки и APK.
- [`.github/workflows/release.yml`](.github/workflows/release.yml) — сборка подписанного `Zenkai-<версия>.apk` + `.sha256` + ECDSA P-256 `.manifest.json` с проверкой сертификата V2/V3.
- [`.github/workflows/codeql.yml`](.github/workflows/codeql.yml) — статический анализ безопасности Kotlin/Android (CodeQL).
- [`.github/workflows/dependency-review.yml`](.github/workflows/dependency-review.yml) — проверка зависимостей на уязвимости и лицензии.

---

## Документация и обратная связь

- **Архитектура:** [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
- **Совместимость с Android:** [`docs/COMPATIBILITY.md`](docs/COMPATIBILITY.md)
- **Локализация (25 языков и RTL):** [`docs/LOCALIZATION.md`](docs/LOCALIZATION.md)
- **Тестирование:** [`docs/TESTING.md`](docs/TESTING.md)
- **Выпуск версий:** [`docs/RELEASING.md`](docs/RELEASING.md)
- **Безопасность:** [`SECURITY.md`](SECURITY.md)
- **Поддержка и обсуждения:** [`SUPPORT.md`](SUPPORT.md) · [GitHub Discussions](https://github.com/treeplaceofficial/Zenkai/discussions)
- **Сообщить об ошибке / предложить идею:** [Bug Report](https://github.com/treeplaceofficial/Zenkai/issues/new?template=bug_report.yml) · [Feature Request](https://github.com/treeplaceofficial/Zenkai/issues/new?template=feature_request.yml)
- **Участие и кодекс поведения:** [`CONTRIBUTING.md`](CONTRIBUTING.md) · [`CODE_OF_CONDUCT.md`](CODE_OF_CONDUCT.md)

---

## Авторы и контрибьюторы

Мы открыто указываем всех, кто участвовал в создании и развитии Zenkai:

| Участник | Роль и вклад |
| :--- | :--- |
| **Raitorinkus** ([`@treeplaceofficial`](https://github.com/treeplaceofficial)) | Автор проекта, владелец репозитория, продуктовое направление, архитектура требований, тестирование на реальных устройствах и управление релизами |
| **Antigravity** *(Google DeepMind)* | ИИ-инженерный контрибьютор: аудит надёжности (P0/P1), `RecoveryJournal`, `SampleQueue`, `Mux`/`CaptureService`, локализация на 25 языков, MD3 + Glass UI и оптимизация 120 Гц, CI/CD и безопасность GitHub |
| **Claude** *(Anthropic)* | ИИ-инженерный контрибьютор: ранний прототип, разработка базовых компонентов и итерации кодовой базы |

---

## Лицензия и авторство

Copyright © 2026 **Raitorinkus**.

Распространяется под лицензией **GNU General Public License v3.0 or later ([`LICENSE`](LICENSE))** с дополнительным условием сохранения авторства и ссылки на оригинальный репозиторий по разделу 7(b) GPLv3 ([`NOTICE`](NOTICE)).
