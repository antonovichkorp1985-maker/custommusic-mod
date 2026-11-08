package com.obninsk.custommusic.util;

import net.minecraft.network.chat.Component;

/**
 * Локализация: все игроко-видимые строки берутся из lang-файлов
 * (assets/custommusic/lang/: en_us, ru_ru, fr_fr, de_de).
 *
 * <p>Component.translatable работает и на клиенте, и на сервере
 * (на сервере строки резолвятся в en_us), поэтому класс лежит в общем пакете util.
 */
public final class Texts {

    private Texts() {
    }

    /** Строка на текущем языке клиента (для drawString, setStatus, String.format и т.п.). */
    public static String tr(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    /** Component на текущем языке (для кнопок, заголовков экранов, сообщений команд). */
    public static Component tc(String key, Object... args) {
        return Component.translatable(key, args);
    }
}
