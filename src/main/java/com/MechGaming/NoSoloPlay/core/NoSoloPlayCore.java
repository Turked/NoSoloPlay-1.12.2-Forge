package com.MechGaming.NoSoloPlay.core;

import java.util.Map;
import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;

@IFMLLoadingPlugin.Name("NoSoloPlay")
@IFMLLoadingPlugin.MCVersion("1.12.2")
@IFMLLoadingPlugin.SortingIndex(1100)
@IFMLLoadingPlugin.TransformerExclusions("com.MechGaming.NoSoloPlay.core")
public final class NoSoloPlayCore implements IFMLLoadingPlugin {
    @Override public String[] getASMTransformerClass() {
        return new String[] {"com.MechGaming.NoSoloPlay.core.WaitingTransformer"};
    }

    @Override public String getModContainerClass() { return null; }
    @Override public String getSetupClass() { return null; }
    @Override public String getAccessTransformerClass() { return null; }
    @Override public void injectData(Map<String, Object> data) {}
}
