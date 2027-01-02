# Архитектура Zenkai Screen Recorder

Документ описывает фактическую архитектуру приложения **Zenkai** (`com.zenkai.recorder`).

## 1. Модульная структура

Исходный код приложения организован по слоям в `app/src/main/java/com/zenkai/recorder/`:

| Слой | Пакет | Ключевые классы | Ответственность |
| :--- | :--- | :--- | :--- |
| **Core & Localization** | `core/` | `Settings`, `LocaleHelper`, `Phone`, `Firmware`, `DeviceModelNames`, `Crash` | DataStore-настройки, встроенная локализация (25 языков + RTL), маркетинговые имена моделей, детектор прошивок и реальных статусов фоновой работы (`PowerManager`, MIUI/HyperOS `AppOpsManager`) |
| **UI / App** | `ui/` | `MainActivity`, `VideosScreen`, `ShotsScreen`, `SettingsScreen` (+ `Video`/`Audio`/`Overlay` sections), `TrimScreen`, `SupportScreen`, `OemReadinessWizard`, `UpdateDialog`, `Viewer`, `ViewerChrome`, `VideoTimelineBar`, `PhotoViewerContent`, `Actions` | 4-вкладочная навигация (**Видео**, **Скриншоты**, **Настройки**, **Поддержка**), OEM-нейтральная шкала плеера, интерактивный мастер готовности OEM, тёмная/светлая/AMOLED дизайн-система |
| **Recording Domain** | `rec/` | `CaptureService`, `CaptureNotifications`, `CaptureOutputManager`, `Rec`, `ProjectionActivity`, `Journal`, `Reports`, `Ready` | Жизненный цикл записи (State Machine), живая синхронизация громкости, безопасная финализация, контроль места и нагрева, системные Live Updates |
| **Capture & Video Encoding** | `rec/engine/` | `CodecEngine`, `Compositor`, `Ladder`, `Quality`, `DeviceCapabilitiesRepository`, `MediaClock`, `ReplayBuffer`, `Heat` | `VirtualDisplay`, 7-уровневая диагностика возможностей (независимо AV1 Encoder & Decoder), выбор 8-битного SDR BT.709 аппаратного энкодера (`HEVC Main` / `AVC High→Main` / `AV1 Main8`), адаптивная лестница при отказе |
| **Audio Capture & DSP** | `rec/engine/` | `AudioCapture`, `AudioDsp`, `AudioLine`, `AudioPtsClock`, `Geometry.Mix`, `MicMeter` | Захват микрофона и `AudioPlaybackCapture`, детерминированный `AudioPtsClock`, автоприглушение (Auto-Ducking), гистерезисный Noise Gate + мягкий лимитер пиков, живой баланс громкости, раздельные дорожки, VU-метр |
| **Muxing & Finalization** | `rec/engine/`, `media/` | `Engine`, `SampleQueue`, `PtsTrack`, `TfdtStream`, `Remux`, `Mp4Duration` | Асинхронная запись в выделенном потоке `ZenkaiMuxWriterThread`, GOP-безопасная очередь с пулом буферов (32 МиБ / 512 семплов), монотонные PTS |
| **Storage & Recovery** | `media/` | `Storage`, `StorageRecovery`, `RecoveryJournal`, `Thumbs`, `Shots` | 2 основных бэкенда (`MediaStore` API 29+, SAF `TREE`) + карантинное восстановление legacy `FILE` записей, валидация дескриптора, карантин и восстановление после сбоя, двухуровневый RAM + диск кэш превью (`RGB_565`, LRU, дедупликация, предзагрузка) |
| **Post-Recording Tools** | `media/` | `Trimmer`, `Merger`, `AudioExtractor`, `FrameGrab`, `Gif`, `FrameStats` | Lossless Trim (сохраняет все аудиодорожки) + точный Media3 Transformer Trim, Merge с проверкой совместимости, экспорт M4A, Frame Grab, GIF, VFR-осведомлённые перцентили `p50/p95/p99` |
| **Overlays & Tiles** | `overlay/`, `tile/` | `Bubble`, `Panel`, `WaveView`, `FaceCam`, `DrawLayer`, `Countdown`, `Tiles` | Zenkai Dynamic Island (микро-волна, живой микшер громкости, защита от случайного стопа), камера, рисование, плитки в шторке (`QS_TILE_PREFERENCES`) |
| **Updates** | `update/` | `UpdateManager`, `UpdateSource`, `UpdateClient`, `UpdateManifest`, `UpdateSecurity`, `ApkVerifier`, `UpdateModels` | Проверка и загрузка стабильных GitHub Releases строго по инициативе пользователя (`UpdateSource` / `DistributionChannel.GITHUB`), мгновенная отмена, криптографическая проверка ECDSA P-256 манифеста, SHA-256 и подписи APK |

## 2. Жизненный цикл записи (14 шагов и State Machine)

Состояния определены в `Rec.kt` (`Phase`):

```text
IDLE -> STARTING -> COUNTDOWN -> RECORDING <-> PAUSED -> STOPPING -> FINALIZING -> IDLE
                                                                   \-> RECOVERING -> IDLE
```

Безопасный порядок шагов записи:
1. Создание сессии (`sessionId`, `CaptureService.start`).
2. Создание выходного файла (`Storage.newVideo`: `MediaStore`, SAF `TREE` или `FILE`).
3. **Немедленная регистрация** файла в `RecoveryJournal` (`CaptureOutputManager.track` до `prepare()`/`start()` кодеров).
4. Проверка разрешений, FGS-типов и ресурсов.
5. Запуск кодеров (`CodecEngine` / `RecorderEngine`) и `VirtualDisplay`.
6. Начало записи (первый ключевой кадр).
7. Неблокирующая обработка аудио/видео через `SampleQueue` (жёсткий потолок 32 МиБ / 512 семплов).
8. Остановка поступления новых данных (`VirtualDisplay`/`Compositor`, закрытие `SampleQueue`).
9. Дренаж очереди в потоке `mux-writer`.
10. Подтверждённое завершение `mux-writer` (`join` + проверка `isAlive`; при зависании финализация не гоняется с writer).
11. Финализация контейнера (`muxer.stop()`, патч длительности fMP4, однократный `releaseOnce()`).
12. Проверка целостности (`Storage.validateFd`: ненулевой размер, видеодорожка, читаемый семпл).
13. Подтверждение сохранения (`Out.commit()` проверяет `IS_PENDING = 0` с `rows > 0` или непустой `FILE`).
14. Удаление записи из `RecoveryJournal` и временных данных **только** после подтверждённого сохранения.

## 3. Гарантии сохранности по режимам (fMP4 vs классический MP4)

| Режим записи | Контейнер при записи | Защита при внезапном выключении / убийстве процесса |
| :--- | :--- | :--- |
| **Основной (`CodecEngine`, H.264 / H.265, `safeFile = true`)** | Фрагментированный MP4 (`FragmentedSink`, фрагменты ~2 с + `fd.sync()`) | Высокая: сохраняется всё, кроме последних ~2 секунд; при запуске `StorageRecovery.recoverAll()` чинит длительность и переупаковывает в обычный MP4 |
| **Основной (`CodecEngine`, AV1)** | Классический MP4 (`ClassicSink`) | Ограниченная: `Media3 FragmentedMp4Muxer` не используется для AV1; при внезапном обрыве до `stop()` файл переводится в `QUARANTINED`, но без `moov` может не воспроизводиться |
| **Основной (`CodecEngine`, `safeFile = false`)** | Классический MP4 (`ClassicSink`) | Ограниченная: финализация только при штатной остановке |
| **Простой (`RecorderEngine` / `MediaRecorder`)** | Классический MP4 (`MPEG_4`) | Ограниченная: управляется системным `MediaRecorder`, без fMP4 |

## 4. Инструменты, диагностика и тепловой контроль

- **`RecoveryJournal`:** запись через временный файл + `fd.sync()` + fsync родительского каталога + атомарное перемещение и резервная копия `.bak`, из которой восстанавливается журнал при повреждении основного файла (с сохранением `.corrupt`).
- **`AudioDsp`:** чистый PCM-16 DSP-модуль без аллокаций в аудиопотоке — гистерезисный Noise Gate + мягкий лимитер (`MicProcessor`) и плавное автоприглушение системного звука при речи (`AutoDucker`).
- **`Thumbs`:** двухуровневый кэш превью (RAM `ImageBitmap` + диск JPEG `RGB_565` до 24 МБ / 400 файлов) с дедупликацией параллельных запросов, пулом `limitedParallelism(3)` и опережающей предзагрузкой при скролле.
- **`Trimmer`:** lossless-обрезка без перекодирования (`SEEK_TO_PREVIOUS_SYNC`) и точное перекодирование через `Media3 Transformer` (с отключённым edit-list trimming и пост-проверкой физического удаления сэмплов).
- **`Merger`:** lossless-склейка с проверкой совместимости кодека/размера/аудио и адаптивным расчётом шага кадра по фактическим дельтам PTS (`estimateFrameStepUs` для 30 / 60 / 120 FPS).
- **`PhoneTest` / `EncoderTest`:** синтетическая таблица возможностей аппаратных кодеров; не является гарантией стабильного FPS в тяжёлых играх (фактический FPS, пропуски и нагрев отображаются отдельно в диагностике сессии).
- **`Heat`:** плавная 6-ступенчатая кривая снижения битрейта (`1.00 → 0.40`), срабатывающая превентивно с `THERMAL_STATUS_MODERATE` и мягко восстанавливающая битрейт после остывания без скрытой смены разрешения/FPS.
- **Скриншоты:** `StorageRecovery.recoverAll()` при старте удаляет 0-байтовые `IS_PENDING=1` заглушки и публикует (`IS_PENDING=0`) валидные незавершённые изображения после проверки заголовка (`BitmapFactory.inJustDecodeBounds`).
