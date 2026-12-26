package dev.curvegen.client.fabric;

import dev.curvegen.client.ClientPlatform;
import dev.curvegen.client.ColorIndex;
import dev.curvegen.client.CurveGenClient;
import dev.curvegen.client.Placement;
import dev.curvegen.client.edit.Capture;
import dev.curvegen.client.edit.Editor;
import dev.curvegen.client.fabric.axiom.AxiomBridge;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

public class CurveGenFabricClient implements ClientModInitializer, ClientPlatform {
    @Override
    public void onInitializeClient() {
        KeyMapping.Category.register(CurveGenClient.CATEGORY.id());
        CurveGenClient.init(this).forEach(KeyMappingHelper::registerKeyMapping);
        if (isModLoaded("axiom")) AxiomBridge.register();
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (AxiomBridge.tick(mc)) CurveGenClient.discardInput();
            CurveGenClient.tick(mc);
        });
        LevelRenderEvents.COLLECT_SUBMITS.register(ctx -> {
            Editor.render(ctx.submitNodeCollector(), ctx.poseStack(), ctx.levelState().cameraRenderState.pos);
            Capture.render(ctx.submitNodeCollector(), ctx.poseStack(), ctx.levelState().cameraRenderState.pos);
        });

        ResourceLoader.get(PackType.CLIENT_RESOURCES)
                .registerReloadListener(
                        Identifier.fromNamespaceAndPath("curvegen", "block_colours"),
                        (ResourceManagerReloadListener) _ -> ColorIndex.clear());

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("curvegen", "placement"), dc -> {
            Editor.renderHud(dc);
            Capture.renderHud(dc);
        });

        ClientReceiveMessageEvents.ALLOW_GAME.register(
                (message, overlay) -> !Placement.hidesFeedback(message, overlay));
    }

    @Override
    public boolean canSendToServer(CustomPacketPayload.Type<?> type) {
        return ClientPlayNetworking.canSend(type);
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        ClientPlayNetworking.send(payload);
    }

    @Override
    public Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public Path gameDir() {
        return FabricLoader.getInstance().getGameDir();
    }

    @Override
    public boolean isModLoaded(String id) {
        return FabricLoader.getInstance().isModLoaded(id);
    }

    @Override
    public void modelParts(
            BlockStateModel model, BlockState state, RandomSource random, List<BlockStateModelPart> out) {
        model.collectParts(random, out);
    }

    @Override
    public Material.Baked particleMaterial(BlockStateModel model, BlockState state) {
        return model.particleMaterial();
    }
}
