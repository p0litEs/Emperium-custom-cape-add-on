package com.omegacape.modules;

import com.omegacape.cape.CapeManager;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;

public class CustomCapeModule extends Module {
    public enum Source {
        OmegaRed("omega_red.png", 0),
        OmegaBlack("omega_black.png", 0),
        OmegaAnimated("omega_animated.png", 87),
        File(null, 0);

        final String resource; final int frameMs;
        Source(String resource, int frameMs) { this.resource = resource; this.frameMs = frameMs; }
    }

    private final SettingGroup sg = settings.getDefaultGroup();

    public final Setting<Source> source = sg.add(new EnumSetting.Builder<Source>()
        .name("cape").description("Which cape to wear.")
        .defaultValue(Source.OmegaRed).onChanged(v -> reload()).build());

    public final Setting<String> fileName = sg.add(new StringSetting.Builder()
        .name("file-name").description("PNG in meteor-client/capes/ (without .png). Used when cape = File. A vertical strip of frames = animated.")
        .defaultValue("mycape").onChanged(v -> reload()).build());

    public final Setting<Integer> fileFrameMs = sg.add(new IntSetting.Builder()
        .name("file-frame-ms").description("Milliseconds per frame for animated File capes.")
        .defaultValue(80).min(30).sliderMax(500).onChanged(v -> reload()).build());

    public final Setting<Boolean> share = sg.add(new BoolSetting.Builder()
        .name("share").description("Upload your cape so other players with this addon can see it.")
        .defaultValue(true).onChanged(v -> reload()).build());

    public final Setting<Boolean> showOthers = sg.add(new BoolSetting.Builder()
        .name("show-others").description("Show capes of other players using this addon.")
        .defaultValue(true).build());

    public final Setting<String> serverUrl = sg.add(new StringSetting.Builder()
        .name("server-url").description("Cape server, no trailing slash.")
        .defaultValue("http://localhost:8787").build());

    public CustomCapeModule() {
        super(Categories.Render, "custom-cape", "Custom cape (static or animated), visible to other players using this addon.");
    }

    @Override public void onActivate() { reload(); }

    @Override public void onDeactivate() {
        if (share.get()) CapeManager.deleteShared(serverUrl.get());
    }

    @EventHandler
    private void onJoin(GameJoinedEvent e) { reload(); }

    private void reload() {
        if (!isActive()) return;
        new Thread(() -> {
            try {
                byte[] png; int ms;
                Source s = source.get();
                if (s != Source.File) {
                    try (InputStream in = CustomCapeModule.class.getResourceAsStream("/assets/omegacape/capes/" + s.resource)) {
                        png = in.readAllBytes();
                    }
                    ms = s.frameMs;
                } else {
                    File f = new File(new File(MeteorClient.FOLDER, "capes"), fileName.get() + ".png");
                    if (!f.isFile()) { error("File not found: " + f.getPath()); return; }
                    png = Files.readAllBytes(f.toPath());
                    ms = fileFrameMs.get();
                }
                if (!CapeManager.setOwn(png, ms)) { error("Invalid cape: width 64*N, frame height 32*N (frames stacked vertically), max 4 MB, max 120 frames."); return; }
                if (share.get()) CapeManager.uploadShared(png, ms, serverUrl.get());
                else CapeManager.deleteShared(serverUrl.get());
            } catch (Exception ex) {
                error("Failed to load cape: " + ex.getMessage());
            }
        }, "omegacape-reload").start();
    }
}
