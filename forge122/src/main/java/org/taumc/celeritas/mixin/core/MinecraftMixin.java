package org.taumc.celeritas.mixin.core;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.settings.GameSettings;
import org.lwjgl.input.Keyboard;
import org.objectweb.asm.Opcodes;
import org.lwjglx.opengl.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.benchmark.BenchmarkRecorder;
import org.taumc.celeritas.impl.compat.shouldersurfing.ShoulderSurfingCompat;
import org.taumc.celeritas.impl.gui.SodiumGameOptions;
import org.taumc.celeritas.impl.gui.hud.FpsOverlay;
import org.taumc.celeritas.impl.render.WorldAntiAliasing;
import org.taumc.celeritas.impl.render.model.SrpGpuBatch;
import org.taumc.celeritas.impl.render.terrain.CeleritasWorldRenderer;

@Mixin(Minecraft.class)
public class MinecraftMixin {
    @Unique
    private final LongArrayFIFOQueue fences = new LongArrayFIFOQueue();

    @Unique
    private final LongArrayFIFOQueue celeritas$fenceFrames = new LongArrayFIFOQueue();

    @Unique
    private long celeritas$frameSequence;

    @Unique
    private long celeritas$completedFrame;

    @WrapMethod(method = "refreshResources")
    private void celeritas$refreshResources(Operation<Void> original) {
        Minecraft client = (Minecraft) (Object) this;
        CeleritasWorldRenderer.reloadResources(client.getResourceManager(), () -> original.call());
    }

    @Inject(method = "runGameLoop", at = @At("HEAD"))
    private void celeritas$beginBenchmarkFrame(CallbackInfo ci) {
        BenchmarkRecorder.onGameLoopStart();
        FpsOverlay.onFrame(Minecraft.getMinecraft());
    }

    @Inject(method = "runGameLoop", at = @At("RETURN"))
    private void celeritas$endBenchmarkFrame(CallbackInfo ci) {
        BenchmarkRecorder.onGameLoopEnd();
    }

    @ModifyReturnValue(method = "getLimitFramerate", at = @At("RETURN"))
    private int celeritas$limitBackgroundFps(int currentLimit) {
        if (!Display.isCreated()) return currentLimit;
        return CeleritasVintage.options().performance.applyBackgroundFpsLimit(currentLimit, Display.isActive());
    }

    @WrapOperation(method = "processKeyF3", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderGlobal;loadRenderers()V"))
    private void celeritas$reloadChunks(RenderGlobal global, Operation<Void> original, int key) {
        var renderer = CeleritasWorldRenderer.instanceNullable();
        if (key == Keyboard.KEY_A && renderer != null && renderer.getRenderSectionManager() != null) {
            BenchmarkRecorder.markRendererReload();
            renderer.getRenderSectionManager().refreshTerrain();
        } else {
            original.call(global);
        }
    }

    @Redirect(method = "processKeyBinds", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/settings/GameSettings;thirdPersonView:I",
            opcode = Opcodes.PUTFIELD, ordinal = 0))
    private void celeritas$cycleShoulderSurfingPerspective(GameSettings settings, int perspective) {
        if (!ShoulderSurfingCompat.consumeHandledPerspectiveCycle()
                && !ShoulderSurfingCompat.cyclePerspective()) {
            settings.thirdPersonView = perspective;
        }
    }

    @Inject(method = "processKeyBinds", at = @At("RETURN"))
    private void celeritas$clearShoulderSurfingPerspectiveCycles(CallbackInfo ci) {
        ShoulderSurfingCompat.clearHandledPerspectiveCycles();
    }

    @Inject(method = "runGameLoop", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;pushMatrix()V",
            ordinal = 0, shift = At.Shift.BEFORE))
    private void celeritas$beginRenderFrame(CallbackInfo ci) {
        int renderAheadLimit = SodiumGameOptions.AdvancedSettings.clampCpuRenderAheadLimit(CeleritasVintage.options().advanced.cpuRenderAheadLimit);
        while (!this.fences.isEmpty() && this.fences.size() > renderAheadLimit) {
            var fence = this.fences.dequeueLong();
            long frame = this.celeritas$fenceFrames.dequeueLong();
            // We do a ClientWaitSync here instead of a WaitSync to not allow the CPU to get too far ahead of the GPU.
            // This is also needed to make sure that our persistently-mapped staging buffers function correctly, rather
            // than being overwritten by data meant for future frames before the current one has finished rendering on
            // the GPU.
            //
            // Because we use GL_SYNC_FLUSH_COMMANDS_BIT, a flush will be inserted at some point in the command stream
            // (the stream of commands the GPU and/or driver (aka. the "server") is processing).
            // In OpenGL 4.4 contexts and below, the flush will be inserted *right before* the call to ClientWaitSync.
            // In OpenGL 4.5 contexts and above, the flush will be inserted *right after* the call to FenceSync (the
            // creation of the fence).
            // The flush, when the server reaches it in the command stream and processes it, tells the server that it
            // must *finish execution* of all the commands that have already been processed in the command stream,
            // and only after everything before the flush is done is it allowed to start processing and executing
            // commands after the flush.
            // Because we are also waiting on the client for the FenceSync to finish, the flush is effectively treated
            // like a Finish command, where we know that once ClientWaitSync returns, it's likely that everything
            // before it has been completed by the GPU.
            if (CeleritasVintage.waitForGpuFenceCompletion(fence)) {
                this.celeritas$completedFrame = frame;
            }
        }
        SrpGpuBatch.beginFrame(++this.celeritas$frameSequence, this.celeritas$completedFrame);
    }

    @Inject(method = "runGameLoop", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;updateDisplay()V",
            shift = At.Shift.BEFORE))
    private void celeritas$endRenderFrame(CallbackInfo ci) {
        SrpGpuBatch.endFrame();
        var fence = CeleritasVintage.createGpuFence();

        if (fence == 0) {
            throw new RuntimeException("Failed to create fence object");
        }

        this.fences.enqueue(fence);
        this.celeritas$fenceFrames.enqueue(this.celeritas$frameSequence);
    }

    @Inject(method = "loadWorld(Lnet/minecraft/client/multiplayer/WorldClient;Ljava/lang/String;)V", at = @At("HEAD"))
    private void celeritas$releaseWorldFilter(CallbackInfo ci) {
        WorldAntiAliasing.release();
    }

    @Inject(method = "shutdownMinecraftApplet", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/opengl/Display;destroy()V",
            shift = At.Shift.BEFORE))
    private void celeritas$clearRenderFences(CallbackInfo ci) {
        WorldAntiAliasing.release();
        while (!this.fences.isEmpty()) {
            CeleritasVintage.deleteGpuFence(this.fences.dequeueLong());
        }
        this.celeritas$fenceFrames.clear();
    }
}
