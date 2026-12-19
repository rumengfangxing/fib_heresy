package com.fib_heresy;

import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

@Mod(FibHeresy.MOD_ID)
public class FibHeresy {
    public static final String MOD_ID = "fib_heresy";
    public static final Logger LOGGER = LogUtils.getLogger();

    public FibHeresy() {
        LOGGER.info("Initializing {}", MOD_ID);
    }
}
