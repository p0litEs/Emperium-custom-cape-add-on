package com.omegacape.mixin;

import com.omegacape.cape.CapeManager;
import com.omegacape.modules.CustomCapeModule;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.util.AssetInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayerEntity.class)
public abstract class AbstractClientPlayerEntityMixin {
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void omegacape$getSkin(CallbackInfoReturnable<SkinTextures> cir) {
        Modules modules = Modules.get();
        if (modules == null) return;
        CustomCapeModule m = modules.get(CustomCapeModule.class);
        if (m == null || !m.isActive()) return;

        AbstractClientPlayerEntity self = (AbstractClientPlayerEntity) (Object) this;
        boolean isMe = self == MinecraftClient.getInstance().player;

        CapeManager.Cape c;
        if (isMe) c = CapeManager.getOwn();
        else if (m.showOthers.get()) c = CapeManager.getFor(self.getUuid(), m.serverUrl.get());
        else return;
        if (c == null) return;
        AssetInfo.TextureAssetInfo cape = c.current();

        SkinTextures o = cir.getReturnValue();
        cir.setReturnValue(new SkinTextures(o.body(), cape, cape, o.model(), o.secure()));
    }
}
