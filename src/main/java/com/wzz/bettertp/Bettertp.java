package com.wzz.bettertp;

import com.mojang.logging.LogUtils;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

@Mod(Bettertp.MODID)
public class Bettertp {

    // Define mod id in a common place for everything to reference
    public static final String MODID = "bettertp";
    // Directly reference a slf4j logger
    private static final Logger LOGGER = LogUtils.getLogger();

    public Bettertp() {
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        TpBetterCommand.register(event.getDispatcher());
        LOGGER.info("Better TP command registered!");
    }
}
