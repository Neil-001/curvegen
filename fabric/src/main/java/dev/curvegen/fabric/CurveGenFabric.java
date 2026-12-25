package dev.curvegen.fabric;

import dev.curvegen.CurveGen;
import dev.curvegen.net.PlaceBlocksPayload;
import dev.curvegen.net.PlaceCushionsPayload;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

public class CurveGenFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        PayloadTypeRegistry.serverboundPlay().register(PlaceBlocksPayload.ID, PlaceBlocksPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(
                PlaceBlocksPayload.ID, (payload, context) -> CurveGen.place(context.player(), payload));
        PayloadTypeRegistry.serverboundPlay().register(PlaceCushionsPayload.ID, PlaceCushionsPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(
                PlaceCushionsPayload.ID, (payload, context) -> CurveGen.place(context.player(), payload));
    }
}
