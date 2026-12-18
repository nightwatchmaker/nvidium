# Nvidium Vulkan port — design

## Intent and why

Nvidium 0.4.4-beta6 (MC 26.2 / Sodium 0.9.2) is an NVIDIA-only terrain renderer built on
OpenGL NV extensions (`GL_NV_mesh_shader`, `GL_NV_shader_buffer_load`, `GL_NV_bindless_texture`).
Minecraft 26.2 ships its own Vulkan backend (blaze3d `VulkanDevice`, `VulkanCommandEncoder`,
dynamic rendering) and Sodium 0.9.2 runs on it, so Nvidium cannot be used at all when
`preferredGraphicsBackend:"vulkan"`. Goal: a faithful port of Nvidium's renderer to Vulkan on
MC's own Vulkan device, keeping its region/section managers and NV mesh-shader terrain design.

## Goals

- Fork of `MCRcortex/nvidium` branch `26.2` that builds with the stock toolchain
  (Loom 1.17, Java 25, Gradle 9.5) and loads on MC 26.2 with the Vulkan backend.
- Device creation enables the extensions/features the port needs via mixin, without
  replacing MC's Vulkan backend.
- Renderer parity in vertical slices: solid terrain -> occlusion/visibility -> temporal ->
  translucent + sorting.
- Every slice is verified by a real client launch, not just compilation.

## Non-goals / anti-goals

- No changes to the OpenGL path (it stays as upstream).
- No AMD/Intel support, no software fallback.
- No changes to Sodium itself (mixins into it, same as upstream).
- No new config GUI work until the renderer actually draws.

## Constraints (verified against the 26.2 client jar and Sodium 0.9.2)

- MC's `VulkanBackend.REQUIRED_DEVICE_EXTENSIONS` is `Set.of(...)` (dynamic_rendering,
  push_descriptor, synchronization2, vertex_attribute_divisor, swapchain). Needs a mixin at
  `<clinit>` tail with `@Mutable @Final @Shadow` to add `VK_NV_mesh_shader` and extra
  `REQUIRED_DEVICE_FEATURES` entries (mesh/task shader, buffer_device_address, descriptor
  indexing bits, int8/16/64, storageBuffer8/16BitAccess, bufferInt64Atomics). Requires Vulkan 1.2
  features available through `VulkanBackend.VK12_FEATURES_STRUCT`.
- MC's `VulkanRenderPipeline` only compiles vertex+fragment pipelines. Nvidium needs its own
  `VkPipeline`s (task+mesh+frag, compute) created on `VulkanDevice.vkDevice()` with dynamic
  rendering (`VkPipelineRenderingCreateInfo`) matching MC's render pass formats.
- Render pass access: `VulkanRenderPass` holds `VkCommandBuffer commandBuffer`,
  `outputWidth/Height`, `hasDepth`; `VulkanGpuTextureView.vkImageView()`,
  `VulkanGpuSampler.vkSampler()` are public. Sodium does the same via accessor mixins
  (`VulkanRenderPassAccessor`).
- Compute dispatches cannot be recorded inside an active render pass. Nvidium currently runs
  `regionSectionSorter` and `cmdBufferBuilder` compute between terrain draws inside
  `SodiumWorldRenderer.renderLayer`. The port must move compute phases outside the pass:
  record them into a transient command buffer via `VulkanCommandEncoder` before MC opens
  its terrain render pass, or hook `setupTerrain`/an earlier Sodium entry point.
- Linux continues to use the fallback terrain buffer (`SUPPORTS_PERSISTENT_SPARSE_ADDRESSABLE_BUFFER=false`),
  so the vk layer only needs a large device-local `VkBuffer` with a device address, not sparse
  residency.
- Shaders: 14 GLSL files. Pointer members in `occlusion/scene.glsl` (`uint16_t*`, `Region*`,
  `Section*`, ...) are GL_NV_shader_buffer_load pointers inside a std140 block. In Vulkan they
  become `uint64_t` addresses + `GL_EXT_buffer_reference`/`GL_EXT_buffer_reference2` typed
  buffer references. `GL_NV_mesh_shader` maps to Vulkan GLSL `GL_NV_mesh_shader` (same
  builtins, explicit stage bindings). Compile with LWJGL shaderc (Vulkan 1.2 target).
- `glMultiDrawMeshTasksIndirectNV` -> `vkCmdDrawMeshTasksIndirectCountNV` (or non-count
  indirect), `glDrawMeshTasksNV` -> `vkCmdDrawMeshTasksNV`, `glDispatchCompute` ->
  `vkCmdDispatch`, `glMemoryBarrier` -> `vkCmdPipelineBarrier`.

## Approaches considered

1. **Faithful port on MC's VulkanDevice (chosen).** Replace `gl/` with `vk/`, port shaders,
   rehook mixins. Keeps Nvidium's mesh-shader design. Largest shader/ABI work, needs the
   device-extension mixin.
2. Rebuild Nvidium's algorithms on MC's existing vertex/fragment `RenderPipeline` abstraction.
   Safer integration but loses mesh shaders and is still a rewrite.
3. Spike-only: prove extension enabling + one mesh shader draw, then decide.

## Architecture

- `me.cortex.nvidium.vk` mirrors `gl`:
  - `VkContext` — access to `VulkanDevice`, `VkDevice`, queues, memory helpers.
  - `VkBuffer` — device-local buffer with `VkDeviceAddress` (BDA), mirrors `DeviceOnlyMappedBuffer`.
  - `VkHostBuffer` — persistent host-visible/coherent mapped upload buffer, mirrors
    `PersistentClientMappedBuffer`.
  - `VkShader` — GLSL -> SPIR-V via shaderc, module cache.
  - `VkPipeline` — mesh/task+frag and compute pipelines with own `VkPipelineLayout`
    (set 0: scene UBO + atlas/lightmap combined samplers; render params fixed per variant:
    solid, occlusion-draw with color mask 0, translucent blend).
  - `VkQueryPool` — timestamps (replace `GlTimestampQuerySet`) and occlusion queries.
  - `VkBarrier` helpers.
- `RenderDevice` keeps its method names but returns the vk buffer types; `RenderPipeline` and
  renderers swap GL calls for a `RenderContext` that carries the current `VkCommandBuffer`
  obtained from the active MC `RenderPass`.
- Scene UBO layout is unchanged (one `SCENE_SIZE` block, uploaded through the buffer stream);
  pointers inside it become 64-bit device addresses resolved by BDA.
- Mixins:
  - `MixinVulkanBackend` — add required extension/features at clinit.
  - `MixinVulkanDevice` — capture the `VulkanDevice` on creation, run capability check.
  - `MixinVulkanRenderPass` (accessor) — command buffer, output size, pass formats.
  - `MixinSodiumWorldRenderer` — Vulkan branch of `renderLayer`: no GlStateManager calls;
    bind own pipelines and draw inside MC's active dynamic rendering pass; compute phases
    scheduled outside the pass.

## Slice plan

1. Bootstrap + device patch + capability detection: fork builds, mod loads under Vulkan,
   logs detection, renderer stays disabled. (this change)
2. `vk` resource layer + shader compiler: port all 21 shader sources to Vulkan GLSL and
   compile them to SPIR-V at load; log results without drawing.
3. Solid terrain: scene upload + terrain rasterizer drawing into MC's Vulkan terrain pass.
4. Occlusion + visibility tracking (region/section rasterizers, cmd buffer builder, temporal).
5. Translucency + sorting.
6. Config/capability polish, FPS validation, docs.

## Verification

- Every slice: `./gradlew build`, install jar into a throwaway Prism instance, launch on the
  RTX 3060 with Vulkan backend, read the client log for Nvidium lines/errors, and for
  rendering slices check screenshot/FPS.
- Keep upstream GL path compiling so the fork still works on OpenGL.

## Slice 1 verified (2026-12-18)

- MC 26.2 reaches the main menu on `Using graphics backend Vulkan` with the fork installed.
- Log lines: `Nvidium: requested Vulkan device extension VK_NV_mesh_shader and 26 device features`
  and `Nvidium: Vulkan backend detected (MC Vulkan device), Vulkan renderer port in progress`.
- `VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_MESH_SHADER_FEATURES_NV` is `1000202000` (not 1000207000);
  wrong sType makes MC report `Device missing capabilities` / `does not have required feature [meshShader]`.
- Testing pitfalls in this setup:
  - Instance `options.txt` gets `preferredGraphicsBackend:"opengl"` and `startedCleanly:false`
    after any crash/kill; MC then forces OpenGL on next boot. Set `startedCleanly:true` and
    `preferredGraphicsBackend:"vulkan"` before each launch.
  - Other GL-only mods still crash the Vulkan backend (flashbackturbo -> GpuInfo GL call,
    reflex -> GpuInfo/GL query). Disable them in the test instance only.
  - Prism CLI cannot redirect to an already-running GUI instance; launch the test instance by
    running KnotClient directly with the classpath Prism logs, as user `nightwatchmaker` with
    `DISPLAY=:0 WAYLAND_DISPLAY=wayland-1 XDG_RUNTIME_DIR=/run/user/1000`.
