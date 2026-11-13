# Third-party licenses

This mod bundles the following libraries in the fat jar (`custommusic-*-all.jar`).
Their respective licenses allow redistribution together with this mod, provided
that the notices below are preserved.

| Library | Maven coordinates | License |
|---|---|---|
| MP3SPI | `com.googlecode.soundlibs:mp3spi:1.9.5.4` | LGPL-2.1 |
| JLayer | `com.googlecode.soundlibs:jlayer:1.0.1.4` | LGPL-2.1 |
| Tritonus Share | `com.googlecode.soundlibs:tritonus-share:0.3.7.4` | LGPL-2.1 |
| JOrbis | НЕ бандлится: `org.jcraft:jorbis:0.0.17` поставляет сам Minecraft (compileOnly) | LGPL-2.1 |
| VorbisSPI | удалён из бандла: на Java 17/21 отдаёт пустой поток; вместо него свой декодер | — |
| VorbisJava Core | `org.gagravarr:vorbis-java-core:0.8` | Apache-2.0 |
| JFLAC Codec | `org.jflac:jflac-codec:1.5.2` | LGPL-2.1 |
| JSE API | `io.github.jseproject:jse-api:1.1.0` | BSD-3-Clause |
| JSE SPI FLAC | `io.github.jseproject:jse-spi-flac:1.1.0` | Xiph.Org Variant of BSD |
| JAudiotagger | `net.jthink:jaudiotagger:3.0.1` | LGPL |

Full license texts:
- LGPL-2.1: https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html
- Apache-2.0: https://www.apache.org/licenses/LICENSE-2.0
- BSD-3-Clause: https://opensource.org/licenses/BSD-3-Clause
- Xiph.Org BSD: https://www.xiph.org/licenses/bsd/

The mod code itself is released under the MIT License (see `LICENSE`).
