# Third-party licenses

## Minecraft 1.21.1 / NeoForge (branch `1.21.1-neoforge`)

Libraries are shipped **inside the mod jar as Jar-in-Jar** (`META-INF/jarjar/*.jar`),
NeoForge loads them as separate nested jars. Nothing is shaded into the mod's own classes.

| Library | Maven coordinates | License | Вложенный jar |
|---|---|---|---|
| MP3SPI | `com.googlecode.soundlibs:mp3spi:1.9.5.4` | LGPL-2.1 | `mp3spi-1.9.5.4.jar` |
| JLayer | `com.googlecode.soundlibs:jlayer:1.0.1.4` | LGPL-2.1 | `jlayer-1.0.1.4.jar` |
| Tritonus Share | `com.googlecode.soundlibs:tritonus-share:0.3.7.4` | LGPL-2.1 | `tritonus-share-0.3.7.4.jar` |
| JFLAC Codec | `org.jflac:jflac-codec:1.5.2` | LGPL-2.1 | `jflac-codec-1.5.2.jar` |
| JSE API + JSE SPI FLAC | `io.github.jseproject:jse-api:1.1.0`, `io.github.jseproject:jse-spi-flac:1.1.0` | BSD-3-Clause / Xiph.Org BSD | `jse-flac-1.1.0-merged.jar` (склеены в один jar, т.к. содержат общий пакет `io.github.jseproject`) |
| VorbisJava Core | `org.gagravarr:vorbis-java-core:0.8` | Apache-2.0 | `vorbis-java-core-0.8.jar` (нужен для `jse-spi-flac`: `org.gagravarr.flac.FlacFile`) |
| JAudiotagger | `net.jthink:jaudiotagger:3.0.1` | LGPL | `jaudiotagger-3.0.1.jar` |

**Not bundled, provided by Minecraft itself:**

| Library | Coordinates | License | Как используется |
|---|---|---|---|
| JOrbis | `org.jcraft:jorbis:0.0.17` | LGPL-2.1 | свой декодер OGG Vorbis (`music/OggVorbisDecoder.java`) работает поверх jorbis, который Minecraft и так поставляет клиенту. Мод его **не** переупаковывает: дубль пакетов `com.jcraft.jogg/jorbis` ломает запуск игры (JPMS `ResolutionException`). Компиляция — `compileOnly`, ровно та же версия. |

**Removed compared to the 1.19.2 build:** `com.googlecode.soundlibs:vorbisspi:1.0.3.3`
(LGPL-2.1) — на Java 17/21 эта SPI определяет формат, но отдаёт поток, из которого
читается 0 байт; вместо неё используется собственный декодер.

## Minecraft 1.19.2 / Forge (branch `main`)

Там по-прежнему fat jar (`custommusic-1.0.0-all.jar`, Shadow) со следующим набором:
MP3SPI, JLayer, Tritonus Share, VorbisSPI, VorbisJava Core, JFLAC Codec, JSE API,
JSE SPI FLAC, JAudiotagger — лицензии те же, что в таблице выше.
`com.jcraft.jorbis` и `junit` из шейдинга исключены (jorbis отдаёт Minecraft).

## License texts

- LGPL-2.1: https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html
- Apache-2.0: https://www.apache.org/licenses/LICENSE-2.0
- BSD-3-Clause: https://opensource.org/licenses/BSD-3-Clause
- Xiph.Org BSD: https://www.xiph.org/licenses/bsd/

The mod code itself is released under the MIT License (see `LICENSE`).

LGPL-библиотеки распространяются в виде отдельных jar-файлов внутри `META-INF/jarjar/`
(не линкуются в код мода), что сохраняет возможность их замены/пересборки — требование
LGPL при дистрибуции соблюдено.
