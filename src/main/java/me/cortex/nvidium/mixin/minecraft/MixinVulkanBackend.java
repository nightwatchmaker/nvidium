package me.cortex.nvidium.mixin.minecraft;

import com.mojang.blaze3d.vulkan.VulkanBackend;
import com.mojang.blaze3d.vulkan.init.VulkanFeature;
import com.mojang.blaze3d.vulkan.init.VulkanPNextStruct;
import me.cortex.nvidium.Nvidium;
import org.lwjgl.vulkan.VkPhysicalDeviceMeshShaderFeaturesNV;
import org.lwjgl.vulkan.VkPhysicalDeviceVulkan12Features;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashSet;
import java.util.Set;

/**
 * Adds the Vulkan extensions/features the Nvidium Vulkan renderer needs to the device
 * requirements Minecraft uses when picking and creating its Vulkan device.
 */
@Mixin(value = VulkanBackend.class, remap = false)
public class MixinVulkanBackend {
    private static final int VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_MESH_SHADER_FEATURES_NV = 1000202000;

    @Shadow
    @Final
    @Mutable
    private static Set<String> REQUIRED_DEVICE_EXTENSIONS;

    @Shadow
    @Final
    @Mutable
    private static Set<VulkanFeature> REQUIRED_DEVICE_FEATURES;

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void nvidium$extendVulkanRequirements(CallbackInfo ci) {
        try {
            Set<String> extensions = new HashSet<>(REQUIRED_DEVICE_EXTENSIONS);
            extensions.add("VK_NV_mesh_shader");
            REQUIRED_DEVICE_EXTENSIONS = Set.copyOf(extensions);

            Set<VulkanFeature> features = new HashSet<>(REQUIRED_DEVICE_FEATURES);
            VulkanPNextStruct meshStruct = new VulkanPNextStruct(
                    VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_MESH_SHADER_FEATURES_NV,
                    VkPhysicalDeviceMeshShaderFeaturesNV.SIZEOF);
            features.add(new VulkanFeature(meshStruct, "meshShader",
                    VkPhysicalDeviceMeshShaderFeaturesNV.MESHSHADER));
            features.add(new VulkanFeature(meshStruct, "taskShader",
                    VkPhysicalDeviceMeshShaderFeaturesNV.TASKSHADER));

            VulkanPNextStruct vk10 = VulkanBackend.VK10_FEATURES_STRUCT;
            features.add(new VulkanFeature(vk10, "shaderInt64",
                    org.lwjgl.vulkan.VkPhysicalDeviceFeatures.SHADERINT64));
            features.add(new VulkanFeature(vk10, "shaderInt16",
                    org.lwjgl.vulkan.VkPhysicalDeviceFeatures.SHADERINT16));

            VulkanPNextStruct vk11 = VulkanBackend.VK11_FEATURES_STRUCT;
            features.add(new VulkanFeature(vk11, "storageBuffer16BitAccess",
                    org.lwjgl.vulkan.VkPhysicalDeviceVulkan11Features.STORAGEBUFFER16BITACCESS));
            features.add(new VulkanFeature(vk11, "uniformAndStorageBuffer16BitAccess",
                    org.lwjgl.vulkan.VkPhysicalDeviceVulkan11Features.UNIFORMANDSTORAGEBUFFER16BITACCESS));

            VulkanPNextStruct vk12 = VulkanBackend.VK12_FEATURES_STRUCT;
            features.add(new VulkanFeature(vk12, "bufferDeviceAddress",
                    VkPhysicalDeviceVulkan12Features.BUFFERDEVICEADDRESS));
            features.add(new VulkanFeature(vk12, "descriptorIndexing",
                    VkPhysicalDeviceVulkan12Features.DESCRIPTORINDEXING));
            features.add(new VulkanFeature(vk12, "shaderInt8",
                    VkPhysicalDeviceVulkan12Features.SHADERINT8));
            features.add(new VulkanFeature(vk12, "storageBuffer8BitAccess",
                    VkPhysicalDeviceVulkan12Features.STORAGEBUFFER8BITACCESS));
            features.add(new VulkanFeature(vk12, "uniformAndStorageBuffer8BitAccess",
                    VkPhysicalDeviceVulkan12Features.UNIFORMANDSTORAGEBUFFER8BITACCESS));
            features.add(new VulkanFeature(vk12, "shaderBufferInt64Atomics",
                    VkPhysicalDeviceVulkan12Features.SHADERBUFFERINT64ATOMICS));
            features.add(new VulkanFeature(vk12, "runtimeDescriptorArray",
                    VkPhysicalDeviceVulkan12Features.RUNTIMEDESCRIPTORARRAY));
            features.add(new VulkanFeature(vk12, "shaderSampledImageArrayNonUniformIndexing",
                    VkPhysicalDeviceVulkan12Features.SHADERSAMPLEDIMAGEARRAYNONUNIFORMINDEXING));
            features.add(new VulkanFeature(vk12, "shaderStorageBufferArrayNonUniformIndexing",
                    VkPhysicalDeviceVulkan12Features.SHADERSTORAGEBUFFERARRAYNONUNIFORMINDEXING));
            features.add(new VulkanFeature(vk12, "descriptorBindingPartiallyBound",
                    VkPhysicalDeviceVulkan12Features.DESCRIPTORBINDINGPARTIALLYBOUND));
            features.add(new VulkanFeature(vk12, "descriptorBindingVariableDescriptorCount",
                    VkPhysicalDeviceVulkan12Features.DESCRIPTORBINDINGVARIABLEDESCRIPTORCOUNT));
            REQUIRED_DEVICE_FEATURES = Set.copyOf(features);

            Nvidium.LOGGER.info("Nvidium: requested Vulkan device extension VK_NV_mesh_shader and {} device features",
                    features.size());
        } catch (Throwable t) {
            Nvidium.LOGGER.error("Nvidium: failed to extend Vulkan device requirements", t);
        }
    }
}
