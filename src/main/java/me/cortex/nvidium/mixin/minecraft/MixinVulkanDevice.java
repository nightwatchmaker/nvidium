package me.cortex.nvidium.mixin.minecraft;

import com.mojang.blaze3d.vulkan.VulkanDevice;
import me.cortex.nvidium.Nvidium;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks Vulkan device creation (replaces the GlDevice hook when the Vulkan backend is active).
 */
@Mixin(value = VulkanDevice.class, remap = false)
public class MixinVulkanDevice {
    @Inject(method = "<init>", at = @At("TAIL"))
    private void nvidium$onDeviceCreated(CallbackInfo ci) {
        Nvidium.onVulkanDeviceCreated((VulkanDevice) (Object) this);
    }
}
