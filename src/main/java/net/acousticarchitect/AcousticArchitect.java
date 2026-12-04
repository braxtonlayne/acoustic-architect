package net.acousticarchitect;

import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(AcousticArchitect.MOD_ID)
public final class AcousticArchitect {
    public static final String MOD_ID = "acoustic_architect";
    public static final Logger LOG = LoggerFactory.getLogger(MOD_ID);

    public AcousticArchitect(FMLJavaModLoadingContext context) {
        AAConfig.register(context);
    }
}
