# Верификация порта 1.20.1-1.0.1 (Forge)

Окружение: Linux, JDK 17.0.16, Forge **1.20.1-47.4.10** (официальный installer,
`--installServer`), dedicated server headless.

## 1. Из чего собран порт

1.20.1 — промежуточная версия по API GUI: рендер уже на `GuiGraphics` (как в 1.21.1),
но `mouseScrolled` ещё с тремя аргументами, `renderBackground(GuiGraphics)` без координат
мыши, а `sendSuccess` уже принимает `Supplier<Component>`. Поэтому:

- **GUI** (`MusicBeeScreen`, `FolderBrowserScreen`, `MusicPlayerScreen`, `GuiWidgets`) — из базы
  1.21.1 с правками сигнатур: `mouseScrolled(x, y, delta)`, `super.mouseScrolled(x, y, delta)`,
  `renderBackground(g)`;
- **аудио-ядро** (`AudioSpiSelector`, `OggVorbisDecoder`, `AudioSelfTest`, `AudioPlayerManager`,
  `MusicLibraryManager`) — общее для всех версий;
- **Forge-обвязка** (`CustomMusicMod`, `ClientEvents`, `ClientCommands`, `ModConfig`) — из базы
  1.19.2, плюс `sendSuccess(() -> Component.literal(...), false)` (Supplier появился раньше, чем
  я ожидал: уже в 1.20.1);
- `mods.toml`: `forge [47.4.10,)`, `minecraft [1.20.1,1.21)`, `side="CLIENT"`;
  `pack.mcmeta`: `pack_format 15`;
- из `mods.toml` убран `updateJSONURL` с заглушкой example.com — Forge VersionChecker пытался
  парсить HTML как JSON и писал предупреждение на старте.

## 2. Сборка и состав jar

```
./gradlew shadowJar          # Java 17
BUILD SUCCESSFUL
build/libs/custommusic-1.20.1-1.0.1-all.jar
```

В fat jar нет `com/jcraft/**`, `junit/**`, `javazoom/spi/vorbis/**`, `org/slf4j/**`,
`org/apache/commons/io/**`. SPI в jar: MP3 (mp3spi) + FLAC (jse-spi-flac, jflac-codec).

## 3. Декодирование (Java 17, fat jar + org.jcraft:jorbis:0.0.17 из клиентских библиотек MC)

Тест вызывает реальный код мода (`AudioSpiSelector`, `OggVorbisDecoder`):

```
MP3   s.mp3    openedBy=AudioSystem                               3.27 s    576000 bytes  RMS=3937   OK
WAV   s.wav    openedBy=AudioSystem                               3.20 s    563712 bytes  RMS=4201   OK
FLAC  s.flac   openedBy=io.github.jseproject.FlacAudioFileReader  122.09 s 21537304 bytes  RMS=10783  OK
OGG   s.ogg    openedBy=OggVorbisDecoder                          122.09 s 21537304 bytes  RMS=10740  OK
RESULT: ALL FORMATS OK
```

## 4. Запуск на Forge 1.20.1-47.4.10 + самодиагностика в рантайме

```
[modloading-worker-0/INFO] [CustomMusic/]: CustomMusic mod initialized
[modloading-worker-0/INFO] [CustomMusic/]: CustomMusic common setup
[Server thread/INFO] [minecraft/DedicatedServer]: Done (6.568s)! For help, type "help"
```

Отчёт `-Dcustommusic.selftest=<папка>` из процесса Forge:

```
-- AudioFileReader (ServiceLoader) --
   javazoom.spi.mpeg.sampled.file.MpegAudioFileReader   [union:/.../custommusic-1.20.1-1.0.1-all.jar!/]
   io.github.jseproject.FlacAudioFileReader             [union:/.../custommusic-1.20.1-1.0.1-all.jar!/]
   org.jflac.sound.spi.FlacAudioFileReader              [union:/.../custommusic-1.20.1-1.0.1-all.jar!/]
   + встроенные читалки JDK (WAVE/AU/AIFF)
-- декодирование в рантайме Forge --
   s.flac  openedBy=io.github.jseproject.FlacAudioFileReader  20.02s read, RMS=10747 -> OK
   s.mp3   openedBy=AudioSystem                                3.27s read, RMS=3937 -> OK
   s.wav   openedBy=AudioSystem                                3.20s read, RMS=4201 -> OK
   s.ogg   -> FAIL UnsupportedAudioFileException   (ожидаемо на сервере: jorbis есть только
                                                    в клиентских библиотеках Minecraft)
-- jorbis --
   com.jcraft.jorbis.DspState: НЕТ (ClassNotFoundException)   (на сервере - норма)
```

## 7. Версия 1.0.2: локализация интерфейса

- Все игроко-видимые строки вынесены в lang-файлы: `en_us` (дефолт), `ru_ru`, `fr_fr`, `de_de`
  (~75 ключей: кнопки, панели, колонки таблицы, статусы, сообщения команд, README.txt папки с музыкой).
- Механизм: `util/Texts.tr/tc` -> `Component.translatable(...)`; работает и на клиенте, и на сервере
  (на сервере строки резолвятся в en_us), поэтому класс лежит в общем пакете `util`.
- Логи и комментарии конфига оставлены как есть (это не игроко-видимые строки).
- Статическая проверка: число аргументов каждого `Texts.tr(...)` сверено с плейсхолдерами
  во всех четырёх lang-файлах (несовпадений нет; ключи, используемые через `String.format`,
  проверены отдельно).
- Серверные прогоны 1.0.2: Forge 1.19.2 `Done (8.884s)!`, Forge 1.20.1 `Done (4.816s)!`,
  NeoForge 21.1.251 `Done (1.045s)!`; SPI видны, MP3/WAV/FLAC декодируются в рантайме,
  отчёт самодиагностики на сервере печатается по-английски (резолвинг en_us) - т.е. i18n живой.
- Декодирование вне игры (код мода + jorbis 0.0.17): MP3 3.27 s, WAV 3.20 s, FLAC 122.09 s,
  OGG 122.09 s - ALL FORMATS OK для всех трёх jar.
- НЕ проверено: рендер GUI на клиенте с каждым из четырёх языков (нужен живой клиент).

## 5. Что НЕ проверялось

- Клиент с OpenGL: GUI, клики, вывод звука в звуковую карту. Перед установкой/выкладкой
  прогнать jar в игре на профиле 1.20.1.
- Совместимость с конкретными модпаками 1.20.1.

## 6. SHA-256

`custommusic-1.20.1-1.0.1-all.jar`: `a63ec750499d68b754b1314f56555938490267a6b8b406112a394a645467b6ed`
(все контрольные суммы — в `backup/sha256sums.txt` в workspace).
