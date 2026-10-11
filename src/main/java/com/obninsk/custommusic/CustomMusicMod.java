package com.obninsk.custommusic;

import com.obninsk.custommusic.config.ModConfig;
import com.obninsk.custommusic.music.MusicLibraryManager;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig.Type;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod("custommusic")
public class CustomMusicMod {
    public static final String MODID = "custommusic";
    public static final Logger LOGGER = LogManager.getLogger("CustomMusic");

    public CustomMusicMod() {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();

        modEventBus.addListener(this::setup);
        modEventBus.addListener(this::clientSetup);

        ModLoadingContext.get().registerConfig(Type.CLIENT, ModConfig.CLIENT_SPEC);

        // Клиентские события (регистрация кейбиндов, нажатия клавиш, клиентские команды)
        // регистрируются аннотациями @Mod.EventBusSubscriber(value = Dist.CLIENT) в классах
        // ClientEvents и ClientCommands - на выделенном сервере эти классы не загружаются вовсе.
        //
        // Раньше здесь были modEventBus.addListener(ClientEvents::onRegisterKeyMappings) и
        // DistExecutor.unsafeRunWhenOn(...): метод-референс заставлял JVM загрузить ClientEvents
        // уже в конструкторе мода, а тот транзитивно тянет net.minecraft.client.Options,
        // которого на сервере нет -> краш "Attempted to load class ... for invalid dist
        // DEDICATED_SERVER". Поймано запуском dedicated server Forge 1.19.2.

        LOGGER.info("CustomMusic mod initialized");
    }

    private void setup(final FMLCommonSetupEvent event) {
        LOGGER.info("CustomMusic common setup");
        // библиотеку сканируем только на клиенте (см. clientSetup): на выделенном сервере
        // CLIENT-конфиг не загружен, и музыка там не нужна

        // Диагностика аудио-подсистемы: -Dcustommusic.selftest=/путь/к/папке/с/музыкой
        event.enqueueWork(com.obninsk.custommusic.music.AudioSelfTest::runIfRequested);
    }

    private void clientSetup(final FMLClientSetupEvent event) {
        LOGGER.info("CustomMusic client setup");
        event.enqueueWork(() -> MusicLibraryManager.getInstance().init());
    }
}
