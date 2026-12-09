package com.omegacape;

import com.omegacape.modules.CustomCapeModule;
import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.systems.modules.Modules;

public class OmegaCapeAddon extends MeteorAddon {
    @Override
    public void onInitialize() {
        Modules.get().add(new CustomCapeModule());
    }

    @Override
    public String getPackage() {
        return "com.omegacape";
    }
}
