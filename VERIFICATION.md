# Верификация бэкпорта 1.19.2-1.0.1 (Forge)

Окружение: Linux, JDK 17.0.16, Forge **1.19.2-43.4.0** (официальный installer,
`--installServer`), dedicated server headless.

## 1. Сборка

```
./gradlew shadowJar          # Java 17
BUILD SUCCESSFUL
build/libs/custommusic-1.19.2-1.0.1-all.jar
```

В fat jar нет `com/jcraft/**` и `junit/**`; `vorbisspi` из бандла удалён
(см. раздел 3, пункт 2).

## 2. Декодирование (Java 17, fat jar + org.jcraft:jorbis:0.0.17 из клиентских библиотек MC)

Тест вызывает реальный код мода (`AudioSpiSelector`, `OggVorbisDecoder`):

```
MP3   s.mp3    openedBy=AudioSystem                               3.27 s    576000 bytes  RMS=3937   OK
WAV   s.wav    openedBy=AudioSystem                               3.20 s    563712 bytes  RMS=4201   OK
FLAC  s.flac   openedBy=io.github.jseproject.FlacAudioFileReader  122.09 s 21537304 bytes  RMS=10783  OK
OGG   s.ogg    openedBy=OggVorbisDecoder                          122.09 s 21537304 bytes  RMS=10740  OK
RESULT: ALL FORMATS OK
```

## 3. Запуск на Forge 1.19.2-43.4.0 + самодиагностика в рантайме

Первая попытка запуска dedicated server **упала** — и это два реальных бага, которые
были ещё в версии 1.0.0 (никто не запускал 1.19.2 на выделенном сервере):

### Баг 1: краш конструктора мода на сервере

```
[modloading-worker-0/ERROR] Failed to create mod instance. ModID: custommusic
java.lang.RuntimeException: Attempted to load class net/minecraft/client/Options
    for invalid dist DEDICATED_SERVER
    at com.obninsk.custommusic.CustomMusicMod.<init>(CustomMusicMod.java:30)
```

Причина: `modEventBus.addListener(ClientEvents::onRegisterKeyMappings)` и
`DistExecutor.unsafeRunWhenOn(...)` в конструкторе. Метод-референс заставляет JVM загрузить
`ClientEvents` уже в конструкторе, а тот транзитивно тянет клиентский
`net.minecraft.client.Options`, которого на сервере нет.

Фикс: ручная регистрация убрана — клиентские события и так регистрируются аннотациями
`@Mod.EventBusSubscriber(value = Dist.CLIENT)` в `ClientEvents` / `ClientCommands`
(на сервере эти классы не загружаются вовсе). То же самое в 1.21.1 сделано с самого начала.

### Баг 2: мёртвая SPI ломала перечисление провайдеров

```
java.util.ServiceConfigurationError: javax.sound.sampled.spi.AudioFileReader:
  javazoom.spi.vorbis.sampled.file.VorbisAudioFileReader Unable to get public no-arg constructor
```

Причина: `vorbisspi` (javazoom) ссылается на `com.jcraft.jorbis`, которого на сервере нет;
`ServiceLoader` при перечислении бросает `ServiceConfigurationError`, что роняло и
самодиагностику, и любой вызов `AudioSystem.getAudioInputStream(...)` на сервере.

Фикс: `vorbisspi` удалён из бандла (OGG и так декодирует свой `OggVorbisDecoder`,
а эта SPI на Java 17/21 отдаёт пустой поток), плюс `AudioSelfTest` перечисляет провайдеров
устойчиво (битый провайдер больше не роняет отчёт).

### После фиксов

```
[modloading-worker-0/INFO] [CustomMusic/]: CustomMusic mod initialized
[modloading-worker-0/INFO] [CustomMusic/]: CustomMusic common setup
[Server thread/INFO] [minecraft/DedicatedServer]: Done (9.423s)! For help, type "help"
```

Отчёт самодиагностики из процесса Forge (TCCL = `cpw.mods.modlauncher.TransformingClassLoader`):

```
-- AudioFileReader (ServiceLoader) --
   javazoom.spi.mpeg.sampled.file.MpegAudioFileReader   [union:/.../custommusic-1.19.2-1.0.1-all.jar!/]
   io.github.jseproject.FlacAudioFileReader             [union:/.../custommusic-1.19.2-1.0.1-all.jar!/]
   org.jflac.sound.spi.FlacAudioFileReader              [union:/.../custommusic-1.19.2-1.0.1-all.jar!/]
   + встроенные читалки JDK (WAVE/AU/AIFF)
-- декодирование в рантайме Forge --
   s.flac  openedBy=io.github.jseproject.FlacAudioFileReader  20.02s read, RMS=10747 -> OK
   s.mp3   openedBy=AudioSystem                                3.27s read, RMS=3937 -> OK
   s.wav   openedBy=AudioSystem                                3.20s read, RMS=4201 -> OK
   s.ogg   -> FAIL UnsupportedAudioFileException   (ожидаемо на сервере: jorbis есть только
                                                    в клиентских библиотеках Minecraft;
                                                    на клиенте OGG декодируется, см. раздел 2)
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

## 4. Что НЕ проверялось

- Клиент с OpenGL: GUI, клики, фактический вывод звука в `SourceDataLine`.
  Перед выкладыванием файла 1.19.2 на CurseForge прогнать jar в своём профиле 1.19.2.
- Совместимость с модпаком владельца на 1.19.2 (если такой есть).

## 5. SHA-256

См. `backup/sha256sums.txt` в workspace:
`custommusic-1.19.2-1.0.1-all.jar`, `custommusic-1.21.1-1.0.1.jar`,
`custommusic-1.0.0-all.jar` (старая точка отката для 1.19.2).
